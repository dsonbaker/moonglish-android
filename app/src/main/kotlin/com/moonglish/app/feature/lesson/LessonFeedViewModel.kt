package com.moonglish.app.feature.lesson

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.attempts.AttemptRecorder
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.attempts.GradedAttempt
import com.moonglish.app.data.completions.CompletionRecorder
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.data.reminder.ReminderAwareGoalRecorder
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.data.reports.ContentReportSender
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ExplanationPlayer
import com.moonglish.app.media.Media3ClipPlayer
import com.moonglish.app.media.Media3ExplanationPlayer
import com.moonglish.app.media.PreloadRequest
import com.moonglish.app.media.PreloadWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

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
    /**
     * O aparelho está sem rede. Com o trecho já carregado, a lição segue e a página avisa que as
     * respostas vão ser enviadas quando a conexão voltar (D4, estados.md seção 10).
     */
    val offline: Boolean = false,
    /** As ocorrências e as mídias da Explicação do erro (S-10) da lição em andamento. */
    val explanationMedia: ExplanationMediaState = ExplanationMediaState(),
    /** "Reportar problema" (S-12) da lição em andamento e a confirmação esperando o Snackbar. */
    val report: ContentReportState = ContentReportState(),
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

    /**
     * A página "Meta do dia cumprida" encaixou logo depois da lição [afterIndex] de [lessonIds]: a lição
     * sai como ao deslizar para outra página, e a janela de pré-carga continua em volta dela, para a
     * próxima lição começar pronta em "Mais uma lição" (Progresso diário, Q2).
     */
    fun onStopPageSettled(
        afterIndex: Int,
        lessonIds: List<String>,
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

    /**
     * O menu "Mais opções" ou o sheet "Créditos do trecho" abriu ou fechou ([open] vale enquanto um
     * dos dois está na tela): pausa o trecho e a contagem, sem Tentativa nem evento (P41c).
     */
    fun onOptionsVisibilityChanged(open: Boolean) = Unit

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
     * A página encaixada da lição [lessonId] tem ([available]) ou não a próxima lição logo abaixo, com "Próxima lição"
     * na S-11: sem ela, a S-11 não traz a dica de deslizar e a dica não se gasta (08e).
     */
    fun onNextLessonChanged(
        lessonId: String,
        available: Boolean,
    ) = Unit

    /**
     * "Tempo para agir" das configurações de acessibilidade para a contagem do círculo Seguir, já
     * calculado sobre os 5 s (P39d): a contagem nunca fica abaixo dele.
     */
    fun onActionTimeoutChanged(millis: Long) = Unit

    /** O feed está sendo arrastado ou ainda se move: a contagem do círculo Seguir fica pausada (seção 5). */
    fun onFeedDragChanged(dragging: Boolean) = Unit

    /** Marca a opção [optionId] no exercício de escolha (H5). */
    fun onSelectOption(optionId: String) = Unit

    /** "Conferir resposta"; [typedAnswer] é o texto da lacuna (vazio na escolha). */
    fun onCheckAnswer(typedAnswer: String) = Unit

    /** "Próximo exercício" ou "Ver resultado". */
    fun onContinueAfterAnswer() = Unit

    /** "Responder de novo" na repetição do fim (H8). */
    fun onStartRepeat() = Unit

    /** "Continuar", arrastar para fechar ou o voltar do sistema na Explicação do erro (S-10). */
    fun onCloseExplanation() = Unit

    /** Toque na ocorrência [index] da S-10: abre o player em tela cheia nela (seção 11.1). */
    fun onOpenOccurrence(index: Int) = Unit

    /** O mini-feed do player de ocorrência encaixou na ocorrência [index]. */
    fun onShowOccurrence(index: Int) = Unit

    /** X, voltar do sistema ou Esc no player de ocorrência: volta à S-10. */
    fun onCloseOccurrence() = Unit

    /** Tocar e pausar a ocorrência em tela cheia (também o toque no vídeo). */
    fun onToggleOccurrencePlay() = Unit

    /** "Repetir" na ocorrência em tela cheia. */
    fun onRepeatOccurrence() = Unit

    /** "Tentar de novo" na ocorrência [index], no card ou na página do player. */
    fun onRetryOccurrence(index: Int) = Unit

    /** "Ouvir a 0,75x" na S-10: toca ou pausa o trecho da lição mais devagar. */
    fun onToggleSlowListen() = Unit

    /** "Reportar problema" no menu "Mais opções" ou na S-10: abre a S-12 com o trecho pausado. */
    fun onOpenReport(source: ReportSource) = Unit

    /** Escolha de uma categoria na S-12. */
    fun onSelectReportCategory(category: ContentReportCategory) = Unit

    /** "Enviar reporte" ou "Tentar de novo" na S-12, com o texto do campo (nunca vai para log). */
    fun onSendReport(text: String) = Unit

    /** A S-12 saiu da tela: Cancelar, arrastar, tocar fora, voltar ou o fim do envio. */
    fun onCloseReport() = Unit

    /** O Snackbar "Reporte enviado. Obrigado por avisar." já foi mostrado. */
    fun onReportConfirmationShown() = Unit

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
 * - Cada resposta vai para [attempts], a fila de Tentativas do processo, que sobrevive à saída da
 *   lição e ao app fechado (D4, Q6).
 * - A lição concluída (S-11) vai para [completions], a fila de conclusões do processo, com a chave da
 *   execução (H8); deslizar para fora da S-11 não cancela o envio.
 * - "Reportar problema" (S-12) envia por [reports] o Reporte da lição em andamento ([ContentReportController]).
 * - A conclusão passa por [dailyGoal] (a meta do dia da S-11), com o dia no fuso [zone] do celular.
 * - Lição refeita (Progresso diário H5): [correctExercises] guarda os acertos feitos no aparelho (0 XP ao
 *   refazer) e [gradedAttempts] traz as correções do servidor que chegam depois, com o `xp_earned` que vale.
 */
class LessonFeedViewModel(
    private val repository: LessonsRepository,
    private val player: ClipPlayer,
    private val events: AnalyticsEvents,
    private val connectivity: ConnectivityMonitor,
    private val now: () -> Instant = Instant::now,
    private val timing: LessonTiming = LessonTiming(),
    private val attempts: AttemptRecorder = AttemptRecorder.None,
    private val completions: CompletionRecorder = CompletionRecorder.None,
    private val explanationPlayer: ExplanationPlayer = ExplanationPlayer.None,
    private val reports: ContentReportSender = ContentReportSender.None,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val dailyGoal: DailyGoalRecorder = DailyGoalRecorder.None,
    private val correctExercises: CorrectExercises = CorrectExercises(),
    private val gradedAttempts: Flow<GradedAttempt> = emptyFlow(),
    /** As seguidas do dia, de uma lição para a outra (05f). */
    private val inARow: InARowCounter = InARowCounter.inMemory(),
    /** Os exercícios já respondidos no aparelho: só a primeira resposta a cada um conta para as seguidas (08b). */
    private val firstAnswers: FirstAnswers = FirstAnswers.inMemory(),
    /** As vezes em que a dica de deslizar apareceu na S-11 no app, até 2 (08b, 08e). */
    private val swipeHints: SwipeHintCounter = SwipeHintCounter.inMemory(),
) : ViewModel(),
    LessonActions {
    private val _state = MutableStateFlow(LessonFeedState())
    val state: StateFlow<LessonFeedState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            connectivity.online.collect { online -> _state.update { it.copy(offline = !online) } }
        }
    }

    /** Posição contínua do trecho da página encaixada, só para a legenda e a barra de tempo. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    /** Posição da mídia da S-10 (ocorrência ou trecho a 0,75x), só para a legenda e a barra de tempo. */
    private val _explanationPosition = MutableStateFlow(0L)
    val explanationPosition: StateFlow<Long> = _explanationPosition.asStateFlow()

    /** O player do Media3 da S-10, para a superfície de vídeo da ocorrência em tela cheia. */
    val explanationSurface: StateFlow<Player?> get() = explanationPlayer.surfacePlayer

    /** O player do Media3 de cada página que tem um (a da tela e as vizinhas), para a superfície de vídeo. */
    val pagePlayers: StateFlow<Map<Int, Player>> get() = player.pagePlayers

    /**
     * Páginas cujo vídeo já mostra o primeiro quadro do trecho; nas outras, a imagem borrada do
     * `poster_blurhash` cobre o vídeo (P31c).
     */
    val firstFramePages: StateFlow<Set<Int>> get() = player.firstFramePages

    private var lessonIds: List<String> = emptyList()
    private var currentIndex = -1

    /** A página encaixada é a "Meta do dia cumprida": voltar para a aba não começa lição nenhuma. */
    private var onGoalStopPage = false
    private var todayVisible = true
    private var playbackAllowed = false
    private var screenReader = false

    /** Se a página de cada lição tem a próxima lição logo abaixo, pelo id (08e). */
    private val nextLessons = mutableMapOf<String, Boolean>()
    private var actionTimeoutMillis = 0L
    private var inBackground = false
    private var feedDragging = false
    private var pendingArrival = LessonArrival.OPEN

    private var controller: LessonStageController? = null
    private var explanationMedia: ExplanationMediaController? = null
    private var report: ContentReportController? = null
    private var controllerScope: CoroutineScope? = null
    private val detailJobs = mutableMapOf<String, Job>()

    override fun onPageSettled(
        index: Int,
        lessonIds: List<String>,
        arrival: LessonArrival,
    ) {
        this.lessonIds = lessonIds
        onGoalStopPage = false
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

    override fun onStopPageSettled(
        afterIndex: Int,
        lessonIds: List<String>,
    ) {
        this.lessonIds = lessonIds
        onGoalStopPage = true
        exitActive(LessonExitReason.SWIPE)
        currentIndex = afterIndex
        loadDetailsAround(afterIndex)
        refreshPreload()
    }

    /** Trocar de aba sai da lição; voltar para Hoje recomeça a lição da página da etapa 1. */
    fun onTodayVisibilityChanged(visible: Boolean) {
        if (visible == todayVisible) return
        todayVisible = visible
        if (!visible) {
            exitActive(LessonExitReason.TAB)
        } else if (!onGoalStopPage) {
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
        explanationMedia?.pause()
    }

    fun onAppForeground() {
        inBackground = false
        controller?.setHold(LessonHold.BACKGROUND, false)
    }

    override fun onScreenReaderChanged(enabled: Boolean) {
        screenReader = enabled
        controller?.setScreenReader(enabled)
    }

    override fun onNextLessonChanged(
        lessonId: String,
        available: Boolean,
    ) {
        nextLessons[lessonId] = available
        controller?.takeIf { it.state.value.lessonId == lessonId }?.setNextLesson(available)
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

    override fun onOptionsVisibilityChanged(open: Boolean) {
        controller?.setHold(LessonHold.OPTIONS, open)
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

    override fun onSelectOption(optionId: String) {
        controller?.selectOption(optionId)
    }

    override fun onCheckAnswer(typedAnswer: String) {
        controller?.checkAnswer(typedAnswer)
    }

    override fun onContinueAfterAnswer() {
        controller?.continueAfterAnswer()
    }

    override fun onStartRepeat() {
        controller?.startRepeat()
    }

    override fun onCloseExplanation() {
        controller?.closeExplanation()
    }

    override fun onOpenOccurrence(index: Int) {
        explanationMedia?.openOccurrence(index)
    }

    override fun onShowOccurrence(index: Int) {
        explanationMedia?.showOccurrence(index)
    }

    override fun onCloseOccurrence() {
        explanationMedia?.closeOccurrence()
    }

    override fun onToggleOccurrencePlay() {
        explanationMedia?.toggleOccurrencePlay()
    }

    override fun onRepeatOccurrence() {
        explanationMedia?.repeatOccurrence()
    }

    override fun onRetryOccurrence(index: Int) {
        explanationMedia?.retryOccurrence(index)
    }

    override fun onToggleSlowListen() {
        explanationMedia?.toggleSlowListen()
    }

    /**
     * A S-12 abre por cima: pela S-10, o "Ouvir a 0,75x" e a ocorrência pausam (ou param de carregar),
     * para só uma mídia tocar e nada começar sozinho atrás do sheet (estados.md seção 13).
     */
    override fun onOpenReport(source: ReportSource) {
        if (source == ReportSource.EXPLANATION) explanationMedia?.pause()
        report?.open(source)
    }

    override fun onSelectReportCategory(category: ContentReportCategory) {
        report?.selectCategory(category)
    }

    override fun onSendReport(text: String) {
        report?.send(text)
    }

    override fun onCloseReport() {
        report?.close()
    }

    override fun onReportConfirmationShown() {
        report?.confirmationShown()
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
        explanationPlayer.release()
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
                exercises = detail.exercises,
                recordAttempt = attempts,
                recordCompletion = completions,
                zone = zone,
                dailyGoal = dailyGoal,
                correctExercises = correctExercises,
                gradedAttempts = gradedAttempts,
                inARow = inARow,
                firstAnswers = firstAnswers,
                swipeHints = swipeHints,
            )
        val media =
            ExplanationMediaController(
                player = explanationPlayer,
                renewPlayback = repository::renewPlayback,
                scope = scope,
                now = now,
                isOnline = connectivity::isOnline,
                online = connectivity.online,
                screenReader = { screenReader },
                timing = timing,
            )
        val lessonReport =
            ContentReportController(
                lesson = lesson,
                clipId = detail.clip.id,
                sender = reports,
                events = events,
                scope = scope,
                isOnline = connectivity::isOnline,
            )
        controllerScope = scope
        controller = lesson
        explanationMedia = media
        report = lessonReport
        lesson.setActionTimeout(actionTimeoutMillis)
        lesson.setNextLesson(nextLessons[lessonId] == true)
        lesson.start(pendingArrival, screenReader)
        lesson.setAutoPlayAllowed(playbackAllowed)
        if (inBackground) lesson.setHold(LessonHold.BACKGROUND, true)
        if (feedDragging) lesson.setHold(LessonHold.FEED_DRAG, true)
        _state.update {
            it.copy(
                activeLessonId = lessonId,
                active = lesson.state.value,
                explanationMedia = media.state.value,
                report = lessonReport.state.value,
            )
        }
        val explanationSync = ExplanationMediaSync(media) { loadedDetail(lessonId) ?: detail }
        scope.launch {
            lesson.state.collect { stage ->
                explanationSync.onStage(stage)
                _state.update { it.copy(active = stage) }
            }
        }
        scope.launch { lesson.position.collect { _position.value = it } }
        scope.launch { media.state.collect { explanation -> _state.update { it.copy(explanationMedia = explanation) } } }
        scope.launch { media.position.collect { _explanationPosition.value = it } }
        scope.launch { lessonReport.state.collect { report -> _state.update { it.copy(report = report) } } }
    }

    private fun exitActive(reason: LessonExitReason) {
        controller?.exit(reason)
        explanationMedia?.stop()
        controllerScope?.cancel()
        controller = null
        explanationMedia = null
        report = null
        controllerScope = null
        if (_state.value.activeLessonId != null) {
            _state.update {
                it.copy(
                    activeLessonId = null,
                    active = null,
                    explanationMedia = ExplanationMediaState(),
                    report = ContentReportState(),
                )
            }
        }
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
                        attempts = app.container.attemptQueue,
                        completions = app.container.completionQueue,
                        explanationPlayer = Media3ExplanationPlayer(app),
                        reports = app.container.contentReportSender,
                        // A conclusão conta para a meta e para o card do lembrete (ticket 04).
                        dailyGoal = ReminderAwareGoalRecorder(app.dailyProgress, app.reminder),
                        correctExercises = app.container.correctExercises,
                        gradedAttempts = app.container.attemptQueue.graded,
                        inARow = app.container.dailyInARow,
                        firstAnswers = app.container.firstAnswers,
                        swipeHints = app.container.swipeHints,
                    )
                }
            }
    }
}
