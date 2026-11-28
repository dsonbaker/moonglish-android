package com.moonglish.app.analytics

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.testing.FakeConsentRepository
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

            // Um único start por processo; desligar e ligar só mudam a captura.
            assertEquals(listOf("start", "optIn", "optOut", "optIn"), sdk.calls)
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
}
