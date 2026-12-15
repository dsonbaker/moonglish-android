package com.moonglish.app.widget

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderLaunch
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
import com.moonglish.app.widget.WidgetHarness.root
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.time.Instant
import java.time.ZoneId

/**
 * Ticket 02 do widget, critério C2 (plano de teste, `WidgetClickTest`): o toque no widget com o teste de nível
 * feito abre Hoje (S-05) na próxima lição; antes do teste (ou com dado ilegível), a abertura normal (S-01). Os dois
 * `PendingIntent` são explícitos e imutáveis.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class WidgetClickTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = context as Application

    /** O toque na raiz do widget como o launcher aplica, e a Activity que ele abriu. */
    private fun tap(state: WidgetState): Intent {
        WidgetHarness.apply(context, state).root().performClick()
        return shadowOf(application).nextStartedActivity
    }

    @Test
    fun withThePlacementTestDoneTheTapOpensToday() {
        val opened = tap(WidgetState.Goal(done = 1, goal = 3, met = false))

        assertEquals(MainActivity::class.java.name, opened.component?.className)
        assertEquals(context.packageName, opened.component?.packageName)
        assertTrue(WidgetLaunch.opensToday(opened))
        // A meta cumprida também leva à próxima lição.
        assertTrue(WidgetLaunch.opensToday(tap(WidgetState.Goal(done = 3, goal = 3, met = true))))
    }

    @Test
    fun beforeThePlacementTestTheTapOpensTheNormalOpening() {
        val opened = tap(WidgetState.Start)

        assertEquals(MainActivity::class.java.name, opened.component?.className)
        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertTrue(opened.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertFalse(WidgetLaunch.opensToday(opened))
        assertNull(ReminderLaunch.templateFrom(opened))
    }

    @Test
    fun bothPendingIntentsAreExplicitAndImmutable() {
        listOf(WidgetState.Start, WidgetState.Goal(1, 3, false)).forEach { state ->
            val shadow = shadowOf(WidgetLaunch.pendingIntent(context, state))
            assertTrue("$state abre uma Activity", shadow.isActivity)
            assertTrue("$state imutável", shadow.flags and PendingIntent.FLAG_IMMUTABLE != 0)
            assertEquals("$state explícito", MainActivity::class.java.name, shadow.savedIntent.component?.className)
        }
    }

    @Test
    fun tappingTheWidgetOnTheHomeScreenOpensTodayOnlyAfterThePlacementTest() =
        runTest(UnconfinedTestDispatcher()) {
            var placementDone = false
            val zone = ZoneId.of("America/Sao_Paulo")
            (context as MoonglishApplication).widget =
                WidgetUpdater(
                    context = context,
                    inputs = {
                        WidgetInputs(
                            placementDone,
                            com.moonglish.app.data.progress
                                .DailyProgressSnapshot(),
                        )
                    },
                    scope = backgroundScope,
                    clock = MovableClock(Instant.parse("2026-12-10T15:00:00Z")),
                    zone = { zone },
                )
            val id = WidgetHarness.addWidget(context)

            WidgetHarness.viewOf(context, id).root().performClick()
            assertFalse(WidgetLaunch.opensToday(shadowOf(application).nextStartedActivity))

            placementDone = true
            context.widgetRefresh()
            WidgetHarness.viewOf(context, id).root().performClick()
            assertTrue(WidgetLaunch.opensToday(shadowOf(application).nextStartedActivity))
        }

    private fun Context.widgetRefresh() = (applicationContext as MoonglishApplication).widget.refresh()

    @Test
    fun theWidgetTapFromAnotherTabShowsTodayOnTheNextLesson() {
        // O toque com a meta sobe o mesmo pedido de Hoje do lembrete (MainActivity): Hoje volta para a tela, na
        // primeira lição não concluída do dia.
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val reminderViewModel = ReminderViewModel(ReminderHarness.rig().repository, ReminderHarness.FakeAccess())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        var todayOpens by mutableIntStateOf(0)
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    reminderViewModel = reminderViewModel,
                    reminderOpens = todayOpens,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()

        if (WidgetLaunch.opensToday(tap(WidgetState.Goal(1, 3, false)))) todayOpens++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithTag(TodayTestTags.FEED).assertIsDisplayed()
        composeRule
            .onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(TodayTestTags.lessonPage(2))))
            .assertIsDisplayed()
    }
}
