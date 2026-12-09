package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.toLessonDetail
import com.moonglish.app.data.network.ChoiceOptionDto
import com.moonglish.app.data.network.ClipDto
import com.moonglish.app.data.network.CreditDto
import com.moonglish.app.data.network.ExerciseDto
import com.moonglish.app.data.network.GapDto
import com.moonglish.app.data.network.LessonDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.feature.lesson.ExerciseFlowHarness.Companion.CHOICE_ID
import com.moonglish.app.feature.lesson.ExerciseFlowHarness.Companion.GAP_ID
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.TEST_NOW
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C1 da 05c: os 2 exercícios da lição (H5, H6, H8, D1, D2), com relógio virtual. A escolha vem antes
 * da lacuna; depois da resposta, certa ou errada, a etapa 3 fica disponível e toca sozinha só na
 * primeira resposta, depois de 1,2 s (acerto) ou 0,9 s (erro); nada avança sozinho depois dela; a
 * lacuna abre na etapa 1, sem legenda e parada; o exercício errado volta uma vez no fim e, errado de
 * novo, mostra a resposta certa e a lição termina.
 */
class LessonExerciseFlowTest {
    private fun TestScope.lesson(detail: LessonDetail? = null): ExerciseFlowHarness =
        (if (detail == null) ExerciseFlowHarness(this) else ExerciseFlowHarness(this, detail)).also { it.startPlaying() }

    @Test
    fun meaningChoiceComesFirstAndListenGapLastEvenIfTheApiSendsThemOutOfOrder() =
        runTest {
            val detail = lessonFromApi(exercises = listOf(GAP_DTO.copy(position = 1), CHOICE_DTO.copy(position = 2)))
            assertEquals(listOf(CHOICE_ID, GAP_ID), detail.exercises.map { it.id })
            assertTrue(detail.exercises[0] is Exercise.MeaningChoice)
            assertEquals("O que ele quis dizer?", detail.exercises[0].prompt)
            assertEquals(listOf("gonna", "going to"), (detail.exercises[1] as Exercise.ListenGap).acceptedAnswers)

            val lesson = lesson(detail)
            lesson.watchUntilTheExercise()
            assertTrue(lesson.state.inExercise)
            assertEquals(CHOICE_ID, lesson.exercise.id)
            assertEquals(1, lesson.progress.attemptNumber)

            lesson.chooseCorrect()
            lesson.waitFeedback()
            assertEquals(ExerciseNextAction.NEXT, lesson.progress.nextAction)
            lesson.next()
            assertEquals(GAP_ID, lesson.exercise.id)
            assertEquals(ExercisePhase.ANSWERING, lesson.progress.phase)
        }

    @Test
    fun unknownExerciseTypesAreSkippedAndTheLessonGoesOn() =
        runTest {
            val unknown = ExerciseDto(id = "novo", position = 3, type = "speak_aloud", prompt = "Fale")
            val detail = lessonFromApi(exercises = listOf(CHOICE_DTO, unknown, GAP_DTO))
            assertEquals(listOf(CHOICE_ID, GAP_ID), detail.exercises.map { it.id })
        }

    @Test
    fun correctAnswerShowsTheResultFor1200msThenStage3PlaysAndNothingAdvancesAfterIt() =
        runTest {
            val lesson = lesson()
            lesson.watchUntilTheExercise()
            assertFalse(lesson.state.stage3Available)

            lesson.chooseCorrect()

            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(AnswerOutcome(true, "Ele vai pegar um café.", GradedBy.SERVER), lesson.progress.outcome)
            assertTrue("a etapa 3 fica disponível com a resposta", lesson.state.stage3Available)
            assertFalse("o trecho pausa na resposta", lesson.state.playing)

            lesson.advance(1_199)
            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(SubtitleStage.ENGLISH, lesson.state.stage)
            assertFalse(lesson.state.playing)

            lesson.advance(2)
            assertEquals(ExercisePhase.ANSWERED, lesson.progress.phase)
            assertEquals(SubtitleStage.PORTUGUESE, lesson.state.stage)
            assertTrue("a etapa 3 toca sozinha na primeira resposta", lesson.state.playing)
            assertTrue(lesson.state.captionOn)
            assertTrue("o painel continua aberto", lesson.state.inExercise)
            assertEquals(
                "automatic",
                lesson.events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)[LessonEvents.PROP_TRIGGER],
            )

