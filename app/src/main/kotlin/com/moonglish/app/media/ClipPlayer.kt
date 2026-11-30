package com.moonglish.app.media

import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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

/**
 * Como está o trecho na página da tela, para a lição que chega (P30b).
 */
enum class ClipReadiness {
    /** O player da página já está preparado, com o primeiro quadro pronto: toca sem espera. */
    READY,

    /** O começo do trecho já está na memória (pré-carga); falta só o decodificador. */
    PRELOADED,

    /** Nada carregado: a página mostra o estado Carregando. */
    NOT_LOADED,
}

/** Uma lição da janela de pré-carga (P30a): posição no feed, trecho e URL assinada. */
data class PreloadRequest(
    val feedIndex: Int,
    val clipId: String,
    val url: String,
) {
    override fun toString(): String = "PreloadRequest(feedIndex=$feedIndex, clipId=$clipId, url=<oculto>)"
}

/**
 * Os players do feed: só um trecho toca por vez no app (estados.md seção 10), o da página da tela.
 * As vizinhas ficam com o player preparado e parado no primeiro quadro (P30b). Os eventos, a posição
 * e os comandos são sempre do player da página da tela. A implementação real é [Media3ClipPlayer];
 * os testes usam um falso.
 */
interface ClipPlayer {
    val events: Flow<ClipPlayerEvent>

    /**
     * O player do Media3 de cada página do feed que tem um (a da tela e as vizinhas preparadas), para
     * a superfície de vídeo da página; vazio nos testes.
     */
    val pagePlayers: StateFlow<Map<Int, Player>>

    /**
     * Páginas cujo player já desenhou o primeiro quadro do trecho no ponto em que foi posto (o início,
     * para a lição que chega, H9). Nas outras, a página cobre o vídeo com a imagem borrada do
     * `poster_blurhash` (P31c): ao chegar numa lição e ao voltar para a anterior, que ainda pode ter o
     * quadro antigo até o player voltar ao início. Vazio nos testes que não tratam disso.
     */
    val firstFramePages: StateFlow<Set<Int>>

    /** Posição atual do trecho carregado, em milissegundos. */
    val positionMs: Long

    /** Duração do trecho carregado, quando o player já sabe. */
    val durationMs: Long?

    /**
     * Como está o trecho [clipId] (pela URL assinada [url]) na página da tela, antes de [load]: a
     * lição que chega pré-carregada não passa pelo estado Carregando (P30b).
     */
    fun readiness(
        clipId: String,
        url: String,
    ): ClipReadiness

    /**
     * Carrega o trecho [clipId] pela URL assinada, parado em [startPositionMs], no player da página
     * da tela. Se ele já está preparado com esse trecho, só volta para [startPositionMs].
     */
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

    /** Para o trecho (sair da lição); a mídia continua carregada para a lição poder voltar. */
    fun stop()

    /**
     * Mantém prontas as lições de [requests] (a janela de [PreloadWindow]: a anterior e as 2
     * seguintes), só na memória do player, sem gravar vídeo em disco para ver offline.
     * [currentIndex] é a página da tela: chamado antes de [load] quando a página encaixa, o player
     * dela passa a ser o da tela.
     */
    fun preload(
        requests: List<PreloadRequest>,
        currentIndex: Int,
    )

    fun release()
}
