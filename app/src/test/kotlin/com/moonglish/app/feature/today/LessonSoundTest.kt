package com.moonglish.app.feature.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * C2 da 04b: o som de acerto toca uma vez com o Lumi comemorando e a vibração; o erro não toca som (fica a
 * vibração, D-16); a S-11 toca o som de conclusão uma vez com a comemoração; recriar a Activity no
 * resultado ou na S-11 não repete. Uma visita nova à lição toca de novo. Os sons são um falso injetado.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonSoundTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val restoration = StateRestorationTester(composeRule)
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val played = mutableListOf<ReactionSound>()
    private val vibrations = mutableListOf<ReactionHaptic>()

    private fun stage(
        progress: ExerciseProgress,
        inExercise: Boolean = true,
        visitId: String = "visita-1",
    ) = LessonStageState(
        lessonId = detail.id,
        durationMs = 6_000,
        visitId = visitId,
        clipStatus = ClipStatus.Ready,
        inExercise = inExercise,
        started = true,
        stage3Available = true,
        exercise = progress,
    )

    private fun answered(
        correct: Boolean,
        index: Int = 0,
        openCount: Int = 1,
        phase: ExercisePhase = ExercisePhase.FEEDBACK,
    ) = stage(
        ExerciseProgress(
            index = index,
            total = 2,
            phase = phase,
            selectedOptionId = "0197c9e0-5a00-7000-8000-000000000312",
            outcome = AnswerOutcome(correct = correct, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
            openCount = openCount,
        ),
    )

    /** Depois de "Ver resultado": o painel saiu e a S-11 está sobre a página. */
    private fun completed(visitId: String = "visita-1") =
        stage(
            ExerciseProgress(
                index = 1,
                total = 2,
                phase = ExercisePhase.FINISHED,
                openCount = 2,
                result = LessonResult(correctCount = 1, total = 2),
            ),
            inExercise = false,
            visitId = visitId,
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
                    sounds = { played += it },
                )
            }
        }
    }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(tag: String) = composeRule.waitUntil(timeoutMillis = 5_000) { exists(tag) }

    private fun settle(ms: Long = 1_000) {
        composeRule.mainClock.advanceTimeBy(ms)
        composeRule.waitForIdle()
    }

    @Test
    fun theReactionSoundIsTheCorrectSoundOnlyForTheCelebratingLumi() {
        assertEquals(ReactionSound.CORRECT, MascotReaction(MascotExpression.CELEBRATING, ReactionHaptic.CONFIRM).sound)
        assertNull("nenhum som no erro", MascotReaction(MascotExpression.ENCOURAGING, ReactionHaptic.REJECT).sound)
    }

    @Test
    fun aCorrectAnswerPlaysTheCorrectSoundOnceWithTheCelebratingLumiAndTheVibration() {
        var session by mutableStateOf(answered(correct = true))
        showPage { session }
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))

        assertEquals(listOf(ReactionSound.CORRECT), played)
        assertEquals(listOf(ReactionHaptic.CONFIRM), vibrations)

        // A pausa do D1 acaba e o resultado continua na tela: o som não se repete.
        settle()
        session = answered(correct = true, phase = ExercisePhase.ANSWERED)
        settle()
        assertEquals(listOf(ReactionSound.CORRECT), played)
    }

    @Test
    fun aWrongAnswerPlaysNoSoundButKeepsTheEncouragingLumiAndTheVibration() {
        var session by mutableStateOf(answered(correct = false))
        showPage { session }
        waitFor(MascotTestTags.animation(MascotExpression.ENCOURAGING))
        settle()

        assertEquals("sem som no erro", emptyList<ReactionSound>(), played)
        assertEquals(listOf(ReactionHaptic.REJECT), vibrations)

        // A repetição certa do mesmo exercício (outro exercício aberto) toca o som de acerto.
        session = answered(correct = true, openCount = 2)
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertEquals(listOf(ReactionSound.CORRECT), played)
    }

    @Test
    fun theS11PlaysTheCompletionSoundOnceWithTheCelebration() {
        var session by mutableStateOf(answered(correct = true, index = 1, openCount = 2))
        showPage { session }
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertEquals(listOf(ReactionSound.CORRECT), played)

        session = completed()
        waitFor(LessonCompletedTestTags.CARD)
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionSound.CORRECT, ReactionSound.LESSON_COMPLETED), played)

        // A comemoração inteira (3 s) e mais recomposições: uma vez só.
        settle(3_000)
        session = completed().copy(positionMs = 1_000)
        settle()
        assertEquals(listOf(ReactionSound.CORRECT, ReactionSound.LESSON_COMPLETED), played)
    }

    @Test
    fun recreatingTheActivityDuringTheResultDoesNotPlayTheCorrectSoundAgain() {
        showPage { answered(correct = true) }
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertEquals(listOf(ReactionSound.CORRECT), played)

        restoration.emulateSavedInstanceStateRestore()
        settle()

        assertEquals("não toca de novo", listOf(ReactionSound.CORRECT), played)
        assertEquals(listOf(ReactionHaptic.CONFIRM), vibrations)
    }

    @Test
    fun recreatingTheActivityOnTheS11DoesNotPlayTheCompletionSoundAgain() {
        showPage { completed() }
        waitFor(LessonCompletedTestTags.CARD)
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionSound.LESSON_COMPLETED), played)

        restoration.emulateSavedInstanceStateRestore()
        waitFor(LessonCompletedTestTags.CARD)
        settle()

        assertEquals("não toca de novo", listOf(ReactionSound.LESSON_COMPLETED), played)
    }

    @Test
    fun finishingTheLessonInANewVisitPlaysTheCompletionSoundAgain() {
        var session by mutableStateOf(completed(visitId = "visita-1"))
        showPage { session }
        waitFor(LessonCompletedTestTags.CARD)
        composeRule.waitForIdle()

        // Saiu e voltou: a lição recomeçou (outra visita) e terminou de novo.
        session = completed(visitId = "visita-2")
        settle()

        assertEquals(listOf(ReactionSound.LESSON_COMPLETED, ReactionSound.LESSON_COMPLETED), played)
    }
}
