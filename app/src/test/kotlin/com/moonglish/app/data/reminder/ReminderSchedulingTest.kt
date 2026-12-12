package com.moonglish.app.data.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MainActivity
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.lisbon
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.feature.today.TodayTestTags
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 04 do Progresso diário, critério C2: o agendamento do lembrete com relógio falso, sobre o
 * `AlarmManager` e o `NotificationManager` do Robolectric. Ligar agenda com janela de até 15 min e sem
 * rede; no máximo 1 notificação por dia; meta cumprida não envia e deixa o dia seguinte agendado; mudar o
 * horário reagenda e desligar cancela; reinício do celular e mudança de hora ou fuso reagendam; o toque na
 * notificação abre Hoje (S-05) com a lição na tela.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReminderSchedulingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication
    private val alarms by lazy { shadowOf(context.getSystemService(AlarmManager::class.java)) }
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    private var zone: ZoneId = ReminderHarness.saoPaulo

    private fun realRig(goalMet: suspend (LocalDate) -> Boolean = { false }) =
        rig(
            scheduler = AlarmReminderScheduler(context),
            notifier = SystemReminderNotifier(context),
            zone = { zone },
            goalMet = goalMet,
        ).also {
            // Os recebedores do manifesto usam o lembrete do app: o teste põe o dele, com relógio falso.
            app.reminder = it.repository
        }

    private fun reminderAlarms(): List<ShadowAlarmManager.ScheduledAlarm> =
        alarms.scheduledAlarms.filter { alarm ->
            shadowOf(alarm.operation).savedIntent.action == ReminderAlarmReceiver.ACTION_FIRE
        }

    private fun onlyAlarm(): ShadowAlarmManager.ScheduledAlarm = reminderAlarms().single()

    private val chain by lazy { ReminderHarness.AlarmChain(context) }

    /** O pendente é o primeiro elo da cadeia (04e) até a notificação de [target], visto de agora. */
    private fun assertChainTo(
        rig: ReminderHarness.Rig,
        target: java.time.Instant,
    ) = chain.assertFirstLink(target, rig.clock.instant)

    /** Dispara os elos intermediários até o da notificação e dispara este em [date] às [time]. */
    private fun deliver(
        rig: ReminderHarness.Rig,
        date: LocalDate,
        time: String,
    ) {
        chain.runToFinal(rig.clock)
        rig.moveTo(date, time)
        chain.fire(chain.only())
    }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Before
    fun setUp() {
        // O lembrete do próprio app reagenda ao abrir, fora da thread principal: espera ele terminar antes.
        ReminderHarness.awaitAppReminderStarted(app)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // O lembrete que o app agendou ao abrir sai da conta: cada teste agenda o seu.
        alarms.scheduledAlarms.mapNotNull { it.operation }.forEach { context.getSystemService(AlarmManager::class.java).cancel(it) }
    }

    @Test
    fun turningOnSchedulesTheChainToTheNextTimeWithNoInternet() {
        // Sem rede nenhuma: o agendamento é todo no celular.
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        val rig = realRig()

        assertTrue(rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS))

        val alarm = onlyAlarm()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        // 04e: o primeiro elo da cadeia até as 19:30 (a 1h30 dali, um intermediário que leva o horário).
        assertChainTo(rig, at(today, "19:30"))
        // 04d: inexato e liberado em Doze e na Economia de energia (allow-while-idle), não alarme exato.
        assertTrue(alarm.isAllowWhileIdle)
        assertTrue(alarm.windowLengthMs != 0L)

        // Às 20:00, 19:30 de hoje já passou: o primeiro fica para amanhã.
        rig.moveTo(today, "20:00")
        rig.repository.changeTime(LocalTime.of(19, 30))
        assertChainTo(rig, at(today.plusDays(1), "19:30"))
    }

    @Test
    fun atMostOneNotificationADayAndTheNextDayStaysScheduled() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        deliver(rig, today, "19:38")

        val posted = notifications.allNotifications.single()
        assertEquals(SystemReminderNotifier.CHANNEL_ID, posted.channelId)
        assertEquals(context.getString(R.string.reminder_notification_1_title), shadowOf(posted).contentTitle)
        // O próximo é amanhã, no mesmo horário.
        assertChainTo(rig, at(today.plusDays(1), "19:30"))

        // Outro disparo no mesmo dia (hora mudada para mais tarde, alarme repetido): nada mais sai hoje.
        rig.repository.changeTime(LocalTime.of(21, 0))
        assertChainTo(rig, at(today.plusDays(1), "21:00"))
        runBlocking { rig.repository.onAlarm(at(today, "21:00")) }
        assertEquals(1, notifications.allNotifications.size)

        // Amanhã sai de novo, com a variação seguinte.
        context.getSystemService(NotificationManager::class.java).cancelAll()
        deliver(rig, today.plusDays(1), "21:05")
        assertEquals(
            context.getString(R.string.reminder_notification_2_title_generic),
            shadowOf(notifications.allNotifications.single()).contentTitle,
        )
    }

    @Test
    fun withTheGoalMetNothingGoesOutAndTheNextDayStaysScheduled() {
        val metDays = mutableSetOf(today)
        val rig = realRig(goalMet = { it in metDays })
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        deliver(rig, today, "19:31")

        assertTrue(notifications.allNotifications.isEmpty())
        assertChainTo(rig, at(today.plusDays(1), "19:30"))
        // A variação não andou: amanhã, sem a meta, sai a 1.
        deliver(rig, today.plusDays(1), "19:40")
        assertEquals(
            context.getString(R.string.reminder_notification_1_title),
            shadowOf(notifications.allNotifications.single()).contentTitle,
        )
    }

    @Test
    fun anAlarmDelayedToTheNextDayDoesNotSendYesterdaysReminder() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(23, 50), ReminderSource.SETTINGS)

        // O alarme de 23:50 chegou depois da meia-noite: o dia já é outro e o de hoje fica agendado.
        deliver(rig, today.plusDays(1), "00:03")

        assertTrue(notifications.allNotifications.isEmpty())
        assertChainTo(rig, at(today.plusDays(1), "23:50"))
    }

    @Test
    fun changingTheTimeReschedulesAndTurningOffCancels() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)

        assertTrue(rig.repository.changeTime(LocalTime.of(21, 0)))
        assertChainTo(rig, at(today, "21:00"))
        assertEquals("21:00", rig.store.stored.time)

        rig.repository.disable()
        assertTrue(reminderAlarms().isEmpty())
        assertEquals(false, rig.store.stored.enabled)

        // Um alarme que ainda chegasse depois de desligar não mostra nada.
        runBlocking { rig.repository.onAlarm(at(today, "21:00")) }
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun aSystemRefusalLeavesTheReminderOffAndKeepsTheOldTime() {
        val scheduler = ReminderHarness.RecordingScheduler()
        val rig = rig(scheduler = scheduler)
        scheduler.refuse = true

        assertEquals(false, rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS))
        assertEquals(false, rig.repository.state.value.enabled)

        scheduler.refuse = false
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        scheduler.refuse = true
        assertEquals(false, rig.repository.changeTime(LocalTime.of(21, 0)))
        assertEquals("19:30", rig.store.stored.time)
    }

    @Test
    fun aPhoneRestartReschedules() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        // Reiniciar apaga os alarmes do app.
        context.getSystemService(AlarmManager::class.java).cancel(onlyAlarm().operation!!)
        assertTrue(reminderAlarms().isEmpty())

        rig.moveTo(today.plusDays(1), "08:00")
        broadcast(Intent.ACTION_BOOT_COMPLETED)

        assertChainTo(rig, at(today.plusDays(1), "19:30"))
    }

    @Test
    fun aTimeZoneOrTimeChangeReschedulesForTheSameLocalTime() {
        val rig = realRig()
        // 14:00 em São Paulo, 17:00 em Lisboa.
        rig.moveTo(today, "14:00")
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        assertChainTo(rig, at(today, "19:30"))

        // Viagem para Lisboa (3 h à frente): 19:30 passa a ser 19:30 de lá, 3 h antes do de São Paulo.
        zone = lisbon
        broadcast(Intent.ACTION_TIMEZONE_CHANGED)
        assertChainTo(rig, at(today, "19:30", lisbon))

        // Hora acertada à mão para depois de 19:30: o próximo é amanhã.
        rig.moveTo(today, "22:00")
        broadcast(Intent.ACTION_TIME_CHANGED)
        assertChainTo(rig, at(today.plusDays(1), "19:30", lisbon))
    }

    @Test
    fun theAppReschedulesWhenItStarts() {
        // Lembrete guardado ligado (o app foi fechado à força, alarmes perdidos): abrir agenda de novo.
        val scheduler = ReminderHarness.RecordingScheduler()
        rig(stored = ReminderState(enabled = true, time = "07:30", enabledOn = "2026-12-01"), scheduler = scheduler)

        // O primeiro elo da cadeia até amanhã às 07:30, a partir de agora (18:00).
        assertEquals(ReminderRules.nextWake(at(today, "18:00"), at(today.plusDays(1), "07:30")), scheduler.current)
    }

    @Test
    fun tappingTheNotificationOpensTodayWithTheVariation() {
        val rig = realRig()
        rig.repository.enable(LocalTime.of(19, 30), ReminderSource.SETTINGS)
        deliver(rig, today, "19:40")

        val posted = notifications.allNotifications.single()
        val tap = shadowOf(posted.contentIntent)
        assertTrue(tap.isActivity)
        val intent = tap.savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(1, ReminderLaunch.variationFrom(intent))
        assertTrue(posted.flags and android.app.Notification.FLAG_AUTO_CANCEL != 0)
        // Uma intenção qualquer não conta como toque na notificação.
        assertEquals(null, ReminderLaunch.variationFrom(Intent(context, MainActivity::class.java)))
    }

    @Test
    fun aReminderTapFromAnotherTabShowsTodayWithTheLesson() {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val reminder = rig()
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        val reminderViewModel = ReminderViewModel(reminder.repository, ReminderHarness.FakeAccess())
        var opens by mutableIntStateOf(0)
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    reminderViewModel = reminderViewModel,
                    reminderOpens = opens,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()

        opens++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithTag(TodayTestTags.FEED).assertIsDisplayed()
        composeRule
            .onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(TodayTestTags.lessonPage(2))))
            .assertIsDisplayed()
    }

    @Test
    fun theAppOwnsOneReminderAndTheManifestDeclaresTheReceivers() {
        assertNotNull(app.reminder)
        val receivers =
            context.packageManager
                .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_RECEIVERS)
                .receivers
                .orEmpty()
                .associateBy { it.name }
        assertEquals(false, receivers.getValue(ReminderAlarmReceiver::class.java.name).exported)
        assertTrue(receivers.getValue(ReminderRescheduleReceiver::class.java.name).exported)
    }
}
