package com.moonglish.app.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moonglish.app.data.attempts.AttemptRecorder
import com.moonglish.app.data.attempts.PendingAttempt
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ErrorExplanation
import com.moonglish.app.feature.lesson.ExplanationMediaController
import com.moonglish.app.feature.lesson.ExplanationMediaState
import com.moonglish.app.feature.lesson.ExplanationMediaSync
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonHold
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeExplanationPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.explanationDetail
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope

/**
 * A lição com a S-10 de verdade: um [LessonStageController] e um [ExplanationMediaController] ligados
 * como no `LessonFeedViewModel` ([ExplanationMediaSync]), com os players falsos, a rede falsa e o
 * relógio virtual de [scope]. [afterAdvance] deixa a tela de teste acompanhar (o `waitForIdle`).
 */
internal class ExplanationHarness(
    private val scope: TestScope,
    val detail: LessonDetail = explanationDetail(),
    private val afterAdvance: () -> Unit = {},
) {
    val player = FakeClipPlayer()
    val mediaPlayer = FakeExplanationPlayer()
    val repository = FakeLessonsRepository()
    val connectivity = FakeConnectivityMonitor()
    val events = RecordingAnalyticsEvents()
    val attempts = mutableListOf<PendingAttempt>()
    var screenReader = false

    val controller =
        LessonStageController(
            lessonId = detail.id,
            clip = detail.clip,
            player = player,
            renewPlayback = repository::renewPlayback,
            events = events,
            scope = scope,
            now = { TEST_NOW },
            isOnline = connectivity::isOnline,
            exercises = detail.exercises,
            // Tentativa na fila, sem resposta do servidor: vale a correção do aparelho (D4).
            recordAttempt =
                AttemptRecorder { attempt ->
                    attempts += attempt
                    null
                },
        )

    val media =
        ExplanationMediaController(
            player = mediaPlayer,
            renewPlayback = repository::renewPlayback,
            scope = scope,
            now = { TEST_NOW },
            isOnline = connectivity::isOnline,
            online = connectivity.online,
            screenReader = { screenReader },
        )

    init {
        val sync = ExplanationMediaSync(media) { detail }
        scope.launch { controller.state.collect(sync::onStage) }
    }

    val state: LessonStageState get() = controller.state.value
    val explanation: ErrorExplanation? get() = state.explanation
    val mediaState: ExplanationMediaState get() = media.state.value

    /** Liga as ações da página aos dois controladores, como o `LessonFeedViewModel`. */
    val actions =
        object : LessonActions {
            override fun onTogglePlay() = controller.togglePlay()

            override fun onFollow() = controller.follow()

            override fun onSelectOption(optionId: String) = controller.selectOption(optionId)

            override fun onCheckAnswer(typedAnswer: String) = controller.checkAnswer(typedAnswer)

            override fun onContinueAfterAnswer() = controller.continueAfterAnswer()

            override fun onStartRepeat() = controller.startRepeat()

            override fun onOptionsVisibilityChanged(open: Boolean) = controller.setHold(LessonHold.OPTIONS, open)

            override fun onCloseExplanation() = controller.closeExplanation()

            override fun onOpenOccurrence(index: Int) = media.openOccurrence(index)

            override fun onShowOccurrence(index: Int) = media.showOccurrence(index)

            override fun onCloseOccurrence() = media.closeOccurrence()

            override fun onToggleOccurrencePlay() = media.toggleOccurrencePlay()

            override fun onRepeatOccurrence() = media.repeatOccurrence()

            override fun onRetryOccurrence(index: Int) = media.retryOccurrence(index)

            override fun onToggleSlowListen() = media.toggleSlowListen()
        }

    /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca sozinha depois do encaixe. */
    fun startPlaying() {
        controller.start(LessonArrival.OPEN, screenReaderOn = false)
        controller.setAutoPlayAllowed(true)
        scope.testScheduler.runCurrent()
        player.emit(ClipPlayerEvent.Ready(detail.clip.id))
        advance(SETTLE_MILLIS)
    }

    fun advance(millis: Long) {
        scope.testScheduler.advanceTimeBy(millis)
        scope.testScheduler.runCurrent()
        afterAdvance()
    }

    /** Abre a escolha pelo círculo Seguir e marca uma opção errada; a S-10 abre 0,9 s depois. */
    fun answerChoiceWrong(waitForExplanation: Boolean = true) {
        controller.follow()
        controller.selectOption(CHOICE_EXERCISE.options.first { it.id != CHOICE_EXERCISE.correctOptionId }.id)
        controller.checkAnswer()
        advance(0)
        if (waitForExplanation) advance(WRONG_FEEDBACK_MILLIS + 1)
    }

    fun answerChoiceCorrect() {
        controller.follow()
        controller.selectOption(CHOICE_EXERCISE.correctOptionId)
        controller.checkAnswer()
        advance(CORRECT_FEEDBACK_MILLIS + 1)
    }

    fun typeGap(answer: String) {
        controller.checkAnswer(answer)
        advance(0)
    }

    fun next() {
        controller.continueAfterAnswer()
        advance(0)
    }

    /** O player da S-10 avisa que a mídia carregada está pronta. */
    fun mediaReady() {
        mediaPlayer.emit(ClipPlayerEvent.Ready(checkNotNull(mediaPlayer.loadedClipId)))
        advance(0)
    }

    /**
     * A página da lição como o feed mostra, com a S-10 e o player de ocorrência. "Remover animações"
     * vem da configuração do aparelho (`ANIMATOR_DURATION_SCALE`), como no app.
     */
    @Composable
    fun Page() {
        val session by controller.state.collectAsStateWithLifecycle()
        val position by controller.position.collectAsStateWithLifecycle()
        val explanationMedia by media.state.collectAsStateWithLifecycle()
        val explanationPosition by media.position.collectAsStateWithLifecycle()
        MoonglishTheme(darkTheme = true) {
            LessonPage(
                lesson = TodayLesson(id = detail.id, workTitle = detail.clip.credit.workTitle, cefrLevel = "A2", completed = false),
                onNext = {},
                onPrevious = null,
                detail = LessonDetailState.Loaded(detail),
                isActive = true,
                session = session,
                actions = actions,
                positionMs = { position },
                explanationMedia = explanationMedia,
                explanationPosition = { explanationPosition },
            )
        }
    }

    val stage: SubtitleStage get() = state.stage

    companion object {
        const val SETTLE_MILLIS = 301L
        const val WRONG_FEEDBACK_MILLIS = 900L
        const val CORRECT_FEEDBACK_MILLIS = 1_200L
    }
}
