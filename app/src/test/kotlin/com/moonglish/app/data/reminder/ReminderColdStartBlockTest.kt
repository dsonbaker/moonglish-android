package com.moonglish.app.data.reminder

import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.feature.reminder.NotificationsValue
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, subtarefa f, critério C1: na abertura a frio, a volta ao app ([ReminderViewModel.refresh])
 * pode ver a permissão antes de o arquivo do lembrete terminar de carregar. Chamar o bloqueio (e a liberação)
 * antes da leitura tem o mesmo efeito de chamar depois: o alarme pendente é cancelado, `blockedOff` fica
 * gravado e, com a permissão dada de novo, o lembrete aparece desligado (estados.md seção 11). Nenhum teste
 * aqui espera a abertura do repositório antes da chamada.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderColdStartBlockTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule(UnconfinedTestDispatcher())

    /** O arquivo do lembrete que só termina de ler quando o teste deixa ([release]). */
    private class SlowStore(
        var stored: ReminderState,
    ) : ReminderStore {
        private val gate = CompletableDeferred<Unit>()

        fun release() {
            gate.complete(Unit)
        }

        override suspend fun read(): ReminderState {
            gate.await()
            return stored
        }

        override suspend fun write(state: ReminderState) {
            stored = state
        }
    }

    private val enabled = ReminderState(enabled = true, time = "19:30", enabledOn = "2026-12-01")

    /** Um processo novo: o arquivo ainda não lido, o alarme do processo anterior pendente. */
    private class Process(
        val repository: ReminderRepository,
        val store: SlowStore,
        val scheduler: ReminderHarness.RecordingScheduler,
        val notifier: ReminderHarness.RecordingNotifier,
        val access: ReminderHarness.FakeAccess,
        val events: ReminderHarness.RecordingEvents,
        val clock: ReminderHarness.MovableClock,
    )

    private fun coldStart(
        stored: ReminderState,
        allowed: Boolean,
        pending: Boolean = stored.enabled,
    ): Process {
        val store = SlowStore(stored)
        val scheduler = ReminderHarness.RecordingScheduler()
        if (pending) scheduler.current = ReminderRules.nextWake(at(today, "18:00"), at(today, "19:30"))
        val notifier = ReminderHarness.RecordingNotifier()
        val access = ReminderHarness.FakeAccess(allowed = allowed)
        val events = ReminderHarness.RecordingEvents()
        val clock = ReminderHarness.MovableClock(at(today, "18:00"))
        val repository =
            ReminderRepository(
                store = store,
                scheduler = scheduler,
                notifier = notifier,
                access = access,
                events = events,
                goalMet = { false },
                scope = CoroutineScope(Dispatchers.Unconfined),
                clock = clock,
                zone = { ReminderHarness.saoPaulo },
            )
        // Como o Application: começa a ler, e a leitura demora.
        repository.start()
        return Process(repository, store, scheduler, notifier, access, events, clock)
    }

    @Test
    fun aRevokedPermissionSeenBeforeTheFileLoadsTurnsTheReminderOffAndCancelsTheAlarm() {
        val process = coldStart(enabled, allowed = false)
        val viewModel = ReminderViewModel(process.repository, process.access)

        // ON_RESUME da abertura a frio, antes de o arquivo chegar.
        viewModel.refresh()
        assertNotNull("ainda não leu", process.scheduler.current)
        process.store.release()

        assertNull("o alarme do processo anterior foi cancelado", process.scheduler.current)
        assertEquals(false, process.store.stored.enabled)
        assertEquals(true, process.store.stored.blockedOff)
        assertEquals("19:30", process.store.stored.time)
        // Sem reminder_disabled (L11).
        assertTrue(process.events.names.isEmpty())
        assertEquals(NotificationsValue.Blocked, viewModel.uiState.value.notificationsValue)

        // A cadeia não segue acordando o app: um elo que ainda tocasse não mostra nem agenda nada.
        process.clock.instant = at(today, "19:31")
        process.repository.handleAlarm(at(today, "19:30"), final = true) {}
        assertTrue(process.notifier.posted.isEmpty())
        assertNull(process.scheduler.current)
    }

    @Test
    fun withThePermissionBackTheReminderShowsOffAlsoWhenSeenBeforeTheFileLoads() {
        // Processo anterior: bloqueado antes de o arquivo chegar.
        val before = coldStart(enabled, allowed = false)
        ReminderViewModel(before.repository, before.access).refresh()
        before.store.release()

        // Permissão dada de novo nos ajustes, processo novo, volta ao app antes de o arquivo chegar.
        val after = coldStart(before.store.stored, allowed = true, pending = false)
        val viewModel = ReminderViewModel(after.repository, after.access)
        viewModel.refresh()
        after.store.release()

        assertEquals(false, after.store.stored.enabled)
        assertEquals(false, after.store.stored.blockedOff)
        assertEquals("19:30", after.store.stored.time)
        assertNull("nada agendado", after.scheduler.current)
        assertEquals(NotificationsValue.Off, viewModel.uiState.value.notificationsValue)
    }

    @Test
    fun beforeAndAfterTheFileLoadsTheResultIsTheSame() {
        listOf(false, true).forEach { allowed ->
            listOf(enabled, enabled.copy(enabled = false, blockedOff = true), ReminderState()).forEach { stored ->
                val early = coldStart(stored, allowed)
                if (allowed) early.repository.onAllowed() else early.repository.onBlocked()
                early.store.release()

                val late = coldStart(stored, allowed)
                late.store.release()
                if (allowed) late.repository.onAllowed() else late.repository.onBlocked()

                val case = "permitido=$allowed, guardado=$stored"
                assertEquals(case, late.store.stored, early.store.stored)
                assertEquals(case, late.repository.state.value, early.repository.state.value)
                assertEquals(case, late.scheduler.current, early.scheduler.current)
            }
        }
    }

    @Test
    fun anAllowedPermissionBeforeTheFileLoadsKeepsAnEnabledReminderScheduled() {
        val process = coldStart(enabled, allowed = true)

        process.repository.onAllowed()
        process.store.release()

        assertEquals(true, process.store.stored.enabled)
        // A abertura reagenda a cadeia até as 19:30 a partir de agora.
        val wake: ReminderWake? = process.scheduler.current
        assertEquals(Instant.from(at(today, "19:30")), wake?.target)
        assertEquals(true, process.repository.state.value.enabled)
        assertEquals(LocalTime.of(19, 30), process.repository.state.value.timeOrNull)
    }
}
