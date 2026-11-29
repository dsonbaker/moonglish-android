package com.moonglish.app.feature.lesson

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.Media3ClipPlayer
import com.moonglish.app.media.PreloadRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/** Detalhe de uma lição do feed (`getLesson`): carregando, pronto ou com falha. */
sealed interface LessonDetailState {
    data object Loading : LessonDetailState

    data class Loaded(
        val detail: LessonDetail,
    ) : LessonDetailState

    data class Failed(
        val offline: Boolean,
    ) : LessonDetailState
}

/**
 * O que as páginas do feed precisam além da lista: o detalhe de cada lição já buscada (a da tela e
 * as 2 seguintes) e o estado da lição em andamento, que só existe na página encaixada.
 */
data class LessonFeedState(
    val details: Map<String, LessonDetailState> = emptyMap(),
    val activeLessonId: String? = null,
    val active: LessonStageState? = null,
)

/** Ações da página da lição (S-09). Os padrões vazios servem para prévias e testes de tela. */
interface LessonActions {
    /** A página [index] encaixou no feed de [lessonIds] (o item de fim não tem id). */
    fun onPageSettled(
        index: Int,
        lessonIds: List<String>,
        arrival: LessonArrival,
    ) = Unit

    fun onTogglePlay() = Unit

    fun onRepeat() = Unit

    fun onToggleSlow() = Unit

    fun onToggleCaption() = Unit

    fun onSelectStage(stage: SubtitleStage) = Unit

    fun onSkipToExercise() = Unit

    fun onCountdownGoNow() = Unit

    fun onCountdownTogglePause() = Unit

    fun onStageMenuVisibilityChanged(open: Boolean) = Unit

    /** "Tentar de novo" no erro do trecho ou do detalhe. */
    fun onRetryLesson() = Unit

    fun onScreenReaderChanged(enabled: Boolean) = Unit

    companion object None : LessonActions
}

/**
 * Lições do feed de Hoje (S-05/S-09): busca o detalhe da lição da tela e das 2 seguintes, deixa os
 * trechos delas pré-carregados no player e conduz a lição da página encaixada.
 *
 * - Deslizar para outra lição ou trocar de aba: sai sem confirmação, o trecho para e o progresso
 *   parcial é descartado; `lesson_exited` registra o passo (F1). Na volta, a lição recomeça.
 * - Segundo plano: o trecho pausa e, na volta, fica pausado; não conta como saída (Q5).
 * - O trecho só toca sozinho com a S-40 resolvida (Q1).
 */
