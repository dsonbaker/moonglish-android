package com.moonglish.app.designsystem.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Os insets das folhas do app (`ModalBottomSheet`; ajustes-do-galaxy A3): o conteúdo de toda folha fica fora da barra de
 * status e da barra de navegação do sistema (os 3 botões ou a barra de gestos).
 *
 * - Folha que só abre inteira ([contentWindowInsets]): o recuo de cima e o de baixo no conteúdo, como o padrão do M3,
 *   dito aqui para valer em todas.
 * - Folha que abre meio aberta ([partialContentWindowInsets]): só o recuo de cima no conteúdo. Meio aberta, o fim do
 *   conteúdo fica fora da tela e o que aparece na borda de baixo é o meio dele; o recuo de baixo no fim do conteúdo não
 *   ajuda. Quem cuida da barra de navegação é o rodapé: com [SheetVisibleBottom] ele sobe até a borda de baixo da
 *   janela e traz o recuo de baixo ([bottomWindowInsets]) com o fundo da folha, cobrindo o que estaria atrás dos botões.
 */
internal object MoonglishSheetDefaults {
    val contentWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)

    val partialContentWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)

    val bottomWindowInsets: WindowInsets
        @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
}

/**
 * Quanto do conteúdo de uma folha meio aberta passa da borda de baixo da janela, em px ([hidden]); 0 com a folha
 * inteira à vista. O conteúdo mede com [Modifier.measureSheetBottom] e o rodapé sobe com [Modifier.liftToSheetBottom].
 */
@Stable
internal class SheetVisibleBottom {
    var hidden by mutableIntStateOf(0)
        private set

    /** O conteúdo da folha em [bottomInRoot] (px, base dele na janela) numa janela de [rootHeight] px. */
    fun update(
        bottomInRoot: Float,
        rootHeight: Int,
    ) {
        hidden = (bottomInRoot - rootHeight).roundToInt().coerceAtLeast(0)
    }
}

@Composable
internal fun rememberSheetVisibleBottom(): SheetVisibleBottom = remember { SheetVisibleBottom() }

/** No conteúdo inteiro da folha (do topo ao fim do rodapé): mede quanto dele passa da borda de baixo da janela. */
internal fun Modifier.measureSheetBottom(state: SheetVisibleBottom): Modifier =
    onGloballyPositioned { coordinates ->
        state.update(
            bottomInRoot = coordinates.positionInRoot().y + coordinates.size.height,
            rootHeight = coordinates.findRootCoordinates().size.height,
        )
    }

/**
 * No rodapé da folha: sobe o que passa da borda de baixo, para o rodapé ficar sempre à vista, por cima do conteúdo. Com
 * [state] nulo (prévias e o conteúdo fora da folha), fica onde está.
 */
internal fun Modifier.liftToSheetBottom(state: SheetVisibleBottom?): Modifier =
    if (state == null) this else offset { IntOffset(0, -state.hidden) }
