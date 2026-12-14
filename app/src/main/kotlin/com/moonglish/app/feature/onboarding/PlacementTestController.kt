package com.moonglish.app.feature.onboarding

import androidx.media3.common.Player
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.PlacementEvents
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.placement.PlacementAnswer
import com.moonglish.app.data.placement.PlacementItem
import com.moonglish.app.data.placement.PlacementRepository
import com.moonglish.app.data.placement.PlacementStart
import com.moonglish.app.data.placement.PlacementTurn
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ClipPlayerEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/** Como está o trecho do item na S-03. */
sealed interface PlacementClipStatus {
    /** Carregando (ou renovando a reprodução assinada). */
    data object Loading : PlacementClipStatus

    data object Ready : PlacementClipStatus

    /** Não deu para tocar: [offline] sem rede ("Sem internet"), senão "Não deu para carregar o trecho". */
    data class Failed(
        val offline: Boolean,
    ) : PlacementClipStatus
}

/**
 * O teste de escuta da S-03 (estados.md, seção 9), à parte do resto da primeira abertura ([OnboardingUiState]):
 * nada daqui é guardado no aparelho, e voltar ou fechar o app descarta tudo.
 */
sealed interface PlacementTestUiState {
    /** `POST /v1/placement` em andamento: "Carregando o trecho", "Trecho 1 de até 8" com a barra vazia. */
    data object Starting : PlacementTestUiState

    /** O teste não começou ("Não deu para começar o teste" ou "Sem internet"). [noticeCount] sobe a cada falha. */
    data class StartFailed(
        val notice: FailureNotice,
        val noticeCount: Int = 0,
    ) : PlacementTestUiState

    /**
     * Um item. [shown]: o trecho já ficou pronto uma vez; até lá, o carregando. [selectedOptionId] continua marcada
     * quando o envio falha ([sendFailure]), e o "Tentar de novo" reenvia a mesma resposta. [afterAnswer]: o item
     * chegou depois de uma resposta ("Carregando o próximo trecho", com a barra ainda no item respondido).
     *
     * Formato vertical (ticket 05; estados.md, seção 9): [questionShown] é o primeiro fim do trecho, quando a
     * pergunta sobe e a tela passa ao modo respondendo; vale até o item sair, também depois de "Ouvir de novo".
     * [swapReady] diz que o item que chegou depois de uma resposta já pode entrar de baixo para cima (Q19): o player
     * desenhou o primeiro quadro do trecho, ou passou [SWAP_TIMEOUT_MILLIS]. Até lá a tela continua no item
     * respondido ([waitingToEnter]).
     *
     * [sent] é só da tela: o servidor já aceitou a resposta deste item, e a S-03 o mostra parado com a alternativa
     * marcada e "Resposta enviada" até a troca (R4.2), igual para qualquer resposta. O controlador nunca o liga.
     */
    data class Item(
        val item: PlacementItem,
        val clip: PlacementClipStatus = PlacementClipStatus.Loading,
        val shown: Boolean = false,
        val playing: Boolean = false,
        val selectedOptionId: String? = null,
        val sending: Boolean = false,
        val sendFailure: FailureNotice? = null,
        val noticeCount: Int = 0,
        val afterAnswer: Boolean = false,
        val questionShown: Boolean = false,
        val swapReady: Boolean = false,
        val sent: Boolean = false,
    ) : PlacementTestUiState {
        /** O painel mostra o carregando: enviando a resposta, ou o trecho do item que ainda não ficou pronto. */
        val loading: Boolean get() = sending || (clip == PlacementClipStatus.Loading && !shown)

        /** Itens já respondidos, para a barra: no carregando entre itens, ela fica no item respondido. */
        val answered: Int get() = if (loading && afterAnswer && !sending) item.position - 2 else item.position - 1

        /** O "N" de "Trecho N de até 8". */
        val shownPosition: Int get() = answered + 1

        /**
         * Dá para escolher e responder: o painel está na tela e nada está sendo enviado. O trecho que falha antes do
         * primeiro fim tira a resposta (não dá para responder sem ouvir); depois dele, o aluno já ouviu uma vez e a
         * pergunta continua respondível (estados.md, seção 9, "Erro: trecho não toca de novo").
         */
        val answerable: Boolean get() = !loading && (clip !is PlacementClipStatus.Failed || questionShown)

        /**
         * O item chegou depois de uma resposta e ainda espera o primeiro quadro do trecho, até 1 s (Q19): a tela
         * continua no item respondido, com "Responder" carregando. Pronto, falhou ou com o tempo vencido, ele entra.
         */
        val waitingToEnter: Boolean get() = afterAnswer && !shown && !swapReady && clip == PlacementClipStatus.Loading
    }

