package com.moonglish.app.feature.lesson

import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.Occurrence
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ExplanationPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * A Explicação do erro (S-10) aberta depois de uma resposta errada (H7, estados.md seção 11): o que a
 * linha de abertura mostra. [expectedAnswer] é a resposta certa ("Resposta certa: gonna"; na escolha,
 * o texto da opção certa); [typedAnswer] é o que o aluno escreveu na lacuna ("Você escreveu: want"),
 * nulo na escolha. Na repetição do fim ([finalAttempt]), "Continuar" leva ao "Ver resultado" (R2.4).
 * [count] muda a cada S-10 aberta na visita.
 */
data class ErrorExplanation(
    val exerciseId: String,
    val expectedAnswer: String,
    /** A resposta certa é inglês (a lacuna): o leitor de tela lê com a voz do inglês. */
    val answerInEnglish: Boolean,
    val typedAnswer: String?,
    val finalAttempt: Boolean,
    val count: Int,
) {
    /** O que o aluno digitou não vai para log. */
    override fun toString(): String =
        "ErrorExplanation(exerciseId=$exerciseId, typedAnswer=<oculto>, finalAttempt=$finalAttempt, count=$count)"
}

/** Situação de uma ocorrência na S-10 e no player em tela cheia (estados.md seções 11 e 11.1). */
sealed interface OccurrenceStatus {
    /** Buscando a reprodução assinada: esqueleto com "Carregando ocorrência 2 de 3". */
    data object Loading : OccurrenceStatus

    /** Pronta para tocar: miniatura 9:16 com obra, origem, crédito e a frase. */
    data object Ready : OccurrenceStatus

    /**
     * Não deu para carregar ou tocar: só esta ocorrência mostra o alerta com "Tentar de novo" (H7).
     * [offline] escolhe "Sem internet. Este trecho toca quando a conexão voltar."
     */
    data class Failed(
        val offline: Boolean,
    ) : OccurrenceStatus
}

/** Uma ocorrência da S-10 com a situação dela. */
data class OccurrenceCard(
    val occurrence: Occurrence,
    val status: OccurrenceStatus,
)

/** "Ouvir a 0,75x": o trecho da lição mais devagar, com legenda, no player da S-10. */
sealed interface SlowListenStatus {
    data object Idle : SlowListenStatus

    data object Loading : SlowListenStatus

    data object Playing : SlowListenStatus

    data object Paused : SlowListenStatus

    data class Failed(
        val offline: Boolean,
    ) : SlowListenStatus
}

/**
 * O que a S-10 e o player de ocorrência mostram das mídias: as ocorrências, uma a uma, e qual está em
 * tela cheia ([playerIndex], nulo com o player fechado). [occurrenceReady] e [occurrencePlaying] são da
 * ocorrência em tela cheia; [slow] é o trecho a 0,75x. Só uma mídia toca por vez.
 */
data class ExplanationMediaState(
    val cards: List<OccurrenceCard> = emptyList(),
    val playerIndex: Int? = null,
    val occurrenceReady: Boolean = false,
    val occurrencePlaying: Boolean = false,
    val slow: SlowListenStatus = SlowListenStatus.Idle,
) {
    /** A ocorrência em tela cheia, quando o player está aberto. */
    val playerCard: OccurrenceCard? get() = playerIndex?.let(cards::getOrNull)
}

/**
 * As mídias da Explicação do erro (S-10) numa visita à página: carrega as ocorrências uma a uma, toca a
 * ocorrência em tela cheia e o trecho da lição a 0,75x no [player] da S-10, uma mídia por vez.
 *
 * - Carregar uma ocorrência é ter a reprodução assinada válida: vencida, renova por `clip.id` (nunca o
 *   id da ocorrência, que dá 404). Sem rede, ela fica com "Sem internet" e tenta sozinha quando a
 *   conexão volta ([online]). Uma ocorrência que falha não muda as outras (H7).
 * - No player em tela cheia, a ocorrência toca sozinha uma vez, depois de [LessonTiming.settleMillis]
 *   (com leitor de tela, também depois do anúncio "Ocorrência 1 de 3"), e para no fim; nada avança
 *   sozinho. URL recusada (401 ou 403) é renovada uma vez sem erro visível; outra falha vira o alerta
 *   daquela ocorrência, na página dela e no card da S-10.
 * - As reproduções renovadas ficam para a próxima S-10 da mesma visita.
 */
