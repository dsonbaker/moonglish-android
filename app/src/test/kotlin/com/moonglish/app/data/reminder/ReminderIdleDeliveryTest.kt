package com.moonglish.app.data.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.lisbon
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 04 do Progresso diário, subtarefa d, critério C1 (bug do QA da 04c: no Galaxy, com Doze e a
 * Economia de energia, o alarme de janela ficou retido até o app abrir). O lembrete agora é um alarme
 * inexato liberado em Doze e na Economia de energia (allow-while-idle), `RTC_WAKEUP`, no horário
 * escolhido, sem alarme exato. Ligar, mudar o horário, desligar, reagendar no reinício e na mudança de hora
 * ou fuso, no máximo 1 por dia e nada com a meta cumprida continuam valendo, sempre com esse tipo de alarme.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = ReminderTestApplication::class)
class ReminderIdleDeliveryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val alarms by lazy { shadowOf(alarmManager) }
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    private var zone: ZoneId = ReminderHarness.saoPaulo

    /** Todo alarme do lembrete que o app agendou neste teste, na ordem. */
    private val everyAlarm = mutableListOf<ShadowAlarmManager.ScheduledAlarm>()

    private fun realRig(goalMet: suspend (LocalDate) -> Boolean = { false }) =
        rig(
            scheduler = AlarmReminderScheduler(context),
            notifier = SystemReminderNotifier(context),
            zone = { zone },
            goalMet = goalMet,
            texts = ResourceReminderTexts(context),
        ).also { app.reminder = it.repository }

    private fun reminderAlarms(): List<ShadowAlarmManager.ScheduledAlarm> =
        alarms.scheduledAlarms
            .filter { alarm -> shadowOf(alarm.operation).savedIntent.action == ReminderAlarmReceiver.ACTION_FIRE }
            .also { everyAlarm += it }

    /** O único alarme do lembrete, conferido como inexato e liberado em Doze e na Economia de energia. */
    private fun onlyAlarm(): ShadowAlarmManager.ScheduledAlarm {
        val alarm = reminderAlarms().single()
        assertIdleFriendly(alarm)
        return alarm
    }

    private fun assertIdleFriendly(alarm: ShadowAlarmManager.ScheduledAlarm) {
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        // Allow-while-idle: o sistema deixa disparar em Doze e com a Economia de energia (dentro da cota).
        assertTrue("o alarme precisa ser allow-while-idle", alarm.isAllowWhileIdle)
        // Inexato: o sistema escolhe a janela (alarme exato tem janela zero) e não é despertador.
        assertTrue("o alarme não pode ser exato", alarm.windowLengthMs != 0L)
        assertNull(alarm.alarmClockInfo)
        assertEquals(0L, alarm.intervalMs)
    }

    private fun fire(alarm: ShadowAlarmManager.ScheduledAlarm) {
        alarms.fireAlarm(alarm)
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** O alarme único do lembrete (L29), conferido no horário e com ele no extra. */
    private val singleAlarm by lazy { ReminderHarness.ReminderAlarms(context) }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Before
    fun setUp() {
        // O lembrete do próprio app não liga (ReminderTestApplication): cada teste põe o seu em app.reminder.
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        alarms.scheduledAlarms.mapNotNull { it.operation }.forEach { alarmManager.cancel(it) }
    }

    @After
    fun everyReminderAlarmWasIdleFriendly() {
        everyAlarm.forEach(::assertIdleFriendly)
    }

    @Test
    fun turningOnSchedulesAnInexactAllowWhileIdleAlarmAtTheChosenTime() {
        val rig = realRig()

        assertTrue(rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS))

        singleAlarm.assertSingleAt(at(today, "20:00"))
    }

    @Test
    fun theAlarmGoesOffInDozeAndNotifiesOncePerDay() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)

        // Com o app fechado e a tela apagada, o alarme allow-while-idle dispara (aqui, disparado à mão).
        rig.moveTo(today, "20:04")
        fire(onlyAlarm())

        val posted = notifications.allNotifications.single()
        assertEquals(SystemReminderNotifier.CHANNEL_ID, posted.channelId)
        assertEquals(context.getString(R.string.reminder_generic_no_subtitle_title), shadowOf(posted).contentTitle)
        // O próximo fica para amanhã, do mesmo tipo.
        singleAlarm.assertSingleAt(at(today.plusDays(1), "20:00"))

        // No máximo 1 por dia: outro disparo hoje não mostra nada.
        rig.moveTo(today, "21:30")
        fire(onlyAlarm())
        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun withTheGoalMetNothingGoesOutAndTomorrowStaysScheduled() {
        val rig = realRig(goalMet = { it == today })
        rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)

        rig.moveTo(today, "20:09")
        fire(onlyAlarm())

        assertTrue(notifications.allNotifications.isEmpty())
        singleAlarm.assertSingleAt(at(today.plusDays(1), "20:00"))
    }

    @Test
    fun changingTheTimeReschedulesTheSameKindAndTurningOffCancels() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)

        assertTrue(rig.repository.changeTime(LocalTime.of(21, 30)))
        singleAlarm.assertSingleAt(at(today, "21:30"))

        rig.repository.disable()
        assertTrue(reminderAlarms().isEmpty())
    }

    @Test
    fun aRestartATimeChangeAndATimeZoneChangeRescheduleTheSameKind() {
        val rig = realRig()
        rig.moveTo(today, "14:00")
        rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)

        // Reinício: os alarmes somem e o recebedor do manifesto agenda de novo.
        alarmManager.cancel(onlyAlarm().operation!!)
        broadcast(Intent.ACTION_BOOT_COMPLETED)
        singleAlarm.assertSingleAt(at(today, "20:00"))

        // Fuso novo: 20:00 de Lisboa.
        zone = lisbon
        broadcast(Intent.ACTION_TIMEZONE_CHANGED)
        singleAlarm.assertSingleAt(at(today, "20:00", lisbon))

        // Hora acertada para depois das 20:00: o próximo é amanhã.
        rig.moveTo(today, "22:00")
        broadcast(Intent.ACTION_TIME_CHANGED)
        singleAlarm.assertSingleAt(at(today.plusDays(1), "20:00", lisbon))
    }

    @Test
    fun theAppReschedulesTheSameKindWhenItStarts() {
        // Lembrete guardado ligado e alarme perdido: o app agenda de novo ao abrir.
        val store = ReminderHarness.MemoryStore(ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01"))
        rig(
            stored = store.stored,
            scheduler = AlarmReminderScheduler(context),
            notifier = SystemReminderNotifier(context),
        )

        singleAlarm.assertSingleAt(at(today, "20:00"))
    }
}
