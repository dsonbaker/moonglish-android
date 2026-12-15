package com.moonglish.app.data.reminder

import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.data.reminder.ReminderRepository.Companion.RECEIVER_TIMEOUT_MILLIS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Ticket 04 do Progresso diário, subtarefa f, critério C4 (recebedores): o trabalho de um recebedor do
 * lembrete com `goAsync` ([ReminderRepository.handleAlarm] e [ReminderRepository.handleReschedule], que os
 * recebedores chamam com o `finish` do `PendingResult`) tem limite de [RECEIVER_TIMEOUT_MILLIS], abaixo dos
 * 10 s do sistema. O `finish` é chamado sempre, uma vez: no fim normal e no estouro.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderReceiverTimeoutTest {
    /** O arquivo do lembrete; com [hang], a leitura nunca termina (disco travado). */
    private class Store(
        var stored: ReminderState,
        private val hang: Boolean = false,
    ) : ReminderStore {
        override suspend fun read(): ReminderState {
            if (hang) CompletableDeferred<Unit>().await()
            return stored
        }

        override suspend fun write(state: ReminderState) {
            stored = state
        }
    }

    private class Setup(
        val repository: ReminderRepository,
        val notifier: ReminderHarness.RecordingNotifier,
        val scheduler: ReminderHarness.RecordingScheduler,
    )

    /** O lembrete ligado às 19:30, às 19:31, no relógio virtual do teste. */
    private fun TestScope.setup(
        hangingStore: Boolean = false,
        goalMet: suspend (LocalDate) -> Boolean = { false },
    ): Setup {
        val notifier = ReminderHarness.RecordingNotifier()
        val scheduler = ReminderHarness.RecordingScheduler()
        val repository =
            ReminderRepository(
                store = Store(ReminderState(enabled = true, time = "19:30", enabledOn = "2026-12-01"), hangingStore),
                scheduler = scheduler,
                notifier = notifier,
                access = ReminderHarness.FakeAccess(),
                events = ReminderHarness.RecordingEvents(),
                goalMet = goalMet,
                texts = ReminderHarness.KeyTexts,
                scope = backgroundScope,
                clock = ReminderHarness.MovableClock(at(today, "19:31")),
                zone = { ReminderHarness.saoPaulo },
            )
        return Setup(repository, notifier, scheduler)
    }

    @Test
    fun theReceiverTimeoutStaysBelowTheSystemLimit() {
        assertTrue(RECEIVER_TIMEOUT_MILLIS < 10_000L)
    }

    @Test
    fun anAlarmThatHangsFinishesAtTheLimitWithoutShowingAnything() =
        runTest {
            val setup = setup(goalMet = { CompletableDeferred<Boolean>().await() })
            var finished = 0

            setup.repository.handleAlarm(at(today, "19:30")) { finished++ }
            advanceTimeBy(RECEIVER_TIMEOUT_MILLIS - 1)
            assertEquals("ainda dentro do limite", 0, finished)
            advanceTimeBy(2)
            assertEquals("finish no estouro", 1, finished)
            assertTrue(setup.notifier.posted.isEmpty())

            advanceTimeBy(RECEIVER_TIMEOUT_MILLIS * 3)
            assertEquals("uma vez só", 1, finished)
        }

    @Test
    fun aRescheduleAndAnAlarmThatHangOnTheFileFinishAtTheLimit() =
        runTest {
            val setup = setup(hangingStore = true)
            var rescheduled = 0
            var woken = 0

            setup.repository.handleReschedule { rescheduled++ }
            setup.repository.handleAlarm(at(today, "19:30")) { woken++ }
            advanceTimeBy(RECEIVER_TIMEOUT_MILLIS - 1)
            assertEquals(0 to 0, rescheduled to woken)
            advanceTimeBy(2)
            assertEquals(1 to 1, rescheduled to woken)
            assertTrue(setup.scheduler.scheduled.isEmpty())
        }

    @Test
    fun aNormalAlarmAndRescheduleFinishRightAwayOnce() =
        runTest {
            val setup = setup()
            var alarm = 0
            var reschedule = 0

            setup.repository.handleAlarm(at(today, "19:30")) { alarm++ }
            runCurrent()
            assertEquals(1, alarm)
            assertEquals(1, setup.notifier.posted.size)
            setup.repository.handleReschedule { reschedule++ }
            runCurrent()
            assertEquals(1, reschedule)
            // O alarme de amanhã ficou agendado, no horário, antes do finish.
            assertEquals(at(today.plusDays(1), "19:30"), setup.scheduler.current)

            advanceTimeBy(RECEIVER_TIMEOUT_MILLIS * 2)
            assertEquals(1 to 1, alarm to reschedule)
        }
}