            // Nada avança sozinho depois da etapa 3 (D1): nem contagem, nem exercício novo.
            lesson.endClip()
            assertNull(lesson.state.countdown)
            lesson.advance(60_000)
            assertEquals(CHOICE_ID, lesson.exercise.id)
            assertEquals(ExercisePhase.ANSWERED, lesson.progress.phase)
            assertFalse(lesson.state.playing)
            assertNull(lesson.state.countdown)
        }

    @Test
    fun wrongAnswerShowsTheResultFor900msThenTheExplanationAndStage3PlaysAfterContinue() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()

            lesson.chooseWrong()

            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertFalse(requireNotNull(lesson.progress.outcome).correct)
            assertFalse("a resposta certa só aparece na repetição", lesson.progress.showsExpectedAnswer)
            assertTrue(lesson.state.stage3Available)
            lesson.advance(899)
            assertEquals(ExercisePhase.FEEDBACK, lesson.progress.phase)
            assertEquals(SubtitleStage.NONE, lesson.state.stage)
            assertNull(lesson.state.explanation)

            // 0,9 s depois, a S-10 abre (ticket 06) e a etapa 3 espera ela fechar (estados.md seção 5).
            lesson.advance(2)
            assertEquals(ExercisePhase.ANSWERED, lesson.progress.phase)
            assertEquals(CHOICE_ID, lesson.state.explanation?.exerciseId)
            assertEquals(SubtitleStage.NONE, lesson.state.stage)
            assertFalse(lesson.state.playing)
            assertEquals(listOf(0), lesson.progress.pendingRetries)

            // "Continuar": a etapa 3 toca sozinha 0,5 s depois.
            lesson.controller.closeExplanation()
            lesson.advance(499)
            assertEquals(SubtitleStage.NONE, lesson.state.stage)
            lesson.advance(2)
            assertNull(lesson.state.explanation)
            assertEquals(SubtitleStage.PORTUGUESE, lesson.state.stage)
            assertTrue(lesson.state.playing)
        }

    @Test
    fun theGapOpensWithThePlayerAtStage1WithoutCaptionAndPaused() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            // A etapa 3 tocando, com um pedaço escolhido nela (a barra de tempo fica no recolhido).
            lesson.controller.collapseExercise()
            lesson.controller.startLoopDrag(LoopHandle.START)
            lesson.controller.dragLoopHandle(LoopHandle.START, 2_000)
            lesson.controller.releaseLoopHandle(LoopHandle.START)
            lesson.controller.follow()
            lesson.controller.togglePlay()
            assertTrue(lesson.state.inExercise)
            assertTrue(lesson.state.playing)
            assertEquals(SubtitleStage.PORTUGUESE, lesson.state.stage)
            assertNotNull(lesson.state.loopRange)

            lesson.next()

            assertEquals(GAP_ID, lesson.exercise.id)
            assertTrue(lesson.state.inExercise)
            assertEquals(SubtitleStage.NONE, lesson.state.stage)
            assertFalse("sem legenda", lesson.state.captionOn)
            assertFalse("não toca sozinho", lesson.state.playing)
            assertEquals(0L, lesson.state.positionMs)
            assertNull("a etapa mudou: as bolinhas voltam às pontas", lesson.state.loopRange)
            val change = lesson.events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)
            assertEquals(3, change[LessonEvents.PROP_FROM_STAGE])
            assertEquals(1, change[LessonEvents.PROP_TO_STAGE])
            assertEquals("gap", change[LessonEvents.PROP_TRIGGER])

            // Ainda parado depois de um tempo: o aluno toca para ouvir.
            lesson.advance(10_000)
            assertFalse(lesson.state.playing)
            assertNull(lesson.state.countdown)
        }

    @Test
    fun stage3PlaysByItselfOnlyAfterTheFirstAnswerOfTheLesson() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()

            lesson.type("gonna")
            lesson.waitFeedback()

            assertEquals(ExercisePhase.ANSWERED, lesson.progress.phase)
            assertEquals("a etapa 3 fica no seletor", SubtitleStage.NONE, lesson.state.stage)
            assertFalse(lesson.state.playing)
            assertTrue(lesson.state.stage3Available)
            assertEquals(ExerciseNextAction.FINISH, lesson.progress.nextAction)
        }

    @Test
    fun theWrongExerciseComesBackOnceAtTheEndAndWrongAgainShowsTheAnswerAndEndsTheLesson() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("want")
            lesson.waitFeedback()

            // Ainda falta a repetição: o botão é "Próximo exercício".
            assertEquals(ExerciseNextAction.NEXT, lesson.progress.nextAction)
            lesson.next()
            assertEquals(ExercisePhase.REPEAT_INTRO, lesson.progress.phase)
            assertTrue(lesson.state.inExercise)

            // Com a lacuna voltando, a etapa 3 escolhida antes vira etapa 1 de novo (D2).
            lesson.controller.selectStage(SubtitleStage.PORTUGUESE)
            lesson.repeatExercise()
            assertEquals(GAP_ID, lesson.exercise.id)
            assertEquals(2, lesson.progress.attemptNumber)
            assertEquals(ExercisePhase.ANSWERING, lesson.progress.phase)
            assertEquals(SubtitleStage.NONE, lesson.state.stage)
            assertTrue(lesson.progress.pendingRetries.isEmpty())

            lesson.type("wanna")
            assertTrue("errou de novo: mostra a resposta certa", lesson.progress.showsExpectedAnswer)
            assertEquals("gonna", requireNotNull(lesson.progress.outcome).expectedAnswer)
            lesson.waitFeedback()
            assertEquals("não volta uma terceira vez", ExerciseNextAction.FINISH, lesson.progress.nextAction)

            lesson.next()

            assertEquals(ExercisePhase.FINISHED, lesson.progress.phase)
            assertEquals(LessonResult(correctCount = 1, total = 2), lesson.state.result)
            assertFalse("o painel sai para a S-11 (05g)", lesson.state.inExercise)
            assertFalse(lesson.state.exerciseCollapsed)
            assertFalse(lesson.state.followCircleShown)
            assertEquals(listOf(1, 1, 2), lesson.recorded.map { it.attemptNumber })

            // A lição concluída não abre nada sozinha nem registra saída sem concluir.
            lesson.controller.togglePlay()
            lesson.endClip()
            assertNull(lesson.state.countdown)
            lesson.controller.exit(LessonExitReason.SWIPE)
            assertFalse(LessonEvents.LESSON_EXITED in lesson.events.names)
        }

    @Test
    fun aCorrectAnswerOnlyInTheRepeatDoesNotCount() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseWrong()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("going to")
            lesson.waitFeedback()
            lesson.next()
            assertEquals(ExercisePhase.REPEAT_INTRO, lesson.progress.phase)
            lesson.repeatExercise()
            assertEquals(CHOICE_ID, lesson.exercise.id)
            assertNull("a escolha recomeça sem opção marcada", lesson.progress.selectedOptionId)

            lesson.chooseCorrect()
            assertFalse(lesson.progress.showsExpectedAnswer)
            lesson.waitFeedback()
            lesson.next()

            assertEquals("só a primeira tentativa conta (D5)", LessonResult(correctCount = 1, total = 2), lesson.state.result)
        }

    @Test
    fun eachAttemptRecordsTheStageAndTheHelpsUsedSinceTheExerciseOpened() =
        runTest {
            val lesson = lesson()
            // Etapa 1 com legenda ligada à mão, 0,75x e uma repetição; depois o exercício pelo círculo.
            lesson.controller.toggleCaption()
            lesson.controller.toggleSlow()
            lesson.controller.repeat()
            lesson.controller.follow()
            lesson.chooseCorrect()

            val first = lesson.recorded.single()
            assertEquals(lesson.detail.id, first.lessonId)
            assertEquals(CHOICE_ID, first.exerciseId)
            assertEquals(CHOICE_EXERCISE.correctOptionId, first.answer)
            assertEquals(1, first.attemptNumber)
            assertEquals(1, first.subtitleStage)
            assertTrue(first.subtitleManuallyEnabled)
            assertTrue(first.slowPlaybackUsed)
            assertFalse(first.loopRangeUsed)
            assertEquals(1, first.replayCount)
            assertEquals(TEST_NOW.toString(), first.answeredAt)
            assertEquals("chave-1", first.idempotencyKey)

            lesson.waitFeedback()
            lesson.controller.toggleSlow()
            lesson.next()
            // Na lacuna, com a etapa 3 já liberada, o aluno escolhe a legenda em português e responde.
            lesson.controller.selectStage(SubtitleStage.PORTUGUESE)
            lesson.controller.selectStage(SubtitleStage.NONE)
            lesson.type("Gonna")

            val second = lesson.recorded.last()
            assertEquals(GAP_ID, second.exerciseId)
            assertEquals("Gonna", second.answer)
            assertEquals("a etapa mais alta desde que a lacuna abriu", 3, second.subtitleStage)
            assertFalse("a legenda da lacuna não foi ligada à mão", second.subtitleManuallyEnabled)
            assertFalse("0,75x desligado antes da lacuna", second.slowPlaybackUsed)
            assertEquals(0, second.replayCount)
            assertEquals("cada Tentativa tem a própria chave", "chave-2", second.idempotencyKey)
        }

    @Test
    fun exerciseAnsweredGoesToAnalyticsWithoutTheAnswer() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("meu texto gona")

            val answered =
                lesson.events.events
                    .filter { it.first == LessonEvents.EXERCISE_ANSWERED }
                    .map { it.second }
            assertEquals(2, answered.size)
            assertEquals(
                mapOf(
                    LessonEvents.PROP_LESSON_ID to lesson.detail.id,
                    LessonEvents.PROP_EXERCISE_ID to GAP_ID,
                    LessonEvents.PROP_ATTEMPT_NUMBER to 1,
                    LessonEvents.PROP_SUBTITLE_STAGE to 1,
                    LessonEvents.PROP_SUBTITLE_MANUALLY_ENABLED to false,
                    LessonEvents.PROP_SLOW_PLAYBACK_USED to false,
                    LessonEvents.PROP_REPLAY_COUNT to 0,
                    LessonEvents.PROP_LOOP_RANGE_USED to false,
                    LessonEvents.PROP_CORRECT to false,
                ),
                answered.last(),
            )
            val everything =
                lesson.events.events
                    .flatMap { it.second.values }
                    .map { it.toString() }
            assertFalse("nem a opção escolhida", CHOICE_EXERCISE.correctOptionId in everything)
            assertFalse("nem o texto digitado", everything.any { "gona" in it || "texto" in it })
        }

    @Test
    fun theSelectionAndTheResultStayWhenTheExerciseIsCollapsedAndReopened() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.controller.selectOption(CHOICE_EXERCISE.options[2].id)
            lesson.controller.collapseExercise()
            lesson.controller.follow()
            assertTrue(lesson.state.inExercise)
            assertEquals(CHOICE_EXERCISE.options[2].id, lesson.progress.selectedOptionId)
            assertTrue("voltar não gera Tentativa", lesson.recorded.isEmpty())

            // Conferir só com o exercício aberto, e uma vez só.
            lesson.controller.collapseExercise()
            lesson.controller.checkAnswer()
            assertTrue(lesson.recorded.isEmpty())
            lesson.controller.follow()
            lesson.controller.checkAnswer()
            lesson.controller.checkAnswer()
            lesson.advance(0)
            assertEquals(1, lesson.recorded.size)
        }

    @Test
    fun anEmptyGapAnswerIsNotChecked() =
        runTest {
            val lesson = lesson()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()

            lesson.type("   ")

            assertEquals(ExercisePhase.ANSWERING, lesson.progress.phase)
            assertEquals(1, lesson.recorded.size)
        }

    private fun lessonFromApi(exercises: List<ExerciseDto>): LessonDetail =
        LessonDto(
            id = "0197c9e0-1a00-7000-8000-000000000003",
            position = 3,
            title = "Vou pegar um café",
            cefrLevel = "A2",
            clip =
                ClipDto(
                    id = "clip",
                    durationMs = 6_000,
                    credit = CreditDto("Curta de exemplo 3", "cena 1, 0:42"),
                    playback = PlaybackDto("clip", "https://stream.example/clip.m3u8", "2026-11-29T13:00:00Z"),
                    transcriptCues = emptyList(),
                ),
            exercises = exercises,
        ).toLessonDetail()

    private companion object {
        val CHOICE_DTO =
            ExerciseDto(
                id = CHOICE_EXERCISE.id,
                position = 1,
                type = "meaning_choice",
                prompt = CHOICE_EXERCISE.prompt,
                options = CHOICE_EXERCISE.options.map { ChoiceOptionDto(it.id, it.text) },
                correctOptionId = CHOICE_EXERCISE.correctOptionId,
            )
        val GAP_DTO =
            ExerciseDto(
                id = GAP_EXERCISE.id,
                position = 2,
                type = "listen_gap",
                prompt = GAP_EXERCISE.prompt,
                gap = GapDto(GAP_EXERCISE.textBefore, GAP_EXERCISE.textAfter),
                expectedAnswer = GAP_EXERCISE.expectedAnswer,
                acceptedAnswers = GAP_EXERCISE.acceptedAnswers,
            )
    }
}
