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
import com.moonglish.app.media.PreloadWindow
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
 * as da janela de pré-carga: a anterior e as 2 seguintes) e o estado da lição em andamento, que só
 * existe na página encaixada.
 */
data class LessonFeedState(
    val details: Map<String, LessonDetailState> = emptyMap(),
    val activeLessonId: String? = null,
    val active: LessonStageState? = null,
)

/**
 * O estado do trecho que a página de uma lição mostra (estados.md seção 10): `null` fora da página
 * encaixada ([isActive]); Carregando enquanto a lição da página ainda não começou.
 */
fun pageClipStatus(
    isActive: Boolean,
    detail: LessonDetailState?,
    session: LessonStageState?,
): ClipStatus? =
    when {
        !isActive -> null
        detail is LessonDetailState.Failed -> ClipStatus.Failed(detail.offline)
        session == null -> ClipStatus.Loading
        else -> session.clipStatus
    }

/** O estado do trecho na página da lição [lessonId], como a tela de Hoje mostra ([pageClipStatus]). */
fun LessonFeedState.clipStatusOf(lessonId: String): ClipStatus? =
    pageClipStatus(
        isActive = lessonId == activeLessonId,
        detail = details[lessonId],
        session = active?.takeIf { it.lessonId == lessonId },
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

    /** Toque simples em Repetir (ou o primeiro de um toque duplo): volta ao início na hora (P38a). */
    fun onRepeat() = Unit

    /**
     * Segundo toque de um toque duplo em Repetir, ou a ação "Ligar laço"/"Desligar laço" do leitor de
     * tela (P38a, P38c). Devolve o estado novo do laço, para a vibração e o anúncio, ou `null` quando
     * nada mudou (com um pedaço escolhido, por exemplo).
     */
    fun onToggleLoop(): Boolean? = null

    fun onToggleSlow() = Unit

    fun onToggleCaption() = Unit

    fun onSelectStage(stage: SubtitleStage) = Unit

    /**
     * Toque no círculo Seguir (P39): com o anel correndo, segue na hora para o destino da contagem;
     * parado, abre o exercício na etapa atual ou, com o exercício recolhido, o mesmo exercício (P40a).
     */
    fun onFollow() = Unit

    /** Seta "Recolher exercício" no topo do painel (P33b). */
    fun onCollapseExercise() = Unit

    fun onStageMenuVisibilityChanged(open: Boolean) = Unit

    /** O aluno começou a arrastar a bolinha [handle] da barra de tempo (P36b). */
    fun onLoopDragStart(handle: LoopHandle) = Unit

    /** A bolinha [handle] está sob o dedo, no ponto [positionMs] do trecho. */
    fun onLoopDrag(
        handle: LoopHandle,
        positionMs: Long,
    ) = Unit

    /**
     * Soltou a bolinha [handle]; [settleMillis] é o tempo do encaixe deslizando até a ponta. Devolve
     * se ela encaixou na ponta, para a vibração leve (P36e).
     */
    fun onLoopDragEnd(
        handle: LoopHandle,
        settleMillis: Long,
    ): Boolean = false

    /** Um passo de 0,5 s da bolinha [handle] pelo leitor de tela ou pelo teclado (P36g). */
    fun onLoopStep(
        handle: LoopHandle,
        forward: Boolean,
    ) = Unit

    /** "Tentar de novo" no erro do trecho ou do detalhe. */
    fun onRetryLesson() = Unit

    fun onScreenReaderChanged(enabled: Boolean) = Unit

    /**
     * "Tempo para agir" das configurações de acessibilidade para a contagem do círculo Seguir, já
     * calculado sobre os 5 s (P39d): a contagem nunca fica abaixo dele.
     */
    fun onActionTimeoutChanged(millis: Long) = Unit

    /** O feed está sendo arrastado ou ainda se move: a contagem do círculo Seguir fica pausada (seção 5). */
    fun onFeedDragChanged(dragging: Boolean) = Unit

    companion object None : LessonActions
}

