package com.moonglish.app.analytics

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.testing.FakeConsentRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, subtarefa f, critério C3: os eventos do lembrete não ligam a análise por
 * conta própria. Só o vínculo com a escolha guardada ([bindAnalyticsToConsent]) liga e desliga; o evento só
 * sai com a análise ligada no momento do envio. Com a escolha mudando para recusada enquanto um evento do
 * lembrete está em andamento, nem ele nem os seguintes saem.
 */
class ReminderEventsConsentTest {
    /** O SDK de análise: conta quantas vezes foi ligado e desligado e guarda o que chega com ele ligado. */
    private class CountingSdk : AnalyticsSdk {
        var starts = 0
        var optIns = 0
        var optOuts = 0
        var on = false
        val captured = mutableListOf<String>()

        override fun start(): Boolean {
            starts++
            return true
        }

        override fun optIn() {
            optIns++
            on = true
        }

        override fun optOut() {
            optOuts++
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event
        }
    }

    /**
     * A escolha vista pelo evento do lembrete: lê a de agora e só a devolve quando o teste deixa ([gate]),
     * como a leitura do arquivo que suspende enquanto a pessoa muda a escolha.
     */
    private class LaggingConsent(
        private val inner: ConsentRepository,
    ) : ConsentRepository by inner {
        val gate = CompletableDeferred<Unit>()

        override val preferences: Flow<ConsentPreferences> =
            flow {
                val read = inner.preferences.first()
                gate.await()
                emit(read)
            }
    }

    private fun bind(
        consent: ConsentRepository,
        controller: ConsentGatedAnalyticsController,
    ) = CoroutineScope(Dispatchers.Unconfined).bindAnalyticsToConsent(consent, controller)

    @Test
    fun refusingWhileAReminderEventIsInFlightStopsItAndTheNextOnes() {
        val sdk = CountingSdk()
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.GRANTED))
        val controller = ConsentGatedAnalyticsController(sdk)
        bind(consent, controller)
        val lagging = LaggingConsent(consent)
        val rig = rig(events = ConsentAwareReminderEvents(lagging, controller))

        // O evento leu "granted" e ficou suspenso; a pessoa recusa nesse meio tempo.
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        runBlocking { consent.setConsent(AnalyticsConsent.DENIED) }
        lagging.gate.complete(Unit)

        assertTrue("o evento em andamento não saiu", sdk.captured.isEmpty())
        assertFalse("a análise continua desligada", sdk.on)

        // Os seguintes também não.
        rig.repository.onNotificationOpened(template = "lembrete-novo-01")
        rig.repository.disable()
        assertTrue(sdk.captured.isEmpty())
        assertFalse(sdk.on)
        // Ligada uma vez e desligada uma vez, as duas pelo vínculo.
        assertEquals(1, sdk.optIns)
        assertEquals(1, sdk.optOuts)
    }

    @Test
    fun reminderEventsNeverTurnAnalyticsOnThemselves() {
        val sdk = CountingSdk()
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.GRANTED))
        val controller = ConsentGatedAnalyticsController(sdk)
        bind(consent, controller)
        val rig = rig(events = ConsentAwareReminderEvents(consent, controller))

        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        rig.repository.onNotificationOpened(template = "lembrete-novo-02")
        rig.repository.disable()

        assertEquals(3, sdk.captured.size)
        // Só o vínculo ligou: uma vez, por mais eventos que saiam.
        assertEquals(1, sdk.starts)
        assertEquals(1, sdk.optIns)

        // Recusada e aceita de novo: o vínculo segue a escolha, os eventos só a seguem.
        runBlocking { consent.setConsent(AnalyticsConsent.DENIED) }
        rig.repository.onNotificationOpened(template = "lembrete-novo-03")
        assertEquals(3, sdk.captured.size)
        runBlocking { consent.setConsent(AnalyticsConsent.GRANTED) }
        rig.repository.onNotificationOpened(template = "lembrete-novo-04")
        assertEquals(4, sdk.captured.size)
        assertEquals(2, sdk.optIns)
        assertEquals(1, sdk.optOuts)
    }

    @Test
    fun anEventBeforeTheStoredChoiceIsAppliedWaitsForItAndGoesOutOnce() {
        // O toque na notificação abriu o app do zero: o evento sai antes de o vínculo aplicar a escolha.
        val sdk = CountingSdk()
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.GRANTED))
        val controller = ConsentGatedAnalyticsController(sdk)
        val rig = rig(events = ConsentAwareReminderEvents(consent, controller))

        rig.repository.onNotificationOpened(template = "lembrete-novo-01")
        assertTrue("espera o vínculo", sdk.captured.isEmpty())
        assertEquals("o evento não iniciou a análise", 0, sdk.starts)

        bind(consent, controller)

        assertEquals(listOf(ReminderEvents.REMINDER_OPENED), sdk.captured)
        assertEquals(1, sdk.optIns)
    }

    @Test
    fun anEventWaitingForTheBindingDoesNotGoOutIfTheChoiceTurnedToRefused() {
        val sdk = CountingSdk()
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.GRANTED))
        val controller = ConsentGatedAnalyticsController(sdk)
        val rig = rig(events = ConsentAwareReminderEvents(consent, controller))

        rig.repository.onNotificationOpened(template = "lembrete-novo-01")
        // A pessoa recusou antes de o vínculo aplicar a escolha: ele aplica a recusa.
        runBlocking { consent.setConsent(AnalyticsConsent.DENIED) }
        bind(consent, controller)

        assertTrue(sdk.captured.isEmpty())
        assertEquals("nada iniciado sem consentimento", 0, sdk.starts)
    }
}
