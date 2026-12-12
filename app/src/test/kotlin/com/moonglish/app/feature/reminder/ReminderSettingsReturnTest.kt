package com.moonglish.app.feature.reminder

import android.app.AlarmManager
import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reminder.AlarmReminderScheduler
import com.moonglish.app.data.reminder.ReminderAlarmReceiver
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, subtarefa d, critério C3 (estados.md seção 11; L11): na volta dos ajustes
 * do sistema (S-38) com a permissão dada, a S-20 relê a permissão, o aviso some e o interruptor volta
 * desligado, para o aluno ligar, sem alarme agendado e sem `reminder_disabled`. A volta passa pelo
 * `ON_RESUME` de verdade da Activity, como no aparelho.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReminderSettingsReturnTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val alarms by lazy { shadowOf(alarmManager) }

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private class Shell(
        val viewModel: ReminderViewModel,
        val rig: ReminderHarness.Rig,
        val access: ReminderHarness.FakeAccess,
    ) {
        var settingsOpened = 0
        var requests = 0
    }

    @Before
    fun setUp() {
        // O lembrete do próprio app reagenda ao abrir, fora da thread principal: espera ele terminar antes.
        ReminderHarness.awaitAppReminderStarted(context as MoonglishApplication)
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        alarms.scheduledAlarms.mapNotNull { it.operation }.forEach { alarmManager.cancel(it) }
    }

    private fun reminderAlarms() =
        alarms.scheduledAlarms.filter { alarm -> shadowOf(alarm.operation).savedIntent.action == ReminderAlarmReceiver.ACTION_FIRE }

    private fun showApp(access: ReminderHarness.FakeAccess): Shell {
        val rig = rig(access = access, scheduler = AlarmReminderScheduler(context))
        (context as MoonglishApplication).reminder = rig.repository
        val shell = Shell(ReminderViewModel(rig.repository, access), rig, access)
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    reminderViewModel = shell.viewModel,
                    notificationRationale = { false },
                    notificationPermission = {
                        shell.requests++
                        shell.viewModel.onPermissionResult(granted = false, canAskAgain = false)
                    },
                    openNotificationSettings = { shell.settingsOpened++ },
                )
            }
        }
        composeRule.waitForIdle()
        return shell
    }

    /** "Abrir ajustes" (S-38): o app vai para trás e volta, como no aparelho. */
    private fun goToSettingsAndBack(changeInSettings: () -> Unit) {
        composeRule.onNodeWithTag(ReminderTestTags.OPEN_SETTINGS).performClick()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        changeInSettings()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    /** Sai para os ajustes do celular por fora do app e volta (sem "Abrir ajustes"). */
    private fun leaveAndComeBack(changeInSettings: () -> Unit) {
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        changeInSettings()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    private fun openNotifications() {
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ReminderTestTags.ACCOUNT_ROW).performScrollTo().performClick()
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS).assertIsDisplayed()
    }

    @Test
    fun backFromSettingsWithThePermissionTheSwitchIsOffWithNoAlarmAndNoDisabledEvent() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = true))
        openNotifications()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOn()
        assertEquals(1, reminderAlarms().size)

        // As notificações do Moonglish desligadas nos ajustes do celular, e a volta ao app.
        leaveAndComeBack { shell.access.allowed = false }

        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.notifications_blocked_body))).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsNotEnabled().assertIsOff()
        assertTrue("sem alarme com o celular bloqueando", reminderAlarms().isEmpty())

        // "Abrir ajustes" (S-38), permitir e voltar.
        goToSettingsAndBack { shell.access.allowed = true }

        assertEquals(1, shell.settingsOpened)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsEnabled().assertIsOff()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE).assertIsDisplayed()
        assertTrue("nenhum alarme agendado na volta", reminderAlarms().isEmpty())
        assertEquals(false, shell.rig.store.stored.enabled)
        // L11: nem reminder_disabled, nem outro evento além do ligar.
        assertEquals(listOf(ReminderEvents.REMINDER_ENABLED), shell.rig.events.names)

        // A Conta diz "Desligadas", e não "Bloqueadas no celular".
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK).performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(ReminderTestTags.ACCOUNT_ROW)
            .performScrollTo()
            .assert(hasText(text(R.string.account_notifications_off)))
    }

    @Test
    fun afterComingBackTheLearnerTurnsItOnAgainWithTheSavedTime() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = true))
        composeRule.runOnIdle { shell.rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS) }
        openNotifications()
        leaveAndComeBack { shell.access.allowed = false }
        goToSettingsAndBack { shell.access.allowed = true }
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOff()

        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOn()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertIsDisplayed()
        // O primeiro elo da cadeia até as 20:00 (04e), visto de agora.
        ReminderHarness.AlarmChain(context).assertFirstLink(at(today, "20:00"), shell.rig.clock.instant)
        assertEquals(listOf(ReminderEvents.REMINDER_ENABLED, ReminderEvents.REMINDER_ENABLED), shell.rig.events.names)
    }

    @Test
    fun backFromSettingsStillBlockedTheNoticeStays() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = true))
        composeRule.runOnIdle { shell.rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS) }
        openNotifications()
        leaveAndComeBack { shell.access.allowed = false }

        goToSettingsAndBack { }

        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsNotEnabled()
        assertTrue(reminderAlarms().isEmpty())
        assertTrue(
            shell.rig.events.names
                .none { it == ReminderEvents.REMINDER_DISABLED },
        )
    }

    @Test
    fun aLearnerWhoNeverTurnedItOnComesBackToTheTimeChoice() {
        // Negou no S-30 (2 recusas) e permitiu nos ajustes: a S-21 volta para a escolha da hora.
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.SETTINGS, LocalTime.of(19, 30)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, shell.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()

        goToSettingsAndBack {
            shell.access.allowed = true
            shell.access.needsRequest = false
        }

        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).assertIsDisplayed()
        assertEquals(false, shell.rig.store.stored.enabled)
        assertTrue(reminderAlarms().isEmpty())
        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), shell.rig.events.names)
    }
}
