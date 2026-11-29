package com.moonglish.app.feature.today

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Gesto vertical que começa no painel do exercício (ticket 04, decisão P29; estados.md 4.3), para o
 * feed parecer o de um feed de vídeo sem pôr a resposta em risco. Vale só para o painel: o resto da
 * página continua com o arrasto do próprio pager.
 *
 * - **P29b:** no começo do arrasto, o painel não tem para onde rolar na direção do gesto (conteúdo
 *   cabe ou já está na borda), ou o feed ainda está em movimento. O feed segue o dedo e, ao soltar,
 *   a velocidade vai inteira para o [flingBehavior] do pager, o mesmo `PagerDefaults.flingBehavior`
 *   do resto da página: um deslize curto e rápido troca de lição pelo limite padrão. Sem isto, o
 *   `PagerDefaults.pageNestedScrollConnection` descarta a velocidade que sobra do filho e o feed
 *   decide só pela posição.
 * - **P29c:** no começo do arrasto, o painel tem para onde rolar. O arrasto fica no painel até o
 *   dedo soltar: o que passa da borda e a velocidade que sobra não chegam ao feed. O arrasto
 *   seguinte, com o painel na borda, cai no P29b.
 *
 * A troca de página com o pager animando roda em [scope], do feed: se o painel sair da tela no meio,
 * o feed termina o encaixe mesmo assim (página nunca parada entre duas, correção da 04f).
 */
@Stable
class ExercisePanelGesture internal constructor(
    private val pagerState: PagerState,
    private val flingBehavior: FlingBehavior,
    private val scope: CoroutineScope,
) {
    internal fun connectionFor(panel: ScrollableState): ExercisePanelConnection = ExercisePanelConnection(panel)

    /** Rolagem aninhada entre a rolagem do painel ([panel]) e o pager, com o modo de cada arrasto. */
    internal inner class ExercisePanelConnection(
        private val panel: ScrollableState,
    ) : NestedScrollConnection {
        private var mode = Mode.Undecided

        /** Dedo novo no painel: o próximo arrasto decide de novo quem é o dono. */
        fun onFingerDown() {
            mode = Mode.Undecided
        }

        override fun onPreScroll(
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
            if (mode == Mode.Undecided) mode = ownerFor(available.y)
            if (mode != Mode.Feed) return Offset.Zero
            // O feed acompanha o dedo nos dois sentidos, sem passar pelo painel.
            val consumed = -pagerState.dispatchRawDelta(-available.y)
            return Offset(0f, consumed)
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset =
            if (mode == Mode.Panel && source == NestedScrollSource.UserInput) {
                // O que passou da borda do painel fica com ele: o feed não se move neste arrasto.
                Offset(0f, available.y)
            } else {
                Offset.Zero
            }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (mode != Mode.Feed) return Velocity.Zero
            scope
                .launch(start = CoroutineStart.UNDISPATCHED) {
                    pagerState.scroll(MutatePriority.Default) {
                        with(flingBehavior) { performFling(-available.y) }
                    }
                }.join()
            return Velocity(0f, available.y)
        }

        override suspend fun onPostFling(
            consumed: Velocity,
            available: Velocity,
        ): Velocity = if (mode == Mode.Panel) Velocity(0f, available.y) else Velocity.Zero

        /** "Começa rolando o painel": ele ainda rola na direção do gesto e o feed está parado. */
        private fun ownerFor(deltaY: Float): Mode {
            val feedAtRest =
                !pagerState.isScrollInProgress &&
                    abs(pagerState.currentPageOffsetFraction) < SETTLED_OFFSET_TOLERANCE
            // Dedo para cima (delta negativo) rola o conteúdo para a frente.
            val panelCanScroll = if (deltaY < 0f) panel.canScrollForward else panel.canScrollBackward
            return if (feedAtRest && panelCanScroll) Mode.Panel else Mode.Feed
        }
    }

    internal enum class Mode { Undecided, Panel, Feed }
}

/** Conexão do painel com o feed, uma por rolagem do painel; nula fora do feed (prévias, testes). */
@Composable
internal fun rememberExercisePanelConnection(
    gesture: ExercisePanelGesture?,
    panel: ScrollableState,
): ExercisePanelGesture.ExercisePanelConnection? = remember(gesture, panel) { gesture?.connectionFor(panel) }

/**
 * Liga o painel ao feed. Vem antes do `verticalScroll` do painel, para ficar entre ele e o pager. O
 * toque só é observado (passo inicial, sem consumir): controles e rolagem recebem tudo igual.
 */
internal fun Modifier.exercisePanelGesture(connection: ExercisePanelGesture.ExercisePanelConnection?): Modifier =
    if (connection == null) {
        this
    } else {
        pointerInput(connection) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                connection.onFingerDown()
            }
        }.nestedScroll(connection)
    }
