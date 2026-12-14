package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DataStoreSwipeHintStore
import com.moonglish.app.data.progress.SwipeHintStore
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.DeviceSwipeHintCounter
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonHold
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SwipeHintCounter
import com.moonglish.app.feature.lesson.SwipeHintRules
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A dica de deslizar (identidade nova, 08b, R4.4, com o ajuste do dono): na Lição concluída (S-11) da 1ª e da 2ª
 * lição concluída no app (contadas no aparelho, também depois de fechar e abrir o app), o símbolo próprio de deslizar
 * com "Deslize para cima para a próxima lição", abaixo do botão "Próxima lição", sem cobrir o cartão nem o botão e
 * sem receber toque. Some quando o aluno começa a deslizar e não volta para aquela lição; da 3ª em diante não aparece;
 * depois do resultado de um exercício, nunca. A mão com a seta sobe; com Reduzir movimento ("Remover animações"),
 * fica parada. Com o leitor de tela, não aparece (o caminho é o botão).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SwipeHintTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val testDispatcher = StandardTestDispatcher()
    private val hintText: String get() = context.getString(R.string.lesson_done_swipe_hint)
    private val oldHintText: String get() = context.getString(R.string.done_swipe_hint)

    /** Outras lições, com outros exercícios. */
    private fun otherLesson(n: Int) =
        lessonDetail(
            id = "outra-licao-$n",
            exercises = listOf(CHOICE_EXERCISE.copy(id = "escolha-$n"), GAP_EXERCISE.copy(id = "lacuna-$n")),
        )

    // --- Quando a dica aparece (controlador da lição) ---

    /**
     * A lição inteira até a S-11 ("Ver resultado"). Depois do resultado de cada exercício, confere que a dica não está
     * lá; devolve a lição com a S-11 na tela.
     */
    private fun TestScope.completeALesson(
        hints: SwipeHintCounter,
        keyPrefix: String,
        detail: LessonDetail = lessonDetail(),
        screenReader: Boolean = false,
    ): ExerciseFlowHarness {
        val lesson = ExerciseFlowHarness(this, detail = detail, keyPrefix = keyPrefix, swipeHints = hints)
        lesson.startPlaying()
        if (screenReader) lesson.controller.setScreenReader(true)
        lesson.controller.follow()
        lesson.chooseCorrect()
        lesson.waitFeedback()
        assertFalse("depois do resultado do exercício, sem dica", lesson.progress.swipeHint)
        lesson.next()
        lesson.type("gonna")
        lesson.waitFeedback()
        assertFalse("depois do resultado do exercício, sem dica", lesson.progress.swipeHint)
        lesson.next()
        assertTrue("a S-11 na tela", lesson.state.result != null)
        return lesson
    }

    @Test
    fun theFirstAndSecondCompletedLessonsShowTheHintAndTheThirdDoesNot() =
        runTest {
            val hints = SwipeHintCounter.inMemory()
            val shown = (1..4).map { n -> completeALesson(hints, keyPrefix = "licao-$n", detail = otherLesson(n)).progress.showsSwipeHint }
            assertEquals("1ª e 2ª com a dica; 3ª e 4ª sem", listOf(true, true, false, false), shown)
        }

    @Test
    fun aRedoneLessonAlsoCountsAsACompletedLesson() =
        runTest {
            val hints = SwipeHintCounter.inMemory()
            assertTrue(completeALesson(hints, keyPrefix = "primeira").progress.showsSwipeHint)
            assertTrue("a mesma lição concluída de novo é a 2ª", completeALesson(hints, keyPrefix = "refeita").progress.showsSwipeHint)
            assertFalse(completeALesson(hints, keyPrefix = "de-novo").progress.showsSwipeHint)
        }

    @Test
    fun theExerciseResultNeverShowsTheHint() =
        runTest {
            // Com um erro e a volta do fim: nenhum resultado de exercício traz a dica, nem o aviso da repetição.
            val lesson = ExerciseFlowHarness(this)
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseWrong()
            lesson.waitFeedback()
            assertFalse(lesson.progress.showsSwipeHint)
            lesson.next()
            lesson.type("gonna")
            lesson.waitFeedback()
            assertFalse(lesson.progress.showsSwipeHint)
            lesson.next()
            assertEquals(ExercisePhase.REPEAT_INTRO, lesson.progress.phase)
            assertFalse(lesson.progress.showsSwipeHint)
            lesson.repeatExercise()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            assertFalse(lesson.progress.showsSwipeHint)
            lesson.next()
            assertTrue("só na S-11", lesson.progress.showsSwipeHint)
        }

    @Test
    fun slidingHidesTheHintAndItDoesNotComeBack() =
        runTest {
            val lesson = completeALesson(SwipeHintCounter.inMemory(), keyPrefix = "primeira")
            assertTrue(lesson.progress.showsSwipeHint)

            // O aluno começa a deslizar o feed: a dica sai.
            lesson.controller.setHold(LessonHold.FEED_DRAG, true)
            assertFalse(lesson.progress.showsSwipeHint)
            // Soltou e a mesma lição voltou ao lugar: a dica não volta para esta lição.
            lesson.controller.setHold(LessonHold.FEED_DRAG, false)
            lesson.advance(5_000)
            assertFalse(lesson.progress.showsSwipeHint)
            assertTrue("a S-11 continua", lesson.state.result != null)
        }

    @Test
    fun withTheScreenReaderTheHintDoesNotShowButTheLessonCounts() =
        runTest {
            val hints = SwipeHintCounter.inMemory()
            val first = completeALesson(hints, keyPrefix = "primeira", screenReader = true)
            assertFalse("o leitor de tela não usa o gesto: o caminho é \"Próxima lição\"", first.progress.showsSwipeHint)

            val second = completeALesson(hints, keyPrefix = "segunda", detail = otherLesson(2))
            assertTrue("a conclusão com o leitor contou: esta é a 2ª", second.progress.showsSwipeHint)
            // O leitor liga com a dica na tela: ela sai.
            second.controller.setScreenReader(true)
            assertFalse(second.progress.showsSwipeHint)

            assertFalse(
                "e a 3ª já não tem dica",
                completeALesson(hints, keyPrefix = "terceira", detail = otherLesson(3)).progress.showsSwipeHint,
            )
        }

    private fun hintStore(scope: CoroutineScope) =
        DataStoreSwipeHintStore(PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("swipe_hint.preferences_pb") })

    /** Uma "abertura do app": o contador lê o aparelho, [use] conclui lições e o app fecha depois de gravar. */
    private suspend fun TestScope.openTheApp(use: TestScope.(SwipeHintCounter) -> Unit) {
        val run = Job()
        val opened = CoroutineScope(backgroundScope.coroutineContext + run)
        val hints = DeviceSwipeHintCounter(hintStore(opened), opened)
        runCurrent()
        hints.loaded?.join()
        use(hints)
        runCurrent()
        hints.lastWrite?.join()
        run.cancelAndJoin()
    }

    @Test
    fun theCountSurvivesClosingAndOpeningTheAppAndTheHintDoesNotComeBack() =
        runTest(testDispatcher) {
            val shown = mutableListOf<Boolean>()
            (1..4).forEach { n ->
                openTheApp { hints ->
                    shown +=
                        completeALesson(hints, keyPrefix = "abertura-$n", detail = otherLesson(n)).progress.showsSwipeHint
                }
            }
            assertEquals("1ª e 2ª com a dica; fechar e abrir o app não a traz de volta", listOf(true, true, false, false), shown)
            assertEquals(SwipeHintRules.SHOWN_UP_TO + 1, hintStore(backgroundScope).read())
        }

    /** Um aparelho com [completed] lições guardadas, cuja leitura só termina quando o teste abre o [gate]. */
    private class SlowStore(
        private val completed: Int,
    ) : SwipeHintStore {
        val gate = CompletableDeferred<Unit>()

        override suspend fun read(): Int {
            gate.await()
            return completed
        }

        override suspend fun write(completed: Int) = Unit
    }

    @Test
    fun aCompletionBeforeTheLoadCountsOnTopOfTheStoredLessons() =
        runTest {
            // Uma lição já concluída no aparelho: a que termina antes da leitura é a 2ª e ganha a dica quando ela chega.
            val one = SlowStore(completed = 1)
            val second = completeALesson(DeviceSwipeHintCounter(one, backgroundScope), keyPrefix = "segunda")
            assertFalse("antes da leitura, nada", second.progress.showsSwipeHint)
            one.gate.complete(Unit)
            runCurrent()
            assertTrue(second.progress.showsSwipeHint)

            // Duas já concluídas: a que termina antes da leitura é a 3ª e fica sem a dica.
            val two = SlowStore(completed = 2)
            val third = completeALesson(DeviceSwipeHintCounter(two, backgroundScope), keyPrefix = "terceira")
            two.gate.complete(Unit)
            runCurrent()
            assertFalse(third.progress.showsSwipeHint)
        }

    // --- Como a dica aparece (S-11) ---

    private fun showS11(
        swipeHint: Boolean,
        fontScale: Float = 1f,
        goal: DailyGoalOutcome? = null,
        onNextLesson: (() -> Unit)? = {},
        reducedMotion: Boolean? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = false) {
                    if (reducedMotion == null) {
                        LessonCompletedLayout(
                            result = LessonResult(correctCount = 1, total = 2),
                            delivery = null,
                            reduction = null,
                            onNextLesson = onNextLesson,
                            completedBadge = false,
                            goal = goal,
                            swipeHint = swipeHint,
                            celebrate = false,
                        )
                    } else {
                        LessonCompletedLayout(
                            result = LessonResult(correctCount = 1, total = 2),
                            delivery = null,
                            reduction = null,
                            onNextLesson = onNextLesson,
                            completedBadge = false,
                            goal = goal,
                            swipeHint = swipeHint,
                            celebrate = false,
                            reducedMotion = reducedMotion,
                        )
                    }
                }
            }
        }
    }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun textShown(text: String): Boolean =
        composeRule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun Rect.overlaps(other: Rect): Boolean = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    private fun Rect.inside(other: Rect): Boolean =
        left >= other.left - 1 && top >= other.top - 1 && right <= other.right + 1 && bottom <= other.bottom + 1

    @Test
    fun theS11ShowsTheSymbolAndTheTextBelowTheButtonWithoutCoveringTheCardOrTheButton() {
        var next = 0
        showS11(swipeHint = true, onNextLesson = { next++ })
        composeRule.mainClock.advanceTimeBy(SwipeHintMotion.TOTAL_MILLIS + 500L)
        composeRule.waitForIdle()

        assertTrue(textShown(hintText))
        assertFalse("no lugar de \"Ou deslize para cima.\", sem as duas", textShown(oldHintText))
        assertTrue("o símbolo próprio de deslizar", exists(SwipeHintTestTags.SYMBOL))
        val hint = bounds(SwipeHintTestTags.HINT)
        assertTrue("o símbolo dentro da dica", bounds(SwipeHintTestTags.SYMBOL).inside(hint))
        val button = bounds(LessonCompletedTestTags.NEXT)
        assertFalse("não cobre \"Próxima lição\": $hint, botão $button", hint.overlaps(button))
        assertTrue("fica abaixo do botão", hint.top >= button.bottom - 1)
        val card =
            listOf(
                LessonCompletedTestTags.TITLE,
                LessonCelebrationTestTags.LUMI_SLOT,
                LessonCelebrationTestTags.STAT_XP,
                LessonCelebrationTestTags.STAT_CORRECT,
                LessonCelebrationTestTags.STAT_TIME,
            )
        card.filter(::exists).forEach { tag ->
            assertFalse("não cobre $tag", hint.overlaps(bounds(tag)))
        }
        // Não recebe toque nem foco: é só para ver. O botão continua funcionando.
        composeRule
            .onNodeWithTag(SwipeHintTestTags.HINT, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performClick()
        assertEquals(1, next)
    }

    @Test
    fun whileTheHandMovesItNeverCoversTheButton() {
        composeRule.mainClock.autoAdvance = false
        showS11(swipeHint = true)
        composeRule.mainClock.advanceTimeByFrame()
        var elapsed = 0L
        while (elapsed < SwipeHintMotion.TOTAL_MILLIS) {
            composeRule.mainClock.advanceTimeBy(50)
            elapsed += 50
            val symbol = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val button = composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("aos $elapsed ms, a mão abaixo do botão: $symbol, botão $button", symbol.top >= button.bottom)
        }
    }

    @Test
    fun withoutTheHintTheS11KeepsTheOldLine() {
        showS11(swipeHint = false)
        composeRule.waitForIdle()
        assertFalse(exists(SwipeHintTestTags.HINT))
        assertFalse(textShown(hintText))
        assertTrue(textShown(oldHintText))
    }

    @Test
    fun whenTheHintLeavesItsPlaceStaysEmpty() {
        var swipeHint by mutableStateOf(true)
        composeRule.setContent {
            MoonglishTheme {
                LessonCompletedLayout(
                    result = LessonResult(correctCount = 1, total = 2),
                    delivery = null,
                    reduction = null,
                    onNextLesson = {},
                    completedBadge = false,
                    swipeHint = swipeHint,
                    celebrate = false,
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(textShown(hintText))
        // O feed começou a deslizar: a dica sai e não volta, nem troca pela linha antiga.
        swipeHint = false
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertFalse(textShown(hintText))
        assertFalse(textShown(oldHintText))
    }

    @Test
    fun onTheLessonThatMeetsTheGoalThereIsNoHint() {
        // Ali, deslizar leva à página da meta, não à próxima lição.
        showS11(swipeHint = true, goal = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true))
        composeRule.waitForIdle()
        assertFalse(exists(SwipeHintTestTags.HINT))
    }

    @Test
    fun withoutANextLessonThereIsNoHint() {
        showS11(swipeHint = true, onNextLesson = null)
        composeRule.waitForIdle()
        assertFalse(exists(SwipeHintTestTags.HINT))
    }

    @Test
    fun withLargeFontTheHintStaysBelowTheButton() {
        showS11(swipeHint = true, fontScale = 2f)
        composeRule.mainClock.advanceTimeBy(SwipeHintMotion.TOTAL_MILLIS + 500L)
        composeRule.waitForIdle()
        assertTrue(textShown(hintText))
        val hint = bounds(SwipeHintTestTags.HINT)
        val button = bounds(LessonCompletedTestTags.NEXT)
        assertFalse(hint.overlaps(button))
        assertTrue(hint.top >= button.bottom - 1)
    }

    @Test
    fun theExerciseResultOnThePageHasNoHint() {
        // Mesmo com a marcação, o resultado de um exercício não mostra a dica: ela é só da S-11.
        val detail = lessonDetail()
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session =
                        LessonStageState(
                            lessonId = detail.id,
                            durationMs = 6_000,
                            clipStatus = ClipStatus.Ready,
                            inExercise = true,
                            started = true,
                            stage3Available = true,
                            exercise =
                                ExerciseProgress(
                                    index = 0,
                                    total = 2,
                                    phase = ExercisePhase.ANSWERED,
                                    outcome =
                                        AnswerOutcome(
                                            correct = true,
                                            expectedAnswer = "Ele vai pegar um café.",
                                            gradedBy = GradedBy.SERVER,
                                        ),
                                    outcomeXp = 10,
                                    openCount = 1,
                                    swipeHint = true,
                                ),
                        ),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertTrue(exists(LessonTestTags.EXERCISE_FEEDBACK))
        assertFalse(exists(SwipeHintTestTags.HINT))
        assertFalse(textShown(hintText))
    }

    /** Onde o símbolo está a cada instante pedido (ms desde que a S-11 abriu), com o movimento do sistema. */
    private fun symbolPositions(vararg atMillis: Long): List<DpRect> {
        composeRule.mainClock.autoAdvance = false
        showS11(swipeHint = true)
        composeRule.mainClock.advanceTimeByFrame()
        var elapsed = 0L
        return atMillis.map { at ->
            composeRule.mainClock.advanceTimeBy(at - elapsed)
            elapsed = at
            composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        }
    }

    @Test
    fun theHandWithTheArrowRisesAndRestsInPlace() {
        val rise = SwipeHintMotion.RISE_MILLIS.toLong()
        val leaving = (SwipeHintMotion.RISE_MILLIS + SwipeHintMotion.HOLD_MILLIS + SwipeHintMotion.LEAVE_MILLIS / 2).toLong()
        val end = SwipeHintMotion.TOTAL_MILLIS + 500L
        val (start, holding, goingUp, rest) = symbolPositions(16, rise + 50, leaving, end)
        assertTrue("começa abaixo do lugar: $start, lugar $rest", start.top > rest.top + 2.dp)
        assertEquals("sobe até o lugar e fica", rest.top.value, holding.top.value, 0.5f)
        assertTrue("sai subindo: $goingUp", goingUp.top < rest.top - 1.dp)
        assertEquals("sem mexer para o lado", rest.left, start.left)
    }

    @Test
    fun withReducedMotionTheHintStaysStill() {
        // "Remover animações" do sistema: a S-11 lê sozinha e a dica aparece parada.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val positions = symbolPositions(16, 200, 500, 800, SwipeHintMotion.TOTAL_MILLIS + 500L)
        positions.forEach { assertEquals("parada no lugar desde o primeiro quadro", positions.last(), it) }
        assertTrue(textShown(hintText))
    }

    @Test
    fun withReducedMotionFromTheS11ParameterTheHintAlsoStaysStill() {
        composeRule.mainClock.autoAdvance = false
        showS11(swipeHint = true, reducedMotion = true)
        composeRule.mainClock.advanceTimeByFrame()
        val first = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(SwipeHintMotion.RISE_MILLIS / 2L)
        val middle = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(first, middle)
    }
}
