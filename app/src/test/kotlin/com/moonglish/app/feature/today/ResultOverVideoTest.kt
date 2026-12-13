package com.moonglish.app.feature.today

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 05g (pedido do dono, R3): depois de conferir, o resultado (a faixa com o XP e o Lumi comemorando, ou a
 * faixa de erro e o Lumi encorajando) aparece por cima da área do vídeo parado, não no painel de baixo,
 * entre as colunas de controles (sem cobrir Tocar e Repetir) e abaixo da barra de status; o Lumi fica maior
 * que no painel (72 dp; 48 com fonte grande). O painel fica com a resposta e o botão, e a explicação do
 * erro continua embaixo.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ResultOverVideoTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun answered(correct: Boolean) =
        ExerciseProgress(
            index = 0,
            total = 2,
            phase = ExercisePhase.FEEDBACK,
            outcome = AnswerOutcome(correct = correct, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
            outcomeXp = if (correct) 10 else 0,
            openCount = 1,
        )

    private fun showPage(
        progress: ExerciseProgress,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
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
                                inExercise = true,
                                started = true,
                                stage3Available = true,
                                exercise = progress,
                            ),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun Rect.inside(other: Rect): Boolean =
        left >= other.left - 1 && top >= other.top - 1 && right <= other.right + 1 && bottom <= other.bottom + 1

    private fun Rect.overlaps(other: Rect): Boolean = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    private fun waitForLumi(expression: MascotExpression) =
        composeRule.waitUntil(timeoutMillis = 5_000) {
            exists(MascotTestTags.animation(expression)) || exists(MascotTestTags.still(expression))
        }

    private fun assertOverTheVideo(expression: MascotExpression) {
        waitForLumi(expression)
        val mascot = mascotTag(expression)
        val result = bounds(LessonTestTags.EXERCISE_FEEDBACK)
        val area = bounds(LessonTestTags.EXERCISE_RESULT_AREA)
        val panel = bounds(LessonTestTags.EXERCISE)
        assertTrue("o resultado dentro da área do vídeo: $result em $area", result.inside(area))
        assertTrue("e acima do painel: $result, painel $panel", result.bottom <= panel.top + 1)
        assertFalse("o painel não tem o resultado", result.overlaps(panel))
        listOf(LessonTestTags.PLAY, LessonTestTags.REPEAT).forEach { control ->
            assertFalse("não cobre $control", result.overlaps(bounds(control)))
        }
        // O Lumi da faixa, maior que no painel: 72 dp.
        val lumi = bounds(mascot)
        assertTrue("o Lumi inteiro dentro da faixa", lumi.inside(result))
        with(composeRule.density) { assertTrue("Lumi de 72 dp: ${lumi.width.toDp()}", lumi.width.toDp() >= 72.dp - 1.dp) }
    }

    @Test
    fun aCorrectAnswerShowsTheBandWithXpAndTheCelebratingLumiOverTheVideo() {
        showPage(answered(correct = true))
        assertTrue(exists(LessonTestTags.EXERCISE_XP))
        assertTrue("o XP dentro do resultado", bounds(LessonTestTags.EXERCISE_XP).inside(bounds(LessonTestTags.EXERCISE_FEEDBACK)))
        assertOverTheVideo(MascotExpression.CELEBRATING)
    }

    @Test
    fun aWrongAnswerShowsTheBandAndTheEncouragingLumiOverTheVideo() {
        showPage(answered(correct = false))
        assertOverTheVideo(MascotExpression.ENCOURAGING)
    }

    @Test
    fun thePanelKeepsTheAnswerAndTheButton() {
        showPage(answered(correct = true).copy(phase = ExercisePhase.ANSWERED))
        val panel = bounds(LessonTestTags.EXERCISE)
        assertTrue("a resposta no painel", bounds(LessonTestTags.exerciseOption(0)).inside(panel))
        assertTrue("o botão no painel", bounds(LessonTestTags.EXERCISE_CONTINUE).inside(panel))
    }

    @Test
    fun withLargeFontTheLumiIsSmallerAndNotCut() {
        showPage(answered(correct = true), fontScale = 2f)
        waitForLumi(MascotExpression.CELEBRATING)
        val result = bounds(LessonTestTags.EXERCISE_FEEDBACK)
        val lumi = bounds(mascotTag(MascotExpression.CELEBRATING))
        assertTrue("dentro da faixa, sem corte", lumi.inside(result))
        with(composeRule.density) { assertTrue(lumi.width.toDp() <= MoonglishSize.touchMin + MoonglishSpacing.xs) }
        assertTrue("ainda sobre o vídeo", result.inside(bounds(LessonTestTags.EXERCISE_RESULT_AREA)))
    }

    @Test
    fun theErrorExplanationStaysBelowInThePanel() {
        val screen = ExplanationHarness(scope, afterAdvance = { composeRule.waitForIdle() })
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.answerChoiceWrong()
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(ExplanationTestTags.MASCOT_SLOT) }

        val explanation = bounds(ExplanationTestTags.MASCOT_SLOT)
        val area = bounds(LessonTestTags.EXERCISE_RESULT_AREA)
        assertFalse("o Lumi pensando não vai para a área do vídeo", explanation.overlaps(area))
        assertTrue("fica embaixo", explanation.top >= area.bottom - 1)
    }

    /** O Lumi que está na tela: a animação ou, já no fim (Activity recriada), o quadro parado. */
    private fun mascotTag(expression: MascotExpression): String =
        if (exists(MascotTestTags.animation(expression))) MascotTestTags.animation(expression) else MascotTestTags.still(expression)
}
