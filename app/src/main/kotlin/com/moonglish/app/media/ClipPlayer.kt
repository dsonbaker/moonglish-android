package com.moonglish.app.media

import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow

/** O que o player conta sobre o trecho carregado, sempre com o id do trecho. */
sealed interface ClipPlayerEvent {
    val clipId: String

    /** Pronto para tocar (o primeiro trecho do HLS chegou). */
    data class Ready(
        override val clipId: String,
    ) : ClipPlayerEvent

    /** Tocou até o fim. O trecho não toca em laço (seção 5). */
    data class Ended(
        override val clipId: String,
    ) : ClipPlayerEvent

    /**
     * Não deu para tocar. [httpStatus] vem da resposta do Stream quando houve uma: 401 e 403 são a
     * URL assinada recusada, e o app renova a reprodução sem mostrar erro (P26).
     */
    data class Failed(
        override val clipId: String,
        val httpStatus: Int?,
    ) : ClipPlayerEvent
}

/** Uma lição seguinte para deixar pronta: posição no feed, trecho e URL assinada. */
data class PreloadRequest(
    val feedIndex: Int,
    val clipId: String,
    val url: String,
) {
    override fun toString(): String = "PreloadRequest(feedIndex=$feedIndex, clipId=$clipId, url=<oculto>)"
}

/**
 * Um só player para o feed: só um trecho toca por vez no app (estados.md seção 10). A implementação
 * real é [Media3ClipPlayer]; os testes usam um falso.
 */
interface ClipPlayer {
    val events: Flow<ClipPlayerEvent>

    /** O player do Media3 para a superfície de vídeo; `null` nos testes. */
    val mediaPlayer: Player?

    /** Posição atual do trecho carregado, em milissegundos. */
    val positionMs: Long

    /** Duração do trecho carregado, quando o player já sabe. */
    val durationMs: Long?

    /** Carrega o trecho [clipId] pela URL assinada, parado em [startPositionMs]. */
    fun load(
        clipId: String,
        url: String,
        startPositionMs: Long = 0,
    )

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** 0,75x ligado ou desligado (1x). */
    fun setSlow(slow: Boolean)

    /** Para o trecho e solta o que estava carregado (sair da lição). */
    fun stop()

    /**
     * Mantém prontas as lições de [requests] (as 2 seguintes, H2), só na memória do player, sem
     * gravar vídeo em disco para ver offline. [currentIndex] é a página que está tocando.
     */
    fun preload(
        requests: List<PreloadRequest>,
        currentIndex: Int,
    )

    fun release()
}
