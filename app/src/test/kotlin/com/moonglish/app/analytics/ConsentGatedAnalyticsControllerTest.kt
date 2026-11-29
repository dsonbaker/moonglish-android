package com.moonglish.app.analytics

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.testing.FakeConsentRepository
import com.posthog.PostHog
import com.posthog.PostHogConfig
import com.posthog.PostHogEvent
import com.posthog.internal.PostHogQueueInterface
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug da 03e (hub `qa/bugs/2026-11-28-posthog-contatado-antes-do-consentimento.md`): o SDK do
 * PostHog busca a configuração remota no `setup`, mesmo com opt-out. Então ele só pode ser
 * iniciado com a escolha guardada `granted` (H11, estados.md 18.2).
 */
class ConsentGatedAnalyticsControllerTest {
    private val testDispatcher = StandardTestDispatcher()

    /** Registra cada chamada ao SDK, na ordem. */
    private class RecordingSdk(
        private val startSucceeds: Boolean = true,
    ) : AnalyticsSdk {
        val calls = mutableListOf<String>()

        override fun start(): Boolean {
            calls += "start"
            return startSucceeds
        }

        override fun optIn() {
            calls += "optIn"
        }

        override fun optOut() {
            calls += "optOut"
        }

        override fun discardQueue() {
            calls += "discardQueue"
        }

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            calls += "capture:$event"
        }
    }

    @Test
    fun unsetOnOpeningStartsNothing() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.UNSET))

            backgroundScope.bindAnalyticsToConsent(consent, ConsentGatedAnalyticsController(sdk))
            runCurrent()
            // Fechar a S-40 sem escolher também não inicia.
            consent.recordDismissal()
            runCurrent()
            consent.recordDismissal()
            runCurrent()

            assertEquals(emptyList<String>(), sdk.calls)
        }

    @Test
    fun deniedOnOpeningOrAfterNotNowStartsNothing() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.UNSET))

            backgroundScope.bindAnalyticsToConsent(consent, ConsentGatedAnalyticsController(sdk))
            runCurrent()
            consent.setConsent(AnalyticsConsent.DENIED)
            runCurrent()

            val reopenedSdk = RecordingSdk()
            val reopened = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.DENIED))
            backgroundScope.bindAnalyticsToConsent(reopened, ConsentGatedAnalyticsController(reopenedSdk))
            runCurrent()

            assertEquals(emptyList<String>(), sdk.calls)
            assertEquals(emptyList<String>(), reopenedSdk.calls)
        }

    @Test
    fun grantedOnOpeningStartsOnceAndOptsIn() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.GRANTED))

            backgroundScope.bindAnalyticsToConsent(consent, ConsentGatedAnalyticsController(sdk))
            runCurrent()

            assertEquals(listOf("start", "optIn"), sdk.calls)
        }

    @Test
    fun acceptStartsAtThatMomentAndTheSwitchStopsSendingWithoutRestarting() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.UNSET))

            backgroundScope.bindAnalyticsToConsent(consent, ConsentGatedAnalyticsController(sdk))
            runCurrent()
            assertEquals(emptyList<String>(), sdk.calls)

            consent.setConsent(AnalyticsConsent.GRANTED) // "Aceitar"
            runCurrent()
            assertEquals(listOf("start", "optIn"), sdk.calls)

            consent.setConsent(AnalyticsConsent.DENIED) // interruptor desligado
            runCurrent()
            consent.setConsent(AnalyticsConsent.GRANTED) // ligado de novo
            runCurrent()

            // Um único start por processo; desligar e ligar só mudam a captura (e desligar descarta a
            // fila local, P24).
            assertEquals(listOf("start", "optIn", "optOut", "discardQueue", "optIn"), sdk.calls)
        }

    @Test
    fun switchTurnedOnAfterNotNowStartsTheSdk() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.DENIED))

            backgroundScope.bindAnalyticsToConsent(consent, ConsentGatedAnalyticsController(sdk))
            runCurrent()
            consent.setConsent(AnalyticsConsent.GRANTED)
            runCurrent()

            assertEquals(listOf("start", "optIn"), sdk.calls)
        }

    @Test
    fun sdkThatDidNotStartIsRetriedOnTheNextGrantedAndNeverOptedOut() {
        val sdk = RecordingSdk(startSucceeds = false)
        val controller = ConsentGatedAnalyticsController(sdk)

        controller.setEnabled(true)
        controller.setEnabled(false)
        controller.setEnabled(true)

        // Sem chave ou com falha: nada iniciado, nada para desligar, e a próxima vez tenta de novo.
        assertEquals(listOf("start", "start"), sdk.calls)
    }

    @Test
    fun switchingAnalyticsOffDiscardsTheLocalQueueWithoutSendingIt() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.GRANTED))
            val controller = ConsentGatedAnalyticsController(sdk)
            backgroundScope.bindAnalyticsToConsent(consent, controller)
            runCurrent()
            controller.capture("lesson_started", mapOf("lesson_id" to "licao-1"))

            consent.setConsent(AnalyticsConsent.DENIED) // interruptor "Análise de uso" desligado
            runCurrent()

            // Barra a captura e descarta a fila, nessa ordem; nada de close() nem flush(), que enviam.
            assertEquals(listOf("start", "optIn", "capture:lesson_started", "optOut", "discardQueue"), sdk.calls)
        }

    @Test
    fun lessonEventsGoOnlyWithConsent() =
        runTest(testDispatcher) {
            val sdk = RecordingSdk()
            val consent = FakeConsentRepository(ConsentPreferences(AnalyticsConsent.UNSET))
            val controller = ConsentGatedAnalyticsController(sdk)
            backgroundScope.bindAnalyticsToConsent(consent, controller)
            runCurrent()

            controller.capture("lesson_started", emptyMap()) // antes da S-40
            consent.setConsent(AnalyticsConsent.GRANTED)
            runCurrent()
            controller.capture("subtitle_stage_changed", emptyMap())
            consent.setConsent(AnalyticsConsent.DENIED)
            runCurrent()
            controller.capture("lesson_exited", emptyMap()) // depois de desligar

            assertEquals(listOf("start", "optIn", "capture:subtitle_stage_changed", "optOut", "discardQueue"), sdk.calls)
        }

    @Test
    fun sdkThatDidNotStartReceivesNoEvents() {
        val sdk = RecordingSdk(startSucceeds = false)
        val controller = ConsentGatedAnalyticsController(sdk)

        controller.setEnabled(true)
        controller.capture("lesson_started", emptyMap())

        assertEquals(listOf("start"), sdk.calls)
    }

    /** Fila falsa no lugar da do PostHog: registra o que o app pede a ela. */
    private class RecordingQueue : PostHogQueueInterface<PostHogEvent> {
        val calls = mutableListOf<String>()

        override val size: Int get() = 0

        override fun add(record: PostHogEvent) {
            calls += "add"
        }

        override fun flush() {
            calls += "flush"
        }

        override fun start() = Unit

        override fun stop() {
            calls += "stop"
        }

        override fun clear() {
            calls += "clear"
        }
    }

    @Test
    fun postHogQueueIsDiscardedWithClearAndNeverFlushed() {
        val queue = RecordingQueue()
        val config =
            PostHogConfig(
                projectToken = "phc_test",
                host = "http://127.0.0.1:9",
                queueProvider = { _, _, _, _, _ -> queue },
            ).apply {
                preloadFeatureFlags = false
                optOut = true
            }
        val instance = PostHog.with(config)
        try {
            assertTrue(PostHogEventQueue.discard(instance))

            assertEquals(listOf("clear"), queue.calls.filter { it != "add" })
        } finally {
            instance.optOut()
        }
    }
}
