package com.moonglish.app.feature.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * C4 da 05h: a palavra digitada na lacuna sobrevive à recriação da Activity (estado salvo), e recriar
 * na fase do resultado não repete a vibração nem a animação do Lumi. Uma resposta nova, ou a mesma
 * resposta numa visita nova à lição, reage de novo.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ExerciseRecreationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val restoration = StateRestorationTester(composeRule)
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val vibrations = mutableListOf<ReactionHaptic>()

    private fun inExercise(
        progress: ExerciseProgress,
        visitId: String = "visita-1",
    ) = LessonStageState(
        lessonId = detail.id,
        durationMs = 6_000,
        visitId = visitId,
        clipStatus = ClipStatus.Ready,
        inExercise = true,
        started = true,
        stage3Available = true,
        exercise = progress,
    )

    private fun gapAnswering() = ExerciseProgress(index = 1, total = 2, openCount = 2)

    private fun answered(
        correct: Boolean,
        index: Int = 0,
        openCount: Int = 1,
    ) = ExerciseProgress(
        index = index,
        total = 2,
        phase = ExercisePhase.FEEDBACK,
        selectedOptionId = "0197c9e0-5a00-7000-8000-000000000312",
        outcome = AnswerOutcome(correct = correct, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
        openCount = openCount,
    )

    private fun showPage(session: () -> LessonStageState) {
        restoration.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session(),
                    haptics = { vibrations += it },
                )
            }
        }
    }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(tag: String) = composeRule.waitUntil(timeoutMillis = 5_000) { exists(tag) }

    @Test
    fun theTypedWordSurvivesRecreatingTheActivity() {
        showPage { inExercise(gapAnswering()) }
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_GAP_FIELD).performTextInput("gonna")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_GAP_FIELD).assert(hasText("gonna"))
    }

    @Test
    fun recreatingDuringTheResultDoesNotVibrateOrPlayTheLumiAgain() {
        var session by mutableStateOf(inExercise(answered(correct = true)))
        showPage { session }
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertEquals(listOf(ReactionHaptic.CONFIRM), vibrations)

        restoration.emulateSavedInstanceStateRestore()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        assertEquals("não vibra de novo", listOf(ReactionHaptic.CONFIRM), vibrations)
        assertTrue("o Lumi parado na expressão", exists(MascotTestTags.still(MascotExpression.CELEBRATING)))
        assertFalse("sem tocar a animação de novo", exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))

        // A pausa do D1 acaba depois de recriar: nada se repete.
        session = inExercise(answered(correct = true).copy(phase = ExercisePhase.ANSWERED))
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionHaptic.CONFIRM), vibrations)

        // A resposta seguinte reage normalmente.
        session = inExercise(answered(correct = false, index = 1, openCount = 2))
        waitFor(MascotTestTags.animation(MascotExpression.ENCOURAGING))
        assertEquals(listOf(ReactionHaptic.CONFIRM, ReactionHaptic.REJECT), vibrations)
    }

    @Test
    fun theSameAnswerInANewVisitToTheLessonReactsAgain() {
        var session by mutableStateOf(inExercise(answered(correct = true), visitId = "visita-1"))
        showPage { session }
        composeRule.waitForIdle()
        assertEquals(1, vibrations.size)

        // Saiu e voltou: a lição recomeça (outra visita) e a primeira resposta tem o mesmo número.
        session = inExercise(ExerciseProgress(index = 0, total = 2, openCount = 1), visitId = "visita-2")
        composeRule.waitForIdle()
        session = inExercise(answered(correct = true), visitId = "visita-2")
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertEquals(2, vibrations.size)
    }
}
