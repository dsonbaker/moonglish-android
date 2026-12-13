package com.moonglish.app.feature.lesson

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.progress.DataStoreInARowStore
import com.moonglish.app.data.progress.StoredInARow
import com.moonglish.app.feature.today.InARowStarRules
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

/**
 * As seguidas contadas ao longo das lições do dia (identidade nova, 05f, decisão do dono): acerto de primeira
 * soma 1, erro zera, a 2ª tentativa não soma nem zera, a virada do dia (data local) zera, a lição refeita
 * conta, e o valor dura entre fechar e abrir o app no mesmo dia, guardado só no aparelho.
 */
class DailyInARowTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val today: LocalDate = LocalDate.parse("2026-12-13")
    private val tomorrow: LocalDate = today.plusDays(1)

    @Test
    fun aFirstAttemptCorrectAnswerAddsOne() {
        var day = DailyInARow()
        repeat(3) { day = day.after(today, attemptNumber = 1, correct = true) }
        assertEquals(DailyInARow(today, 3), day)
    }

    @Test
    fun anErrorResetsToZero() {
        val day = DailyInARow(today, 4)
        assertEquals(0, day.after(today, attemptNumber = 1, correct = false).count)
        assertEquals("o erro na volta do fim também zera", 0, day.after(today, attemptNumber = 2, correct = false).count)
    }

    @Test
    fun aCorrectSecondAttemptNeitherAddsNorResets() {
        assertEquals(4, DailyInARow(today, 4).after(today, attemptNumber = 2, correct = true).count)
    }

    @Test
    fun theTurnOfTheDayResetsTheCount() {
        val day = DailyInARow(today, 7)
        assertEquals(7, day.countOn(today))
        assertEquals("outro dia, zero", 0, day.countOn(tomorrow))
        assertEquals("o primeiro acerto do dia seguinte começa do 1", DailyInARow(tomorrow, 1), day.after(tomorrow, 1, true))

        val counter = InARowCounter.inMemory()
        repeat(4) { counter.record(today, 1, true) }
        assertEquals(4, counter.count(today))
        assertEquals(0, counter.count(tomorrow))
        assertEquals(1, counter.record(tomorrow, 1, true))
    }

    @Test
    fun theCountCarriesFromOneLessonToTheNextOnTheSameDay() =
        runTest {
            // A lição tem 2 exercícios: depois de uma lição sem erro, o 1º acerto da seguinte é o 3º seguido.
            val counter = InARowCounter.inMemory()
            val first = ExerciseFlowHarness(this, keyPrefix = "primeira", inARow = counter)
            first.startPlaying()
            first.controller.follow()
            first.chooseCorrect()
            first.waitFeedback()
            first.next()
            first.type("gonna")
            assertEquals(2, first.progress.correctInARow)
            assertNull("2 seguidas ainda não aparecem", first.progress.shownInARow)
            first.waitFeedback()
            first.next()

            val second = ExerciseFlowHarness(this, detail = lessonDetail(id = "outra-licao"), keyPrefix = "segunda", inARow = counter)
            second.startPlaying()
            second.controller.follow()
            assertEquals("a lição seguinte começa de onde a anterior parou", 2, second.progress.correctInARow)
            second.chooseCorrect()
            assertEquals(3, second.progress.shownInARow)
            assertEquals("e a estrela cadente do 3", "seguidas-3", InARowStarRules.markerFor(second.progress.shownInARow))

            // Um erro zera, também para a próxima lição.
            second.waitFeedback()
            second.next()
            second.type("want")
            assertEquals(0, second.progress.correctInARow)
            assertEquals(0, counter.count(lessonDay()))

            // Nada das seguidas vai em evento.
            listOf(first, second).forEach { lesson ->
                assertTrue(lesson.events.events.none { (_, properties) -> properties.keys.any { "row" in it || "seguid" in it } })
            }
        }

    @Test
    fun aRedoneLessonCounts() =
        runTest {
            // A lição já feita (os acertos dela estão no aparelho) é refeita: as respostas contam como as outras.
            val counter = InARowCounter.inMemory()
            repeat(2) { counter.record(lessonDay(), 1, true) }
            val done = CorrectExercises().apply { onAnsweredCorrect(CHOICE_EXERCISE.id, "antiga") }
            val redo = ExerciseFlowHarness(this, correctExercises = done, inARow = counter)
            redo.startPlaying()
            redo.controller.follow()
            redo.chooseCorrect()
            assertEquals(3, redo.progress.correctInARow)
        }

    private fun TestScope.store(scope: CoroutineScope) =
        DataStoreInARowStore(PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("daily_in_a_row.preferences_pb") })

    @Test
    fun theCountSurvivesClosingAndOpeningTheAppOnTheSameDay() =
        runTest(testDispatcher) {
            // O app aberto: 3 seguidas guardadas no aparelho.
            val firstRun = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + firstRun)
            val counter = DailyInARowCounter(store(opened), opened)
            runCurrent()
            repeat(3) { counter.record(today, 1, true) }
            runCurrent()
            counter.lastWrite?.join()
            firstRun.cancelAndJoin()

            // O app fechado e aberto de novo: lê o que ficou guardado.
            val store = store(backgroundScope)
            assertEquals(StoredInARow(date = "2026-12-13", count = 3), store.read())
            val reopened = DailyInARowCounter(store, backgroundScope)
            runCurrent()
            reopened.loaded?.join()
            assertEquals("no mesmo dia, continua", 3, reopened.count(today))
            assertEquals("no dia seguinte, zero", 0, reopened.count(tomorrow))
            assertEquals(4, reopened.record(today, 1, true))
        }

    /** O dia das lições do [ExerciseFlowHarness] (`TEST_NOW` em UTC). */
    private fun lessonDay(): LocalDate = LocalDate.of(2026, 11, 29)
}
