package com.moonglish.app.feature.lesson

import com.moonglish.app.data.attempts.AttemptResult
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.GAP_EXERCISE
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C3 da 05c: a correção. No aparelho, as regras do H6 iguais às do servidor (os `x-grading-cases` de
 * `ListenGapExercise` no contrato, mais os critérios do ticket); na tela, a correção do servidor quando
 * há rede e a do aparelho sem rede, com a lição seguindo.
 */
class AnswerGraderTest {
    @Test
    fun gapGradingMatchesTheContractCases() {
        val failures =
            CONTRACT_CASES.filter { (accepted, answer, correct) -> AnswerGrader.gradeGap(accepted, answer) != correct }
        assertEquals("casos x-grading-cases que não bateram", emptyList<GradingCase>(), failures)
    }

    @Test
    fun gonnaWithItsVariantIsRightInAnyCase() {
        assertTrue(AnswerGrader.gradeGap(GONNA, "Gonna"))
        assertTrue(AnswerGrader.gradeGap(GONNA, "going to"))
        assertTrue(AnswerGrader.gradeGap(GONNA, "GOING TO"))
    }

    @Test
    fun oneLetterOffCountsOnlyInWordsWith4LettersOrMore() {
        assertTrue("gona é gonna com uma letra a menos", AnswerGrader.gradeGap(GONNA, "gona"))
        assertTrue("trocar uma letra", AnswerGrader.gradeGap(GONNA, "gonma"))
        assertTrue("uma letra a mais", AnswerGrader.gradeGap(GONNA, "gonnna"))
        assertFalse("duas letras de diferença", AnswerGrader.gradeGap(GONNA, "gna"))
        assertFalse("to com go: palavra de 2 letras sem tolerância", AnswerGrader.gradeGap(listOf("to"), "go"))
        assertFalse("palavra de 3 letras também não", AnswerGrader.gradeGap(listOf("got"), "gat"))
        assertFalse("want não é gonna", AnswerGrader.gradeGap(GONNA, "want"))
    }

    @Test
    fun extraSpacesPunctuationAndCapitalsAreIgnored() {
        assertTrue(AnswerGrader.gradeGap(GONNA, "  going    to  "))
        assertTrue(AnswerGrader.gradeGap(GONNA, "Going, to!"))
        assertTrue(AnswerGrader.gradeGap(GONNA, "\tGONNA\n"))
        assertTrue("espaço sem quebra conta como espaço", AnswerGrader.gradeGap(GONNA, "going to"))
        assertTrue("apóstrofo é pontuação", AnswerGrader.gradeGap(listOf("I'm"), "Im"))
        assertTrue("apóstrofo tipográfico também", AnswerGrader.gradeGap(listOf("lemme"), "lem’me"))
        assertFalse("vazio é errado", AnswerGrader.gradeGap(GONNA, "   "))
    }

    @Test
    fun accentsAreComparedInTheNfcForm() {
        // "café" com o acento composto na resposta aceita e decomposto (e + acento) na digitada.
        assertTrue(AnswerGrader.gradeGap(listOf("café"), "café"))
        assertEquals(listOf("café"), AnswerGrader.words("CAFÉ."))
    }

    @Test
    fun meaningChoiceIsRightOnlyWithTheCorrectOptionAndShowsItsText() {
        val right = AnswerGrader.grade(CHOICE_EXERCISE, CHOICE_EXERCISE.correctOptionId)
        assertEquals(LocalGrade(correct = true, expectedAnswer = "Ele vai pegar um café."), right)
        CHOICE_EXERCISE.options.filter { it.id != CHOICE_EXERCISE.correctOptionId }.forEach { option ->
            assertEquals(
                LocalGrade(correct = false, expectedAnswer = "Ele vai pegar um café."),
                AnswerGrader.grade(CHOICE_EXERCISE, option.id),
            )
        }
        assertEquals(LocalGrade(correct = true, expectedAnswer = "gonna"), AnswerGrader.grade(GAP_EXERCISE, "gona"))
    }

