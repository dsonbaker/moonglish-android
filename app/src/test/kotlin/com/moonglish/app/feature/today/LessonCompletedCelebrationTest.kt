package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * S-11 da identidade nova (ticket 05d, prévia 2): a órbita em tela cheia abre a tela e o resultado entra no
 * tempo da ficha; a lição sem nenhum erro mostra a Superlua e "Lição perfeita"; a primeira lição do app,
 * "Primeira lição concluída"; os cartões XP, Acertos e Tempo contam até o valor e são lidos com o valor
 * final; um toque pula para o quadro final; com "Remover animações" ou falha ao carregar, o quadro final
 * parado. O tempo da lição é medido no aparelho, do primeiro exercício à conclusão.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonCompletedCelebrationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun shown(tag: String): String =
        composeRule
            .onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[StatShownValue]

    private fun showS11(
        result: LessonResult,
        firstLesson: Boolean = false,
        reducedMotion: Boolean = false,
        orbitSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_licao_concluida_orbita),
        onNext: () -> Unit = {},
    ) {
        // Os arquivos já lidos (como o PreloadMascotAnimations faz no app): a montagem começa no primeiro quadro.
        listOf(R.raw.celebration_licao_concluida_orbita, R.raw.lumi_superlua, R.raw.lumi_comemorando).forEach {
            LottieCompositionFactory.fromRawResSync(context, it)
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonCompletedLayout(
                    result = result,
                    delivery = null,
                    reduction = null,
                    onNextLesson = onNext,
                    completedBadge = false,
                    xpEarned = 20,
                    firstLesson = firstLesson,
                    lessonTimeMillis = 84_000,
                    reducedMotion = reducedMotion,
                    orbitSpec = orbitSpec,
                )
            }
        }
    }

    /** Espera a órbita carregar e começar, com o relógio parado. */
    private fun startOrbit() {
        repeat(STARTING_FRAMES) {
            if (exists(LessonCelebrationTestTags.ORBIT)) return
            composeRule.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper()
        }
        assertTrue("a órbita começa", exists(LessonCelebrationTestTags.ORBIT))
    }

    /** Sem o relógio andando sozinho, espera o fim da montagem como o app. */
    private fun settle() {
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    @Test
    fun theVariantComesFromTheResultAndTheFirstLesson() {
        assertEquals(CompletionVariant.PERFECT, CompletionVariant.of(LessonResult(correctCount = 8, total = 8), firstLesson = false))
        assertEquals(CompletionVariant.FIRST, CompletionVariant.of(LessonResult(correctCount = 7, total = 8), firstLesson = true))
        assertEquals(CompletionVariant.COMMON, CompletionVariant.of(LessonResult(correctCount = 7, total = 8), firstLesson = false))
        assertEquals("primeira e sem erro", CompletionVariant.FIRST_PERFECT, CompletionVariant.of(LessonResult(2, 2), firstLesson = true))
        assertEquals(R.string.done_title_first, CompletionVariant.FIRST_PERFECT.title)
        assertTrue(CompletionVariant.FIRST_PERFECT.supermoon)
        assertTrue(CompletionVariant.PERFECT.supermoon)
        assertFalse(CompletionVariant.FIRST.supermoon)
        assertEquals(CompletionVariant.COMMON, CompletionVariant.of(LessonResult(0, 0), firstLesson = false))
        assertEquals(R.string.done_title_perfect, CompletionVariant.PERFECT.title)
        assertEquals(R.string.done_title_first, CompletionVariant.FIRST.title)
        assertEquals(R.string.done_title, CompletionVariant.COMMON.title)
    }

    @Test
    fun theTimelineEndsWithinThreeSecondsAndTheCardsCountUpToTheValue() {
        assertEquals(2_400L, CompletionTimeline.end(perfect = false))
        assertEquals(2_950L, CompletionTimeline.end(perfect = true))
        assertEquals(listOf(1_250L, 1_350L, 1_450L), (0..2).map { CompletionTimeline.cardEnterStart(false, it) })
        assertEquals(listOf(1_850L, 1_950L, 2_050L), (0..2).map { CompletionTimeline.cardCountStart(true, it) })
        assertEquals(0, CompletionTimeline.counted(84, elapsed = 1_300, start = 1_300))
        val middle = CompletionTimeline.counted(84, elapsed = 1_600, start = 1_300)
        assertTrue("no meio, entre 0 e o valor: $middle", middle in 1 until 84)
        assertEquals(84, CompletionTimeline.counted(84, elapsed = 2_200, start = 1_300))
    }

    @Test
    fun aLessonWithoutErrorsShowsTheSupermoonAndLessonPerfect() {
        showS11(LessonResult(correctCount = 2, total = 2))
        startOrbit()
        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assert(hasText(text(R.string.done_title_perfect)))

        // A Superlua toca de 1100 a 2500 ms, por cima do cartão, decorativa.
        composeRule.mainClock.advanceTimeBy(1_500)
        assertTrue(exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        composeRule
            .onNodeWithTag(LessonCelebrationTestTags.SUPERMOON_ANIMATION, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        assertFalse("o comemorando não aparece", exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))

        composeRule.mainClock.advanceTimeBy(1_600)
        assertFalse(exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        assertTrue("parada no desenho da Superlua", exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
    }

    @Test
    fun theFirstLessonOfTheAppHasItsOwnTitle() {
        showS11(LessonResult(correctCount = 1, total = 2), firstLesson = true)
        settle()
        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assert(hasText(text(R.string.done_title_first)))
        assertFalse(exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(MascotTestTags.animation(MascotExpression.CELEBRATING)) }
    }

    @Test
    fun theFirstLessonWithoutErrorsKeepsItsTitleWithTheSupermoon() {
        showS11(LessonResult(correctCount = 2, total = 2), firstLesson = true)
        startOrbit()
        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasText(text(R.string.done_title_first)))
        composeRule.mainClock.advanceTimeBy(1_500)
        assertTrue("a Superlua toca", exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        composeRule.mainClock.advanceTimeBy(1_600)
        assertTrue(exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
        assertFalse(exists(MascotTestTags.still(MascotExpression.CELEBRATING)))
    }

    @Test
    fun theResultFillsTheScreenOnSurfaceWithTheBigLumi() {
        showS11(LessonResult(correctCount = 1, total = 2))
        settle()
        val page = composeRule.onRoot().getUnclippedBoundsInRoot()
        val result = composeRule.onNodeWithTag(LessonCompletedTestTags.SCRIM).getUnclippedBoundsInRoot()
        assertEquals("o fundo cobre a tela inteira", page, result)
        val lumi = composeRule.onNodeWithTag(LessonCelebrationTestTags.LUMI_SLOT, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("o Lumi grande, como na prévia 2: $lumi", lumi.right - lumi.left >= MoonglishSize.touchMin * 3)
        val title = composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).getUnclippedBoundsInRoot()
        assertTrue("o título acima do Lumi", title.bottom <= lumi.top)
    }

    @Test
    fun aCommonLessonKeepsLessonCompleted() {
        showS11(LessonResult(correctCount = 1, total = 2))
        settle()
        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasText(text(R.string.done_title)))
    }

    @Test
    fun theOrbitOpensTheScreenAndTheCardsCountUpToXpCorrectAndTime() {
        showS11(LessonResult(correctCount = 1, total = 2))
        startOrbit()
        composeRule
            .onNodeWithTag(LessonCelebrationTestTags.ORBIT, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        assertEquals("antes de entrar, no zero", "+0", shown(LessonCelebrationTestTags.STAT_XP))

        // Contando (o último cartão conta de 1500 a 2400 ms).
        composeRule.mainClock.advanceTimeBy(1_750)
        val counting = shown(LessonCelebrationTestTags.STAT_TIME)
        assertNotEquals("0:00", counting)
        assertNotEquals("1:24", counting)

        composeRule.mainClock.advanceTimeBy(1_000)
        assertFalse("a órbita acabou", exists(LessonCelebrationTestTags.ORBIT))
        assertEquals("+20", shown(LessonCelebrationTestTags.STAT_XP))
        assertEquals(text(R.string.done_stat_correct_value, 1, 2), shown(LessonCelebrationTestTags.STAT_CORRECT))
        assertEquals("1:24", shown(LessonCelebrationTestTags.STAT_TIME))

        // O leitor de tela lê, na descrição do título, ele e os valores finais dos cartões, sem palavra de velocidade.
        val title =
            composeRule
                .onNodeWithTag(LessonCompletedTestTags.TITLE)
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .single()
        assertEquals(
            listOf(text(R.string.done_title), text(R.string.done_xp, 20), text(R.string.done_score, 1, 2), "Tempo: 1 minuto e 24 segundos")
                .joinToString(", "),
            title,
        )
        // Os cartões em si não são lidos de novo.
        listOf(LessonCelebrationTestTags.STAT_XP, LessonCelebrationTestTags.STAT_CORRECT, LessonCelebrationTestTags.STAT_TIME).forEach {
            composeRule
                .onNodeWithTag(it, useUnmergedTree = true)
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        }
    }

    @Test
    fun aTapSkipsToTheFinalFrameAndTheButtonStillWorks() {
        var next = 0
        showS11(LessonResult(correctCount = 2, total = 2), onNext = { next++ })
        startOrbit()
        composeRule.mainClock.advanceTimeBy(300)
        assertTrue(exists(LessonCelebrationTestTags.ORBIT))

        composeRule.onRoot().performTouchInput { click(center) }
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse("a órbita pula para o fim", exists(LessonCelebrationTestTags.ORBIT))
        assertFalse(exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        assertTrue(exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
        assertEquals("+20", shown(LessonCelebrationTestTags.STAT_XP))
        assertEquals("1:24", shown(LessonCelebrationTestTags.STAT_TIME))

        // Nada bloqueia o toque: o botão responde, inclusive no toque que pula.
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performClick()
        assertEquals(1, next)
    }

    @Test
    fun withRemoveAnimationsTheFinalFrameAppearsWithoutTheOrbit() {
        showS11(LessonResult(correctCount = 2, total = 2), reducedMotion = true)
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse(exists(LessonCelebrationTestTags.ORBIT))
        assertFalse(exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        assertTrue(exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
        assertEquals("os números já no valor final", "1:24", shown(LessonCelebrationTestTags.STAT_TIME))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(exists(LessonCelebrationTestTags.ORBIT))
    }

    @Test
    fun whenTheOrbitFailsToLoadTheResultAppearsInTheFinalFrame() {
        showS11(LessonResult(correctCount = 1, total = 2), orbitSpec = LottieCompositionSpec.JsonString("{ isto não é uma animação"))
        settle()
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(MascotTestTags.still(MascotExpression.CELEBRATING)) }
        assertFalse(exists(LessonCelebrationTestTags.ORBIT))
        assertFalse("sem tocar o comemorando", exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))
        assertEquals("+20", shown(LessonCelebrationTestTags.STAT_XP))
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).assertExists()
    }

    @Test
    fun theFirstLessonIsKnownFromTheFeedAtTheStartOfTheVisit() {
        val fresh = listOf(TodayLesson("a", "Obra", "A2", completed = false), TodayLesson("b", "Obra", "A2", completed = false))
        assertTrue(fresh.noneCompleted())
        assertFalse(fresh.mapIndexed { i, it -> it.copy(completed = i == 1) }.noneCompleted())

        // A lição terminada já aparece concluída na lista, mas a visita começou sem nenhuma: primeira lição.
        val detail = lessonDetail()
        val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = true)
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session =
                        LessonStageState(
                            lessonId = detail.id,
                            durationMs = 6_000,
                            clipStatus = ClipStatus.Ready,
                            started = true,
                            stage3Available = true,
                            visitId = "visita-1",
                            exercise =
                                ExerciseProgress(
                                    index = 1,
                                    total = 2,
                                    phase = ExercisePhase.FINISHED,
                                    result = LessonResult(correctCount = 1, total = 2),
                                    lessonTimeMillis = 84_000,
                                ),
                        ),
                    noLessonCompletedYet = true,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasText(text(R.string.done_title_first)))
        assertEquals("1:24", shown(LessonCelebrationTestTags.STAT_TIME))
    }

    @Test
    fun theLessonTimeIsMeasuredOnTheDeviceFromTheFirstExerciseToTheEnd() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            lesson.startPlaying()
            lesson.controller.follow()
            val started = testScheduler.currentTime
            lesson.advance(30_000)
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("gonna")
            lesson.waitFeedback()
            lesson.next()

            assertEquals(LessonResult(correctCount = 2, total = 2), lesson.state.result)
            val measured = requireNotNull(lesson.progress.lessonTimeMillis)
            assertEquals("do primeiro exercício à conclusão", testScheduler.currentTime - started, measured)
            assertTrue(measured >= 30_000L)
            assertTrue("não vai para nenhum evento", lesson.events.events.none { (_, props) -> props.values.contains(measured) })
        }

    private companion object {
        const val STARTING_FRAMES = 10
    }
}