class LessonFeedViewModel(
    private val repository: LessonsRepository,
    private val player: ClipPlayer,
    private val events: AnalyticsEvents,
    private val connectivity: ConnectivityMonitor,
    private val now: () -> Instant = Instant::now,
    private val timing: LessonTiming = LessonTiming(),
) : ViewModel(),
    LessonActions {
    private val _state = MutableStateFlow(LessonFeedState())
    val state: StateFlow<LessonFeedState> = _state.asStateFlow()

    /** Posição contínua do trecho da página encaixada, só para a legenda e a barra de tempo. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    /** O player do Media3 para a superfície de vídeo da página encaixada. */
    val mediaPlayer: Player? get() = player.mediaPlayer

    private var lessonIds: List<String> = emptyList()
    private var currentIndex = -1
    private var todayVisible = true
    private var playbackAllowed = false
    private var screenReader = false
    private var inBackground = false
    private var pendingArrival = LessonArrival.OPEN

    private var controller: LessonStageController? = null
    private var controllerScope: CoroutineScope? = null
    private val detailJobs = mutableMapOf<String, Job>()

    override fun onPageSettled(
        index: Int,
        lessonIds: List<String>,
        arrival: LessonArrival,
    ) {
        this.lessonIds = lessonIds
        val lessonId = lessonIds.getOrNull(index)
        if (index == currentIndex && lessonId == _state.value.activeLessonId) return
        currentIndex = index
        exitActive(LessonExitReason.SWIPE)
        loadDetailsAround(index)
        if (lessonId != null && todayVisible) startLesson(lessonId, arrival)
        refreshPreload()
    }

    /** Trocar de aba sai da lição; voltar para Hoje recomeça a lição da página da etapa 1. */
    fun onTodayVisibilityChanged(visible: Boolean) {
        if (visible == todayVisible) return
        todayVisible = visible
        if (!visible) {
            exitActive(LessonExitReason.TAB)
        } else {
            lessonIds.getOrNull(currentIndex)?.let { startLesson(it, LessonArrival.OPEN) }
        }
    }

    /** Q1: o trecho só começa sozinho depois da resposta à S-40 (e 300 ms depois de ela sair). */
    fun setPlaybackAllowed(allowed: Boolean) {
        playbackAllowed = allowed
        controller?.setAutoPlayAllowed(allowed)
    }

    fun onAppBackground() {
        inBackground = true
        controller?.setHold(LessonHold.BACKGROUND, true)
    }

    fun onAppForeground() {
        inBackground = false
        controller?.setHold(LessonHold.BACKGROUND, false)
    }

    override fun onScreenReaderChanged(enabled: Boolean) {
        screenReader = enabled
    }

    override fun onTogglePlay() {
        controller?.togglePlay()
    }

    override fun onRepeat() {
        controller?.repeat()
    }

    override fun onToggleSlow() {
        controller?.toggleSlow()
    }

    override fun onToggleCaption() {
        controller?.toggleCaption()
    }

    override fun onSelectStage(stage: SubtitleStage) {
        controller?.selectStage(stage)
    }

    override fun onSkipToExercise() {
        controller?.skipToExercise()
    }

    override fun onCountdownGoNow() {
        controller?.countdownGoNow()
    }

    override fun onCountdownTogglePause() {
        controller?.countdownTogglePause()
    }

    override fun onStageMenuVisibilityChanged(open: Boolean) {
        controller?.setHold(LessonHold.MENU, open)
    }

    override fun onRetryLesson() {
        val lessonId = _state.value.activeLessonId ?: return
        val active = controller
        if (active != null) {
            active.retry()
        } else {
            loadDetail(lessonId, force = true)
        }
    }

    override fun onCleared() {
        controllerScope?.cancel()
        player.release()
    }

    private fun startLesson(
        lessonId: String,
        arrival: LessonArrival,
    ) {
        if (_state.value.activeLessonId == lessonId && controller != null) return
        pendingArrival = arrival
        _state.update { it.copy(activeLessonId = lessonId, active = null) }
        when (val detail = _state.value.details[lessonId]) {
            is LessonDetailState.Loaded -> startController(lessonId, detail.detail)
            is LessonDetailState.Failed -> loadDetail(lessonId, force = true)
            LessonDetailState.Loading, null -> loadDetail(lessonId, force = false)
        }
    }

    /** [lessonId] é o id da página do feed (o pedido em `getLesson`), que identifica a lição nos eventos. */
    private fun startController(
        lessonId: String,
        detail: LessonDetail,
    ) {
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        val lesson =
            LessonStageController(
                lessonId = lessonId,
                clip = detail.clip,
                player = player,
                renewPlayback = repository::renewPlayback,
                events = events,
                scope = scope,
                now = now,
                isOnline = connectivity::isOnline,
                timing = timing,
                onPlaybackRenewed = { playback -> rememberPlayback(lessonId, playback) },
            )
        controllerScope = scope
        controller = lesson
        scope.launch { lesson.state.collect { stage -> _state.update { it.copy(active = stage) } } }
        scope.launch { lesson.position.collect { _position.value = it } }
        lesson.start(pendingArrival, screenReader)
        lesson.setAutoPlayAllowed(playbackAllowed)
        if (inBackground) lesson.setHold(LessonHold.BACKGROUND, true)
    }

    private fun exitActive(reason: LessonExitReason) {
        controller?.exit(reason)
        controllerScope?.cancel()
        controller = null
        controllerScope = null
        if (_state.value.activeLessonId != null) _state.update { it.copy(activeLessonId = null, active = null) }
    }

    /** A página da tela e as 2 seguintes (H2); nada além disso (plano de teste LI-H2-11). */
    private fun loadDetailsAround(index: Int) {
        (index..index + PRELOAD_AHEAD).forEach { position ->
            lessonIds.getOrNull(position)?.let { loadDetail(it, force = false) }
        }
    }

    private fun loadDetail(
        lessonId: String,
        force: Boolean,
    ) {
        val current = _state.value.details[lessonId]
        if (current is LessonDetailState.Loaded) return
        if (detailJobs[lessonId]?.isActive == true) return
        if (current is LessonDetailState.Failed && !force) return
        _state.update { it.copy(details = it.details + (lessonId to LessonDetailState.Loading)) }
        detailJobs[lessonId] =
            viewModelScope.launch {
                val loaded =
                    when (val result = repository.lesson(lessonId)) {
                        is ApiResult.Success -> LessonDetailState.Loaded(result.value)
                        is ApiResult.Failure -> LessonDetailState.Failed(offline = !connectivity.isOnline())
                    }
                _state.update { it.copy(details = it.details + (lessonId to loaded)) }
                if (loaded is LessonDetailState.Loaded && lessonId == _state.value.activeLessonId && controller == null) {
                    startController(lessonId, loaded.detail)
                }
                refreshPreload()
            }
    }

    private fun rememberPlayback(
        lessonId: String,
        playback: Playback,
    ) {
        _state.update { state ->
            val loaded = state.details[lessonId] as? LessonDetailState.Loaded ?: return@update state
            val detail = loaded.detail.copy(clip = loaded.detail.clip.copy(playback = playback))
            state.copy(details = state.details + (lessonId to LessonDetailState.Loaded(detail)))
        }
    }

    /**
     * Deixa prontos os trechos das 2 lições seguintes com URL ainda válida. O trecho da página da
     * tela fica de fora: ele é carregado pelo player, não pela pré-carga.
     */
    private fun refreshPreload() {
        if (currentIndex < 0) return
        val playingClipId =
            _state.value.activeLessonId
                ?.let { (_state.value.details[it] as? LessonDetailState.Loaded)?.detail?.clip?.id }
        val requests =
            (currentIndex + 1..currentIndex + PRELOAD_AHEAD).mapNotNull { position ->
                val id = lessonIds.getOrNull(position) ?: return@mapNotNull null
                val detail = (_state.value.details[id] as? LessonDetailState.Loaded)?.detail ?: return@mapNotNull null
                val playback = detail.clip.playback
                when {
                    detail.clip.id == playingClipId -> null
                    playback.isExpiredAt(now()) -> null
                    else -> PreloadRequest(position, detail.clip.id, playback.hlsUrl)
                }
            }
        player.preload(requests, currentIndex)
    }

    companion object {
        private const val PRELOAD_AHEAD = 2

        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    LessonFeedViewModel(
                        repository = app.container.lessonsRepository,
                        player = Media3ClipPlayer(app),
                        events = app.analytics,
                        connectivity = app.container.connectivity,
                    )
                }
            }
    }
}
