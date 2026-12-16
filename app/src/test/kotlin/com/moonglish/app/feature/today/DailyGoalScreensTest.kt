package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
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
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountGoalTestTags
import com.moonglish.app.feature.account.AccountScreen
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 02 do Progresso diário, telas: a faixa da meta no topo de Hoje (páginas e estados), o XP no
 * acerto, a S-11 com XP e meta e a variação "Meta do dia cumprida", a página da meta como ponto de parada
 * do feed (Q2) e a Meta diária em Conta (Q8). Nada de sequência até o ticket 03.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class DailyGoalScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lessons = contractLessons()
    private val feed = feedStateOf(lessons) as TodayUiState.Feed
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun plural(
        id: Int,
        quantity: Int,
        vararg args: Any,
    ): String = context.resources.getQuantityString(id, quantity, *args)

    private fun stripIn(page: String) = hasTestTag(DailyGoalTestTags.STRIP) and hasAnyAncestor(hasTestTag(page))

    private fun session(
        exercise: ExerciseProgress? = null,
        inExercise: Boolean = false,
        dailyGoal: DailyGoalOutcome? = null,
    ) = LessonStageState(
        lessonId = detail.id,
        durationMs = 6_000,
        visitId = "visita-1",
        clipStatus = ClipStatus.Ready,
        inExercise = inExercise,
        started = true,
        stage3Available = true,
        exercise = exercise,
        dailyGoal = dailyGoal,
    )

    private fun showPage(
        session: LessonStageState?,
        goal: DailyGoalProgress? = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
        onNextLesson: (() -> Unit)? = {},
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session,
                    haptics = {},
                    onNextLesson = onNextLesson,
                    dailyGoal = goal,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun answered(
        correct: Boolean,
        xp: Int,
    ) = ExerciseProgress(
        index = 0,
        total = 2,
        openCount = 1,
        phase = ExercisePhase.FEEDBACK,
        selectedOptionId = "0197c9e0-5a00-7000-8000-000000000312",
        outcome = AnswerOutcome(correct = correct, expectedAnswer = "gonna", gradedBy = GradedBy.SERVER),
        outcomeXp = xp,
        xpEarned = xp,
    )

    private fun finished(xp: Int) =
        ExerciseProgress(
            index = 1,
            total = 2,
            attemptNumber = 2,
            phase = ExercisePhase.FINISHED,
            result = LessonResult(correctCount = 2, total = 2),
            xpEarned = xp,
        )

    // Faixa do topo

    @Test
    fun theTopOfTodayShowsOnlyTheGoalReadAsOneElement() {
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(state = feed, onRetry = {}, dailyGoal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false))
            }
        }

        composeRule
            .onNode(stripIn(lessonPage(2)))
            .assertIsDisplayed()
            .assert(hasContentDescription(plural(R.plurals.today_goal_progress_a11y, 3, 1, 3)))
            // Até o ticket 03 a faixa não abre nada (a S-16 ainda não existe).
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theStripNeverPassesTheGoalAndARaisedGoalKeepsTheRealNumber() {
        var progress by mutableStateOf(DailyGoalProgress(completed = 4, goal = 3, dayMet = true))
        composeRule.setContent { MoonglishTheme(darkTheme = true) { DailyGoalStrip(progress, reducedMotion = true) } }

        composeRule
            .onNodeWithTag(DailyGoalTestTags.STRIP)
            .assert(hasContentDescription(plural(R.plurals.today_goal_progress_met_a11y, 3, 3, 3)))

        // Q3: meta 1 cumprida e aumentada para 3: "1 de 3", sem a marca de concluído.
        progress = DailyGoalProgress(completed = 1, goal = 3, dayMet = true)
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STRIP)
            .assert(hasContentDescription(plural(R.plurals.today_goal_progress_a11y, 3, 1, 3)))
        // Desce na hora, sem animação de perda; sobe animando (esmaecendo, com "Remover animações").
        val down = goalCountTransition(from = 1, to = 0, reducedMotion = false)
        assertEquals(EnterTransition.None, down.targetContentEnter)
        assertEquals(ExitTransition.None, down.initialContentExit)
        assertNotEquals(EnterTransition.None, goalCountTransition(from = 0, to = 1, reducedMotion = false).targetContentEnter)
        assertNotEquals(EnterTransition.None, goalCountTransition(from = 0, to = 1, reducedMotion = true).targetContentEnter)
    }

    @Test
    fun theStripStaysOnTheEmptyErrorOfflineAndLoadingStates() {
        var state by mutableStateOf<TodayUiState>(TodayUiState.Empty)
        val goal = DailyGoalProgress(completed = 2, goal = 3, dayMet = false)
        composeRule.setContent { MoonglishTheme { TodayScreen(state = state, onRetry = {}, dailyGoal = goal) } }

        listOf(TodayUiState.Empty, TodayUiState.Error, TodayUiState.Offline, TodayUiState.Loading).forEach { shown ->
            state = shown
            composeRule.waitForIdle()
            composeRule
                .onNodeWithTag(DailyGoalTestTags.STRIP)
                .assertIsDisplayed()
                .assert(hasContentDescription(plural(R.plurals.today_goal_progress_a11y, 3, 2, 3)))
        }
    }

    @Test
    fun theStripLeavesWhileTheExerciseIsOpen() {
        showPage(session(exercise = ExerciseProgress(index = 0, total = 2, openCount = 1), inExercise = true))
        assertTrue(composeRule.onAllNodes(hasTestTag(DailyGoalTestTags.STRIP)).fetchSemanticsNodes().isEmpty())
    }

    // XP no exercício

    @Test
    fun aCorrectAnswerShowsTheXpAndAWrongOneShowsNothing() {
        var progress by mutableStateOf(answered(correct = true, xp = 10))
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session(exercise = progress, inExercise = true),
                    haptics = {},
                )
            }
        }
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_XP, useUnmergedTree = true).assert(hasText(text(R.string.done_xp, 10)))

        progress = answered(correct = true, xp = 5).copy(attemptNumber = 2)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_XP, useUnmergedTree = true).assert(hasText(text(R.string.done_xp, 5)))

        progress = answered(correct = false, xp = 0)
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodes(hasTestTag(LessonTestTags.EXERCISE_XP), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    // S-11

    @Test
    fun theS11ShowsTheLessonXpAndTodaysGoal() {
        showPage(session(exercise = finished(xp = 20), dailyGoal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false)))

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assertIsFocused()
            // 2 de 2, sem nenhum erro: a lição perfeita da identidade nova (05d).
            .assert(
                hasText(text(R.string.done_title_perfect)) and hasContentDescription(text(R.string.done_score, 2, 2), substring = true) and
                    hasContentDescription(text(R.string.done_xp, 20), substring = true),
            )
        composeRule
            .onNodeWithTag(LessonCompletedTestTags.GOAL)
            .assert(hasText(text(R.string.done_goal_label)) and hasText(text(R.string.done_goal_value, 2, 3)))
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).assert(hasText(text(R.string.done_next)))
        composeRule.onNode(hasText(text(R.string.done_swipe_hint))).assertExists()
        // A faixa do topo fica atrás do scrim.
        composeRule.onNodeWithTag(DailyGoalTestTags.STRIP).assertExists()
    }

    @Test
    fun theLessonThatMeetsTheGoalTurnsTheS11IntoGoalMet() {
        var more = 0
        showPage(
            session(exercise = finished(xp = 20), dailyGoal = DailyGoalOutcome(completedToday = 1, goal = 1, metNow = true)),
            goal = DailyGoalProgress(completed = 1, goal = 1, dayMet = true),
            onNextLesson = { more++ },
        )

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assertIsFocused()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assert(hasText(text(R.string.done_goal_met_title)) and hasText(plural(R.plurals.done_goal_met_count, 1, 1, 1)))
        composeRule
            // A antiga linha da lição virou os cartões (05d): acertos e XP lidos com o título.
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assert(
                hasContentDescription(text(R.string.done_score, 2, 2), substring = true) and
                    hasContentDescription(text(R.string.done_xp, 20), substring = true),
            )
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).assert(hasText(text(R.string.done_more))).performClick()
        assertEquals(1, more)
        // Deslizar leva à página da meta, o ponto de parada: sem "Ou deslize para cima." e sem "Próxima lição".
        assertTrue(composeRule.onAllNodes(hasText(text(R.string.done_swipe_hint))).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag(LessonCompletedTestTags.NEXT)).fetchSemanticsNodes().isEmpty())
    }

    // Página "Meta do dia cumprida"

    @Test
    fun theGoalPageStopsTheFeedAndOnlyMoreLessonGoesOn() {
        val stopLesson = lessons[2].id
        var goalStop by mutableStateOf<GoalStopPage?>(GoalStopPage(stopLesson))
        val stopSettled = mutableListOf<Int>()
        val settled = mutableListOf<Pair<Int, LessonArrival>>()
        val actions =
            object : LessonActions {
                override fun onPageSettled(
                    index: Int,
                    lessonIds: List<String>,
                    arrival: LessonArrival,
                ) {
                    settled += index to arrival
                }

                override fun onStopPageSettled(
                    afterIndex: Int,
                    lessonIds: List<String>,
                ) {
                    stopSettled += afterIndex
                }
            }
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = feed,
                    onRetry = {},
                    lessonActions = actions,
                    lessonState = LessonFeedState(),
                    dailyGoal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    goalStop = goalStop,
                    onMoreLesson = { goalStop = goalStop?.copy(released = true) },
                )
            }
        }

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STOP_TITLE)
            .assert(isHeading())
            .assert(hasText(text(R.string.today_goal_title)))
            .assertIsFocused()
        composeRule.onNode(hasText(text(R.string.today_goal_body))).assertIsDisplayed()
        composeRule
            .onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)
            .assert(hasContentDescription(text(R.string.today_goal_end_a11y)))
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STOP_PAGE)
            .assert(
                SemanticsMatcher("ação Próxima lição") { node ->
                    node.config
                        .getOrElse(
                            SemanticsActions.CustomActions,
                        ) { emptyList() }
                        .any { it.label == text(R.string.lesson_menu_next) }
                },
            )
        assertEquals("a lição sai, sem começar outra", listOf(2), stopSettled)

        // Deslizar não passa da página da meta (Q2).
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag(lessonPage(3))).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).assert(hasText(text(R.string.today_goal_more))).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(3)))).assertIsDisplayed()
        assertEquals(3 to LessonArrival.BUTTON, settled.last())
        // A página da meta continua no feed, logo acima: só sai da tela.
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsNotDisplayed()
    }

    @Test
    fun afterMoreLessonTheGoalPageStaysInPlaceAndSwipingDownGoesBackToTheLessons() {
        val stopLesson = lessons[2].id
        var goalStop by mutableStateOf<GoalStopPage?>(GoalStopPage(stopLesson))
        val stopSettled = mutableListOf<Int>()
        val settled = mutableListOf<Pair<Int, LessonArrival>>()
        val actions =
            object : LessonActions {
                override fun onPageSettled(
                    index: Int,
                    lessonIds: List<String>,
                    arrival: LessonArrival,
                ) {
                    settled += index to arrival
                }

                override fun onStopPageSettled(
                    afterIndex: Int,
                    lessonIds: List<String>,
                ) {
                    stopSettled += afterIndex
                }
            }
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = feed,
                    onRetry = {},
                    lessonActions = actions,
                    dailyGoal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    goalStop = goalStop,
                    onMoreLesson = { goalStop = goalStop?.copy(released = true) },
                )
            }
        }
        val feedNode = composeRule.onNodeWithTag(TodayTestTags.FEED)
        feedNode.performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(3)))).assertIsDisplayed()

        // Deslizar para baixo volta à página da meta, no mesmo lugar, e dali às lições do dia.
        feedNode.performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        assertEquals("a lição 3 sai, sem começar outra", listOf(2, 2), stopSettled)
        composeRule
            .onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)
            .assert(hasContentDescription(text(R.string.today_goal_title)))
        feedNode.performTouchInput { swipeDown() }
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(2)))).assertIsDisplayed()
        assertEquals(2 to LessonArrival.SWIPE_DOWN, settled.last())

        // Liberado, o feed passa da página da meta deslizando para cima.
        feedNode.performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_PAGE).assertIsDisplayed()
        feedNode.performTouchInput { swipeUp() }
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(3)))).assertIsDisplayed()
        assertEquals(3 to LessonArrival.SWIPE_UP, settled.last())
    }

    @Test
    fun releasingTheGoalPageKeepsTheKeysOfThePagesUpToIt() {
        val stop = GoalStopPage(lessons[2].id)
        val stopped = FeedPages.of(feed, stop)
        val released = FeedPages.of(feed, stop.copy(released = true))
        val stopPage = 3

        assertEquals("o feed parado termina na página da meta", stopPage + 1, stopped.count)
        assertTrue(released.isGoalStop(stopPage))
        assertEquals((0..stopPage).map(stopped::key), (0..stopPage).map(released::key))
        // Depois da página da meta, as lições seguintes, com o índice delas, e o item de fim.
        assertEquals(lessons.size + 2, released.count)
        assertEquals(3, released.lessonAt(stopPage + 1))
        assertEquals(stopPage + 1, released.pageOf(3))
        assertEquals(2, released.lessonAt(2))
        assertEquals(null, released.lessonAt(released.count - 1))
        assertEquals(lessons[3].id, released.key(stopPage + 1))
    }

    // Fonte em 200%: o conteúdo começa abaixo da faixa

    /** O fim da faixa da página na tela (as das páginas vizinhas, fora da tela, ficam com altura zero). */
    private fun stripBottomOnScreen(): Float =
        composeRule
            .onAllNodes(hasTestTag(DailyGoalTestTags.STRIP))
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .single { it.height > 0f }
            .bottom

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
    fun withFontAt200PercentTodaysStatesStartBelowTheStrip() {
        largeFont {
            TodayScreen(state = TodayUiState.Error, onRetry = {}, dailyGoal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false))
        }
        val stripBottom = stripBottomOnScreen()
        val content = composeRule.onNodeWithTag(TodayTestTags.ERROR).fetchSemanticsNode().boundsInRoot
        assertTrue("o erro começa em ${content.top}, a faixa termina em $stripBottom", content.top >= stripBottom)
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp")
    fun withFontAt200PercentTheEndOfTodayStartsBelowTheStrip() {
        largeFont {
            TodayScreen(
                state = feed.copy(initialPage = lessons.size),
                onRetry = {},
                dailyGoal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
            )
        }
        val stripBottom = stripBottomOnScreen()
        val content = composeRule.onNodeWithTag(TodayTestTags.END_ITEM).fetchSemanticsNode().boundsInRoot
        assertTrue("o fim começa em ${content.top}, a faixa termina em $stripBottom", content.top >= stripBottom)
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp")
    fun withFontAt200PercentTheGoalPageStartsBelowTheStrip() {
        largeFont {
            GoalStopPageContent(
                progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                onMoreLesson = {},
                titleFocus = remember { FocusRequester() },
            )
        }
        val stripBottom = stripBottomOnScreen()
        val content = composeRule.onNodeWithTag(DailyGoalTestTags.STOP_CONTENT).fetchSemanticsNode().boundsInRoot
        assertTrue("a página começa em ${content.top}, a faixa termina em $stripBottom", content.top >= stripBottom)
        // O título, mesmo rolando, nunca passa por baixo da faixa.
        val title =
            composeRule
                .onNodeWithTag(DailyGoalTestTags.STOP_TITLE)
                .performScrollTo()
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue(title.top >= stripBottom)
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_MORE).performScrollTo().assertIsDisplayed()
    }

    // Conta

    @Test
    fun accountShowsTheDailyGoalAtTheTopAndTheSheetAppliesTheChoiceAtOnce() {
        var goal by mutableStateOf(3)
        val chosen = mutableListOf<Int>()
        composeRule.setContent {
            MoonglishTheme {
                Surface {
                    AccountScreen(
                        dailyGoal = goal,
                        onDailyGoalChange = {
                            chosen += it
                            goal = it
                        },
                        analyticsEnabled = false,
                        onAnalyticsToggle = {},
                        onOpenPrivacyPolicy = {},
                    )
                }
            }
        }

        val row = composeRule.onNodeWithTag(AccountGoalTestTags.GOAL_ROW)
        row.assert(hasText(text(R.string.account_goal_title)) and hasText(plural(R.plurals.account_goal_value, 3, 3)))
        // Q8: Prática diária no topo, Privacidade e dados depois e, no fim, Ajuda e informações (telas da loja; o
        // aviso "chega em breve" saiu, P5 A).
        // Com o topo da Conta com rosto (componentes 04d), a tela rola: as posições são lidas todas depois da rolagem,
        // sem o corte da janela.
        val aboutTop =
            composeRule
                .onNodeWithTag(AccountTestTags.ABOUT)
                .performScrollTo()
                .getUnclippedBoundsInRoot()
                .top
        val rowTop = row.getUnclippedBoundsInRoot().top
        val privacyTop = composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).getUnclippedBoundsInRoot().top
        assertTrue(rowTop < privacyTop)
        assertTrue(privacyTop < aboutTop)

        row.performScrollTo().performClick()
        composeRule.onNodeWithTag(AccountGoalTestTags.GOAL_SHEET).assertExists()
        composeRule.onNode(hasText(text(R.string.account_goal_help))).assertExists()
        composeRule.onNodeWithTag(AccountGoalTestTags.option(3)).assertIsSelected()
        composeRule.onNodeWithTag(AccountGoalTestTags.option(1)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(1), chosen)
        assertTrue(composeRule.onAllNodes(hasTestTag(AccountGoalTestTags.GOAL_SHEET)).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(AccountGoalTestTags.GOAL_ROW).assert(hasText(plural(R.plurals.account_goal_value, 1, 1)))
    }
}
