package com.moonglish.app.media

import kotlin.math.abs

/**
 * Janela de pré-carga do feed (P30a do ticket 04, dentro do "pré-carrega 2 a 3" do D-23): com a
 * lição N na tela, a anterior (N-1, quando existe) e as 2 seguintes (N+1 e N+2) ficam com pelo
 * menos os [PRELOAD_DURATION_MS] primeiros segundos do trecho carregados, só na memória do player
 * (P25). No máximo 3 lições pré-carregadas ao mesmo tempo.
 *
 * As vizinhas (N-1 e N+1) também ficam com o player preparado e o primeiro quadro pronto, para o
 * trecho começar sem o estado Carregando ao encaixar, para a frente ou para trás (P30b).
 */
object PreloadWindow {
    /** Lições antes da lição da tela. */
    const val BEHIND = 1

    /** Lições depois da lição da tela (H2). */
    const val AHEAD = 2

    /**
     * Quanto do começo do trecho fica carregado em cada lição da janela, sempre a partir do início:
     * voltar para a anterior recomeça a lição (H9).
     */
    const val PRELOAD_DURATION_MS = 3_000L

    /**
     * As páginas da janela em volta de [currentIndex], da mais perto para a mais longe (a seguinte,
     * a anterior, a outra seguinte), só as que existem entre as [lessonCount] lições.
     */
    fun around(
        currentIndex: Int,
        lessonCount: Int,
    ): List<Int> =
        (1..maxOf(BEHIND, AHEAD))
            .flatMap { distance ->
                listOfNotNull(
                    (currentIndex + distance).takeIf { distance <= AHEAD },
                    (currentIndex - distance).takeIf { distance <= BEHIND },
                )
            }.filter { it in 0 until lessonCount }

    /** A página [feedIndex] está na janela de pré-carga da página [currentIndex]. */
    fun contains(
        currentIndex: Int,
        feedIndex: Int,
    ): Boolean = feedIndex != currentIndex && feedIndex - currentIndex in -BEHIND..AHEAD

    /** A página [feedIndex] é vizinha da página [currentIndex]: fica com o player preparado. */
    fun isNeighbor(
        currentIndex: Int,
        feedIndex: Int,
    ): Boolean = abs(feedIndex - currentIndex) == 1 && contains(currentIndex, feedIndex)

    /**
     * Milissegundos do começo do trecho da página [feedIndex] que ficam carregados com a página
     * [currentIndex] na tela: [PRELOAD_DURATION_MS] dentro da janela, 0 fora dela.
     */
    fun preloadedMsFor(
        currentIndex: Int,
        feedIndex: Int,
    ): Long = if (contains(currentIndex, feedIndex)) PRELOAD_DURATION_MS else 0L
}