    /** O teste acabou (cedo ou no 8º item): a barra completa e "Teste concluído", antes da S-04. */
    data class Done(
        val maxItems: Int,
    ) : PlacementTestUiState
}

/** O que segura o trecho parado: nada toca sozinho enquanto houver um. */
enum class PlacementHold {
    /** App em segundo plano. */
    BACKGROUND,

    /** Confirmação "Começar do A1?" aberta, ou o A1 sendo gravado. */
    BEGINNER,

    /** "Mais opções" ou o sheet "Créditos do trecho" abertos. */
    OPTIONS,
}

/**
 * O teste de escuta da S-03 (spec H2; estados.md, seção 9; contrato `/v1/placement`), com o player da Lição
 * ([ClipPlayer], Media3 e HLS assinado) sem legenda e na velocidade normal.
 *
 * - [begin] começa um teste novo do item 1 (o servidor descarta o anterior). Cada item toca sozinho uma vez, sem
 *   laço; "Ouvir de novo" repete à vontade. O item 1 (e o do recomeço) toca quando o trecho fica pronto; o item que
 *   entra de baixo para cima depois de uma resposta toca [SWAP_SETTLE_MILLIS] depois de a tela avisar o fim da troca
 *   ([onItemSettled]; com "Reduzir movimento", o fim do esmaecimento). Com leitor de tela, os dois esperam ainda o
 *   anúncio do item (estados.md, seção 9, momento 5 e tabela de tempos). A reprodução vencida ou recusada (401,
 *   403) é renovada em `POST /v1/clips/{id}/playback`, como na Lição, sem erro na tela.
 * - Responder envia o item e a alternativa; o painel mostra o carregando por pelo menos [MIN_LOADING_MILLIS], o
 *   mesmo para qualquer resposta, e nada diz se estava certa. Se o envio falha, a alternativa continua marcada e
 *   [retry] reenvia exatamente o mesmo par, que o servidor trata como reenvio: nenhum item é pulado.
 * - O fim mostra "Teste concluído" por [FINISH_HOLD_MILLIS] e então a S-04 ([Listener.onShowResult]). O nível
 *   é guardado antes ([Listener.onFinished]).
 * - 409 `placement_finished` ou `placement_item_not_current`, 404 ou 422 ao responder recomeçam o teste do
 *   item 1 ([PlacementAnswer.Restart]); 409 `learner_has_level` ao começar vai à S-04 ou a Hoje
 *   ([Listener.onLearnerHasLevel]).
 * - Sem rede, a falha diz "Sem internet"; quando a conexão volta, [onBackOnline] tenta de novo uma vez sozinho.
 * - [discard] (voltar, "Sou iniciante" gravado, ViewModel destruído) esquece o teste e solta o player.
 * - `placement_started` sai pelo [events] (só com consentimento) quando o item 1 chega, uma vez por visita.
 *   Nada de resposta, item ou id na análise, e nenhum log.
 */
