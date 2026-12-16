package com.moonglish.app.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing

/**
 * O menor Lumi da S-11 quando falta altura (identidade nova, 08f): o do alvo mínimo de toque, o mesmo tamanho do
 * Lumi pequeno do resto do app.
 */
internal val CompletionLumiMinSize: Dp = MoonglishSize.touchMin

/**
 * O lado do Lumi da S-11, em pixels (08f, decisão do dono de 2026-12-16): o tamanho da entrega ([full]) quando tudo
 * cabe na altura da página ([available]); quando falta altura, o que sobra depois do resto da tela ([rest]: o que vem
 * acima e abaixo do Lumi, o pé com o botão e a dica, e os espaços), até [min]. Abaixo de [min], a tela rola.
 */
internal fun fittedLumiSize(
    available: Int,
    rest: Int,
    full: Int,
    min: Int,
): Int = (available - rest).coerceAtMost(full).coerceAtLeast(min.coerceAtMost(full))

/**
 * O que a S-11 lembra do lado do Lumi enquanto está na tela: depois que diminuiu, ele não cresce de volta quando o
 * pé encolhe (a dica sai ao deslizar, a nota de envio some), para nada pular na página que está saindo. Recomeça
 * quando muda a página (altura, largura) ou o tamanho da entrega (fonte).
 */
private class LumiFitMemory {
    var available = -1
    var width = -1
    var full = -1
    var size = Int.MAX_VALUE

    fun remembered(
        available: Int,
        width: Int,
        full: Int,
        fitted: Int,
    ): Int {
        if (available != this.available || width != this.width || full != this.full) {
            this.available = available
            this.width = width
            this.full = full
            size = Int.MAX_VALUE
        }
        size = minOf(size, fitted)
        return size
    }
}

/**
 * A coluna da S-11 (08f): em cima, [aboveLumi] (a faixa do topo, o selo e o título), o Lumi ([lumi]) centralizado e
 * [belowLumi] (os cartões, a meta, a redução e os cartões de oferta), com `space.md` entre eles; embaixo, encostado no
 * fim da página, o pé ([footer]: a nota, o botão e a dica). A altura mínima da página chega pelas restrições (o
 * `heightIn` de quem chama, menos a barra de status e o recuo).
 *
 * O Lumi tem o lado da entrega ([fullLumi]) quando tudo cabe; quando falta altura, diminui até
 * [CompletionLumiMinSize] para o pé, com a dica de deslizar inteira, caber acima da barra de abas ([fittedLumiSize]).
 * Nada mais muda de tamanho nem some. Se nem assim couber (fonte grande, card do lembrete), a página fica mais alta e
 * rola. O Lumi recebe o lado em restrições fixas: o lugar dele ([CompletionLumi]) e a âncora das animações
 * ([LumiSlotAnchor]) seguem o tamanho novo.
 */
@Composable
internal fun LessonCompletedColumn(
    fullLumi: Dp,
    aboveLumi: @Composable () -> Unit,
    lumi: @Composable () -> Unit,
    belowLumi: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val memory = remember { LumiFitMemory() }
    Layout(contents = listOf(aboveLumi, lumi, belowLumi, footer), modifier = modifier) { slots, constraints ->
        val (aboveSlot, lumiSlot, belowSlot, footerSlot) = slots
        val gap = MoonglishSpacing.md.roundToPx()
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val above = aboveSlot.measureStacked(loose)
        val below = belowSlot.measureStacked(loose)
        val foot = footerSlot.measureStacked(loose)
        val rest = above.height + below.height + foot.height + gap * 2
        val full = fullLumi.roundToPx()
        val fitted =
            fittedLumiSize(
                available = constraints.minHeight,
                rest = rest,
                full = full,
                min = CompletionLumiMinSize.roundToPx(),
            )
        val side = memory.remembered(constraints.minHeight, width, full, fitted)
        val lumiPlaceables = lumiSlot.map { it.measure(Constraints.fixed(side, side)) }
        val content = above.height + gap + side + gap + below.height
        val height = maxOf(constraints.minHeight, content + foot.height).coerceAtMost(constraints.maxHeight)
        layout(width, height) {
            above.place(this, 0)
            val lumiTop = above.height + gap
            lumiPlaceables.forEach { it.placeRelative((width - it.width) / 2, lumiTop) }
            below.place(this, lumiTop + side + gap)
            foot.place(this, height - foot.height)
        }
    }
}

/** Os filhos de um lugar, um embaixo do outro (cada lugar da S-11 é uma coluna só). */
private class Stacked(
    val placeables: List<Placeable>,
) {
    val height: Int = placeables.sumOf { it.height }

    fun place(
        scope: Placeable.PlacementScope,
        top: Int,
    ) {
        var y = top
        with(scope) {
            placeables.forEach {
                it.placeRelative(0, y)
                y += it.height
            }
        }
    }
}

private fun List<Measurable>.measureStacked(constraints: Constraints): Stacked = Stacked(map { it.measure(constraints) })
