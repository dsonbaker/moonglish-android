package com.moonglish.app.feature.lesson

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.progress.AnsweredExercisesStore
import com.moonglish.app.data.progress.DataStoreAnsweredExercisesStore
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
import java.time.LocalDate

/**
 * As seguidas contam só a primeira resposta a cada exercício (identidade nova, 08b, R4.5, decisão do dono): o acerto
 * de primeira num exercício novo soma, o erro num exercício novo zera, e responder de novo, numa lição refeita, um
 * exercício já respondido não soma nem zera. A regra da segunda tentativa (volta do fim) continua igual. Os
 * exercícios respondidos ficam só no aparelho e duram entre fechar e abrir o app.
 */
class FirstAnswerInARowTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    /** O dia das lições do [ExerciseFlowHarness] (`TEST_NOW` em UTC). */
    private val lessonDay: LocalDate = LocalDate.of(2026, 11, 29)

    /** A mesma lição com outros exercícios (outros ids): exercícios novos. */
    private val otherLesson =
        lessonDetail(
            id = "outra-licao",
            exercises = listOf(CHOICE_EXERCISE.copy(id = "outro-escolha"), GAP_EXERCISE.copy(id = "outro-lacuna")),
        )

    private suspend fun counterWith(count: Int): InARowCounter =
        InARowCounter.inMemory().apply { repeat(count) { record(lessonDay, 1, true) } }

    /** A lição inteira sem erro: os dois exercícios ficam respondidos no aparelho. */
    private fun TestScope.doTheLessonWithoutErrors(
        inARow: InARowCounter,
        firstAnswers: FirstAnswers,
    ) {
        val first = ExerciseFlowHarness(this, keyPrefix = "primeira", inARow = inARow, firstAnswers = firstAnswers)
        first.startPlaying()
        first.controller.follow()
        first.chooseCorrect()
        first.waitFeedback()
        first.next()
        first.type("gonna")
        first.waitFeedback()
        first.next()
    }

    @Test
    fun aCorrectFirstAnswerToANewExerciseAddsOne() =
        runTest {
            val lesson = ExerciseFlowHarness(this, inARow = counterWith(2))
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            assertEquals(3, lesson.progress.correctInARow)
        }

    @Test
    fun aWrongFirstAnswerToANewExerciseResets() =
        runTest {
            val lesson = ExerciseFlowHarness(this, inARow = counterWith(4))
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseWrong()
            assertEquals(0, lesson.progress.correctInARow)
        }

    @Test
    fun aRedoneLessonAnsweredRightNeitherAdds() =
        runTest {
            val inARow = InARowCounter.inMemory()
            val firstAnswers = FirstAnswers.inMemory()
            doTheLessonWithoutErrors(inARow, firstAnswers)
            assertEquals(2, inARow.count(lessonDay))

            // A mesma lição, refeita: os dois acertos não somam.
            val redo = ExerciseFlowHarness(this, keyPrefix = "refeita", inARow = inARow, firstAnswers = firstAnswers)
            redo.startPlaying()
            redo.controller.follow()
            assertEquals(2, redo.progress.correctInARow)
            redo.chooseCorrect()
            assertEquals("acerto num exercício já respondido não soma", 2, redo.progress.correctInARow)
            redo.waitFeedback()
            redo.next()
            redo.type("gonna")
            assertEquals(2, redo.progress.correctInARow)
            assertEquals(2, inARow.count(lessonDay))

            // Uma lição com exercícios novos volta a somar de onde parou.
            val next = ExerciseFlowHarness(this, detail = otherLesson, keyPrefix = "nova", inARow = inARow, firstAnswers = firstAnswers)
            next.startPlaying()
            next.controller.follow()
            next.chooseCorrect()
            assertEquals("o acerto de primeira num exercício novo soma", 3, next.progress.correctInARow)
        }

    @Test
    fun aRedoneLessonAnsweredWrongNeitherResetsNotEvenInTheRepeat() =
        runTest {
            val inARow = InARowCounter.inMemory()
            val firstAnswers = FirstAnswers.inMemory()
            doTheLessonWithoutErrors(inARow, firstAnswers)

            val redo = ExerciseFlowHarness(this, keyPrefix = "refeita", inARow = inARow, firstAnswers = firstAnswers)
            redo.startPlaying()
            redo.controller.follow()
            redo.chooseWrong()
            assertEquals("erro num exercício já respondido não zera", 2, redo.progress.correctInARow)
            redo.waitFeedback()
            redo.next()
            redo.type("want")
            assertEquals(2, redo.progress.correctInARow)
            redo.waitFeedback()

            // A volta do fim de um exercício já respondido também não conta: nem o erro zera.
            redo.next()
            assertEquals(ExercisePhase.REPEAT_INTRO, redo.progress.phase)
            redo.repeatExercise()
            assertEquals(2, redo.progress.attemptNumber)
            redo.chooseWrong()
            assertEquals(2, redo.progress.correctInARow)
            assertEquals(2, inARow.count(lessonDay))
        }

    @Test
    fun theSecondAttemptRuleStaysTheSameForNewExercises() =
        runTest {
            // Acerto na volta do fim: não soma nem zera.
            val right = ExerciseFlowHarness(this, keyPrefix = "certa", inARow = counterWith(3))
            right.startPlaying()
            right.controller.follow()
            right.chooseWrong()
            assertEquals(0, right.progress.correctInARow)
            right.waitFeedback()
            right.next()
            right.type("gonna")
            assertEquals(1, right.progress.correctInARow)
            right.waitFeedback()
            right.next()
            right.repeatExercise()
            right.chooseCorrect()
            assertEquals("o acerto na volta não soma", 1, right.progress.correctInARow)

            // Erro na volta do fim: zera.
            val wrong = ExerciseFlowHarness(this, keyPrefix = "errada", inARow = counterWith(3))
            wrong.startPlaying()
            wrong.controller.follow()
            wrong.chooseWrong()
            wrong.waitFeedback()
            wrong.next()
            wrong.type("gonna")
            assertEquals(1, wrong.progress.correctInARow)
            wrong.waitFeedback()
            wrong.next()
            wrong.repeatExercise()
            wrong.chooseWrong()
            assertEquals("o erro na volta zera", 0, wrong.progress.correctInARow)
        }

    @Test
    fun onlyTheFirstAnswerOfEachExerciseIsNew() =
        runTest {
            val answers = FirstAnswers.inMemory()
            assertTrue(answers.markAnswered(CHOICE_EXERCISE.id))
            assertFalse(answers.markAnswered(CHOICE_EXERCISE.id))
            assertTrue(answers.markAnswered(GAP_EXERCISE.id))
            assertFalse(answers.markAnswered(GAP_EXERCISE.id))
        }

    @Test
    fun theDeviceKeepsTheMostRecentExercisesUpToTheLimit() =
        runTest {
            val answers = DeviceFirstAnswers(store = null, scope = null)
            val limit = DeviceFirstAnswers.MAX_ANSWERED
            repeat(limit + 1) { index -> answers.markAnswered("exercicio-$index") }
            val kept = answers.answeredIds()
            assertEquals(limit, kept.size)
            assertEquals("sai o mais antigo", "exercicio-1", kept.first())
            assertEquals("exercicio-$limit", kept.last())
            assertFalse("o mais novo continua respondido", answers.markAnswered("exercicio-$limit"))
        }

    private fun store(scope: CoroutineScope) =
        DataStoreAnsweredExercisesStore(
            PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("answered_exercises.preferences_pb") },
        )

    @Test
    fun theAnsweredExercisesSurviveClosingAndOpeningTheApp() =
        runTest(testDispatcher) {
            // O app aberto: a lição feita sem erro, com os exercícios guardados no aparelho.
            val firstRun = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + firstRun)
            val answeredThen = DeviceFirstAnswers(store(opened), opened)
            runCurrent()
            val inARow = InARowCounter.inMemory()
            doTheLessonWithoutErrors(inARow, answeredThen)
            runCurrent()
            answeredThen.lastWrite?.join()
            firstRun.cancelAndJoin()

            // O app fechado e aberto de novo: a lição refeita não soma.
            val saved = store(backgroundScope)
            assertEquals(listOf(CHOICE_EXERCISE.id, GAP_EXERCISE.id), saved.read())
            val reopened = DeviceFirstAnswers(saved, backgroundScope)
            runCurrent()
            reopened.loaded?.join()
            val redo = ExerciseFlowHarness(this, keyPrefix = "refeita", inARow = inARow, firstAnswers = reopened)
            redo.startPlaying()
            redo.controller.follow()
            redo.chooseCorrect()
            assertEquals("depois de fechar e abrir, o refeito não soma", 2, redo.progress.correctInARow)
        }

    /**
     * Um aparelho com [ids] guardados, cuja leitura só termina quando o teste abre o [gate]: assim a resposta chega,
     * com certeza, antes da leitura.
     */
    private class SlowStore(
        private val ids: List<String>,
    ) : AnsweredExercisesStore {
        val gate = CompletableDeferred<Unit>()
        val written = mutableListOf<List<String>>()

        override suspend fun read(): List<String> {
            gate.await()
            return ids
        }

        override suspend fun write(ids: List<String>) {
            written += ids
        }
    }

    @Test
    fun anAnswerBeforeTheLoadWaitsForTheStoredExercises() =
        runTest {
            val store = SlowStore(listOf(CHOICE_EXERCISE.id))
            val answers = DeviceFirstAnswers(store, backgroundScope)
            val choice = async { answers.markAnswered(CHOICE_EXERCISE.id) }
            runCurrent()
            assertFalse("espera a leitura", choice.isCompleted)
            store.gate.complete(Unit)
            assertFalse("já estava respondido no aparelho", choice.await())
            assertTrue(answers.markAnswered(GAP_EXERCISE.id))
            runCurrent()
            assertEquals("grava somando ao guardado", listOf(CHOICE_EXERCISE.id, GAP_EXERCISE.id), store.written.last())
        }

    @Test
    fun aLessonAnsweredBeforeTheLoadDoesNotCountTheStoredExercise() =
        runTest {
            val store = SlowStore(listOf(CHOICE_EXERCISE.id))
            val inARow = counterWith(2)
            val lesson = ExerciseFlowHarness(this, inARow = inARow, firstAnswers = DeviceFirstAnswers(store, backgroundScope))
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            assertEquals("a resposta espera a leitura", ExercisePhase.CHECKING, lesson.progress.phase)
            store.gate.complete(Unit)
            runCurrent()
            assertEquals("o exercício guardado não soma", 2, lesson.progress.correctInARow)
        }

    @Test
    fun nothingAboutTheAnsweredExercisesGoesToEvents() =
        runTest {
            val inARow = InARowCounter.inMemory()
            val firstAnswers = FirstAnswers.inMemory()
            val first = ExerciseFlowHarness(this, keyPrefix = "primeira", inARow = inARow, firstAnswers = firstAnswers)
            first.startPlaying()
            first.controller.follow()
            first.chooseCorrect()
            val redo = ExerciseFlowHarness(this, keyPrefix = "refeita", inARow = inARow, firstAnswers = firstAnswers)
            redo.startPlaying()
            redo.controller.follow()
            redo.chooseCorrect()
            // O evento da resposta é o mesmo na primeira vez e na refeita: nada diz se o exercício já tinha resposta.
            val keys =
                listOf(first, redo).map { lesson ->
                    val answered = lesson.events.events.filter { (name, _) -> name == LessonEvents.EXERCISE_ANSWERED }
                    answered.map { (_, properties) -> properties.keys }
                }
            assertEquals(keys[0], keys[1])
            assertTrue(keys.flatten().flatten().none { "first" in it || "answered" in it || "row" in it || "seguid" in it })
        }
}
