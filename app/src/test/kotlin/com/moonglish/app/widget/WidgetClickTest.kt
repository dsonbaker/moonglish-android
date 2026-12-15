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
import com.moonglish.app.R
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.analytics.WidgetEvents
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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * Ticket 02 do widget, critério C2 (plano de teste, `WidgetClickTest`): o toque no widget com o teste de nível
 * feito abre Hoje (S-05) na próxima lição; antes do teste (ou com dado ilegível), a abertura normal (S-01). Os dois
 * `PendingIntent` são explícitos e imutáveis.
 *
 * Ticket 03, critério C2: o botão "Fazer lição" do médio abre Hoje na próxima lição, como o resto do widget; a
 * [MainActivity] aberta pelo widget (ação `OPEN_TODAY`) leva Hoje para a tela, testada direto (observação da
 * revisão da 02a), e todo toque no widget manda o `widget_opened`.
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
                    ioDispatcher = UnconfinedTestDispatcher(testScheduler),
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
                    todayOpens = todayOpens,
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

    // ---- Médio (ticket 03) ----

    /** O toque no botão "Fazer lição" do médio como o launcher aplica, e a Activity que ele abriu. */
    private fun tapButton(state: WidgetState): Intent {
        WidgetHarness.applyMedium(context, state).findViewById<android.view.View>(R.id.widget_button).performClick()
        return shadowOf(application).nextStartedActivity
    }

    @Test
    fun theLessonButtonOpensTodayOnTheNextLesson() {
        listOf(WidgetState.Goal(1, 3, false, streak = 5), WidgetState.Goal(3, 3, true, streak = 6)).forEach { state ->
            val opened = tapButton(state)

            assertEquals(MainActivity::class.java.name, opened.component?.className)
            assertEquals(context.packageName, opened.component?.packageName)
            assertTrue("$state", WidgetLaunch.opensToday(opened))
            assertTrue(WidgetLaunch.fromWidget(opened))
        }
        // O corpo do médio também abre Hoje.
        WidgetHarness.applyMedium(context, WidgetState.Goal(1, 3, false, streak = 5)).root().performClick()
        assertTrue(WidgetLaunch.opensToday(shadowOf(application).nextStartedActivity))
    }

    @Test
    fun beforeThePlacementTestTheMediumTapOpensTheNormalOpeningMarkedAsFromTheWidget() {
        val view = WidgetHarness.applyMedium(context, WidgetState.Start)
        view.root().performClick()
        val opened = shadowOf(application).nextStartedActivity

        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertTrue(opened.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertFalse(WidgetLaunch.opensToday(opened))
        // Abre como o ícone do app; só a marca do widget, para o widget_opened.
        assertTrue(WidgetLaunch.fromWidget(opened))
        assertFalse(WidgetLaunch.fromWidget(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)))
    }

    @Test
    fun theLessonButtonFromAnotherTabShowsTodayOnTheNextLesson() {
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
                    todayOpens = todayOpens,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()

        if (WidgetLaunch.opensToday(tapButton(WidgetState.Goal(1, 3, false, streak = 5)))) todayOpens++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule
            .onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(TodayTestTags.lessonPage(2))))
            .assertIsDisplayed()
    }

    /** O widget do app trocado por um com os eventos guardados aqui (sem consentimento envolvido: só o toque). */
    private fun TestScope.recordWidgetEvents(): MutableList<String> {
        val events = mutableListOf<String>()
        (context as MoonglishApplication).widget =
            WidgetUpdater(
                context = context,
                inputs = { WidgetInputs.UNREADABLE },
                scope = backgroundScope,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                presence = WidgetPresence(MemoryWidgetIds(), WidgetEventSink { events += it }),
            )
        return events
    }

    @Test
    fun mainActivityOpenedByTheWidgetBringsTodayAndSendsWidgetOpened() =
        runTest(UnconfinedTestDispatcher()) {
            val events = recordWidgetEvents()
            val fromWidget = WidgetLaunch.pendingIntent(context, WidgetState.Goal(1, 3, false))
            val intent = shadowOf(fromWidget).savedIntent

            // Aberta do zero pelo toque no widget: Hoje pedido uma vez, e o widget_opened.
            val controller = Robolectric.buildActivity(MainActivity::class.java, intent).create()
            val activity = controller.get()
            assertEquals(1, activity.todayRequests)
            assertEquals(listOf(WidgetEvents.WIDGET_OPENED), events)

            // Já aberta, outro toque (onNewIntent): Hoje de novo.
            controller.newIntent(Intent(intent))
            assertEquals(2, activity.todayRequests)
            assertEquals(2, events.size)

            // Pelos recentes (a mesma intenção guardada): não conta como toque.
            controller.newIntent(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
            assertEquals(2, activity.todayRequests)
            assertEquals(2, events.size)

            // Aberta pelo ícone: nada do widget.
            controller.newIntent(
                Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            )
            assertEquals(2, activity.todayRequests)
            assertEquals(2, events.size)
            controller.destroy()
        }

    @Test
    fun mainActivityOpenedByTheWidgetBeforeThePlacementTestKeepsTheNormalOpening() =
        runTest(UnconfinedTestDispatcher()) {
            val events = recordWidgetEvents()
            val intent = shadowOf(WidgetLaunch.pendingIntent(context, WidgetState.Start)).savedIntent

            val controller = Robolectric.buildActivity(MainActivity::class.java, intent).create()

            // A abertura normal decide a primeira tela: Hoje não é pedido, mas o toque conta.
            assertEquals(0, controller.get().todayRequests)
            assertEquals(listOf(WidgetEvents.WIDGET_OPENED), events)
            controller.destroy()
        }

    @Test
    fun aRecreatedActivityDoesNotCountTheSameTapAgain() =
        runTest(UnconfinedTestDispatcher()) {
            val events = recordWidgetEvents()
            val intent = shadowOf(WidgetLaunch.pendingIntent(context, WidgetState.Goal(1, 3, false))).savedIntent
            val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
            assertEquals(1, events.size)

            // Recriada (rotação ou processo restaurado): a mesma intenção, com estado salvo.
            val recreated = controller.recreate()
            assertEquals(0, recreated.get().todayRequests)
            assertEquals(1, events.size)
            recreated.destroy()
        }
}
