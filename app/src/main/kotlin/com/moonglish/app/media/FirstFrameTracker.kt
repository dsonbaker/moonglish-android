package com.moonglish.app.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Quais páginas do feed já mostram, no vídeo, o primeiro quadro do trecho no ponto em que o player
 * foi posto (P31c): a lição que chega começa do início (H9), então é o primeiro quadro do trecho.
 * Até lá, a página mostra a imagem borrada do `poster_blurhash` por cima do vídeo, que ainda tem o
 * quadro antigo (a vizinha que volta para o início) ou nada (o player que acabou de receber o trecho).
 *
 * Conta por player (cada um dos [Media3ClipPlayer.PLAYER_COUNT] da janela, que trocam de página):
 * - [placed]: o player recebeu o trecho de uma página ou voltou para o início dele. A página espera
 *   o próximo quadro desenhado.
 * - [renderedFirstFrame]: o player avisou que desenhou o primeiro quadro depois disso
 *   (`Player.Listener.onRenderedFirstFrame`, que o Media3 repete depois de cada `seekTo`).
 * - [released]: o player soltou a página.
 *
 * Tudo na thread principal, como o resto dos players.
 */
class FirstFrameTracker {
    /** Página de cada player e se ele já mostrou o primeiro quadro desde [placed]. */
    private val pageOf = mutableMapOf<Int, Int>()
    private val shown = mutableSetOf<Int>()

    private val pagesFlow = MutableStateFlow<Set<Int>>(emptySet())

    /** Páginas que já mostram o primeiro quadro do trecho: nelas a imagem borrada some. */
    val pages: StateFlow<Set<Int>> = pagesFlow.asStateFlow()

    /** O player [playerId] recebeu o trecho da página [feedIndex] ou voltou para o início dele. */
    fun placed(
        playerId: Int,
        feedIndex: Int,
    ) {
        pageOf[playerId] = feedIndex
        shown -= playerId
        publish()
    }

    /** O player [playerId] desenhou o primeiro quadro desde [placed]. */
    fun renderedFirstFrame(playerId: Int) {
        if (playerId !in pageOf) return
        shown += playerId
        publish()
    }

    /** O player [playerId] soltou a página que tinha. */
    fun released(playerId: Int) {
        pageOf -= playerId
        shown -= playerId
        publish()
    }

    private fun publish() {
        pagesFlow.value = shown.mapNotNull { pageOf[it] }.toSet()
    }
}
