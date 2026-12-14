package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.CorrectInARow
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.shownInARow
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Seguidas" da Lição (identidade nova, ticket 05b; spec, parte C, item 1, ligadas a acertos reais): conta
 * os acertos de primeira em sequência, aparece no topo do painel a partir do 3º ("3 seguidas"), some e
 * zera no erro; o acerto na segunda tentativa (a volta do fim) não conta. Desde a 05f a contagem segue ao
 * longo das lições do dia; aqui, uma lição só, que começa do zero (o dia e a ida de uma lição para a outra
 * estão no `DailyInARowTest`). O rótulo vem do plural
 * `lesson_in_a_row`, é anunciado como mensagem de status educada e não tira o toque de nada.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class CorrectInARowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun countsFirstAttemptCorrectAnswersInSequence() {
        var count = 0
        repeat(4) { count = CorrectInARow.after(count, attemptNumber = 1, correct = true) }
        assertEquals(4, count)
    }

    @Test
    fun showsFromTheThirdOnly() {
        assertNull(CorrectInARow.shown(0))
        assertNull(CorrectInARow.shown(1))
        assertNull(CorrectInARow.shown(2))
        assertEquals(3, CorrectInARow.shown(3))
        assertEquals(10, CorrectInARow.shown(10))
    }

    @Test
    fun anErrorResetsToZeroOnTheFirstOrTheSecondAttempt() {
        assertEquals(0, CorrectInARow.after(5, attemptNumber = 1, correct = false))
        assertEquals(0, CorrectInARow.after(5, attemptNumber = 2, correct = false))
        assertNull(CorrectInARow.shown(CorrectInARow.after(3, attemptNumber = 1, correct = false)))
    }

    @Test
    fun aCorrectSecondAttemptDoesNotCount() {
        assertEquals(0, CorrectInARow.after(0, attemptNumber = 2, correct = true))
        assertEquals(2, CorrectInARow.after(2, attemptNumber = 2, correct = true))
    }

    @Test
    fun theLessonCountsRealAnswersAndTheLabelAppearsOnTheThirdAndGoesAwayOnTheError() =
        runTest {
            // 5 escolhas: acerta 3, erra a 4ª, acerta a 5ª e acerta a 4ª na volta do fim.
            val exercises = (1..5).map { CHOICE_EXERCISE.copy(id = "escolha-$it", position = it) }
            val lesson = ExerciseFlowHarness(this, detail = lessonDetail(exercises = exercises))
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseCorrect()
            lesson.waitFeedback()
            assertNull("1 acerto: nada na barra", lesson.progress.shownInARow)
            lesson.next()
            lesson.chooseCorrect()
            assertEquals(2, lesson.progress.correctInARow)
            assertNull("2 acertos: nada na barra", lesson.progress.shownInARow)
            lesson.waitFeedback()
            lesson.next()
            lesson.chooseCorrect()
            assertEquals("no 3º acerto, já com o resultado na tela", ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(3, lesson.progress.shownInARow)
            lesson.waitFeedback()
            lesson.next()
            assertEquals("continua no exercício seguinte", 3, lesson.progress.shownInARow)

            lesson.chooseWrong()
            assertEquals("o erro zera", 0, lesson.progress.correctInARow)
            assertNull("e o rótulo some", lesson.progress.shownInARow)
            lesson.waitFeedback()
            lesson.next()
            lesson.chooseCorrect()
            assertEquals(1, lesson.progress.correctInARow)
            lesson.waitFeedback()
            lesson.next()

            // A volta do fim: o acerto na segunda tentativa não soma.
            lesson.repeatExercise()
            assertEquals(2, lesson.progress.attemptNumber)
            lesson.chooseCorrect()
            assertTrue(lesson.progress.outcome?.correct == true)
            assertEquals("a segunda tentativa não conta", 1, lesson.progress.correctInARow)
        }

    @Test
    fun theLabelComesFromThePluralIsAnnouncedPolitelyAndDoesNotBlockTheButton() {
        val detail = lessonDetail()
        val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
        var continued = 0
        val actions =
            object : LessonActions {
                override fun onContinueAfterAnswer() {
                    continued++
                }
            }
        var progress by mutableStateOf(answered(correctInARow = 2))
        composeRule.setContent {
            MoonglishTheme {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = inExercise(detail.id, progress),
                    actions = actions,
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue("com 2, a região vazia já na árvore", exists(LessonReactionTestTags.IN_A_ROW_REGION))
        assertFalse(exists(LessonReactionTestTags.IN_A_ROW))

        progress = answered(correctInARow = 3)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        val label = context.resources.getQuantityString(R.plurals.lesson_in_a_row, 3, 3)
        val spoken = context.resources.getQuantityString(R.plurals.lesson_in_a_row_a11y, 3, 3)
        assertEquals("3 seguidas", label)
        // 05h: a pílula não anuncia sozinha; o número entra no anúncio único da faixa de acerto, a região viva.
        composeRule
            .onNodeWithTag(LessonReactionTestTags.IN_A_ROW)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(spoken)))
        composeRule
            .onNodeWithTag(LessonTestTags.EXERCISE_FEEDBACK)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasContentDescription(context.getString(R.string.exercise_correct) + " " + spoken))
        assertTrue(composeRule.onAllNodes(hasTestTag(LessonReactionTestTags.IN_A_ROW)).fetchSemanticsNodes().size == 1)

        // Com o rótulo na tela, o botão do exercício responde.
        progress = answered(correctInARow = 3, phase = ExercisePhase.ANSWERED)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_CONTINUE).performClick()
        assertEquals(1, continued)

        // O erro zera: o rótulo some e a região fica vazia, pronta para anunciar o próximo.
        progress = answered(correctInARow = 0, correct = false, openCount = 2, index = 1)
        composeRule.waitForIdle()
        assertFalse(exists(LessonReactionTestTags.IN_A_ROW))
        assertTrue(exists(LessonReactionTestTags.IN_A_ROW_REGION))
    }

    private fun answered(
        correctInARow: Int,
        correct: Boolean = true,
        phase: ExercisePhase = ExercisePhase.FEEDBACK,
        openCount: Int = 1,
        index: Int = 0,
    ) = ExerciseProgress(
        index = index,
        total = 2,
        phase = phase,
        outcome = AnswerOutcome(correct = correct, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
        openCount = openCount,
        correctInARow = correctInARow,
    )

    private fun inExercise(
        lessonId: String,
        progress: ExerciseProgress,
    ) = LessonStageState(
        lessonId = lessonId,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        inExercise = true,
        started = true,
        stage3Available = true,
        exercise = progress,
    )

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theResultBandAndTheInARowPillAreAnnouncedTogetherOnce() {
        val detail = lessonDetail()
        val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
        composeRule.setContent {
            MoonglishTheme {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = inExercise(detail.id, answered(correctInARow = 3).copy(outcomeXp = 10)),
                )
            }
        }
        composeRule.waitForIdle()
        val spoken = context.resources.getQuantityString(R.plurals.lesson_in_a_row_a11y, 3, 3)
        val together = context.getString(R.string.exercise_correct) + " " + spoken
        // Uma região viva só no quadro em que a faixa e a pílula aparecem: a da faixa, com as duas informações.
        val liveRegions =
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
                .fetchSemanticsNodes()
                .map { it.config.getOrElse(SemanticsProperties.TestTag) { "" } }
        assertFalse("a pílula não é região viva", LessonReactionTestTags.IN_A_ROW in liveRegions)
        composeRule
            .onNodeWithTag(LessonTestTags.EXERCISE_FEEDBACK)
            .assert(hasContentDescription(together))
            .assert(hasText(context.getString(R.string.done_xp, 10)))

        // Num nó real da árvore do Android (o texto da faixa), não num nó sem tamanho.
        val textNode =
            composeRule
                .onAllNodes(
                    hasContentDescription(together) and hasText(context.getString(R.string.exercise_correct)),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                .single()
        assertTrue("com tamanho na tela", textNode.boundsInRoot.width > 0f && textNode.boundsInRoot.height > 0f)
    }

    @Test
    fun withoutTheInARowTheBandReadsOnlyTheResult() {
        val detail = lessonDetail()
        val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
        composeRule.setContent {
            MoonglishTheme {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = inExercise(detail.id, answered(correctInARow = 2)),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(LessonTestTags.EXERCISE_FEEDBACK)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }
}
