package com.moonglish.app.feature.today

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExerciseNextAction
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 05g (pedido do dono): o botão principal do painel do exercício ("Conferir resposta", "Próximo exercício",
 * "Ver resultado") tem em cima o mesmo espaço das laterais (`space.lg`, 24 dp), medido da borda de baixo da
 * parte que rola até o botão: sem ele, o conteúdo rolado encostava no botão e ele parecia cortado.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PanelPrimaryButtonSpacingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    private fun showPanel(progress: ExerciseProgress) {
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
                            inExercise = true,
                            started = true,
                            stage3Available = true,
                            exercise = progress,
                        ),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun dp(px: Float): Dp = with(composeRule.density) { px.toDp() }

    /** Em cima do botão, o mesmo espaço da lateral: 24 dp, nos dois. */
    private fun assertSpacingAbove(button: String) {
        val scroll = bounds(LessonTestTags.EXERCISE_SCROLL)
        val panel = bounds(LessonTestTags.EXERCISE)
        val face = bounds(button)
        val side = dp(face.left - panel.left)
        val above = dp(face.top - scroll.bottom)
        assertEquals("lateral", MoonglishSpacing.lg.value, side.value, 1f)
        assertEquals("em cima, igual à lateral", side.value, above.value, 1f)
    }

    @Test
    fun checkAnswerHasTheSideSpacingAbove() {
        showPanel(ExerciseProgress(index = 0, total = 2, selectedOptionId = "0197c9e0-5a00-7000-8000-000000000312", openCount = 1))
        assertSpacingAbove(LessonTestTags.EXERCISE_CHECK)
    }

    @Test
    fun nextExerciseAndSeeResultHaveTheSameSpacing() {
        val answered =
            ExerciseProgress(
                index = 0,
                total = 2,
                phase = ExercisePhase.ANSWERED,
                outcome = AnswerOutcome(correct = true, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
                openCount = 1,
            )
        assertEquals(ExerciseNextAction.NEXT, answered.nextAction)
        showPanel(answered)
        assertSpacingAbove(LessonTestTags.EXERCISE_CONTINUE)
    }

    @Test
    fun seeResultHasTheSameSpacing() {
        val last =
            ExerciseProgress(
                index = 1,
                total = 2,
                phase = ExercisePhase.ANSWERED,
                outcome = AnswerOutcome(correct = true, expectedAnswer = "gonna", gradedBy = GradedBy.SERVER),
                openCount = 2,
            )
        assertEquals(ExerciseNextAction.FINISH, last.nextAction)
        showPanel(last)
        assertSpacingAbove(LessonTestTags.EXERCISE_CONTINUE)
    }
}