/**
 * Lições do feed de Hoje (S-05/S-09): busca o detalhe da lição da tela e da janela de pré-carga (a
 * anterior e as 2 seguintes, P30a), deixa os trechos delas pré-carregados no player e conduz a
 * lição da página encaixada. A lição que chega pré-carregada começa sem o estado Carregando (P30b).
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

    /** O player do Media3 de cada página que tem um (a da tela e as vizinhas), para a superfície de vídeo. */
    val pagePlayers: StateFlow<Map<Int, Player>> get() = player.pagePlayers

    /**
     * Páginas cujo vídeo já mostra o primeiro quadro do trecho; nas outras, a imagem borrada do
     * `poster_blurhash` cobre o vídeo (P31c).
     */
    val firstFramePages: StateFlow<Set<Int>> get() = player.firstFramePages

    private var lessonIds: List<String> = emptyList()
    private var currentIndex = -1
    private var todayVisible = true
    private var playbackAllowed = false
    private var screenReader = false
    private var actionTimeoutMillis = 0L
    private var inBackground = false
    private var feedDragging = false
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
        // Antes de a lição começar: o player da página nova passa a ser o da tela, e a vizinha já
        // preparada toca sem Carregando (P30b).
        refreshPreload()
        if (lessonId != null && todayVisible) startLesson(lessonId, arrival)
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
        controller?.setScreenReader(enabled)
    }

    override fun onActionTimeoutChanged(millis: Long) {
        actionTimeoutMillis = millis
        controller?.setActionTimeout(millis)
    }

    override fun onFeedDragChanged(dragging: Boolean) {
        if (dragging == feedDragging) return
        feedDragging = dragging
        controller?.setHold(LessonHold.FEED_DRAG, dragging)
    }

    override fun onTogglePlay() {
        controller?.togglePlay()
    }

    override fun onRepeat() {
        controller?.repeat()
    }

    override fun onToggleLoop(): Boolean? = controller?.toggleLoop()

    override fun onToggleSlow() {
        controller?.toggleSlow()
    }

    override fun onToggleCaption() {
        controller?.toggleCaption()
    }

    override fun onSelectStage(stage: SubtitleStage) {
        controller?.selectStage(stage)
    }

    override fun onFollow() {
        controller?.follow()
    }

    override fun onCollapseExercise() {
        controller?.collapseExercise()
    }

    override fun onStageMenuVisibilityChanged(open: Boolean) {
        controller?.setHold(LessonHold.MENU, open)
    }

    override fun onLoopDragStart(handle: LoopHandle) {
        controller?.startLoopDrag(handle)
    }

    override fun onLoopDrag(
        handle: LoopHandle,
        positionMs: Long,
    ) {
        controller?.dragLoopHandle(handle, positionMs)
    }

    override fun onLoopDragEnd(
        handle: LoopHandle,
        settleMillis: Long,
    ): Boolean = controller?.releaseLoopHandle(handle, settleMillis) ?: false

    override fun onLoopStep(
        handle: LoopHandle,
        forward: Boolean,
    ) {
        controller?.stepLoopHandle(handle, forward)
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
        when (val detail = _state.value.details[lessonId]) {
            // A página passa a ser a da lição já com o estado inicial dela (sem um Carregando no meio).
            is LessonDetailState.Loaded -> startController(lessonId, detail.detail)
            is LessonDetailState.Failed -> {
                _state.update { it.copy(activeLessonId = lessonId, active = null) }
                loadDetail(lessonId, force = true)
            }
            LessonDetailState.Loading, null -> {
                _state.update { it.copy(activeLessonId = lessonId, active = null) }
                loadDetail(lessonId, force = false)
            }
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
        lesson.setActionTimeout(actionTimeoutMillis)
        lesson.start(pendingArrival, screenReader)
        lesson.setAutoPlayAllowed(playbackAllowed)
        if (inBackground) lesson.setHold(LessonHold.BACKGROUND, true)
        if (feedDragging) lesson.setHold(LessonHold.FEED_DRAG, true)
        _state.update { it.copy(activeLessonId = lessonId, active = lesson.state.value) }
        scope.launch { lesson.state.collect { stage -> _state.update { it.copy(active = stage) } } }
        scope.launch { lesson.position.collect { _position.value = it } }
    }

    private fun exitActive(reason: LessonExitReason) {
        controller?.exit(reason)
        controllerScope?.cancel()
        controller = null
        controllerScope = null
        if (_state.value.activeLessonId != null) _state.update { it.copy(activeLessonId = null, active = null) }
    }

    /**
     * A página da tela e a janela de pré-carga (a seguinte, a anterior e a outra seguinte, P30a);
     * nada além disso (plano de teste LI-H2-11).
     */
    private fun loadDetailsAround(index: Int) {
        (listOf(index) + PreloadWindow.around(index, lessonIds.size)).forEach { position ->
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
     * Deixa prontos os trechos da janela de pré-carga (a anterior e as 2 seguintes, P30a) com URL
     * ainda válida. O trecho da página da tela fica de fora: ele é carregado pelo player, não pela
     * pré-carga (e o mesmo trecho em outra página também, o mock responde o mesmo para toda lição).
     */
    private fun refreshPreload() {
        if (currentIndex < 0) return
        val screenClipId = lessonIds.getOrNull(currentIndex)?.let { loadedDetail(it)?.clip?.id }
        val requests =
            PreloadWindow.around(currentIndex, lessonIds.size).mapNotNull { position ->
                val detail = loadedDetail(lessonIds[position]) ?: return@mapNotNull null
                val playback = detail.clip.playback
                when {
                    detail.clip.id == screenClipId -> null
                    playback.isExpiredAt(now()) -> null
                    else -> PreloadRequest(position, detail.clip.id, playback.hlsUrl)
                }
            }
        player.preload(requests, currentIndex)
    }

    private fun loadedDetail(lessonId: String): LessonDetail? = (_state.value.details[lessonId] as? LessonDetailState.Loaded)?.detail

    companion object {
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