    // --- Quem corrige o que o aluno vê ------------------------------------------------------------

    @Test
    fun withNetworkTheScreenShowsTheServerGrade() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            // O servidor é quem decide: aqui ele discorda do aparelho, que daria certo.
            lesson.server = { AttemptResult(it.exerciseId, it.attemptNumber, correct = false, expectedAnswer = "Resposta do servidor") }
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseCorrect()

            assertEquals(AnswerOutcome(false, "Resposta do servidor", GradedBy.SERVER), lesson.progress.outcome)
            assertEquals("o erro do servidor faz o exercício voltar no fim", listOf(0), lesson.progress.pendingRetries)
        }

    @Test
    fun withNetworkTheScreenWaitsForTheServerWhileChecking() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            lesson.serverDelayMillis = 800
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseCorrect()
            assertEquals(ExercisePhase.CHECKING, lesson.progress.phase)
            lesson.advance(799)
            assertEquals(ExercisePhase.CHECKING, lesson.progress.phase)

            lesson.advance(2)
            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(GradedBy.SERVER, lesson.progress.outcome?.gradedBy)
        }

    @Test
    fun withoutNetworkTheDeviceGradesRightAwayAndTheLessonGoesOn() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            lesson.online = false
            lesson.serverDelayMillis = 60_000
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseCorrect()

            assertEquals("sem esperar a rede", ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(AnswerOutcome(true, "Ele vai pegar um café.", GradedBy.DEVICE), lesson.progress.outcome)
            assertEquals("a Tentativa vai para a fila mesmo assim", 1, lesson.recorded.size)

            lesson.waitFeedback()
            lesson.next()
            lesson.type("gona")
            assertEquals(AnswerOutcome(true, "gonna", GradedBy.DEVICE), lesson.progress.outcome)
            lesson.waitFeedback()
            lesson.next()
            assertEquals(LessonResult(correctCount = 2, total = 2), lesson.state.result)
            assertEquals(2, lesson.recorded.size)
        }

    @Test
    fun whenTheServerDoesNotAnswerInTimeTheDeviceGradeIsShown() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            lesson.serverDelayMillis = 30_000
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseWrong()
            lesson.advance(2_999)
            assertEquals(ExercisePhase.CHECKING, lesson.progress.phase)

            lesson.advance(2)
            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(GradedBy.DEVICE, lesson.progress.outcome?.gradedBy)
            assertFalse(requireNotNull(lesson.progress.outcome).correct)
        }

    @Test
    fun whenTheAttemptStaysQueuedOrIsRefusedTheDeviceGradeIsShown() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            lesson.server = { null }
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseWrong()

            assertEquals(GradedBy.DEVICE, lesson.progress.outcome?.gradedBy)
            assertFalse(requireNotNull(lesson.progress.outcome).correct)
        }

    data class GradingCase(
        val accepted: List<String>,
        val answer: String,
        val correct: Boolean,
    )

    private companion object {
        val GONNA = listOf("gonna", "going to")

        /** `x-grading-cases` de `ListenGapExercise` em api/openapi.yaml, na mesma ordem. */
        val CONTRACT_CASES =
            listOf(
                GradingCase(GONNA, "Gonna", true),
                GradingCase(GONNA, "going to", true),
                GradingCase(GONNA, "  Gonna! ", true),
                GradingCase(GONNA, "gona", true),
                GradingCase(GONNA, "goin to", true),
                GradingCase(GONNA, "going ti", false),
                GradingCase(GONNA, "want", false),
                GradingCase(GONNA, "gnna to", false),
                GradingCase(listOf("to"), "go", false),
                GradingCase(listOf("to"), "too", false),
                GradingCase(listOf("to"), "To.", true),
                GradingCase(listOf("lemme", "let me"), "let's me", false),
                GradingCase(listOf("lemme", "let me"), "lemm", true),
            )
    }
}
