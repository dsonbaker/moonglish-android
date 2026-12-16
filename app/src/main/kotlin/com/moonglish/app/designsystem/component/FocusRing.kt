package com.moonglish.app.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.moonglish.app.designsystem.theme.MoonglishComponentMetrics

/**
 * Anel de foco do botão principal, da alternativa (identidade-nova/componentes.md) e do cartão tocável
 * (componentes-cartao-e-abas/componentes.md, seção 1.2): 3 dp em [color] (`on-surface`),
 * a 2 dp por fora da face e da base, com os cantos acompanhando [cornerRadius]. Só aparece com
 * [focused] (teclado ou acesso com interruptor); o toque não dá foco a esses componentes.
 *
 * Com [inside], o anel fica inteiro por dentro dos limites do componente, encostado na borda, com os
 * cantos de [cornerRadius] por fora: é o da aba da barra (seção 2.1), que a borda da barra cortaria.
 */
internal fun Modifier.focusRing(
    focused: Boolean,
    color: Color,
    cornerRadius: Dp,
    inside: Boolean = false,
): Modifier =
    drawWithContent {
        drawContent()
        if (focused) {
            val width = MoonglishComponentMetrics.FocusRingWidth.toPx()
            val outset = if (inside) -width / 2 else MoonglishComponentMetrics.FocusRingGap.toPx() + width / 2
            val radius = (cornerRadius.toPx() + outset).coerceAtLeast(0f)
            drawRoundRect(
                color = color,
                topLeft = Offset(-outset, -outset),
                size = Size(size.width + outset * 2, size.height + outset * 2),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = width),
            )
        }
    }