class ExplanationMediaController(
    private val player: ExplanationPlayer,
    private val renewPlayback: suspend (clipId: String) -> ApiResult<Playback>,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val isOnline: () -> Boolean,
    online: Flow<Boolean>,
    private val screenReader: () -> Boolean = { false },
    private val timing: LessonTiming = LessonTiming(),
) {
    private val _state = MutableStateFlow(ExplanationMediaState())
    val state: StateFlow<ExplanationMediaState> = _state.asStateFlow()

    /** Posição da mídia tocando, para a legenda e a barra de tempo, sem recompor a S-10 inteira. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    /** As reproduções assinadas mais novas, por trecho (as renovadas valem para a próxima S-10). */
    private val playbacks = mutableMapOf<String, Playback>()
    private var lessonClip: Clip? = null
    private var active = false

    /** O que está no player agora: o id do trecho e se é o trecho a 0,75x. */
    private var loadedClipId: String? = null
    private var loadedSlow = false
    private var ended = false
    private var autoPlayPending = false

    /** Já renovou depois de um 401 ou 403 nesta carga; outra recusa vira erro, sem laço. */
    private var renewedAfterRefusal = false

    private var cardsJob: Job? = null
    private val retryJobs = mutableMapOf<Int, Job>()
    private var mediaJob: Job? = null
    private var autoPlayJob: Job? = null
    private var positionJob: Job? = null

    init {
        scope.launch { player.events.collect(::onPlayerEvent) }
        scope.launch {
            online.collect { on -> if (on) retryOfflineCards() }
        }
    }

    /**
     * A S-10 abriu: as [occurrences] carregam uma a uma, na ordem; [clip] é o trecho da lição, para o
     * "Ouvir a 0,75x". Uma S-10 nova recomeça tudo; as reproduções já renovadas continuam valendo.
     */
    fun start(
        occurrences: List<Occurrence>,
        clip: Clip,
    ) {
        stopMedia()
        cancelLoads()
        active = true
        lessonClip = clip
        rememberPlayback(clip.playback, keepNewer = true)
        occurrences.forEach { rememberPlayback(it.clip.playback, keepNewer = true) }
        _state.value = ExplanationMediaState(cards = occurrences.map { OccurrenceCard(it, OccurrenceStatus.Loading) })
        cardsJob =
            scope.launch {
                occurrences.indices.forEach { index -> prepareCard(index) }
            }
    }

    /** A S-10 fechou ou a lição saiu: para a mídia e esquece as ocorrências. */
    fun stop() {
        active = false
        stopMedia()
        cancelLoads()
        _state.value = ExplanationMediaState()
    }

    /**
     * App em segundo plano ou a S-12 aberta por cima da S-10: a mídia pausa e, na volta, fica pausada (o
     * aluno toca para continuar). Nada volta a tocar sozinho depois:
     * - "Ouvir a 0,75x" carregando (a URL renovando ou o player esperando ficar pronto) ou renovando a URL
     *   recusada: a carga é cancelada e ele volta a parado, sem indicador girando;
     * - a ocorrência em tela cheia carregando ou renovando: a carga recomeça sem tocar sozinha, para o
     *   player ficar pronto e o aluno tocar quando voltar.
     */
    fun pause() {
        autoPlayJob?.cancel()
        autoPlayPending = false
        val current = _state.value
        val loading = mediaJob?.isActive == true
        val playerIndex = current.playerIndex
        when {
            current.slow == SlowListenStatus.Loading || (loading && loadedSlow) -> stopMedia()
            loading && playerIndex != null -> {
                stopMedia()
                loadOccurrence(playerIndex, autoPlay = false)
            }
            current.occurrencePlaying || current.slow == SlowListenStatus.Playing -> pausePlayer()
        }
    }

    /** Toque numa ocorrência pronta: o player em tela cheia abre nela e ela toca sozinha. */
    fun openOccurrence(index: Int) {
        val card = _state.value.cards.getOrNull(index) ?: return
        if (!active || card.status != OccurrenceStatus.Ready) return
        stopMedia()
        _state.update { it.copy(playerIndex = index) }
        loadOccurrence(index)
    }

    /**
     * O mini-feed do player encaixou na ocorrência [index] (deslizar ou a ação "Próxima ocorrência"):
     * a anterior para e esta toca sozinha uma vez, do início.
     */
    fun showOccurrence(index: Int) {
        val current = _state.value
        if (!active || current.playerIndex == null || current.playerIndex == index) return
        if (index !in current.cards.indices) return
        stopMedia()
        _state.update { it.copy(playerIndex = index) }
        loadOccurrence(index)
    }

    /** X, voltar do sistema ou Esc: o player fecha e a S-10 continua como estava. */
    fun closeOccurrence() {
        if (_state.value.playerIndex == null) return
        stopMedia()
        _state.update { it.copy(playerIndex = null) }
    }

    /** Tocar e pausar a ocorrência em tela cheia; no fim, toca de novo do início. */
    fun toggleOccurrencePlay() {
        val current = _state.value
        if (current.playerIndex == null || !current.occurrenceReady) return
        autoPlayJob?.cancel()
        autoPlayPending = false
        if (current.occurrencePlaying) {
            pausePlayer()
        } else {
            if (ended) seekTo(0)
            startPlayer()
        }
    }

    /** "Repetir trecho do início" na ocorrência em tela cheia. */
    fun repeatOccurrence() {
        val current = _state.value
        if (current.playerIndex == null || !current.occurrenceReady) return
        autoPlayJob?.cancel()
        autoPlayPending = false
        seekTo(0)
        startPlayer()
    }

    /** "Tentar de novo" na ocorrência [index], no card da S-10 ou na página dela no player. */
    fun retryOccurrence(index: Int) {
        val card = _state.value.cards.getOrNull(index) ?: return
        if (!active || card.status !is OccurrenceStatus.Failed) return
        retryCard(index)
    }

    /**
     * "Ouvir a 0,75x": toca o trecho da lição mais devagar, do início, com a legenda na S-10; tocar de
     * novo pausa, e depois continua de onde parou. Com a ocorrência em tela cheia fechada, só ele toca.
     */
    fun toggleSlowListen() {
        val clip = lessonClip ?: return
        if (!active) return
        when (_state.value.slow) {
            SlowListenStatus.Playing -> pausePlayer()
            SlowListenStatus.Paused -> {
                if (ended) seekTo(0)
                startPlayer()
            }
            SlowListenStatus.Loading -> Unit
            SlowListenStatus.Idle, is SlowListenStatus.Failed -> loadSlow(clip)
        }
    }

    private suspend fun prepareCard(index: Int) {
        val card = _state.value.cards.getOrNull(index) ?: return
        setCard(index, OccurrenceStatus.Loading)
        val status =
            when (validPlayback(card.occurrence.clip)) {
                is ApiResult.Success -> OccurrenceStatus.Ready
                is ApiResult.Failure -> failedStatus()
            }
        setCard(index, status)
        // A ocorrência que voltou a funcionar com o player aberto nela toca de novo, sozinha.
        if (status == OccurrenceStatus.Ready && _state.value.playerIndex == index && loadedClipId == null) loadOccurrence(index)
    }

    private fun failedStatus(): OccurrenceStatus = OccurrenceStatus.Failed(offline = !isOnline())

    /** A reprodução assinada válida do trecho: a guardada ou, vencida, uma nova pelo `clip.id`. */
    private suspend fun validPlayback(clip: Clip): ApiResult<Playback> {
        if (!isOnline()) return OFFLINE
        val playback = playbacks[clip.id] ?: clip.playback
        if (!playback.isExpiredAt(now())) return ApiResult.Success(playback)
        return renewPlayback(clip.id).also { result ->
            if (result is ApiResult.Success) rememberPlayback(result.value, keepNewer = false)
        }
    }

    private fun retryCard(index: Int) {
        retryJobs[index]?.cancel()
        retryJobs[index] = scope.launch { prepareCard(index) }
    }

    /** A rede voltou: as ocorrências que estavam sem internet tentam sozinhas (estados.md seção 11). */
    private fun retryOfflineCards() {
        if (!active) return
        _state.value.cards.forEachIndexed { index, card ->
            if (card.status == OccurrenceStatus.Failed(offline = true)) retryCard(index)
        }
    }

    /** Carrega a ocorrência [index] no player; com [autoPlay], ela toca sozinha quando ficar pronta. */
    private fun loadOccurrence(
        index: Int,
        autoPlay: Boolean = true,
    ) {
        val card = _state.value.cards.getOrNull(index) ?: return
        if (card.status != OccurrenceStatus.Ready) return
        val clip = card.occurrence.clip
        renewedAfterRefusal = false
        mediaJob?.cancel()
        mediaJob =
            scope.launch {
                when (val playback = validPlayback(clip)) {
                    is ApiResult.Success -> {
                        if (_state.value.playerIndex != index) return@launch
                        loadPlayer(clip.id, playback.value.hlsUrl, slow = false)
                        autoPlayPending = autoPlay
                    }
                    is ApiResult.Failure -> setCard(index, failedStatus())
                }
            }
    }

    private fun loadSlow(clip: Clip) {
        stopMedia()
        renewedAfterRefusal = false
        _state.update { it.copy(slow = SlowListenStatus.Loading) }
        mediaJob =
            scope.launch {
                when (val playback = validPlayback(clip)) {
                    is ApiResult.Success -> {
                        loadPlayer(clip.id, playback.value.hlsUrl, slow = true)
                        autoPlayPending = true
                    }
                    is ApiResult.Failure -> _state.update { it.copy(slow = SlowListenStatus.Failed(offline = !isOnline())) }
                }
            }
    }

    private fun loadPlayer(
        clipId: String,
        url: String,
        slow: Boolean,
    ) {
        loadedClipId = clipId
        loadedSlow = slow
        ended = false
        _position.value = 0
        player.load(clipId, url, if (slow) SLOW_SPEED else NORMAL_SPEED)
    }

    private fun onPlayerEvent(event: ClipPlayerEvent) {
        if (!active || event.clipId != loadedClipId) return
        when (event) {
            is ClipPlayerEvent.Ready -> onReady()
            is ClipPlayerEvent.Ended -> onEnded()
            is ClipPlayerEvent.Failed -> onFailed(event.httpStatus)
            is ClipPlayerEvent.PausedBySystem -> onPausedBySystem()
        }
    }

    /**
     * O player pausou sozinho (perdeu o foco de áudio, o fone saiu): a S-10 e o player de ocorrência
     * mostram o controle de tocar, e um toque volta a tocar de onde parou.
     */
    private fun onPausedBySystem() {
        val current = _state.value
        if (current.occurrencePlaying || current.slow == SlowListenStatus.Playing) pausePlayer()
    }

    private fun onReady() {
        if (!loadedSlow) _state.update { it.copy(occurrenceReady = true) }
        if (!autoPlayPending) return
        autoPlayPending = false
        if (loadedSlow) {
            startPlayer()
            return
        }
        val wait = timing.settleMillis + if (screenReader()) timing.screenReaderAnnouncementMillis else 0L
        autoPlayJob?.cancel()
        autoPlayJob =
            scope.launch {
                delay(wait)
                if (_state.value.playerIndex != null && !_state.value.occurrencePlaying) startPlayer()
            }
    }

    private fun onEnded() {
        // Toca uma vez e para; nada avança sozinho para a próxima ocorrência (seção 11.1).
        ended = true
        positionJob?.cancel()
        _state.update {
            it.copy(
                occurrencePlaying = false,
                slow = if (loadedSlow) SlowListenStatus.Paused else it.slow,
            )
        }
    }

    private fun onFailed(httpStatus: Int?) {
        val clipId = loadedClipId ?: return
        val slow = loadedSlow
        val refused = httpStatus == HTTP_UNAUTHORIZED || httpStatus == HTTP_FORBIDDEN
        if (refused && !renewedAfterRefusal) {
            // URL recusada: renova pelo `clip.id` e continua, sem erro visível (P26).
            renewedAfterRefusal = true
            val wasPlaying = _state.value.occurrencePlaying || _state.value.slow == SlowListenStatus.Playing
            mediaJob?.cancel()
            mediaJob =
                scope.launch {
                    when (val renewed = renewPlayback(clipId)) {
                        is ApiResult.Success -> {
                            rememberPlayback(renewed.value, keepNewer = false)
                            loadPlayer(clipId, renewed.value.hlsUrl, slow)
                            autoPlayPending = wasPlaying || autoPlayPending
                        }
                        is ApiResult.Failure -> failMedia(slow)
                    }
                }
            return
        }
        failMedia(slow)
    }

    /** A mídia não tocou: o alerta aparece só naquela ocorrência (ou no "Ouvir a 0,75x"). */
    private fun failMedia(slow: Boolean) {
        val offline = !isOnline()
        val index = _state.value.playerIndex
        stopMedia()
        if (slow) {
            _state.update { it.copy(slow = SlowListenStatus.Failed(offline)) }
        } else if (index != null) {
            setCard(index, OccurrenceStatus.Failed(offline))
        }
    }

    private fun startPlayer() {
        player.play()
        _state.update {
            if (loadedSlow) it.copy(slow = SlowListenStatus.Playing) else it.copy(occurrencePlaying = true)
        }
        ended = false
        startPositionUpdates()
    }

    private fun pausePlayer() {
        player.pause()
        positionJob?.cancel()
        _position.value = player.positionMs
        _state.update {
            if (loadedSlow) it.copy(slow = SlowListenStatus.Paused) else it.copy(occurrencePlaying = false)
        }
    }

    private fun seekTo(positionMs: Long) {
        ended = false
        player.seekTo(positionMs)
        _position.value = positionMs
    }

    /** Tira a mídia do player: a ocorrência anterior, ou o trecho a 0,75x, para. */
    private fun stopMedia() {
        mediaJob?.cancel()
        autoPlayJob?.cancel()
        positionJob?.cancel()
        autoPlayPending = false
        ended = false
        if (loadedClipId != null) player.stop()
        loadedClipId = null
        loadedSlow = false
        _position.value = 0
        _state.update {
            it.copy(
                occurrenceReady = false,
                occurrencePlaying = false,
                slow = if (it.slow is SlowListenStatus.Failed) it.slow else SlowListenStatus.Idle,
            )
        }
    }

    private fun cancelLoads() {
        cardsJob?.cancel()
        retryJobs.values.forEach { it.cancel() }
        retryJobs.clear()
    }

    private fun setCard(
        index: Int,
        status: OccurrenceStatus,
    ) {
        _state.update { current ->
            val card = current.cards.getOrNull(index) ?: return@update current
            current.copy(cards = current.cards.toMutableList().also { it[index] = card.copy(status = status) })
        }
    }

    /** Guarda a reprodução do trecho; com [keepNewer], não troca uma renovada pela do detalhe. */
    private fun rememberPlayback(
        playback: Playback,
        keepNewer: Boolean,
    ) {
        val known = playbacks[playback.clipId]
        if (keepNewer && known != null && known.expiresAt.isAfter(playback.expiresAt)) return
        playbacks[playback.clipId] = playback
    }

    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob =
            scope.launch {
                while (isActive) {
                    _position.value = player.positionMs
                    delay(timing.positionTickMillis)
                }
            }
    }

    private companion object {
        const val SLOW_SPEED = 0.75f
        const val NORMAL_SPEED = 1f
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        val OFFLINE: ApiResult<Playback> = ApiResult.Failure(ApiError.Network)
    }
}

/**
 * Liga a S-10 do [LessonStageController] às mídias dela ([ExplanationMediaController]): cada S-10
 * aberta carrega as ocorrências da lição de novo (com o trecho de [detail] mais novo, para o "Ouvir a
 * 0,75x"); fechada, ou com a lição saindo, a mídia para.
 */
class ExplanationMediaSync(
    private val media: ExplanationMediaController,
    private val detail: () -> LessonDetail?,
) {
    private var shown: Int? = null

    fun onStage(stage: LessonStageState) {
        val count = stage.explanation?.count
        if (count == shown) return
        shown = count
        val current = detail()
        if (count == null || current == null) {
            media.stop()
        } else {
            media.start(current.occurrences, current.clip)
        }
    }
}
