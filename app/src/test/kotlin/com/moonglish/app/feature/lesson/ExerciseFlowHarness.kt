package com.moonglish.app.feature.lesson

import com.moonglish.app.data.attempts.AttemptRecorder
import com.moonglish.app.data.attempts.AttemptResult
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.attempts.GradedAttempt
import com.moonglish.app.data.attempts.PendingAttempt
import com.moonglish.app.data.completions.CompletionRecorder
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * A lição em andamento com os 2 exercícios do contrato (`licao-gonna`), um player falso, relógio
 * virtual e uma fila de Tentativas falsa: [recorded] guarda o que a lição entregou e [server] decide a
 * correção do servidor (por padrão, a mesma regra do aparelho; `null` é Tentativa na fila).
 * [recordCompletion] e [newCompletionKey] recebem a conclusão da S-11 (05g); por padrão, nada é guardado.
 * [zone] é o fuso do celular e [dailyGoal] recebe a conclusão para a meta do dia (Progresso diário).
 * [correctExercises] e [gradedAttempts] são os acertos do aparelho e as correções que o servidor manda
 * depois (lição refeita, ticket 05); [keyPrefix] separa as chaves das Tentativas de duas visitas.
 * [inARow] são as seguidas do dia (05f), que duas lições do mesmo teste podem dividir; [firstAnswers], os
 * exercícios já respondidos no aparelho (08b), e [swipeHints], a contagem da dica de deslizar (08b), também.
 */
internal class ExerciseFlowHarness(
    private val scope: TestScope,
    val detail: LessonDetail = lessonDetail(),
    recordCompletion: CompletionRecorder = CompletionRecorder.None,
    newCompletionKey: () -> String = { UUID.randomUUID().toString() },
    zone: () -> ZoneId = { ZoneOffset.UTC },
    dailyGoal: DailyGoalRecorder = DailyGoalRecorder.None,
    correctExercises: CorrectExercises = CorrectExercises(),
    gradedAttempts: Flow<GradedAttempt> = emptyFlow(),
    private val keyPrefix: String = "chave",
    inARow: InARowCounter = InARowCounter.inMemory(),
    firstAnswers: FirstAnswers = FirstAnswers.inMemory(),
    swipeHints: SwipeHintCounter = SwipeHintCounter.inMemory(),
) {
    val player = FakeClipPlayer()
    val events = RecordingAnalyticsEvents()
    val recorded = mutableListOf<PendingAttempt>()
    var online = true

    /** Quanto o servidor demora para responder (tempo virtual). */
    var serverDelayMillis = 0L

    var server: (PendingAttempt) -> AttemptResult? = { attempt ->
        val exercise = detail.exercises.first { it.id == attempt.exerciseId }
        val grade = AnswerGrader.grade(exercise, attempt.answer)
        AttemptResult(attempt.exerciseId, attempt.attemptNumber, grade.correct, grade.expectedAnswer)
    }

    private var keys = 0

    val controller: LessonStageController =
        LessonStageController(
            lessonId = detail.id,
            clip = detail.clip,
            player = player,
            renewPlayback = FakeLessonsRepository()::renewPlayback,
            events = events,
            scope = scope.backgroundScope,
            now = { TEST_NOW },
            isOnline = { online },
            exercises = detail.exercises,
            recordAttempt =
                AttemptRecorder { attempt ->
                    recorded += attempt
                    delay(serverDelayMillis)
                    server(attempt)
                },
            newAttemptKey = { "$keyPrefix-${++keys}" },
            recordCompletion = recordCompletion,
            newCompletionKey = newCompletionKey,
            zone = zone,
            dailyGoal = dailyGoal,
            correctExercises = correctExercises,
            gradedAttempts = gradedAttempts,
            elapsedMillis = { scope.testScheduler.currentTime },
            inARow = inARow,
            firstAnswers = firstAnswers,
            swipeHints = swipeHints,
        )

    val state: LessonStageState get() = controller.state.value
    val progress: ExerciseProgress get() = requireNotNull(state.exercise)
    val exercise: Exercise get() = detail.exercises[progress.index]

    /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca. */
    fun startPlaying() {
        controller.start(LessonArrival.OPEN, screenReaderOn = false)
        controller.setAutoPlayAllowed(true)
        scope.runCurrent()
        player.emit(ClipPlayerEvent.Ready(detail.clip.id))
        scope.runCurrent()
        advance(301)
    }

    fun advance(millis: Long) {
        scope.advanceTimeBy(millis)
        scope.runCurrent()
    }

    fun endClip() {
        player.emit(ClipPlayerEvent.Ended(detail.clip.id))
        scope.runCurrent()
    }

    /** Etapa 1 inteira, contagem até a etapa 2, etapa 2 inteira e contagem até o exercício (D1, P39). */
    fun watchUntilTheExercise() {
        endClip()
        advance(5_001)
        endClip()
        advance(5_001)
    }

    fun choose(optionId: String) {
        controller.selectOption(optionId)
        controller.checkAnswer()
        scope.runCurrent()
    }

    fun chooseCorrect() = choose(CHOICE_EXERCISE.correctOptionId)

    fun chooseWrong() = choose(CHOICE_EXERCISE.options.first { it.id != CHOICE_EXERCISE.correctOptionId }.id)

    fun type(answer: String) {
        controller.checkAnswer(answer)
        scope.runCurrent()
    }

    /** Espera a pausa do D1 depois da resposta: o botão de seguir aparece. */
    fun waitFeedback() = advance(1_201)

    /** "Próximo exercício" ou "Ver resultado". */
    fun next() {
        controller.continueAfterAnswer()
        scope.runCurrent()
    }

    fun repeatExercise() {
        controller.startRepeat()
        scope.runCurrent()
    }

    companion object {
        val GAP_ID = GAP_EXERCISE.id
        val CHOICE_ID = CHOICE_EXERCISE.id
    }
}
