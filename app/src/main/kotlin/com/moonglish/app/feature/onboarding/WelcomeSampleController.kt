package com.moonglish.app.feature.onboarding

import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.onboarding.WelcomeSample
import com.moonglish.app.data.onboarding.WelcomeSampleLoad
import com.moonglish.app.data.onboarding.WelcomeSampleRepository
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ExplanationPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/** O áudio do cartão: o botão diz "Ouvir", "Parar" ou "Ouvir de novo" (estados.md, seção 3.2). */
enum class SampleAudio {
    /** Parado: "Ouvir". */
    IDLE,

    /** O trecho carrega depois do toque: o botão continua "Ouvir", do mesmo tamanho, e o leitor ouve "Carregando o trecho". */
    LOADING,

    /** Tocando: "Parar". */
    PLAYING,

    /** Tocou até o fim: "Ouvir de novo". */
    ENDED,
}

/** A linha de aviso sob o "Ouvir". */
enum class SampleNotice {
    /** Sem internet: o áudio toca pela internet. */
    OFFLINE,

    /** O áudio falhou com internet: "Ouvir" tenta de novo. */
    PLAY_ERROR,
}

/** O cartão "como se escreve e como se fala" da página 1 da S-02 (estados.md, seção 3.2; spec H1 e seção 7). */
sealed interface WelcomeSampleUiState {
    /** A amostra ainda não chegou: o esqueleto do cartão; "Começar" já funciona. */
    data object Loading : WelcomeSampleUiState

    /** Sem amostra (404, erro ao buscar, ou sem rede sem nada guardado): a página sem o cartão e sem aviso. */
    data object Missing : WelcomeSampleUiState

    /** O cartão com a amostra. [noticeCount] sobe a cada aviso, para o leitor anunciar de novo a mesma linha. */
    data class Shown(
        val sample: WelcomeSample,
        val audio: SampleAudio = SampleAudio.IDLE,
        val notice: SampleNotice? = null,
        val noticeCount: Int = 0,
    ) : WelcomeSampleUiState
}

/**
 * A amostra das Boas-vindas e o "Ouvir" (spec H1; estados.md, seção 3.2). Nenhum evento de análise sai daqui: o cartão
 * vem antes da S-40 (spec, seção 8).
 *
 * - [load] busca a amostra uma vez (o texto guardado vale sem rede); sem rede e sem texto guardado, busca de novo
 *   quando a rede volta ([onBackOnline]).
 * - "Ouvir" ([listen]): sem rede, a linha "sem conexão" e nada toca; com rede, carrega o trecho (a reprodução que veio
 *   com a amostra, ou uma nova se ela venceu ou veio do aparelho) e toca. A URL recusada (401 ou 403) é renovada uma
 *   vez, sem aviso. Outra falha: a linha "não deu para tocar"; tocar de novo tenta outra vez.
 * - "Parar" ([listen] tocando) e [stop] (trocar de página, "Começar", sair da S-02) param o trecho.
 * - O player é criado no primeiro toque e solto em [release].
 */
