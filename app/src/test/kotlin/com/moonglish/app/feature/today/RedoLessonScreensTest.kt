package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.LessonRedo
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 05 do Progresso diário, C2: a página "Você fez todas as lições novas" no fim do feed é um ponto
 * de parada, anunciado ao leitor de tela; "Refazer lições" põe as refeitas depois dela, na ordem da API, e
 * vai para a primeira, com o selo "Concluída"; com a meta cumprida na última lição nova, a página da meta
 * ganha a frase das refeitas e a de esgotadas não aparece; a S-11 da refeita mostra o XP real, inclusive
 * "+0 XP"; sem nada para refazer, o estado vazio de sempre.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class RedoLessonScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Todas concluídas; a fila da API começa pela 2 e pela 4, que tiveram erro. */
    private val lessons =
        contractLessons(List(4) { LessonStatus.COMPLETED }).mapIndexed { index, lesson ->
            lesson.copy(redo = LessonRedo(position = listOf(3, 1, 4, 2)[index], hadErrors = index % 2 == 1))
        }
    private val feed = feedStateOf(lessons) as TodayUiState.Feed
    private val goal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false)

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun announcement() = composeRule.onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)

    private fun lessonInfo(index: Int) =
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(index))))

    private fun exists(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private val nextLessonAction =
        SemanticsMatcher("ação Próxima lição") { node ->
            node.config.getOrElse(SemanticsActions.CustomActions) { emptyList() }.any { it.label == text(R.string.lesson_menu_next) }
        }

    /** As páginas que a lição recebeu: o índice, os ids do feed e como o aluno chegou. */
    private class RecordingActions : LessonActions {
        val settled = mutableListOf<Triple<Int, List<String>, LessonArrival>>()
        val stops = mutableListOf<Int>()

        override fun onPageSettled(
            index: Int,
            lessonIds: List<String>,
            arrival: LessonArrival,
        ) {
            settled += Triple(index, lessonIds, arrival)
        }

        override fun onStopPageSettled(
            afterIndex: Int,
            lessonIds: List<String>,
        ) {
            stops += afterIndex
        }
    }

    @Test
    fun theEndOfTheNewLessonsIsAStopPointAndRedoPutsTheRedoneLessonsAfterIt() {
        var state by mutableStateOf<TodayUiState>(feed)
        var redoTaps = 0
        val actions = RecordingActions()
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = state,
                    onRetry = {},
                    lessonActions = actions,
                    dailyGoal = goal,
                    streak = 4,
                    onRedoLessons = {
                        redoTaps++
                        state = feed.copy(redoStarted = true)
                    },
                )
            }
        }

        // Todas concluídas: Hoje abre na página de fim, com a faixa da meta no topo.
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_end_title))).assert(isHeading()).assertIsFocused()
        composeRule.onNode(hasText(text(R.string.today_end_body))).assertIsDisplayed()
        val strips = composeRule.onAllNodes(hasTestTag(DailyGoalTestTags.STRIP)).fetchSemanticsNodes()
        assertTrue("a faixa da meta na página de fim", strips.any { it.boundsInRoot.height > 0f && it.boundsInRoot.top >= 0f })
        announcement().assert(hasContentDescription(text(R.string.today_end_a11y)))
        composeRule.onNode(nextLessonAction and hasAnyDescendant(hasTestTag(TodayTestTags.END_ITEM))).assertExists()

        // Ponto de parada: deslizar para cima não passa dela.
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag(lessonPage(lessons.size))).fetchSemanticsNodes().isEmpty())

        composeRule
            .onNodeWithTag(TodayTestTags.END_ACTION)
            .assert(hasText(text(R.string.today_end_action)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule.waitForIdle()

        // A primeira refeita é a 2 (position 1 da API), com o selo "Concluída".
        assertEquals(1, redoTaps)
        val first = lessons.size
        lessonInfo(first).assertIsDisplayed().assert(hasText(lessons[1].workTitle))
        composeRule.onNode(hasText(text(R.string.lesson_done_badge)) and hasAnyAncestor(hasTestTag(lessonPage(first)))).assertIsDisplayed()
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 1, 4)))
        val (index, ids, arrival) = actions.settled.last()
        assertEquals(first, index)
        assertEquals(lessons.map { it.id } + listOf(1, 3, 0, 2).map { lessons[it].id }, ids)
        assertEquals(LessonArrival.BUTTON, arrival)

        // Depois, a 4 (também com erro) e as outras, na ordem da API.
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        lessonInfo(first + 1).assertIsDisplayed().assert(hasText(lessons[3].workTitle))

        // A página de fim continua no lugar, agora sem parar o feed.
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
        announcement().assert(hasContentDescription(text(R.string.today_end_title)))
        assertEquals("a página de fim não começa lição", lessons.size - 1, actions.stops.last())
    }

    @Test
    fun theScreenReaderActionOnTheEndPageDoesWhatRedoDoes() {
        var redoTaps = 0
        composeRule.setContent {
            MoonglishTheme {
                FeedEndItem(onRedoLessons = { redoTaps++ }, titleFocus = remember { FocusRequester() }, dailyGoal = goal)
            }
        }

        val action =
            composeRule
                .onNode(nextLessonAction)
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .single { it.label == text(R.string.lesson_menu_next) }
        action.action()
        assertEquals(1, redoTaps)
    }

    @Test
    fun whenTheLastNewLessonMeetsTheGoalTheGoalPageTakesTheEndPagesPlace() {
        val last = lessons.size - 1
        var state by mutableStateOf<TodayUiState>(feed.copy(initialPage = last))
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
                        state = (state as TodayUiState.Feed).copy(redoStarted = true)
                    },
                )
            }
        }
        lessonInfo(last).assertIsDisplayed()
        // A S-11 da última lição nova cumpriu a meta.
        goalStop = GoalStopPage(lessons[last].id)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_goal_body))).assertIsDisplayed()
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_REDO).assert(hasText(text(R.string.today_goal_body_redo))).assertIsDisplayed()
        assertTrue("a página de esgotadas não aparece", !exists(TodayTestTags.END_ITEM))
        // Na S-11 dessa lição, "Mais uma lição" também leva à primeira refeita.
        val pages = FeedPages.of(state as TodayUiState.Feed, goalStop)
        assertEquals(FeedTarget.FirstRedo, nextLessonTarget(state as TodayUiState.Feed, pages, last, null))

        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performClick()
        composeRule.waitForIdle()

        assertEquals(1, redoTaps)
        lessonInfo(lessons.size).assertIsDisplayed().assert(hasText(lessons[1].workTitle))
        assertTrue("nem depois de Mais uma lição", !exists(TodayTestTags.END_ITEM))
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
    }

    @Test
    fun aGoalMetOnARedoneLessonPutsTheGoalPageRightAfterIt() {
        val redo = feed.copy(redoStarted = true)
        var goalStop by mutableStateOf<GoalStopPage?>(null)
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = redo,
                    onRetry = {},
                    dailyGoal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    goalStop = goalStop,
                    onMoreLesson = { goalStop = goalStop?.copy(released = true) },
                )
            }
        }
        // Da página de fim para a primeira refeita (a lição 2, que também está entre as novas).
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        lessonInfo(lessons.size).assertIsDisplayed()
        goalStop = GoalStopPage(lessons[1].id)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        // As lições novas já tinham acabado antes: sem a frase das refeitas.
        assertTrue(!exists(DailyGoalTestTags.STOP_REDO))
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performClick()
        composeRule.waitForIdle()
        lessonInfo(lessons.size + 1).assertIsDisplayed().assert(hasText(lessons[3].workTitle))
    }

    // S-11 da lição refeita

    private fun showRedoneS11(
        xp: Int,
        onNextLesson: (() -> Unit)?,
        lastLessonNote: Boolean = true,
    ) {
        val detail = lessonDetail()
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = true),
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session =
                        LessonStageState(
                            lessonId = detail.id,
                            durationMs = 6_000,
                            visitId = "visita-refeita",
                            clipStatus = ClipStatus.Ready,
                            started = true,
                            stage3Available = true,
                            exercise =
                                ExerciseProgress(
                                    index = 1,
                                    total = 2,
                                    phase = ExercisePhase.FINISHED,
                                    result = LessonResult(correctCount = 2, total = 2),
                                    xpEarned = xp,
                                ),
                            dailyGoal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false),
                        ),
                    haptics = {},
                    onNextLesson = onNextLesson,
                    lastLessonNote = lastLessonNote,
                    dailyGoal = DailyGoalProgress(completed = 2, goal = 3, dayMet = false),
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theRedoneLessonS11ShowsTheRealXpEvenZeroAndTheCompletedBadge() {
        showRedoneS11(xp = 0, onNextLesson = {})

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assertIsFocused()
            // A refeita sem nenhum erro também é a lição perfeita da identidade nova (05d); o XP continua "+0 XP".
            .assert(hasText(text(R.string.done_title_perfect)) and hasContentDescription(text(R.string.done_xp, 0), substring = true))
        // O "+0 XP" é o cartão de XP com 0 (05d), lido com o título acima.
        assertEquals(
            "+0",
            composeRule
                .onNodeWithTag(LessonCelebrationTestTags.STAT_XP, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[StatShownValue],
        )
        composeRule.onNodeWithTag(LessonCompletedTestTags.GOAL).assert(hasText(text(R.string.done_goal_value, 2, 3)))
        composeRule.onNode(hasText(text(R.string.lesson_done_badge))).assertExists()
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).assert(hasText(text(R.string.done_next)))
    }

    @Test
    fun theLastRedoneLessonDoesNotSayItWasTheLastNewLesson() {
        showRedoneS11(xp = 5, onNextLesson = null, lastLessonNote = false)

        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasContentDescription(text(R.string.done_xp, 5), substring = true))
        assertTrue(!exists(LessonCompletedTestTags.LAST_LESSON))
        assertTrue(!exists(LessonCompletedTestTags.NEXT))
        assertTrue(composeRule.onAllNodes(hasText(text(R.string.done_swipe_hint))).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theLastNewLessonS11SaysTheRedoneLessonsComeNext() {
        showRedoneS11(xp = 20, onNextLesson = null)

        composeRule.onNodeWithTag(LessonCompletedTestTags.LAST_LESSON).assert(hasText(text(R.string.done_last_lesson)))
        composeRule.onNode(hasText(text(R.string.done_swipe_hint))).assertExists()
    }

    // Vazio e fonte grande

    @Test
    fun withNothingToRedoTodayKeepsTheUsualEmptyState() {
        composeRule.setContent { MoonglishTheme { TodayScreen(state = TodayUiState.Empty, onRetry = {}, dailyGoal = goal) } }

        composeRule.onNodeWithTag(TodayTestTags.EMPTY).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.today_empty_title))).assertIsDisplayed()
        assertTrue(!exists(TodayTestTags.END_ITEM))
    }

    private fun largeFont(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MoonglishTheme { content() }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp")
    fun withFontAt200PercentTheEndPageStartsBelowTheStripAndNothingIsCut() {
        largeFont { TodayScreen(state = feed, onRetry = {}, dailyGoal = goal, streak = 12) }

        val stripBottom =
            composeRule
                .onAllNodes(hasTestTag(DailyGoalTestTags.STRIP))
                .fetchSemanticsNodes()
                .map { it.boundsInRoot }
                .single { it.height > 0f }
                .bottom
        val title =
            composeRule
                .onNode(hasText(text(R.string.today_end_title)))
                .performScrollTo()
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue("o título começa em ${title.top}, a faixa termina em $stripBottom", title.top >= stripBottom)
        composeRule.onNode(hasText(text(R.string.today_end_body))).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithTag(TodayTestTags.END_ACTION)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp")
    fun withFontAt200PercentTheGoalPageShowsTheRedoSentenceAndTheButton() {
        largeFont {
            GoalStopPageContent(
                progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                onMoreLesson = {},
                titleFocus = remember { FocusRequester() },
                newLessonsEnded = true,
            )
        }

        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_REDO).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STOP_MORE)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
    }
}