class PlacementTestController(
    private val scope: CoroutineScope,
    private val repository: PlacementRepository,
    private val playerFactory: () -> ClipPlayer,
    private val events: AnalyticsEvents,
    private val isOnline: () -> Boolean,
    private val now: () -> Instant,
    private val listener: Listener,
) {
    /** O que a primeira abertura faz quando o teste sai da S-03. */
    interface Listener {
        /** 409 `learner_has_level` ao começar: `true` quando a abertura seguiu com o nível (S-04 ou Hoje). */
        suspend fun onLearnerHasLevel(level: PlacementLevel?): Boolean

        /** O teste acabou e o nível já está gravado no servidor; "Teste concluído" aparece agora. */
        suspend fun onFinished(level: PlacementLevel)

        /** "Teste concluído" já foi mostrado: a S-04. */
        fun onShowResult(
            level: PlacementLevel,
            stoppedEarly: Boolean,
        )
    }

    private val _state = MutableStateFlow<PlacementTestUiState>(PlacementTestUiState.Starting)
    val state: StateFlow<PlacementTestUiState> = _state.asStateFlow()

    private val _surface = MutableStateFlow<Player?>(null)

    /** O player do Media3 do trecho, para a superfície de vídeo; `null` sem trecho e nos testes. */
    val surface: StateFlow<Player?> = _surface.asStateFlow()

    private var player: ClipPlayer? = null
    private var playerJob: Job? = null

    /** Começar ou responder. */
    private var job: Job? = null

    /** Renovar e carregar o trecho, e o tempo limite até ele ficar pronto. */
    private var loadJob: Job? = null
    private var autoPlayJob: Job? = null

    /** O teto de 1 s da espera pelo primeiro quadro do item que chegou depois de uma resposta (Q19). */
    private var swapJob: Job? = null

    /** Os 300 ms entre o fim da troca na tela e o toque automático do item que entrou. */
    private var settleJob: Job? = null

    private var placementId: String? = null
    private var playback: Playback? = null
    private var renewedAfterRefusal = false
    private var autoPlayPending = false

    /**
     * A troca do item já terminou na tela há [SWAP_SETTLE_MILLIS]: o toque automático pode sair. Começa verdadeiro
     * no item que não troca (item 1, recomeço do 409) e falso no que chega depois de uma resposta.
     */
    private var swapSettled = true
    private var playWhenReady = false
    private var ended = false

    /** A resposta que falhou ao enviar: o "Tentar de novo" manda a mesma (item, alternativa). */
    private var pendingAnswer: Pair<String, String>? = null
    private var startedSent = false
    private val holds = mutableSetOf<PlacementHold>()

    /** Leitor de tela ligado: o trecho só toca sozinho depois do anúncio do item. */
    var screenReader: Boolean = false

    private val item: PlacementTestUiState.Item? get() = _state.value as? PlacementTestUiState.Item

    /** A S-03 abriu: um teste novo, do item 1. */
    fun begin() {
        discard()
        start()
    }

    /** Voltar, "Sou iniciante" gravado ou a primeira abertura saindo da S-03: o teste é esquecido aqui. */
    fun discard() {
        job?.cancel()
        close()
    }

    fun select(optionId: String) {
        val current = item ?: return
        if (!current.answerable || current.item.options.none { it.id == optionId }) return
        if (current.selectedOptionId == optionId) return
        // Trocar de alternativa depois da falha: o botão volta a "Responder" e manda a nova.
        pendingAnswer = null
        updateItem { it.copy(selectedOptionId = optionId, sendFailure = null) }
    }

    fun answer() {
        val current = item ?: return
        val option = current.selectedOptionId ?: return
        if (!current.answerable) return
        send(current.item.id, option)
    }

    /** "Tentar de novo" do estado na tela: começar, carregar o trecho ou reenviar a mesma resposta. */
    fun retry() {
        when (val current = _state.value) {
            is PlacementTestUiState.StartFailed -> start()
            is PlacementTestUiState.Item ->
                when {
                    current.sending -> Unit
                    current.clip is PlacementClipStatus.Failed -> {
                        // Como na Lição: o "Tentar de novo" devolve a renovação reservada para uma recusa (401, 403).
                        renewedAfterRefusal = false
                        loadClip(positionMs = 0, thenPlay = false, afterRefusal = false)
                    }
                    current.sendFailure != null -> pendingAnswer?.let { (itemId, optionId) -> send(itemId, optionId) }
                }
            else -> Unit
        }
    }

    /** A conexão voltou: o que falhou por falta de rede tenta de novo, uma vez, sem pular item. */
    fun onBackOnline() {
        when (val current = _state.value) {
            is PlacementTestUiState.StartFailed -> if (current.notice == FailureNotice.OFFLINE) retry()
            is PlacementTestUiState.Item ->
                if (current.clip == PlacementClipStatus.Failed(offline = true) || current.sendFailure == FailureNotice.OFFLINE) retry()
            else -> Unit
        }
    }

    /** Tocar e pausar, e o toque no trecho. */
    fun togglePlay() {
        val current = item ?: return
        dropAutoPlay(current)
        if (current.playing) pause() else play()
    }

    /**
     * A tela terminou de mostrar o item [itemId]: a troca de baixo para cima (ou o esmaecimento, com "Reduzir
     * movimento") acabou. O item que chegou depois de uma resposta toca sozinho [SWAP_SETTLE_MILLIS] depois disso,
     * se nada o segurou. Para os outros itens não muda nada, e o aviso repetido do mesmo item é ignorado.
     */
    fun onItemSettled(itemId: String) {
        val current = item ?: return
        if (current.item.id != itemId || swapSettled || settleJob?.isActive == true) return
        settleJob =
            scope.launch {
                delay(SWAP_SETTLE_MILLIS)
                swapSettled = true
                autoPlayWhenReady()
            }
    }

    /** "Ouvir de novo": do início, quantas vezes o aluno quiser, sempre na velocidade normal. */
    fun replay() {
        val current = item ?: return
        if (current.clip != PlacementClipStatus.Ready || current.sending || holds.isNotEmpty()) return
        dropAutoPlay(current)
        ended = false
        if (playback?.isExpiredAt(now()) == true) {
            loadClip(positionMs = 0, thenPlay = true, afterRefusal = false)
            return
        }
        player?.seekTo(0)
        play()
    }

    /** Algo passou a segurar o trecho: ele para e nada toca sozinho até soltar (e nem depois). */
    fun hold(reason: PlacementHold) {
        holds += reason
        // Segurado com o trecho pronto: o toque automático deste item não sai mais (o que ainda carrega toca se
        // estiver solto quando ficar pronto).
        if (item?.clip == PlacementClipStatus.Ready) autoPlayPending = false
        autoPlayJob?.cancel()
        if (item?.playing == true) pause()
    }

    fun release(reason: PlacementHold) {
        holds -= reason
    }

    private fun start() {
        job?.cancel()
        stopClip()
        placementId = null
        pendingAnswer = null
        val previous = _state.value as? PlacementTestUiState.StartFailed
        _state.value = PlacementTestUiState.Starting
        job =
            scope.launch {
                when (val outcome = repository.start()) {
                    is PlacementStart.Started -> {
                        if (!startedSent) {
                            startedSent = true
                            events.capture(PlacementEvents.PLACEMENT_STARTED, emptyMap())
                        }
                        show(outcome.turn, afterAnswer = false)
                    }
                    is PlacementStart.HasLevel ->
                        if (listener.onLearnerHasLevel(outcome.level)) {
                            close()
                        } else {
                            failStart(FailureNotice.ERROR, previous)
                        }
                    is PlacementStart.Failed -> failStart(if (outcome.offline) FailureNotice.OFFLINE else FailureNotice.ERROR, previous)
                }
            }
    }

    private fun failStart(
        notice: FailureNotice,
        previous: PlacementTestUiState.StartFailed?,
    ) {
        _state.value = PlacementTestUiState.StartFailed(notice, noticeCount = (previous?.noticeCount ?: -1) + 1)
    }

    private fun show(
        turn: PlacementTurn,
        afterAnswer: Boolean,
    ) {
        placementId = turn.placementId
        playback = turn.item.clip.playback
        renewedAfterRefusal = false
        ended = false
        pendingAnswer = null
        autoPlayPending = true
        settleJob?.cancel()
        // O item que chega depois de uma resposta entra deslizando e só toca depois da troca; os outros não trocam.
        swapSettled = !afterAnswer
        _state.value = PlacementTestUiState.Item(turn.item, afterAnswer = afterAnswer)
        swapJob?.cancel()
        if (afterAnswer) {
            // Q19: o próximo trecho entra quando o primeiro quadro fica pronto, mas não espera mais que isto.
            swapJob =
                scope.launch {
                    delay(SWAP_TIMEOUT_MILLIS)
                    markSwapReady()
                }
        }
        loadClip(positionMs = 0, thenPlay = false, afterRefusal = false)
    }

    private fun send(
        itemId: String,
        optionId: String,
    ) {
        val id = placementId ?: return
        pendingAnswer = itemId to optionId
        // Pausa, sem `stop()`: parado, o player do Media3 esquece o trecho e não conta mais nada dele, e o item
        // continua na tela se a resposta não for enviada. O próximo item carrega por cima.
        holdClip()
        updateItem { it.copy(sending = true, playing = false, sendFailure = null) }
        job =
            scope.launch {
                // O mesmo carregando para qualquer resposta: nem o tempo indica se ela estava certa.
                val outcome =
                    coroutineScope {
                        launch { delay(MIN_LOADING_MILLIS) }
                        repository.answer(id, itemId, optionId)
                    }
                when (outcome) {
                    is PlacementAnswer.Next -> show(outcome.turn, afterAnswer = true)
                    is PlacementAnswer.Finished -> finish(outcome.level, outcome.stoppedEarly)
                    PlacementAnswer.Restart -> start()
                    is PlacementAnswer.Failed -> {
                        updateItem {
                            it.copy(
                                sending = false,
                                sendFailure = if (outcome.offline) FailureNotice.OFFLINE else FailureNotice.ERROR,
                                noticeCount = it.noticeCount + 1,
                            )
                        }
                        // O trecho que carregava (ou renovava) quando o aluno respondeu foi interrompido: carrega de novo,
                        // com a renovação de uma recusa disponível, já que a interrompida não terminou.
                        if (item?.clip == PlacementClipStatus.Loading) {
                            renewedAfterRefusal = false
                            loadClip(positionMs = 0, thenPlay = false, afterRefusal = false)
                        }
                    }
                }
            }
    }

    private suspend fun finish(
        level: PlacementLevel,
        stoppedEarly: Boolean,
    ) {
        val maxItems = item?.item?.maxItems ?: DEFAULT_MAX_ITEMS
        pendingAnswer = null
        _state.value = PlacementTestUiState.Done(maxItems)
        listener.onFinished(level)
        delay(FINISH_HOLD_MILLIS)
        listener.onShowResult(level, stoppedEarly)
        close()
    }

    /** Carrega o trecho do item; renova a reprodução antes quando venceu ou depois de uma recusa (401, 403). */
    private fun loadClip(
        positionMs: Long,
        thenPlay: Boolean,
        afterRefusal: Boolean,
    ) {
        val current = item ?: return
        val clip = current.item.clip
        loadJob?.cancel()
        autoPlayJob?.cancel()
        playWhenReady = thenPlay
        updateItem { it.copy(clip = PlacementClipStatus.Loading, playing = false) }
        loadJob =
            scope.launch {
                var signed = playback ?: clip.playback
                val expired = signed.isExpiredAt(now())
                if (afterRefusal || expired) {
                    // Renovar pelo tempo não gasta a renovação reservada para uma recusa.
                    if (!afterRefusal) renewedAfterRefusal = false
                    when (val renewed = repository.renewPlayback(clip.id)) {
                        is ApiResult.Success -> signed = renewed.value
                        is ApiResult.Failure -> {
                            failClip()
                            return@launch
                        }
                    }
                    playback = signed
                }
                val loaded = ensurePlayer()
                loaded.load(clip.id, signed.hlsUrl, positionMs)
                if (item?.waitingToEnter == true) {
                    // O mesmo player: `load` põe a página de novo à espera do primeiro quadro deste trecho.
                    launch {
                        loaded.firstFramePages.first { PAGE in it }
                        markSwapReady()
                    }
                }
                delay(LOAD_TIMEOUT_MILLIS)
                if (item?.clip == PlacementClipStatus.Loading) failClip()
            }
    }

    private fun ensurePlayer(): ClipPlayer =
        player ?: playerFactory().also { created ->
            player = created
            created.preload(emptyList(), PAGE)
            playerJob =
                scope.launch {
                    launch { created.events.collect(::onPlayerEvent) }
                    created.pagePlayers.collect { _surface.value = it[PAGE] }
                }
        }

    private fun onPlayerEvent(event: ClipPlayerEvent) {
        val current = item ?: return
        if (event.clipId != current.item.clip.id || current.sending) return
        when (event) {
            is ClipPlayerEvent.Ready -> onReady()
            is ClipPlayerEvent.Ended -> {
                ended = true
                // O primeiro fim sobe a pergunta (V3); os seguintes só param o trecho.
                updateItem { it.copy(playing = false, questionShown = true) }
            }
            is ClipPlayerEvent.PausedBySystem -> updateItem { it.copy(playing = false) }
            is ClipPlayerEvent.Failed -> onFailed(event.httpStatus)
        }
    }

    private fun onReady() {
        if (item?.clip != PlacementClipStatus.Loading) return
        loadJob?.cancel()
        updateItem { it.copy(clip = PlacementClipStatus.Ready, shown = true) }
        when {
            playWhenReady -> {
                playWhenReady = false
                play()
            }
            // Toca sozinho uma vez por item; segurado (segundo plano, confirmação, menu), não toca depois.
            autoPlayPending -> if (holds.isEmpty()) autoPlayWhenReady() else autoPlayPending = false
        }
    }

    /**
     * O toque automático do item, quando as duas coisas já aconteceram: o trecho ficou pronto e a troca terminou na
     * tela há [SWAP_SETTLE_MILLIS] (o item 1 não troca). Com leitor de tela, espera ainda o anúncio do item.
     */
    private fun autoPlayWhenReady() {
        val current = item ?: return
        if (!autoPlayPending || !swapSettled || current.clip != PlacementClipStatus.Ready || current.sending) return
        autoPlayPending = false
        if (holds.isNotEmpty()) return
        autoPlayJob?.cancel()
        autoPlayJob =
            scope.launch {
                if (screenReader) delay(SCREEN_READER_ANNOUNCEMENT_MILLIS)
                play()
            }
    }

    /** O aluno tocou ou pausou o trecho pronto: o toque automático que ainda esperava não sai mais. */
    private fun dropAutoPlay(current: PlacementTestUiState.Item) {
        if (current.clip != PlacementClipStatus.Ready) return
        autoPlayPending = false
        autoPlayJob?.cancel()
    }

    private fun onFailed(httpStatus: Int?) {
        val refused = httpStatus == HTTP_UNAUTHORIZED || httpStatus == HTTP_FORBIDDEN
        if (refused && !renewedAfterRefusal) {
            renewedAfterRefusal = true
            loadClip(positionMs = player?.positionMs ?: 0, thenPlay = item?.playing == true, afterRefusal = true)
            return
        }
        failClip()
    }

    private fun failClip() {
        loadJob?.cancel()
        autoPlayJob?.cancel()
        playWhenReady = false
        player?.pause()
        updateItem { it.copy(clip = PlacementClipStatus.Failed(offline = !isOnline()), playing = false) }
    }

    private fun play() {
        val current = item ?: return
        if (holds.isNotEmpty() || current.clip != PlacementClipStatus.Ready || current.sending) return
        if (playback?.isExpiredAt(now()) == true) {
            // URL vencida: renova e continua do mesmo ponto, sem erro na tela.
            loadClip(positionMs = if (ended) 0 else player?.positionMs ?: 0, thenPlay = true, afterRefusal = false)
            ended = false
            return
        }
        val clipPlayer = player ?: return
        if (ended) {
            clipPlayer.seekTo(0)
            ended = false
        }
        clipPlayer.play()
        updateItem { it.copy(playing = true) }
    }

    private fun pause() {
        autoPlayJob?.cancel()
        player?.pause()
        updateItem { it.copy(playing = false) }
    }

    /** Para a carga e o toque automático e pausa o trecho, que continua carregado no player. */
    private fun holdClip() {
        loadJob?.cancel()
        autoPlayJob?.cancel()
        settleJob?.cancel()
        autoPlayPending = false
        playWhenReady = false
        player?.pause()
    }

    /** O item que chegou depois de uma resposta pode entrar (Q19). */
    private fun markSwapReady() {
        swapJob?.cancel()
        updateItem { if (it.swapReady) it else it.copy(swapReady = true) }
    }

    private fun stopClip() {
        loadJob?.cancel()
        autoPlayJob?.cancel()
        swapJob?.cancel()
        settleJob?.cancel()
        playWhenReady = false
        player?.stop()
    }

    /** Esquece o teste e solta o player, sem cancelar quem chamou (o fim do teste e o 409 passam por aqui). */
    private fun close() {
        stopClip()
        playerJob?.cancel()
        playerJob = null
        player?.release()
        player = null
        _surface.value = null
        placementId = null
        playback = null
        pendingAnswer = null
        startedSent = false
        holds.retainAll { it == PlacementHold.BACKGROUND }
        _state.value = PlacementTestUiState.Starting
    }

    private inline fun updateItem(crossinline transform: (PlacementTestUiState.Item) -> PlacementTestUiState.Item) {
        _state.update { (it as? PlacementTestUiState.Item)?.let(transform) ?: it }
    }

    companion object {
        /** Tempo mínimo do carregando depois de "Responder" (estados.md, seção 9). */
        const val MIN_LOADING_MILLIS = 300L

        /** "Teste concluído" com a barra cheia: 350 ms da barra e 300 ms até a S-04 (seção 9 e 11). */
        const val FINISH_HOLD_MILLIS = 650L

        /** Com leitor de tela, o trecho espera o anúncio "Trecho N de até 8" (como a Lição). */
        const val SCREEN_READER_ANNOUNCEMENT_MILLIS = 1_500L

        /** Trecho que não fica pronto neste tempo mostra o erro com "Tentar de novo" (como a Lição). */
        const val LOAD_TIMEOUT_MILLIS = 20_000L

        /** O máximo que o próximo trecho espera pelo primeiro quadro antes de entrar (Q19). */
        const val SWAP_TIMEOUT_MILLIS = 1_000L

        /** Fim da troca de item na tela até o trecho novo tocar sozinho, como no feed (estados.md, seção 9). */
        const val SWAP_SETTLE_MILLIS = 300L

        private const val PAGE = 0
        private const val DEFAULT_MAX_ITEMS = 8
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
    }
}
