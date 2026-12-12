package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.LessonRedo
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 05 do Progresso diário, subtarefa e, C1 (bug médio da 05d): a página "Meta do dia cumprida" só faz
 * o papel da página de fim, com a frase das refeitas, quando a lição que cumpriu a meta fecha as lições
 * novas: a última do catálogo, com todas as outras novas concluídas. Com uma nova pulada antes dela, a
 * página da meta fica sem a frase, "Mais uma lição" leva à nova pulada e a página "Você fez todas as lições
 * novas" fica para quando todas as novas estiverem concluídas (estados.md do Progresso diário, seção 5,
 * "Fim na meta"). Com todas as novas concluídas na lição da meta, continua o da 05b (PD-05-05).
 *
 * O catálogo é o do QA no Galaxy: 3 lições e meta 2.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class RedoLessonStopPlacementTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Lição 1 feita, lição 2 pulada (a próxima da API), lição 3 por fazer: sem `lesson_redo`. */
    private val catalog: List<LessonSummary> =
        contractLessons(listOf(LessonStatus.COMPLETED, LessonStatus.NEXT, LessonStatus.AVAILABLE, LessonStatus.AVAILABLE)).take(3)
    private val ids = catalog.map { it.id }
    private val goalMet = DailyGoalProgress(completed = 2, goal = 2, dayMet = true)

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun feed(vararg completedHere: String): TodayUiState.Feed = feedStateOf(catalog, completedHere.toSet()) as TodayUiState.Feed

    private fun announcement() = composeRule.onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)

    private fun lessonInfo(index: Int) =
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(index))))

    private fun exists(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun swipeFeedUp() = composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }

    // Onde fica a página da meta

    @Test
    fun aSkippedNewLessonBeforeTheLastOneKeepsTheGoalPageInTheCatalog() {
        // A lição 3 cumpriu a meta, com a 2 ainda nova; a lista já traz a 3 como concluída ou ainda não.
        for (state in listOf(feed(), feed(ids[2]))) {
            assertEquals(StopPlacement.CATALOG, stopPlacementOf(state, GoalStopPage(ids[2]), onRedoPage = false))
            val pages = FeedPages.of(state, GoalStopPage(ids[2]))
            assertFalse("a página da meta não diz que as novas acabaram", pages.stopEndsNewLessons)
            // "Mais uma lição" na S-11 da lição 3 leva à lição 2, a nova pulada.
            assertEquals(FeedTarget.Page(pages.pageOf(1)), nextLessonTarget(state, pages, 2, null))
            assertEquals(1, moreLessonPage(state, 2, null))
        }
    }

    @Test
    fun theLastNewLessonWithAllTheOthersCompletedEndsTheNewLessonsEvenBeforeTheListMarksIt() {
        val allButLast = feedStateOf(catalog, setOf(ids[1])) as TodayUiState.Feed
        // A lista ainda não traz a 3 como concluída: ela é a que acabou de cumprir a meta.
        assertFalse(allButLast.lessons[2].completed)
        assertEquals(StopPlacement.ENDS_NEW_LESSONS, stopPlacementOf(allButLast, GoalStopPage(ids[2]), onRedoPage = false))
        val marked = feedStateOf(catalog, setOf(ids[1], ids[2])) as TodayUiState.Feed
        assertEquals(StopPlacement.ENDS_NEW_LESSONS, stopPlacementOf(marked, GoalStopPage(ids[2]), onRedoPage = false))
        // Meta cumprida numa lição do meio: a página da meta fica depois dela, como antes.
        assertEquals(StopPlacement.CATALOG, stopPlacementOf(marked, GoalStopPage(ids[1]), onRedoPage = false))
    }

    // O caso do QA: meta 2, lição 1 feita, 2 pulada, 3 feita

    @Test
    fun theGoalMetOnTheLastLessonWithASkippedOneLeadsBackToTheSkippedLesson() {
        var state by mutableStateOf(feed().copy(initialPage = 2))
        var goalStop by mutableStateOf<GoalStopPage?>(null)
        var moreTaps = 0
        var redoTaps = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = state,
                    onRetry = {},
                    dailyGoal = goalMet,
                    streak = 1,
                    goalStop = goalStop,
                    onMoreLesson = {
                        moreTaps++
                        goalStop = goalStop?.copy(released = true)
                    },
                    onRedoLessons = {
                        redoTaps++
                        state = state.copy(redoStarted = true)
                    },
                )
            }
        }
        lessonInfo(2).assertIsDisplayed().assert(hasText(catalog[2].workTitle))
        // A S-11 da lição 3 cumpriu a meta; a conclusão chega à lista logo depois.
        goalStop = GoalStopPage(ids[2])
        composeRule.waitForIdle()
        state = feed(ids[2]).copy(initialPage = 2)
        composeRule.waitForIdle()

        swipeFeedUp()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_goal_title))).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_goal_body))).assertIsDisplayed()
        assertFalse("sem a frase das refeitas", exists(DailyGoalTestTags.STOP_REDO))
        assertTrue(composeRule.onAllNodes(hasText(text(R.string.today_goal_body_redo))).fetchSemanticsNodes().isEmpty())
        announcement().assert(hasContentDescription(text(R.string.today_goal_end_a11y)))
        // Até "Mais uma lição", a página da meta é a última: nem a de fim nem uma refeita depois dela.
        swipeFeedUp()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        assertFalse(exists(TodayTestTags.END_ITEM))
        assertFalse(exists(lessonPage(catalog.size)))

        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).assert(hasText(text(R.string.today_goal_more))).performClick()
        composeRule.waitForIdle()

        // "Mais uma lição" vai à lição 2, a nova pulada, sem pôr as refeitas no feed.
        assertEquals(1, moreTaps)
        assertEquals(0, redoTaps)
        assertFalse(state.redoStarted)
        lessonInfo(1).assertIsDisplayed().assert(hasText(catalog[1].workTitle))
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 2, 3)))
        assertTrue(
            "a lição 2 é nova: sem o selo Concluída",
            composeRule
                .onAllNodes(hasText(text(R.string.lesson_done_badge)) and hasAnyAncestor(hasTestTag(lessonPage(1))))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        assertFalse(exists(lessonPage(catalog.size)))

        // A lição 2 concluída fecha as novas: seguindo pelo feed, depois da 3 e da página da meta (liberada e
        // sem a frase), vem a página "Você fez todas as lições novas".
        state = feed(ids[1], ids[2]).copy(initialPage = 2)
        composeRule.waitForIdle()
        swipeFeedUp()
        lessonInfo(2).assertIsDisplayed()
        swipeFeedUp()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        assertFalse(exists(DailyGoalTestTags.STOP_REDO))
        swipeFeedUp()
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_end_title))).assertIsDisplayed()
        announcement().assert(hasContentDescription(text(R.string.today_end_a11y)))
        assertEquals("só Refazer lições põe as refeitas", 0, redoTaps)
    }

    // Regressão de PD-05-05: meta cumprida na última nova com todas concluídas

    @Test
    fun theGoalMetOnTheLastNewLessonWithAllCompletedStillTakesTheEndPagesPlace() {
        // Todas concluídas; a API manda a fila de refazer, a 3 primeiro (teve erro).
        val done =
            contractLessons(List(4) { LessonStatus.COMPLETED }).take(3).mapIndexed { index, lesson ->
                lesson.copy(redo = LessonRedo(position = listOf(2, 3, 1)[index], hadErrors = index == 2))
            }
        val notMarkedYet = done.mapIndexed { index, lesson -> if (index == 2) lesson.copy(status = LessonStatus.NEXT) else lesson }
        var state by mutableStateOf((feedStateOf(notMarkedYet) as TodayUiState.Feed).copy(initialPage = 2))
        var goalStop by mutableStateOf<GoalStopPage?>(null)
        var redoTaps = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = state,
                    onRetry = {},
                    dailyGoal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    goalStop = goalStop,
                    onMoreLesson = { goalStop = goalStop?.copy(released = true) },
                    onRedoLessons = {
                        redoTaps++
                        state = state.copy(redoStarted = true)
                    },
                )
            }
        }
        lessonInfo(2).assertIsDisplayed()
        goalStop = GoalStopPage(done[2].id)
        composeRule.waitForIdle()
        state = (feedStateOf(done) as TodayUiState.Feed).copy(initialPage = 2)
        composeRule.waitForIdle()

        swipeFeedUp()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_REDO).assert(hasText(text(R.string.today_goal_body_redo))).assertIsDisplayed()
        assertFalse("a página de esgotadas não aparece", exists(TodayTestTags.END_ITEM))
        val pages = FeedPages.of(state, goalStop)
        assertEquals(FeedTarget.FirstRedo, nextLessonTarget(state, pages, 2, null))

        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performClick()
        composeRule.waitForIdle()

        // A primeira refeita é a 3, na ordem da API.
        assertEquals(1, redoTaps)
        lessonInfo(done.size).assertIsDisplayed().assert(hasText(done[2].workTitle))
        assertFalse("nem depois de Mais uma lição", exists(TodayTestTags.END_ITEM))
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
    }
}
