package com.moonglish.app.data.reminder

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppOpening
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.NOTICE_WAIT_MILLIS
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.progress.StreakHarness.freezeNotice
import com.moonglish.app.data.progress.StreakHarness.progress
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.contractLessons
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Ticket 04 do Progresso diário, subtarefa f, critério C2: o processo que o sistema sobe sem Activity (alarme
 * do lembrete, celular reiniciado, hora ou fuso mudados) não é a abertura do app. Ele não busca o
 * progresso, não envia o fuso, não decide o aviso da abertura nem liga as filas de envio. Quando o aluno
 * abre o app depois, no mesmo processo, a primeira Activity ([AppOpening]) faz a abertura inteira, como a
 * frio: o progresso é buscado e o aviso de congelamento do servidor aparece.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = ReminderTestApplication::class)
class ReminderBackgroundWakeTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A resposta do progresso com 1 congelamento usado ontem (o aviso que o servidor manda). */
    private fun freezeRemote() =
        StreakHarness.Remote(
            ApiResult.Success(
                progress(
                    streak = StreakDto(current = 5, longest = 12, streakFreezesAvailable = 1),
                    notices = listOf(freezeNotice("aviso-servidor", "2026-12-09")),
                ),
            ),
        )

    private val serverFreeze = StreakNotice.FreezeUsed(key = "aviso-servidor", protectedDays = 1, streak = 5, freezesLeft = 1)

    @Test
    fun theRealAppWokenByTheReminderAlarmABootOrATimeChangeDoesNotOpen() {
        val app = context as MoonglishApplication
        // O app de verdade (a subida é a do MoonglishApplication), com o lembrete trocado por um de relógio falso e
        // arquivo em memória: os recebedores do manifesto chegam nele sem leitura de disco nem espera em tempo real.
        val scheduler = ReminderHarness.RecordingScheduler()
        val reminder =
            rig(
                stored = ReminderState(enabled = true, time = "19:30", enabledOn = "2026-12-01"),
                instant = at(today, "19:32"),
                scheduler = scheduler,
            )
        app.reminder = reminder.repository
        // O agendamento da leitura do próprio rig não conta.
        scheduler.scheduled.clear()

        // O processo do app de verdade, subido sem Activity: o alarme do lembrete, o reinício e a hora mudada.
        context.sendBroadcast(
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_FIRE)
                .putExtra(ReminderAlarmReceiver.EXTRA_SCHEDULED_AT, at(today, "19:30").toEpochMilli()),
        )
        listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED).forEach { action ->
            context.sendBroadcast(Intent(action).setPackage(context.packageName))
        }
        shadowOf(Looper.getMainLooper()).idle()

        // Os quatro chegaram ao lembrete: o alarme e cada reagendamento marcam o de amanhã às 19:30.
        assertEquals(List(4) { at(today.plusDays(1), "19:30") }, scheduler.scheduled)
        assertFalse("o processo sem Activity não abriu o app", app.opening.isOpen)
        // A meta diária não começou: nenhuma conversa com o servidor e nenhum aviso escolhido.
        assertEquals(ProgressSyncState.LOADING, app.dailyProgress.syncState.value)
        assertNull(app.dailyProgress.notice.value)
    }

    @Test
    fun wakesWithoutAnActivityDoNothingOfTheOpeningAndTheLaterOpeningDoesItAll() =
        runTest {
            val remote = freezeRemote()
            // A meta diária do processo, ainda sem abertura (como no Application).
            val progress = app(remote = remote, start = false)
            var queuesStarted = 0
            val opening = AppOpening(progress.repository) { queuesStarted++ }
            // O lembrete ligado às 19:30, com a meta lida como no app (memória ou arquivo).
            val notifier = ReminderHarness.RecordingNotifier()
            val reminder =
                rig(
                    notifier = notifier,
                    stored = ReminderState(enabled = true, time = "19:30", enabledOn = "2026-12-01"),
                    goalMet = { date ->
                        DailyGoalRules.dayProgress(progress.repository.current, date).dayMet ||
                            DailyGoalRules.dayProgress(progress.store.read(), date).dayMet
                    },
                )

            // Acordado em segundo plano: um elo antigo da cadeia antes do horário, o reinício, a hora mudada e o
            // alarme das 19:30.
            reminder.repository.handleAlarm(at(today, "19:30")) {}
            reminder.repository.handleReschedule {}
            reminder.moveTo(today, "19:32")
            reminder.repository.handleReschedule {}
            reminder.repository.handleAlarm(at(today, "19:30")) {}
            runCurrent()
            advanceTimeBy(NOTICE_WAIT_MILLIS * 3)

            assertEquals("o lembrete saiu em segundo plano", 1, notifier.posted.size)
            assertEquals("sem /v1/progress", 0, remote.progressCalls)
            assertEquals("sem envio de fuso", 0, remote.settingsCalls)
            assertNull("sem aviso da abertura", progress.repository.notice.value)
            assertEquals(ProgressSyncState.LOADING, progress.repository.syncState.value)
            assertEquals("filas paradas", 0, queuesStarted)
            assertFalse(opening.isOpen)

            // O aluno abre o app no mesmo processo: a primeira Activity e Hoje vindo para a frente.
            opening.onActivityCreated()
            val todayViewModel =
                TodayViewModel(
                    FakeLessonsRepository(ApiResult.Success(contractLessons())),
                    FakeConnectivityMonitor(online = true),
                    progress = progress.repository,
                )
            todayViewModel.onForeground()
            runCurrent()

            assertTrue(opening.isOpen)
            assertEquals(1, queuesStarted)
            assertEquals("a abertura busca o progresso", 1, remote.progressCalls)
            assertEquals(ProgressSyncState.FRESH, progress.repository.syncState.value)
            assertEquals("o aviso de congelamento do servidor aparece", serverFreeze, todayViewModel.notice.value)

            // A mesma abertura a frio, num processo novo: o mesmo aviso.
            val cold = app(remote = freezeRemote())
            assertEquals(cold.repository.notice.value, todayViewModel.notice.value)

            // A Activity recriada (rotação) não é outra abertura.
            opening.onActivityCreated()
            runCurrent()
            assertEquals(1, queuesStarted)
            assertEquals(1, remote.progressCalls)
        }
}
