package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.lessons.LessonRedo
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 05 do Progresso diário, subtarefa f, C4.
 *
 * - Toque na notificação do lembrete vindo de outra aba (estados.md seção 5, PD-04-12): Hoje abre na
 *   primeira lição não concluída do dia, como o toque na aba Hoje estando nela, e não na página em que o
 *   feed tinha ficado. Trocar de aba sem a notificação continua guardando a página.
 * - Fim da fila de refazer (L32): depois da última lição refeita, o feed volta à página "Você fez todas as
 *   lições novas", com "Refazer lições" de novo e sem texto novo. Ela é um ponto de parada, e "Refazer
 *   lições" leva à primeira refeita. A S-11 da última refeita e "Mais uma lição" da página da meta logo
 *   depois dela levam a essa página.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class FeedNavigationFixesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun lessonInfo(index: Int) =
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(index))))

    private fun swipeFeedUp() = composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }

    private fun announcement() = composeRule.onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)

    // Toque na notificação vindo de outra aba

    @Test
    fun aReminderTapFromAnotherTabOpensTodayOnTheFirstUnfinishedLesson() {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        // Lições 1 e 2 feitas: a primeira não concluída é a 3 (índice 2).
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val reminder = ReminderHarness.rig()
        val reminderViewModel = ReminderViewModel(reminder.repository, ReminderHarness.FakeAccess())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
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
        lessonInfo(2).assertIsDisplayed()
        // O aluno deslizou até a lição 4 e foi para a Conta.
        swipeFeedUp()
        lessonInfo(3).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()

        // Trocar de aba sem a notificação guarda a página.
        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).performClick()
        lessonInfo(3).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()

        // Toque na notificação.
        opens++
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        lessonInfo(2).assertIsDisplayed()
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 3, 4)))

        // De novo, agora já em Hoje: continua na primeira não concluída.
        swipeFeedUp()
        lessonInfo(3).assertIsDisplayed()
        opens++
        composeRule.waitForIdle()
        lessonInfo(2).assertIsDisplayed()
    }

    // L32: o fim da fila de refazer

    /** 3 lições concluídas; a API manda a fila de refazer: a 3 (teve erro), a 1 e a 2. */
    private val done =
        contractLessons(List(4) { LessonStatus.COMPLETED }).take(3).mapIndexed { index, lesson ->
            lesson.copy(redo = LessonRedo(position = listOf(2, 3, 1)[index], hadErrors = index == 2))
        }
    private val redoFeed = (feedStateOf(done, redoStarted = true) as TodayUiState.Feed)

    /** Índices no feed: as 3 novas (0 a 2) e as 3 refeitas (3 a 5). */
    private val lastRedo = 5

    /** As páginas que a lição recebeu. */
    private class RecordingActions : LessonActions {
        val settled = mutableListOf<Int>()

        override fun onPageSettled(
            index: Int,
            lessonIds: List<String>,
            arrival: LessonArrival,
        ) {
            settled += index
        }
    }

    private fun redoEnd() = composeRule.onNodeWithTag(TodayTestTags.REDO_END_ITEM)

    @Test
    fun afterTheLastRedoneLessonTheFeedComesBackToTheEndPageWithRedoAgain() {
        var redoTaps = 0
        val actions = RecordingActions()
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = redoFeed,
                    onRetry = {},
                    lessonActions = actions,
                    dailyGoal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                    onRedoLessons = { redoTaps++ },
                )
            }
        }
        // Abre na página de fim do meio, com as refeitas depois dela.
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
        repeat(3) { swipeFeedUp() }
        lessonInfo(lastRedo).assertIsDisplayed().assert(hasText(done[1].workTitle))
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 3, 3)))

        swipeFeedUp()

        // A página "Você fez todas as lições novas" de novo, com "Refazer lições".
        redoEnd().assertIsDisplayed()
        composeRule
            .onNode(hasText(text(R.string.today_end_title)) and hasAnyAncestor(hasTestTag(TodayTestTags.REDO_END_ITEM)))
            .assertIsDisplayed()
        composeRule
            .onNode(hasText(text(R.string.today_end_body)) and hasAnyAncestor(hasTestTag(TodayTestTags.REDO_END_ITEM)))
            .assertIsDisplayed()
        // Ponto de parada, anunciado como tal; não começa lição nenhuma.
        announcement().assert(hasContentDescription(text(R.string.today_end_a11y)))
        assertEquals(redoFeed.lessons.size + redoFeed.redo.size, actions.settled.last())
        swipeFeedUp()
        redoEnd().assertIsDisplayed()

        composeRule
            .onNode(hasTestTag(TodayTestTags.END_ACTION) and hasAnyAncestor(hasTestTag(TodayTestTags.REDO_END_ITEM)))
            .assert(hasText(text(R.string.today_end_action)))
            .performClick()
        composeRule.waitForIdle()

        // "Refazer lições" de novo: a primeira refeita, a lição 3.
        assertEquals(1, redoTaps)
        lessonInfo(3).assertIsDisplayed().assert(hasText(done[2].workTitle))
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 1, 3)))
    }

    @Test
    fun theLastRedoneLessonsS11LeadsToTheEndPage() {
        val pages = FeedPages.of(redoFeed, goalStop = null)
        val end = requireNotNull(pages.redoEndPage)

        assertTrue(pages.isEnd(end))
        assertTrue(pages.isStopEnd(end))
        assertEquals("a última página do feed", pages.count - 1, end)
        // "Próxima lição" da S-11 da última refeita leva a ela; as outras refeitas, à seguinte da fila.
        assertEquals(FeedTarget.Page(end), nextLessonTarget(redoFeed, pages, lastRedo, null))
        assertEquals(FeedTarget.Page(pages.pageOf(lastRedo)), nextLessonTarget(redoFeed, pages, lastRedo - 1, null))
        // Sem refeitas no feed, não há a segunda página de fim.
        assertEquals(null, FeedPages.of(redoFeed.copy(redoStarted = false), goalStop = null).redoEndPage)
    }

    @Test
    fun theGoalMetOnTheLastRedoneLessonLeadsToTheEndPageWithMoreLesson() {
        var goalStop by mutableStateOf<GoalStopPage?>(null)
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = redoFeed,
                    onRetry = {},
                    dailyGoal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    goalStop = goalStop,
                    onMoreLesson = { goalStop = goalStop?.copy(released = true) },
                )
            }
        }
        repeat(3) { swipeFeedUp() }
        lessonInfo(lastRedo).assertIsDisplayed()
        // A S-11 da última refeita cumpriu a meta.
        goalStop = GoalStopPage(done[1].id)
        composeRule.waitForIdle()

        swipeFeedUp()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performClick()
        composeRule.waitForIdle()

        redoEnd().assertIsDisplayed()
        composeRule
            .onNode(hasTestTag(TodayTestTags.END_ACTION) and hasAnyAncestor(hasTestTag(TodayTestTags.REDO_END_ITEM)))
            .assertIsDisplayed()
    }
}
