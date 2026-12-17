package com.moonglish.app.analytics

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, critério C4: `reminder_enabled`, `reminder_disabled`, `reminder_opened` e
 * `reminder_permission_denied` só com o consentimento de análise e sem dado pessoal;
 * `reminder_permission_denied` sempre que o toque termina negado, mesmo sem o pedido do sistema na tela
 * (L5); a permissão revogada nos ajustes não gera `reminder_disabled` (L11).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderEventsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule(UnconfinedTestDispatcher())

    /** O SDK de analytics: registra o que é iniciado e o que chega. */
    private class RecordingSdk : AnalyticsSdk {
        var started = false
        var optedIn = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean {
            started = true
            return true
        }

        override fun optIn() {
            optedIn = true
        }

        override fun optOut() {
            optedIn = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (optedIn) captured += event to properties
        }
    }

    private class Setup(
        val sdk: RecordingSdk,
        val consent: FakeConsentRepository,
        val rig: ReminderHarness.Rig,
    ) {
        val names: List<String> get() = sdk.captured.map { it.first }
    }

    /** O lembrete com o envio de verdade ([ConsentAwareReminderEvents]) sobre o controlador com consentimento. */
    private fun setup(
        consent: AnalyticsConsent,
        access: ReminderHarness.FakeAccess = ReminderHarness.FakeAccess(),
        stored: ReminderState = ReminderState(),
    ): Setup {
        val sdk = RecordingSdk()
        val repository = FakeConsentRepository(ConsentPreferences(consent = consent))
        val controller = ConsentGatedAnalyticsController(sdk)
        val events = ConsentAwareReminderEvents(repository, controller)
        val setup = Setup(sdk, repository, rig(stored = stored, access = access, events = events))
        // Como no app: só o vínculo com a escolha guardada liga e desliga a análise (04f). O evento que sai antes
        // de o vínculo aplicar a escolha está no ReminderEventsConsentTest.
        CoroutineScope(Dispatchers.Unconfined).bindAnalyticsToConsent(repository, controller)
        return setup
    }

    /** Liga, desliga, toca na notificação e tem a permissão negada: os 4 eventos. */
    private fun Setup.allFourEvents() {
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.LESSON_CARD)
        rig.moveTo(today.plusDays(3), "08:00")
        rig.repository.onNotificationOpened(template = "lembrete-novo-02")
        rig.repository.disable()
        rig.repository.onPermissionDenied(ReminderSource.SETTINGS)
    }

    @Test
    fun withConsentTheFourEventsGoOutWithOnlyTheirFixedProperties() {
        val setup = setup(AnalyticsConsent.GRANTED)

        setup.allFourEvents()

        assertEquals(
            listOf(
                ReminderEvents.REMINDER_ENABLED,
                ReminderEvents.REMINDER_OPENED,
                ReminderEvents.REMINDER_DISABLED,
                ReminderEvents.REMINDER_PERMISSION_DENIED,
            ),
            setup.names,
        )
        val properties = setup.sdk.captured.map { it.second }
        // L27: a faixa de meia hora do horário do lembrete vai junto em reminder_enabled.
        assertEquals(mapOf(ReminderEvents.PROP_SOURCE to "lesson_done_card", ReminderEvents.PROP_TIME_BAND to "19:30"), properties[0])
        assertEquals(mapOf(ReminderEvents.PROP_TEMPLATE to "lembrete-novo-02"), properties[1])
        assertEquals(mapOf(ReminderEvents.PROP_DAYS_ENABLED to 3), properties[2])
        assertEquals(mapOf(ReminderEvents.PROP_SOURCE to "notifications_settings"), properties[3])
    }

    @Test
    fun noPersonalDataGoesOutOnlyTheReminderTimeBand() {
        val setup = setup(AnalyticsConsent.GRANTED)
        ReminderSource.entries.forEach { source -> setup.rig.repository.enable(LocalTime.of(7, 15), source) }
        setup.allFourEvents()

        val allowedKeys =
            setOf(
                ReminderEvents.PROP_SOURCE,
                ReminderEvents.PROP_TIME_BAND,
                ReminderEvents.PROP_TEMPLATE,
                ReminderEvents.PROP_DAYS_ENABLED,
            )
        val sources = ReminderSource.entries.map { it.event }.toSet()
        setup.sdk.captured.forEach { (event, properties) ->
            assertTrue(allowedKeys.containsAll(properties.keys))
            // A faixa só em reminder_enabled, sempre "HH:00" ou "HH:30".
            assertEquals(event == ReminderEvents.REMINDER_ENABLED, ReminderEvents.PROP_TIME_BAND in properties)
            properties[ReminderEvents.PROP_TIME_BAND]?.let {
                assertTrue(
                    it.toString(),
                    it.toString().matches(Regex("([01][0-9]|2[0-3]):(00|30)")),
                )
            }
            properties[ReminderEvents.PROP_SOURCE]?.let { assertTrue(it in sources) }
            // Só o id do modelo ("lembrete-novo-01" a "-18"), nunca o texto montado.
            properties[ReminderEvents.PROP_TEMPLATE]?.let {
                assertTrue(
                    it.toString(),
                    it.toString().matches(Regex("lembrete-novo-(0[1-9]|1[0-8])")),
                )
            }
            properties[ReminderEvents.PROP_DAYS_ENABLED]?.let { assertTrue(it is Int) }
            // Fora a faixa do horário do lembrete: nem hora de uso, nem data, nem fuso.
            properties.filterKeys { it != ReminderEvents.PROP_TIME_BAND }.values.forEach { value ->
                val text = value.toString()
                assertTrue(text, !text.contains(":") && !text.contains("2026") && !text.contains("/"))
            }
        }
        // Onboarding 03b: "onboarding_habit" é o "Ativar lembrete" da S-43, mais um valor fixo da lista fechada.
        assertEquals(setOf("lesson_done_card", "goal_page_reoffer", "notifications_settings", "onboarding_habit"), sources)
    }

    @Test
    fun theTimeBandIsTheHalfHourOfTheChosenTimeAndNeedsConsent() {
        val granted = setup(AnalyticsConsent.GRANTED)
        listOf(
            LocalTime.of(19, 12) to "19:00",
            LocalTime.of(19, 44) to "19:30",
            LocalTime.of(7, 0) to "07:00",
            LocalTime.of(23, 59) to "23:30",
        ).forEach { (time, band) ->
            granted.rig.repository.enable(time, ReminderSource.SETTINGS)
            assertEquals(
                band,
                granted.sdk.captured
                    .last()
                    .second[ReminderEvents.PROP_TIME_BAND],
            )
        }
        assertEquals(4, granted.names.count { it == ReminderEvents.REMINDER_ENABLED })

        // Sem consentimento, nem a faixa nem nada sai.
        listOf(AnalyticsConsent.DENIED, AnalyticsConsent.UNSET).forEach { choice ->
            val denied = setup(choice)
            denied.rig.repository.enable(LocalTime.of(19, 12), ReminderSource.LESSON_CARD)
            assertTrue(denied.sdk.captured.isEmpty())
            assertEquals(false, denied.sdk.started)
        }
    }

    @Test
    fun withoutConsentNothingGoesOutAndAnalyticsNeverStarts() {
        listOf(AnalyticsConsent.DENIED, AnalyticsConsent.UNSET).forEach { choice ->
            val setup = setup(choice)

            setup.allFourEvents()

            assertTrue(setup.names.isEmpty())
            assertEquals("análise iniciada sem consentimento ($choice)", false, setup.sdk.started)
        }
    }

    @Test
    fun consentWithdrawnStopsTheNextEvents() {
        val setup = setup(AnalyticsConsent.GRANTED)
        setup.rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        runBlocking { setup.consent.setConsent(AnalyticsConsent.DENIED) }
        setup.rig.repository.onNotificationOpened(template = "lembrete-novo-01")
        setup.rig.repository.disable()

        assertEquals(listOf(ReminderEvents.REMINDER_ENABLED), setup.names)
    }

    @Test
    fun permissionDeniedFiresEvenWhenTheSystemShowsNoPrompt() {
        // Bloqueado no celular (2 recusas antes, ou Android 12 com as notificações desligadas): sem pedido.
        val access = ReminderHarness.FakeAccess(allowed = false, needsRequest = false)
        val setup = setup(AnalyticsConsent.GRANTED, access)
        val viewModel = ReminderViewModel(setup.rig.repository, access)

        viewModel.openSheet(ReminderSource.LESSON_CARD, LocalTime.of(19, 30))
        viewModel.onSheetEnable(LocalTime.of(19, 30))

        assertEquals(false, viewModel.uiState.value.permissionRequest)
        assertEquals(
            true,
            viewModel.uiState.value.sheet
                ?.denied,
        )
        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), setup.names)
        assertEquals(
            mapOf(ReminderEvents.PROP_SOURCE to "lesson_done_card"),
            setup.sdk.captured
                .single()
                .second,
        )
    }

    @Test
    fun permissionDeniedFiresWhenTheRequestComesBackDeniedAtOnce() {
        // Android 13+ com o pedido: o sistema devolve negado (na hora, sem diálogo, ou depois do diálogo).
        val access = ReminderHarness.FakeAccess(allowed = false, needsRequest = true)
        val setup = setup(AnalyticsConsent.GRANTED, access)
        val viewModel = ReminderViewModel(setup.rig.repository, access)

        viewModel.openSheet(ReminderSource.GOAL_PAGE)
        viewModel.onSheetEnable(LocalTime.of(20, 0))
        assertEquals(true, viewModel.uiState.value.permissionRequest)
        assertTrue("nada antes da resposta", setup.names.isEmpty())
        viewModel.onPermissionRequestLaunched()
        viewModel.onPermissionResult(granted = false)

        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), setup.names)
        assertEquals(
            mapOf(ReminderEvents.PROP_SOURCE to "goal_page_reoffer"),
            setup.sdk.captured
                .single()
                .second,
        )

        // "Agora não" depois do aviso não gera mais nada.
        viewModel.onSheetDismiss()
        assertEquals(1, setup.names.size)
    }

    @Test
    fun aGrantedRequestSendsEnabledAndNotDenied() {
        val access = ReminderHarness.FakeAccess(allowed = false, needsRequest = true)
        val setup = setup(AnalyticsConsent.GRANTED, access)
        val viewModel = ReminderViewModel(setup.rig.repository, access)

        viewModel.openSheet(ReminderSource.LESSON_CARD, LocalTime.of(19, 30))
        viewModel.onSheetEnable(LocalTime.of(19, 30))
        access.allowed = true
        access.needsRequest = false
        viewModel.onPermissionResult(granted = true)

        assertEquals(listOf(ReminderEvents.REMINDER_ENABLED), setup.names)
    }

    @Test
    fun aPermissionRevokedInSettingsDoesNotSendDisabled() {
        val access = ReminderHarness.FakeAccess(allowed = true)
        val setup =
            setup(
                AnalyticsConsent.GRANTED,
                access,
                stored = ReminderState(enabled = true, time = "19:30", enabledOn = "2026-12-01", permissionAsked = true),
            )
        val viewModel = ReminderViewModel(setup.rig.repository, access)

        // Revogada nos ajustes do celular e de volta ao app.
        access.allowed = false
        viewModel.refresh()
        assertEquals(true, viewModel.uiState.value.blocked)
        // O lembrete desliga sem evento (04d, estados.md seção 11); o alarme do dia que ainda chegasse não mostra nada.
        setup.rig.moveTo(today, "19:35")
        runBlocking { setup.rig.repository.onAlarm(at(today, "19:30")) }
        // O interruptor da S-20 fica indisponível com o bloqueio: tocar não desliga.
        viewModel.onToggle(true)

        assertTrue(setup.names.none { it == ReminderEvents.REMINDER_DISABLED })
        assertEquals(false, setup.rig.store.stored.enabled)
        assertEquals(true, setup.rig.store.stored.blockedOff)
        assertTrue(setup.names.isEmpty())
    }
}
