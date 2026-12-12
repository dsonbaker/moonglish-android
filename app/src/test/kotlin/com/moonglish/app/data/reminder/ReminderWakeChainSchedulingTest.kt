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
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.lisbon
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 04 do Progresso diário, subtarefa e, critério C2: a cadeia de alarmes no app, sobre o
 * `AlarmManager` do Robolectric com relógio falso. Ligar, mudar o horário, reabrir, reiniciar e mudar hora
 * ou fuso agendam o primeiro elo com `setAndAllowWhileIdle` (`RTC_WAKEUP`, inexato); o intermediário, ao
 * disparar, não mostra nada nem manda evento e agenda o seguinte; o último mostra a notificação no horário
 * com as regras de antes e agenda a cadeia do dia seguinte; desligar cancela o elo pendente.
 */
@RunWith(AndroidJUnit4::class)
class ReminderWakeChainSchedulingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    private var zone: ZoneId = ReminderHarness.saoPaulo

    /** Cada elo visto: allow-while-idle, `RTC_WAKEUP`, inexato e nunca mais de um pendente. */
    private val chain by lazy {
        ReminderHarness.AlarmChain(context) { alarm ->
            assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
            assertTrue(alarm.isAllowWhileIdle)
            assertTrue(alarm.windowLengthMs != 0L)
            assertNull(alarm.alarmClockInfo)
        }
    }

    private fun realRig(goalMet: suspend (LocalDate) -> Boolean = { false }) =
        rig(
            scheduler = AlarmReminderScheduler(context),
            notifier = SystemReminderNotifier(context),
            zone = { zone },
            goalMet = goalMet,
        ).also { app.reminder = it.repository }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun notificationTitles(): List<String> = notifications.allNotifications.map { shadowOf(it).contentTitle.toString() }

    /** Dispara o próximo elo no começo da janela e confere que ele não mostrou nada. */
    private fun fireIntermediate(rig: ReminderHarness.Rig): ShadowAlarmManager.ScheduledAlarm {
        val alarm = chain.only()
        assertFalse("era para ser intermediário", chain.isFinal(alarm))
        val shown = notifications.allNotifications.size
        rig.clock.instant = Instant.ofEpochMilli(alarm.triggerAtMs)
        chain.fire(alarm)
        assertEquals("o intermediário não mostra nada", shown, notifications.allNotifications.size)
        return alarm
    }

    @Before
    fun setUp() {
        ReminderHarness.awaitAppReminderStarted(app)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        chain.clear()
    }

    @Test
    fun turningOnSchedulesTheFirstLinkAndEachIntermediateSchedulesTheNextUpToTheNotification() {
        val rig = realRig()
        val target = at(today, "19:30")

        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        chain.assertFirstLink(target, rig.clock.instant)

        // Elo a elo, no começo de cada janela: cada um agenda o seguinte, que a regra dá a partir de agora.
        var links = 0
        while (!chain.isFinal(chain.only())) {
            fireIntermediate(rig)
            links++
            chain.assertFirstLink(target, rig.clock.instant)
        }
        // O último é o da notificação, marcado no horário, com até 20 min de antecedência.
        val last = chain.only()
        assertEquals(target.toEpochMilli(), last.triggerAtMs)
        assertTrue(target.toEpochMilli() - rig.clock.instant.toEpochMilli() <= ReminderRules.FINAL_LEAD_MILLIS)
        assertTrue(links + 1 <= ReminderRules.MAX_CHAIN_LINKS)

        rig.moveTo(today, "19:34")
        chain.fire(last)

        assertEquals(listOf(context.getString(R.string.reminder_notification_1_title)), notificationTitles())
        // A cadeia de amanhã já começa.
        chain.assertFirstLink(at(today.plusDays(1), "19:30"), rig.clock.instant)
        // Os intermediários não mandam evento: só o de ligar.
        assertEquals(listOf(ReminderEvents.REMINDER_ENABLED), rig.events.names)
    }

    @Test
    fun aFullDayOfTheChainFitsIn10AlarmsAtBestAnd2AtWorst() {
        val rig = realRig()
        rig.moveTo(today, "19:30")
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        // Ligado às 19:30 em ponto: hoje já passou, a cadeia vai até amanhã, a 24 h dali.
        chain.assertFirstLink(at(today.plusDays(1), "19:30"), rig.clock.instant)

        // Melhor caso (cada elo no começo da janela): 9 intermediários e o da notificação.
        assertEquals(9, chain.runToFinal(rig.clock, worst = false))
        rig.moveTo(today.plusDays(1), "19:30")
        chain.fire(chain.only())
        assertEquals(1, notifications.allNotifications.size)
        // A notificação do lembrete usa sempre o mesmo id: limpa a gaveta para contar a de amanhã.
        context.getSystemService(NotificationManager::class.java).cancelAll()

        // O dia seguinte no pior caso (cada elo no fim da janela): 1 intermediário e o da notificação.
        assertEquals(1, chain.runToFinal(rig.clock, worst = true))
        rig.moveTo(today.plusDays(2), "19:40")
        chain.fire(chain.only())
        assertEquals(1, notifications.allNotifications.size)
        // A variação andou uma vez por notificação: a 2 (sem o dado da lição, a genérica).
        assertEquals(context.getString(R.string.reminder_notification_2_title_generic), notificationTitles().last())
    }

    @Test
    fun withTheGoalMetTheLastLinkShowsNothingAndTomorrowsChainStarts() {
        val rig = realRig(goalMet = { it == today })
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        chain.runToFinal(rig.clock)
        rig.moveTo(today, "19:33")
        chain.fire(chain.only())

        assertTrue(notifications.allNotifications.isEmpty())
        chain.assertFirstLink(at(today.plusDays(1), "19:30"), rig.clock.instant)
        // A variação não andou.
        assertEquals(1, rig.store.stored.nextVariation)
    }

    @Test
    fun atMostOneADayEvenIfTheLastLinkGoesOffTwice() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        chain.runToFinal(rig.clock)
        rig.moveTo(today, "19:31")
        chain.fire(chain.only())

        // Mudou o horário para mais tarde hoje: o lembrete de hoje já saiu, a cadeia vai para amanhã.
        rig.repository.changeTime(LocalTime.of(21, 0))
        chain.assertFirstLink(at(today.plusDays(1), "21:00"), rig.clock.instant)
        // Um elo da notificação de hoje que ainda tocasse não mostra mais nada.
        rig.repository.handleAlarm(at(today, "21:00"), final = true) {}

        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun changingTheTimeMidChainRestartsItAndTurningOffCancelsThePendingLink() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        fireIntermediate(rig)

        assertTrue(rig.repository.changeTime(LocalTime.of(22, 0)))
        chain.assertFirstLink(at(today, "22:00"), rig.clock.instant)
        assertEquals(1, chain.pending().size)

        fireIntermediate(rig)
        rig.repository.disable()

        assertTrue(chain.pending().isEmpty())
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun reopeningRestartingAndChangingTimeOrTimeZoneRecomputeFromNow() {
        val rig = realRig()
        rig.moveTo(today, "08:00")
        rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)
        chain.assertFirstLink(at(today, "20:00"), rig.clock.instant)

        // Reiniciar: os alarmes somem e o recebedor agenda o primeiro elo a partir de agora.
        chain.clear()
        rig.moveTo(today, "12:10")
        broadcast(Intent.ACTION_BOOT_COMPLETED)
        chain.assertFirstLink(at(today, "20:00"), rig.clock.instant)

        // Fuso novo: a cadeia vai até as 20:00 de Lisboa.
        zone = lisbon
        broadcast(Intent.ACTION_TIMEZONE_CHANGED)
        chain.assertFirstLink(at(today, "20:00", lisbon), rig.clock.instant)

        // Hora acertada para perto do horário: o próximo já é o da notificação.
        rig.moveTo(today, "19:50")
        broadcast(Intent.ACTION_TIME_CHANGED)
        val near = chain.only()
        assertTrue(chain.isFinal(near))
        assertEquals(at(today, "20:00", lisbon).toEpochMilli(), near.triggerAtMs)

        // Reabrir o app (processo novo) com o lembrete guardado: o primeiro elo a partir de agora.
        val reopened =
            rig(
                stored = rig.store.stored,
                instant = at(today, "15:00", lisbon),
                scheduler = AlarmReminderScheduler(context),
                notifier = SystemReminderNotifier(context),
                zone = { lisbon },
            )
        chain.assertFirstLink(at(today, "20:00", lisbon), reopened.clock.instant)
    }

    @Test
    fun anIntermediateHeldPastTheTimeDoesTheLastLinksJob() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        val held = chain.only()
        assertFalse(chain.isFinal(held))

        // O sistema segurou o intermediário até depois do horário: o aviso do dia sai mesmo assim, uma vez.
        rig.moveTo(today, "19:36")
        chain.fire(held)

        assertEquals(listOf(context.getString(R.string.reminder_notification_1_title)), notificationTitles())
        chain.assertFirstLink(at(today.plusDays(1), "19:30"), rig.clock.instant)
    }

    @Test
    fun anAlarmFromBeforeTheChainStillCountsAsTheNotification() {
        // Alarme agendado pela versão anterior, sem o extra do elo: vale como o da notificação.
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        rig.moveTo(today, "19:32")

        context.sendBroadcast(
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_FIRE)
                .putExtra(ReminderAlarmReceiver.EXTRA_SCHEDULED_AT, at(today, "19:30").toEpochMilli()),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, notifications.allNotifications.size)
    }
}
