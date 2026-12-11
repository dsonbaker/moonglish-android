package com.moonglish.app.data.progress

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.moonglish.app.data.attempts.AttemptResult
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.attempts.GradedAttempt
import com.moonglish.app.data.lessons.LessonRedo
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary
import com.moonglish.app.data.lessons.toExercises
import com.moonglish.app.data.lessons.toLessonSummary
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ExerciseDto
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.today.TodayUiState
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.feature.today.feedStateOf
import com.moonglish.app.feature.today.goalCountTransition
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * Ticket 05 do Progresso diário, C1: as regras locais da lição refeita. O app lê `lesson_redo` da lista e
 * `already_correct` do detalhe (sem o campo, `false`); a fila de refazer segue o `position` da API, com as
 * que tiveram erro primeiro, sem reordenar; exercício já acertado (pelo detalhe ou por um acerto feito sem
 * rede antes) rende 0 XP, e o nunca acertado 10 ou 5; o `xp_earned` do servidor prevalece, sem animação de
 * perda; e a lição refeita e concluída conta para a meta uma vez por dia.
 */
class RedoLessonRulesTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val choiceId = CHOICE_EXERCISE.id
    private val today = LocalDate.parse("2026-12-11")

    // Contrato: lesson_redo e already_correct

    @Test
    fun theLessonListReadsLessonRedoAndAListWithANextLessonHasNone() {
        val allDone =
            NetworkModule.json
                .decodeFromString<LessonListDto>(ALL_COMPLETED_JSON)
                .lessons
                .map { it.toLessonSummary() }
        assertEquals(
            listOf(LessonRedo(position = 2, hadErrors = false), LessonRedo(position = 1, hadErrors = true)),
            allDone.map { it.redo },
        )
        assertTrue(RedoLessonRules.hasApiOrder(allDone))

        val withNext =
            NetworkModule.json
                .decodeFromString<LessonListDto>(WITH_NEXT_JSON)
                .lessons
                .map { it.toLessonSummary() }
        assertEquals(listOf(null, null), withNext.map { it.redo })
        assertFalse(RedoLessonRules.hasApiOrder(withNext))
    }

    @Test
    fun theLessonDetailReadsAlreadyCorrectAndWithoutTheFieldItIsFalse() {
        val exercises =
            NetworkModule.json
                .decodeFromString<List<ExerciseDto>>(EXERCISES_JSON)
                .toExercises()

        assertEquals(listOf(true, false), exercises.map { it.alreadyCorrect })
    }

    // Fila de refazer

    @Test
    fun theRedoQueueFollowsTheApiPositionWithErrorsFirstWithoutReordering() {
        val lessons = completedWithRedo(positions = listOf(3, 1, 4, 2), errors = listOf(false, true, false, true))

        val queue = RedoLessonRules.redoQueue(lessons)

        assertEquals(listOf(lessons[1], lessons[3], lessons[0], lessons[2]), queue)
        assertEquals(listOf(true, true, false, false), queue.map { it.redo?.hadErrors })
        // O feed de Hoje usa a mesma fila.
        val feed = feedStateOf(lessons) as TodayUiState.Feed
        assertEquals(queue.map { it.id }, feed.redo.map { it.id })
        assertTrue("as refeitas levam o selo Concluída", feed.redo.all { it.completed })
        assertFalse("só depois de Refazer lições", feed.redoStarted)
    }

    @Test
    fun withoutLessonRedoTheQueueIsTheCompletedLessonsInCatalogOrder() {
        val lessons = contractLessons()

        assertEquals(lessons.take(2), RedoLessonRules.redoQueue(lessons))
        assertEquals(emptyList<LessonSummary>(), RedoLessonRules.redoQueue(contractLessons(List(4) { LessonStatus.AVAILABLE })))
    }

    @Test
    fun redoLessonsAsksForTheListAgainWhenTheStoredOneHasNoRedoOrder() =
        runTest {
            val repository = FakeLessonsRepository(ApiResult.Success(contractLessons(STATUSES_LAST_NEXT)))
            val connectivity = FakeConnectivityMonitor(online = true)
            val completedHere = MutableStateFlow(emptySet<String>())
            val vm = TodayViewModel(repository, connectivity, completedHere)
            advanceUntilIdle()
            // A última lição nova termina no aparelho: a lista guardada ainda a tinha como `next`.
            completedHere.value = setOf(contractLessons()[3].id)
            advanceUntilIdle()
            val before = vm.uiState.value as TodayUiState.Feed
            assertEquals(before.lessons.size, before.initialPage)

            repository.result =
                ApiResult.Success(completedWithRedo(positions = listOf(3, 1, 4, 2), errors = listOf(false, true, false, true)))
            vm.onRedoLessons()
            advanceUntilIdle()

            assertEquals("pediu a lista de novo", 2, repository.calls)
            val feed = vm.uiState.value as TodayUiState.Feed
            assertTrue(feed.redoStarted)
            assertEquals(listOf(2, 4, 1, 3).map { contractLessons()[it - 1].id }, feed.redo.map { it.id })
        }

    @Test
    fun withTheRedoOrderOrWithoutNetworkRedoLessonsStartsAtOnce() =
        runTest {
            val ordered = FakeLessonsRepository(ApiResult.Success(completedWithRedo(listOf(2, 1, 3, 4), listOf(true, true, false, false))))
            val vm = TodayViewModel(ordered, FakeConnectivityMonitor(online = true))
            advanceUntilIdle()
            vm.onRedoLessons()
            advanceUntilIdle()
            assertEquals(1, ordered.calls)
            assertTrue((vm.uiState.value as TodayUiState.Feed).redoStarted)

            val offline = FakeConnectivityMonitor(online = true)
            val unordered = FakeLessonsRepository(ApiResult.Success(contractLessons(List(4) { LessonStatus.COMPLETED })))
            val vmOffline = TodayViewModel(unordered, offline)
            advanceUntilIdle()
            offline.setOnline(false)
            vmOffline.onRedoLessons()
            advanceUntilIdle()
            assertEquals("sem rede, não pede a lista", 1, unordered.calls)
            val feed = vmOffline.uiState.value as TodayUiState.Feed
            assertTrue(feed.redoStarted)
            assertEquals(contractLessons().map { it.id }, feed.redo.map { it.id })
        }

    @Test
    fun withNothingLeftTheRedoListAskedAgainEndsInTheEmptyState() =
        runTest {
            val repository = FakeLessonsRepository(ApiResult.Success(contractLessons(List(4) { LessonStatus.COMPLETED })))
            val vm = TodayViewModel(repository, FakeConnectivityMonitor(online = true))
            advanceUntilIdle()

            repository.result = ApiResult.Success(emptyList())
            vm.onRedoLessons()
            advanceUntilIdle()

            assertEquals(TodayUiState.Empty, vm.uiState.value)
        }

    // XP

    @Test
    fun anExerciseAlreadyCorrectGivesZeroXpAndANeverCorrectOneTheNormalRule() {
        assertEquals(0, RedoLessonRules.xpFor(attemptNumber = 1, correct = true, alreadyCorrect = true))
        assertEquals(0, RedoLessonRules.xpFor(attemptNumber = 2, correct = true, alreadyCorrect = true))
        assertEquals(10, RedoLessonRules.xpFor(attemptNumber = 1, correct = true, alreadyCorrect = false))
        assertEquals(5, RedoLessonRules.xpFor(attemptNumber = 2, correct = true, alreadyCorrect = false))
        assertEquals(0, RedoLessonRules.xpFor(attemptNumber = 1, correct = false, alreadyCorrect = false))
        assertTrue(RedoLessonRules.alreadyCorrect(fromLesson = false, correctOnDevice = true))
        assertFalse(RedoLessonRules.alreadyCorrect(fromLesson = false, correctOnDevice = false))
    }

    @Test
    fun aRedoneLessonWithoutNetworkShowsZeroOnTheExerciseAlreadyCorrectAndTenOnTheNewOne() =
        runTest {
            val detail = lessonDetail(exercises = listOf(CHOICE_EXERCISE.copy(alreadyCorrect = true), GAP_EXERCISE))
            val lesson = ExerciseFlowHarness(this, detail = detail)
            lesson.online = false
            lesson.startPlaying()
            lesson.controller.follow()

            lesson.chooseCorrect()
            assertEquals("já acertado: 0 XP", 0, lesson.progress.outcomeXp)
            lesson.waitFeedback()
            lesson.next()
            lesson.type("gonna")
            assertEquals("nunca acertado: 10 XP", 10, lesson.progress.outcomeXp)
            lesson.waitFeedback()
            lesson.next()

            assertEquals("a S-11 mostra o XP real", 10, lesson.progress.xpEarned)
        }

    @Test
    fun aCorrectAnswerWithoutNetworkCountsAsAlreadyCorrectUntilTheServerAnswers() =
        runTest {
            val correct = CorrectExercises()
            val first = ExerciseFlowHarness(this, correctExercises = correct, keyPrefix = "primeira")
            first.online = false
            first.startPlaying()
            first.controller.follow()
            first.chooseCorrect()
            assertEquals("primeiro acerto, sem rede: 10 XP", 10, first.progress.outcomeXp)

            // A mesma lição refeita, ainda sem rede, com o detalhe antigo (already_correct falso).
            val redo = ExerciseFlowHarness(this, correctExercises = correct, keyPrefix = "refeita")
            redo.online = false
            redo.startPlaying()
            redo.controller.follow()
            redo.chooseCorrect()
            assertEquals("acertado sem rede antes: 0 XP", 0, redo.progress.outcomeXp)

            // O servidor corrigiu a primeira como errada: a marca daquela Tentativa sai.
            correct.onGraded(GradedAttempt("primeira-1", choiceId, AttemptResult(choiceId, 1, correct = false, expectedAnswer = "x")))
            assertTrue("a refeita ainda marca", correct.isCorrect(choiceId))
            correct.onGraded(GradedAttempt("refeita-1", choiceId, AttemptResult(choiceId, 1, correct = false, expectedAnswer = "x")))
            assertFalse(correct.isCorrect(choiceId))

            // Um acerto confirmado pelo servidor fica, mesmo que outra Tentativa seja corrigida como errada.
            correct.onGraded(GradedAttempt("outra", choiceId, AttemptResult(choiceId, 1, correct = true, expectedAnswer = "x")))
            correct.onAnsweredCorrect(choiceId, "mais-uma")
            correct.onGraded(GradedAttempt("mais-uma", choiceId, AttemptResult(choiceId, 1, correct = false, expectedAnswer = "x")))
            assertTrue(correct.isCorrect(choiceId))
        }

    @Test
    fun theServersXpEarnedPrevailsAndTheLessonTotalDropsWithoutALossAnimation() =
        runTest {
            val graded = MutableSharedFlow<GradedAttempt>(extraBufferCapacity = 4)
            val lesson = ExerciseFlowHarness(this, gradedAttempts = graded)
            lesson.online = false
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            assertEquals(10, lesson.progress.outcomeXp)
            assertEquals(10, lesson.progress.xpEarned)

            // A rede voltou e o servidor já tinha um acerto deste exercício (outro aparelho): 0 XP.
            graded.tryEmit(
                GradedAttempt("chave-1", choiceId, AttemptResult(choiceId, 1, correct = true, expectedAnswer = "x", xpEarned = 0)),
            )
            lesson.advance(0)

            assertEquals(0, lesson.progress.outcomeXp)
            assertEquals(0, lesson.progress.xpEarned)
            // Correção de outra visita não mexe nesta.
            graded.tryEmit(
                GradedAttempt("outra-1", choiceId, AttemptResult(choiceId, 1, correct = true, expectedAnswer = "x", xpEarned = 10)),
            )
            lesson.advance(0)
            assertEquals(0, lesson.progress.xpEarned)

            // Descer troca na hora, sem animação; o número do servidor vale sobre o do aparelho.
            assertEquals(CountChange.DOWN, DailyGoalRules.countChange(from = 10, to = 0))
            val down = goalCountTransition(from = 10, to = 0, reducedMotion = false)
            assertEquals(EnterTransition.None, down.targetContentEnter)
            assertEquals(ExitTransition.None, down.initialContentExit)
            assertEquals(0, RedoLessonRules.xpShown(deviceXp = 10, serverXp = 0))
            assertEquals(10, RedoLessonRules.xpShown(deviceXp = 10, serverXp = null))
        }

    @Test
    fun withNetworkTheServersZeroIsWhatTheRedoneLessonShows() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            val grade = lesson.server
            lesson.server = { attempt -> grade(attempt)?.copy(xpEarned = 0) }
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()

            assertEquals(0, lesson.progress.outcomeXp)
            assertEquals(0, lesson.progress.xpEarned)
        }

    // Meta

    @Test
    fun aRedoneLessonCountsForTheGoalOncePerDay() {
        val lessonId = "licao-refeita"
        val yesterday = today.minusDays(1)
        val start =
            DailyProgressSnapshot(
                dailyGoal = 3,
                serverDays = listOf(ServerDay(yesterday.toString(), lessonsCompleted = 1, goalMet = false)),
                completions = listOf(DeviceCompletion("ontem", lessonId, yesterday.toString(), confirmed = true)),
            )

        val (afterRedo, redo) = DailyGoalRules.recordCompletion(start, DayCompletion("hoje-1", lessonId, today))
        assertEquals("concluída ontem, refeita hoje: conta hoje", 1, redo.completedToday)

        val (afterSecond, second) = DailyGoalRules.recordCompletion(afterRedo, DayCompletion("hoje-2", lessonId, today))
        assertEquals("refeita de novo no mesmo dia: conta uma vez", 1, second.completedToday)

        // O servidor confirmou a primeira de hoje: a terceira, sem rede, também não soma.
        val confirmed =
            DailyGoalRules.applyServerDay(
                afterSecond.copy(
                    completions =
                        afterSecond.completions.map {
                            if (it.idempotencyKey ==
                                "hoje-1"
                            ) {
                                it.copy(confirmed = true)
                            } else {
                                it
                            }
                        },
                ),
                ServerDay(today.toString(), lessonsCompleted = 1, goalMet = false),
            )
        val (_, third) = DailyGoalRules.recordCompletion(confirmed, DayCompletion("hoje-3", lessonId, today))
        assertEquals(1, third.completedToday)
        assertNull("o dia de ontem não muda", afterSecond.metDates.firstOrNull())
    }

    private fun completedWithRedo(
        positions: List<Int>,
        errors: List<Boolean>,
    ): List<LessonSummary> =
        contractLessons(List(4) { LessonStatus.COMPLETED }).mapIndexed { index, lesson ->
            lesson.copy(redo = LessonRedo(position = positions[index], hadErrors = errors[index]))
        }

    private companion object {
        val STATUSES_LAST_NEXT = listOf(LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.NEXT)

        /** O exemplo `todas-concluidas` de `GET /v1/lessons`, sem o BlurHash. */
        const val ALL_COMPLETED_JSON = """
            {"lessons": [
              {"id": "0197c9e0-1a00-7000-8000-000000000001", "position": 1, "title": "Você quer ir?",
               "work_title": "Curta de exemplo 1", "cefr_level": "A2",
               "focus_reduction": {"id": "0197c9e0-3a00-7000-8000-000000000001", "form": "wanna", "full_form": "want to"},
               "poster_blurhash": null, "status": "completed", "lesson_redo": {"position": 2, "had_errors": false}},
              {"id": "0197c9e0-1a00-7000-8000-000000000002", "position": 2, "title": "Tenho que ir",
               "work_title": "Curta de exemplo 2", "cefr_level": "A2",
               "focus_reduction": {"id": "0197c9e0-3a00-7000-8000-000000000002", "form": "gotta", "full_form": "got to"},
               "poster_blurhash": null, "status": "completed", "lesson_redo": {"position": 1, "had_errors": true}}
            ]}
        """

        /** Uma lista com lição `next`: nenhuma traz `lesson_redo`. */
        const val WITH_NEXT_JSON = """
            {"lessons": [
              {"id": "0197c9e0-1a00-7000-8000-000000000001", "position": 1, "title": "Você quer ir?",
               "work_title": "Curta de exemplo 1", "cefr_level": "A2",
               "focus_reduction": {"id": "0197c9e0-3a00-7000-8000-000000000001", "form": "wanna", "full_form": "want to"},
               "status": "completed"},
              {"id": "0197c9e0-1a00-7000-8000-000000000002", "position": 2, "title": "Tenho que ir",
               "work_title": "Curta de exemplo 2", "cefr_level": "A2",
               "focus_reduction": {"id": "0197c9e0-3a00-7000-8000-000000000002", "form": "gotta", "full_form": "got to"},
               "status": "next"}
            ]}
        """

        /** Os exercícios do exemplo `licao-refeita`: a escolha já acertada e a lacuna de um mock antigo, sem o campo. */
        const val EXERCISES_JSON = """
            [
              {"id": "0197c9e0-4a00-7000-8000-000000000031", "position": 1, "type": "meaning_choice",
               "prompt": "O que ele quis dizer?",
               "options": [{"id": "a", "text": "Ele quer um café."}, {"id": "b", "text": "Ele vai pegar um café."}],
               "correct_option_id": "b", "already_correct": true},
              {"id": "0197c9e0-4a00-7000-8000-000000000032", "position": 2, "type": "listen_gap",
               "prompt": "Complete com o que você ouviu", "gap": {"text_before": "I'm ", "text_after": " grab some coffee."},
               "expected_answer": "gonna", "accepted_answers": ["gonna", "going to"]}
            ]
        """
    }
}
