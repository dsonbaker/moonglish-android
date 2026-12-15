package com.moonglish.app.data.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.lisbon
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 04 do Progresso diário, subtarefa g, critério C1 (L29): o lembrete volta ao alarme único da 04d.
 * Ligar, mudar o horário, reabrir, reiniciar e mudar a hora ou o fuso agendam um só alarme
 * `setAndAllowWhileIdle` (`RTC_WAKEUP`, inexato) marcado no horário do lembrete, sem elos intermediários. O
 * disparo segue as regras de antes (1 por dia, nada com a meta cumprida, a variação só avança quando sai) e
 * agenda o do dia seguinte no horário. Um elo intermediário da cadeia da 04e ainda pendente no celular de
 * quem atualizou, que dispara antes do horário, não mostra nada e só agenda o alarme único.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = ReminderTestApplication::class)
class ReminderSingleAlarmTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    private var zone: ZoneId = ReminderHarness.saoPaulo

    /** Todo alarme do lembrete visto é o único pendente e é allow-while-idle (conferido em cada [only]). */
    private val alarms by lazy {
        ReminderHarness.ReminderAlarms(context) { alarm -> assertTrue("allow-while-idle", alarm.isAllowWhileIdle) }
    }

    private fun realRig(
        stored: ReminderState = ReminderState(),
        instant: Instant = at(today, "18:00"),
        goalMet: suspend (LocalDate) -> Boolean = { false },
    ) = rig(
        stored = stored,
        instant = instant,
        scheduler = AlarmReminderScheduler(context),
        notifier = SystemReminderNotifier(context),
        zone = { zone },
        goalMet = goalMet,
        texts = ResourceReminderTexts(context),
    ).also { app.reminder = it.repository }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** O alarme pendente disparado em [date] às [time]. */
    private fun fireAt(
        rig: ReminderHarness.Rig,
        date: LocalDate,
        time: String,
    ) {
        val alarm = alarms.only()
        rig.moveTo(date, time)
        alarms.fire(alarm)
    }

    private fun titles(): List<String> = notifications.allNotifications.map { shadowOf(it).contentTitle.toString() }

    /**
     * Um elo da cadeia da 04e como o app antigo deixava no `AlarmManager`: o mesmo `PendingIntent` (ação e
     * código), com o horário da notificação e o extra de elo intermediário, marcado em [at].
     */
    private fun legacyLink(
        target: Instant,
        at: Instant,
        final: Boolean,
    ) {
        val intent =
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_FIRE)
                .putExtra(ReminderAlarmReceiver.EXTRA_SCHEDULED_AT, target.toEpochMilli())
                .putExtra(LEGACY_EXTRA_FINAL, final)
        val operation =
            PendingIntent.getBroadcast(
                context,
                ReminderAlarmReceiver.REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), operation)
    }

    @Before
    fun setUp() {
        // O lembrete do próprio app não liga (ReminderTestApplication): cada teste põe o seu em app.reminder.
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        alarms.clear()
    }

    @Test
    fun turningOnAndChangingTheTimeScheduleOneAlarmAtTheTime() {
        val rig = realRig()

        assertTrue(rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS))
        // A 1h30 do horário: nenhum elo antes, o único alarme já é o das 19:30.
        alarms.assertSingleAt(at(today, "19:30"))

        assertTrue(rig.repository.changeTime(LocalTime.of(22, 15)))
        alarms.assertSingleAt(at(today, "22:15"))

        // Às 23:00, 22:15 de hoje já passou: o próximo é amanhã, no horário.
        rig.moveTo(today, "23:00")
        rig.repository.changeTime(LocalTime.of(22, 15))
        alarms.assertSingleAt(at(today.plusDays(1), "22:15"))
    }

    @Test
    fun reopeningRestartingAndChangingTimeOrTimeZoneScheduleTheSingleAlarm() {
        val stored = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01")

        // Reabrir (processo novo) com o lembrete guardado ligado.
        val rig = realRig(stored = stored, instant = at(today, "08:00"))
        alarms.assertSingleAt(at(today, "20:00"))

        // Reiniciar: os alarmes somem e o recebedor agenda o único de novo.
        alarms.clear()
        rig.moveTo(today, "12:10")
        broadcast(Intent.ACTION_BOOT_COMPLETED)
        alarms.assertSingleAt(at(today, "20:00"))

        // Fuso novo: 20:00 de Lisboa.
        zone = lisbon
        broadcast(Intent.ACTION_TIMEZONE_CHANGED)
        alarms.assertSingleAt(at(today, "20:00", lisbon))

        // Hora acertada para perto do horário: continua um só, no horário.
        rig.moveTo(today, "19:50")
        broadcast(Intent.ACTION_TIME_CHANGED)
        alarms.assertSingleAt(at(today, "20:00", lisbon))

        // Hora acertada para depois do horário: amanhã.
        rig.moveTo(today, "22:00")
        broadcast(Intent.ACTION_TIME_CHANGED)
        alarms.assertSingleAt(at(today.plusDays(1), "20:00", lisbon))
    }

    @Test
    fun theAlarmNotifiesOnceADayAndSchedulesTomorrowAtTheTime() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        fireAt(rig, today, "19:37")

        assertEquals(listOf(context.getString(R.string.reminder_generic_no_subtitle_title)), titles())
        alarms.assertSingleAt(at(today.plusDays(1), "19:30"))
        assertEquals(1, rig.store.stored.history.size)

        // O horário mudado para mais tarde hoje: o de hoje já saiu, o alarme vai para amanhã.
        rig.repository.changeTime(LocalTime.of(21, 0))
        alarms.assertSingleAt(at(today.plusDays(1), "21:00"))
        // O mesmo alarme repetido hoje, depois do horário, não mostra mais nada.
        rig.moveTo(today, "21:04")
        rig.repository.handleAlarm(at(today, "21:00")) {}
        assertEquals(1, notifications.allNotifications.size)
        assertEquals(1, rig.store.stored.history.size)

        // Amanhã sai de novo, com outro modelo (o 12, genérico sem o dado da lição; o de ontem não volta).
        context.getSystemService(NotificationManager::class.java).cancelAll()
        fireAt(rig, today.plusDays(1), "21:20")
        assertEquals(listOf(context.getString(R.string.reminder_generic_screen_title)), titles())
        alarms.assertSingleAt(at(today.plusDays(2), "21:00"))
        // Os disparos só mandam o de aviso mostrado, um por aviso que saiu (o repetido de hoje, nenhum).
        assertEquals(
            listOf(ReminderEvents.REMINDER_ENABLED, ReminderEvents.REMINDER_SHOWN, ReminderEvents.REMINDER_SHOWN),
            rig.events.names,
        )
    }

    @Test
    fun withTheGoalMetNothingGoesOutTheVariationStaysAndTomorrowIsScheduled() {
        val rig = realRig(goalMet = { it == today })
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        fireAt(rig, today, "19:45")

        assertTrue(notifications.allNotifications.isEmpty())
        assertTrue(
            rig.store.stored.history
                .isEmpty(),
        )
        alarms.assertSingleAt(at(today.plusDays(1), "19:30"))

        fireAt(rig, today.plusDays(1), "19:31")
        assertEquals(listOf(context.getString(R.string.reminder_generic_no_subtitle_title)), titles())
    }

    @Test
    fun turningOffCancelsTheAlarm() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        alarms.assertSingleAt(at(today, "19:30"))

        rig.repository.disable()

        assertTrue(alarms.pending().isEmpty())
    }

    @Test
    fun aPendingChainLinkFromTheOldVersionShowsNothingAndOnlySchedulesTheSingleAlarm() {
        // O lembrete ligado às 23:00 na versão com a cadeia: o elo das 22:40 ficou pendente.
        val rig = realRig(stored = ReminderState(enabled = true, time = "23:00", enabledOn = "2026-12-01"), instant = at(today, "22:00"))
        alarms.clear()
        legacyLink(target = at(today, "23:00"), at = at(today, "22:40"), final = false)
        val link = alarms.only()

        rig.moveTo(today, "22:41")
        alarms.fire(link)

        assertTrue("o elo antigo não mostra nada", notifications.allNotifications.isEmpty())
        assertTrue("nem manda evento", rig.events.names.isEmpty())
        assertTrue(
            rig.store.stored.history
                .isEmpty(),
        )
        // Só agenda o alarme único, no horário.
        alarms.assertSingleAt(at(today, "23:00"))

        // O alarme único sai no horário, como sempre.
        fireAt(rig, today, "23:06")
        assertEquals(listOf(context.getString(R.string.reminder_generic_no_subtitle_title)), titles())
        alarms.assertSingleAt(at(today.plusDays(1), "23:00"))
    }

    @Test
    fun anyAlarmBeforeTheTimeShowsNothingEvenWithoutTheOldExtra() {
        val rig = realRig(stored = ReminderState(enabled = true, time = "23:00", enabledOn = "2026-12-01"), instant = at(today, "22:00"))
        alarms.clear()
        // Elo da cadeia marcado "último" (ou sem o extra), mas tocando antes do horário que leva.
        legacyLink(target = at(today, "23:00"), at = at(today, "22:50"), final = true)

        fireAt(rig, today, "22:52")

        assertTrue(notifications.allNotifications.isEmpty())
        alarms.assertSingleAt(at(today, "23:00"))
    }

    @Test
    fun aPendingChainLinkIsReplacedWhenTheAppIsUpdated() {
        val rig = realRig(stored = ReminderState(enabled = true, time = "23:00", enabledOn = "2026-12-01"), instant = at(today, "21:00"))
        alarms.clear()
        legacyLink(target = at(today, "23:00"), at = at(today, "21:40"), final = false)

        // O app atualizado recebe MY_PACKAGE_REPLACED: o mesmo PendingIntent passa a ser o alarme único.
        broadcast(Intent.ACTION_MY_PACKAGE_REPLACED)

        alarms.assertSingleAt(at(today, "23:00"))
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun aChainLinkHeldPastTheTimeIsThatDaysReminderOnce() {
        // O sistema segurou um elo antigo até depois do horário: é o aviso do dia, uma vez.
        val rig = realRig(stored = ReminderState(enabled = true, time = "23:00", enabledOn = "2026-12-01"), instant = at(today, "22:00"))
        alarms.clear()
        legacyLink(target = at(today, "23:00"), at = at(today, "22:40"), final = false)

        fireAt(rig, today, "23:40")

        assertEquals(listOf(context.getString(R.string.reminder_generic_no_subtitle_title)), titles())
        alarms.assertSingleAt(at(today.plusDays(1), "23:00"))
    }

    private companion object {
        /** O extra de elo da cadeia da 04e, que o app de agora não lê mais. */
        const val LEGACY_EXTRA_FINAL = "com.moonglish.app.reminder.FINAL"
    }
}
