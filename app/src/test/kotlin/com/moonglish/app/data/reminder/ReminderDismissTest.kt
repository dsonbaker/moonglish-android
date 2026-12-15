package com.moonglish.app.data.reminder

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DayCompletion
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.saoPaulo
import com.moonglish.app.data.reminder.ReminderHarness.today
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Lembrete novo, ticket 02, subtarefa a (spec H3 e R1.5): o aviso do lembrete sai da bandeja quando perde o
 * sentido. Com o aviso lá, a meta do dia cumprida o tira, pela lição concluída no app ou pela sincronização;
 * sem toque, ele some na meia-noite do fuso do celular (o prazo vai com ele, calculado na hora de postar);
 * tocado, some como hoje (autoCancel). Continua valendo: com a meta já cumprida no horário, ele não sai, e
 * no máximo 1 por dia (D-15). Tudo com relógio falso.
 */
@RunWith(AndroidJUnit4::class)
class ReminderDismissTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = context as MoonglishApplication
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    /** Lembrete ligado às 20:00. */
    private val enabled = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01")

    private val kolkata: ZoneId = ZoneId.of("Asia/Kolkata")
    private val newYork: ZoneId = ZoneId.of("America/New_York")

    @Before
    fun setUp() {
        // O lembrete do próprio app reagenda ao abrir, fora da thread principal: espera ele terminar antes.
        ReminderHarness.awaitAppReminderStarted(application)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * A bandeja que segue o relógio falso: o aviso está lá depois de postado, até ser tocado (autoCancel),
     * tirado pelo app ([cancel]) ou chegar o prazo dele, quando o sistema o tira (`setTimeoutAfter`).
     */
    private class Tray : ReminderNotifier {
        var now: () -> Instant = { error("bandeja sem relógio") }
        var posts = 0
        var timeout: Duration? = null
        private var expiresAt: Instant? = null

        override fun post(
            message: ReminderMessage,
            timeout: Duration,
        ): Boolean {
            posts++
            this.timeout = timeout
            expiresAt = now().plus(timeout)
            return true
        }

        override fun cancel() {
            expiresAt = null
        }

        /** O aluno toca no aviso: com autoCancel, ele sai da bandeja. */
        fun tap() {
            expiresAt = null
        }

        fun showing(): Boolean = expiresAt?.let { now().isBefore(it) } ?: false
    }

    private fun trayRig(
        zone: ZoneId = saoPaulo,
        instant: Instant = at(today, "20:04", zone),
        goalMet: suspend (LocalDate) -> Boolean = { false },
        goalMetToday: Flow<Boolean> = emptyFlow(),
    ): Pair<ReminderHarness.Rig, Tray> {
        val tray = Tray()
        val rig =
            rig(
                stored = enabled,
                instant = instant,
                notifier = tray,
                zone = { zone },
                goalMet = goalMet,
                goalMetToday = goalMetToday,
            )
        tray.now = { rig.clock.instant }
        return rig to tray
    }

    /** O lembrete com a notificação de verdade (no Robolectric) e a meta do dia de [progress]. */
    private fun systemRig(
        progress: StreakHarness.App? = null,
        instant: Instant = at(today, "20:04"),
        zone: () -> ZoneId = { saoPaulo },
    ): ReminderHarness.Rig =
        rig(
            stored = enabled,
            instant = instant,
            notifier = SystemReminderNotifier(context),
            zone = zone,
            goalMet = { date -> progress != null && DailyGoalRules.dayProgress(progress.repository.current, date).dayMet },
            goalMetToday = progress?.repository?.today?.map { it.dayMet } ?: emptyFlow(),
        )

    /** O alarme das 20:00 de [date] tocou (no fuso de agora do rig). */
    private fun ReminderHarness.Rig.alarmOf(date: LocalDate) {
        repository.handleAlarm(at(date, "20:00", zone())) {}
    }

    /** O aviso do lembrete na bandeja do celular, pelo id dele, ou nulo. */
    private fun reminderInTray(): Notification? = notifications.getNotification(SystemReminderNotifier.NOTIFICATION_ID)

    private fun lesson(key: String) = DayCompletion(idempotencyKey = key, lessonId = "lesson-$key", localDate = today)

    // Meta cumprida com o aviso na bandeja

    @Test
    fun goalMetByALessonInTheAppTakesTheNoticeOutOfTheTray() =
        runTest {
            val progress = app(stored = DailyProgressSnapshot(dailyGoal = 1), instant = at(today, "20:30"))
            val rig = systemRig(progress)
            rig.alarmOf(today)
            assertNotNull("o aviso saiu às 20:00", reminderInTray())

            // A conclusão passa pela meta e pelo lembrete, como na S-11.
            rig.moveTo(today, "20:30")
            ReminderAwareGoalRecorder(progress.repository, rig.repository).recordCompletion(lesson("1"))
            runCurrent()

            assertNull("a meta cumprida tira o aviso", reminderInTray())
        }

    @Test
    fun goalMetBySyncTakesTheNoticeOutOfTheTray() =
        runTest {
            val progress = app(stored = DailyProgressSnapshot(dailyGoal = 1), instant = at(today, "20:30"))
            val rig = systemRig(progress)
            rig.alarmOf(today)
            assertNotNull(reminderInTray())

            // A lição foi concluída em outro aparelho; a sincronização traz o dia cumprido.
            rig.moveTo(today, "20:30")
            progress.remote.progress = ApiResult.Success(StreakHarness.progress(goal = 1, lessons = 1, met = true))
            progress.repository.refreshFromServer()
            runCurrent()

            assertNull("a meta cumprida na sincronização tira o aviso", reminderInTray())
        }

    @Test
    fun goalMetWhileTheAlarmIsDecidingStillTakesTheNoticeOut() {
        val metToday = MutableStateFlow(false)
        val slowRead = CompletableDeferred<Unit>()
        val (rig, tray) =
            trayRig(
                // A leitura do alarme pega "não cumprida" e demora; a meta é cumprida no meio dela.
                goalMet = {
                    val met = metToday.value
                    slowRead.await()
                    met
                },
                goalMetToday = metToday,
            )

        rig.alarmOf(today)
        metToday.value = true
        slowRead.complete(Unit)

        assertEquals("o alarme decidiu antes da meta e postou", 1, tray.posts)
        assertFalse("o aviso sai logo depois, com a meta cumprida", tray.showing())
    }

    // Meia-noite do fuso do aluno

    @Test
    fun untouchedTheNoticeLeavesAtMidnightInSaoPaulo() {
        val (rig, tray) = trayRig(zone = saoPaulo)

        rig.alarmOf(today)
        assertEquals(Duration.ofHours(3).plusMinutes(56), tray.timeout)
        assertTrue(tray.showing())

        rig.moveTo(today, "23:59:59")
        assertTrue("ainda é o dia do aluno", tray.showing())

        rig.moveTo(today.plusDays(1), "00:00")
        assertFalse("meia-noite em São Paulo, não em UTC", tray.showing())
    }

    @Test
    fun untouchedTheNoticeLeavesAtMidnightInAHalfHourZone() {
        // Kolkata é UTC+05:30: às 20:00 de lá, a meia-noite UTC está 9 h 30 adiante, e a do aluno, 4 h.
        val (rig, tray) = trayRig(zone = kolkata, instant = at(today, "20:00", kolkata))

        rig.alarmOf(today)
        assertEquals(Duration.ofHours(4), tray.timeout)

        rig.moveTo(today, "23:59")
        assertTrue(tray.showing())
        rig.moveTo(today.plusDays(1), "00:00")
        assertFalse(tray.showing())
    }

    @Test
    fun theSystemNoticeCarriesTheTimeoutToMidnightInThePhoneZone() {
        val rig = systemRig(instant = at(today, "20:00", kolkata), zone = { kolkata })

        rig.alarmOf(today)

        val posted = checkNotNull(reminderInTray()) { "o aviso não saiu" }
        assertEquals(Duration.ofHours(4).toMillis(), posted.timeoutAfter)
        val utcMidnight = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()
        assertNotEquals(Duration.between(at(today, "20:00", kolkata), utcMidnight).toMillis(), posted.timeoutAfter)
    }

    @Test
    fun midnightFollowsTheZoneRulesOnADaylightSavingDay() {
        // 01/11/2026 em Nova York: o relógio volta 1 h às 02:00. De 01:00 (EDT) à meia-noite (EST) são 24 h.
        val day = LocalDate.parse("2026-11-01")

        assertEquals(Duration.ofHours(24), ReminderRules.untilEndOfDay(at(day, "01:00", newYork), newYork))
    }

    @Test
    fun aNoticeFromAnotherDayLeavesWhenTheTimeZoneMovesPastMidnight() {
        var zone = saoPaulo
        val rig = systemRig(instant = at(today, "20:04"), zone = { zone })
        rig.alarmOf(today)
        assertNotNull(reminderInTray())

        // Ainda 10/12 em Lisboa (23:04): o aviso fica.
        zone = ReminderHarness.lisbon
        rig.repository.handleReschedule {}
        assertNotNull("mesmo dia no fuso novo", reminderInTray())

        // 22:00 em São Paulo é 01:00 de 11/12 em Lisboa: o dia do aviso já acabou no fuso de agora.
        rig.clock.instant = at(today, "22:00", saoPaulo)
        rig.repository.handleReschedule {}
        assertNull(reminderInTray())
    }

    // Toque

    @Test
    fun aTappedNoticeLeavesTheTrayAsBefore() {
        val rig = systemRig()

        rig.alarmOf(today)

        val posted = checkNotNull(reminderInTray()) { "o aviso não saiu" }
        assertTrue("autoCancel: o toque tira o aviso", posted.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(ReminderLaunch.ACTION_OPEN, shadowOf(posted.contentIntent).savedIntent.action)
    }

    @Test
    fun aTappedNoticeStaysOutAndNoOtherComesTheSameDay() {
        val (rig, tray) = trayRig()
        rig.alarmOf(today)
        tray.tap()
        assertFalse(tray.showing())

        rig.moveTo(today, "21:30")
        rig.alarmOf(today)

        assertEquals(1, tray.posts)
        assertFalse(tray.showing())
    }

    // Meta cumprida antes do horário

    @Test
    fun withTheGoalMetBeforeTheTimeNoNoticeGoesOut() =
        runTest {
            val progress = app(stored = DailyProgressSnapshot(dailyGoal = 1), instant = at(today, "12:00"))
            val rig = systemRig(progress, instant = at(today, "12:00"))
            ReminderAwareGoalRecorder(progress.repository, rig.repository).recordCompletion(lesson("1"))
            runCurrent()

            rig.moveTo(today, "20:04")
            rig.alarmOf(today)

            assertTrue("nada na bandeja", notifications.allNotifications.isEmpty())
            assertNull(rig.store.stored.lastSentOn)
        }

    // Só 1 por dia

    @Test
    fun afterTheGoalTakesTheNoticeOutNoOtherComesTheSameDayAndTomorrowOneDoes() {
        val metDays = mutableSetOf<LocalDate>()
        val metToday = MutableStateFlow(false)
        val (rig, tray) = trayRig(goalMet = { it in metDays }, goalMetToday = metToday)
        rig.alarmOf(today)
        assertTrue(tray.showing())

        metDays += today
        metToday.value = true
        assertFalse(tray.showing())

        // Outro disparo hoje (elo antigo ou alarme repetido): nada sai.
        rig.moveTo(today, "21:00")
        rig.alarmOf(today)
        assertEquals(1, tray.posts)

        // Amanhã, dia novo e meta por cumprir: um aviso, com o prazo até a meia-noite de amanhã.
        metToday.value = false
        rig.moveTo(today.plusDays(1), "20:04")
        rig.alarmOf(today.plusDays(1))
        assertEquals(2, tray.posts)
        assertEquals(Duration.ofHours(3).plusMinutes(56), tray.timeout)
        assertTrue(tray.showing())
    }

    @Test
    fun theSystemTrayNeverHoldsMoreThanOneReminder() {
        val rig = systemRig()
        rig.alarmOf(today)
        rig.moveTo(today, "21:30")
        rig.alarmOf(today)

        assertEquals(1, notifications.allNotifications.size)
        assertEquals(today.toString(), rig.store.stored.lastSentOn)
    }
}