class WelcomeSampleController(
    private val scope: CoroutineScope,
    private val repository: WelcomeSampleRepository,
    private val playerFactory: () -> ExplanationPlayer,
    private val isOnline: () -> Boolean,
    private val now: () -> Instant = Instant::now,
) {
    private val _state = MutableStateFlow<WelcomeSampleUiState>(WelcomeSampleUiState.Loading)
    val state: StateFlow<WelcomeSampleUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var loaded = false
    private var retryWhenOnline = false
    private var playback: Playback? = null
    private var player: ExplanationPlayer? = null
    private var eventsJob: Job? = null
    private var playJob: Job? = null
    private var renewedAfterRefusal = false

    /** Busca a amostra, uma vez por S-02. */
    fun load() {
        if (loaded || loadJob?.isActive == true) return
        loadJob =
            scope.launch {
                when (val result = repository.load()) {
                    is WelcomeSampleLoad.Found -> {
                        loaded = true
                        retryWhenOnline = false
                        playback = result.playback
                        _state.value = WelcomeSampleUiState.Shown(result.sample)
                    }
                    is WelcomeSampleLoad.Missing -> {
                        loaded = !result.offline
                        retryWhenOnline = result.offline
                        _state.value = WelcomeSampleUiState.Missing
                    }
                }
            }
    }

    /** A rede voltou: sem amostra por falta de rede, busca de novo. A linha "sem conexão" fica até o próximo toque. */
    fun onBackOnline() {
        if (retryWhenOnline && _state.value == WelcomeSampleUiState.Missing) load()
    }

    /** "Ouvir", "Ouvir de novo" e "Parar". */
    fun listen() {
        val shown = _state.value as? WelcomeSampleUiState.Shown ?: return
        if (shown.audio == SampleAudio.PLAYING || shown.audio == SampleAudio.LOADING) {
            stop()
            return
        }
        if (!isOnline()) {
            showNotice(SampleNotice.OFFLINE)
            return
        }
        _state.value = shown.copy(audio = SampleAudio.LOADING, notice = null)
        renewedAfterRefusal = false
        playJob =
            scope.launch {
                val current = validPlayback(shown.sample.clipId)
                if (current == null) {
                    if (isLoading()) showNotice(if (isOnline()) SampleNotice.PLAY_ERROR else SampleNotice.OFFLINE)
                    return@launch
                }
                if (!isLoading()) return@launch
                play(current)
            }
    }

    /** Para o trecho, se estiver tocando ou carregando: trocar de página, "Começar" ou sair da S-02. */
    fun stop() {
        playJob?.cancel()
        playJob = null
        player?.stop()
        val shown = _state.value as? WelcomeSampleUiState.Shown ?: return
        if (shown.audio == SampleAudio.PLAYING || shown.audio == SampleAudio.LOADING) {
            _state.value = shown.copy(audio = SampleAudio.IDLE)
        }
    }

    /** A S-02 saiu de vez (o ViewModel acabou): solta o player. */
    fun release() {
        stop()
        eventsJob?.cancel()
        player?.release()
        player = null
    }

    private fun play(current: Playback) {
        val sample = (_state.value as? WelcomeSampleUiState.Shown)?.sample ?: return
        val media = player ?: playerFactory().also { created -> player = created }
        if (eventsJob == null) eventsJob = scope.launch { media.events.collect(::onPlayerEvent) }
        media.load(clipId = sample.clipId, url = current.hlsUrl, speed = NORMAL_SPEED)
        media.play()
    }

    private fun onPlayerEvent(event: ClipPlayerEvent) {
        val shown = _state.value as? WelcomeSampleUiState.Shown ?: return
        if (event.clipId != shown.sample.clipId) return
        when (event) {
            is ClipPlayerEvent.Ready -> if (shown.audio == SampleAudio.LOADING) _state.value = shown.copy(audio = SampleAudio.PLAYING)
            is ClipPlayerEvent.Ended -> if (shown.audio == SampleAudio.PLAYING) _state.value = shown.copy(audio = SampleAudio.ENDED)
            is ClipPlayerEvent.PausedBySystem -> if (shown.audio == SampleAudio.PLAYING) _state.value = shown.copy(audio = SampleAudio.IDLE)
            is ClipPlayerEvent.Failed -> onPlayerFailed(event, shown)
        }
    }

    private fun onPlayerFailed(
        event: ClipPlayerEvent.Failed,
        shown: WelcomeSampleUiState.Shown,
    ) {
        if (shown.audio != SampleAudio.LOADING && shown.audio != SampleAudio.PLAYING) return
        if (event.httpStatus in REFUSED && !renewedAfterRefusal) {
            // A URL assinada foi recusada: renova uma vez, sem aviso.
            renewedAfterRefusal = true
            playback = null
            _state.value = shown.copy(audio = SampleAudio.LOADING)
            playJob =
                scope.launch {
                    val renewed = validPlayback(shown.sample.clipId)
                    if (renewed == null) {
                        if (isLoading()) showNotice(if (isOnline()) SampleNotice.PLAY_ERROR else SampleNotice.OFFLINE)
                    } else if (isLoading()) {
                        play(renewed)
                    }
                }
            return
        }
        player?.stop()
        showNotice(if (isOnline()) SampleNotice.PLAY_ERROR else SampleNotice.OFFLINE)
    }

    /** A reprodução que ainda vale, ou uma nova do servidor; `null` se não deu para renovar. */
    private suspend fun validPlayback(clipId: String): Playback? {
        playback?.takeUnless { it.isExpiredAt(now()) }?.let { return it }
        return when (val renewed = repository.renewPlayback(clipId)) {
            is ApiResult.Success -> renewed.value.also { playback = it }
            is ApiResult.Failure -> null
        }
    }

    private fun isLoading(): Boolean = (_state.value as? WelcomeSampleUiState.Shown)?.audio == SampleAudio.LOADING

    private fun showNotice(notice: SampleNotice) {
        val shown = _state.value as? WelcomeSampleUiState.Shown ?: return
        _state.value = shown.copy(audio = SampleAudio.IDLE, notice = notice, noticeCount = shown.noticeCount + 1)
    }

    private companion object {
        const val NORMAL_SPEED = 1f
        val REFUSED = setOf(401, 403)
    }
}
