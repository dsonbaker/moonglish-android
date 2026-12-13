package com.moonglish.app.designsystem.component

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishComponentMetrics
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion

/**
 * Barra de progresso grossa da identidade nova (componentes.md, seção 3): progresso dentro de uma
 * atividade, sempre determinado. Trilho em pílula de 16 dp (`surface-container`, contorno de 1 dp em
 * `outline`) e preenchimento `brand` do começo da leitura até [progress] (de 0 a 1), nunca menor que
 * 16 dp acima de zero, com o brilho `on-brand` a 40% quando passa de 32 dp. Não é alvo de toque.
 *
 * Quando o valor sobe, o preenchimento cresce em 350 ms com a curva de entrada e, logo depois, um
 * reflexo de 24 dp (`on-brand` a 30%) passa uma vez sobre ele. Quando desce ou na abertura, mostra o
 * valor sem animação. Com [reducedMotion], sem crescer e sem reflexo: o preenchimento novo aparece por
 * esmaecimento de 200 ms sobre o antigo.
 *
 * O leitor de tela lê a barra com [stateDescription], o valor que a tela dá ("Pergunta 3 de 10"), e não
 * em porcentagem. A mudança não é anunciada pela barra: quem anuncia é a tela.
 */
@Composable
fun MoonglishProgressBar(
    progress: Float,
    stateDescription: String,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val target = progress.coerceIn(0f, 1f)
    val fill = remember { Animatable(target) }
    val glint = remember { Animatable(0f) }
    var glintOn by remember { mutableStateOf(false) }
    val fadeIn = remember { Animatable(1f) }
    var fadeFrom by remember { mutableFloatStateOf(target) }
    LaunchedEffect(target, reducedMotion) {
        val from = fill.value
        glintOn = false
        when {
            target <= from -> {
                fadeIn.snapTo(1f)
                fill.snapTo(target)
            }
            reducedMotion -> {
                fadeFrom = from
                fill.snapTo(target)
                fadeIn.snapTo(0f)
                fadeIn.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            }
            else -> {
                fadeIn.snapTo(1f)
                fill.animateTo(target, tween(MoonglishMotion.MEDIUM_MILLIS, easing = MoonglishEasing.Enter))
                glint.snapTo(0f)
                glintOn = true
                try {
                    glint.animateTo(1f, tween(MoonglishMotion.MEDIUM_MILLIS, easing = MoonglishEasing.Enter))
                } finally {
                    glintOn = false
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val track = colors.surfaceContainer
    val outline = colors.outline
    val brand = extended.brand
    val onBrand = extended.onBrand
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(MoonglishComponentMetrics.ProgressHeight)
                .progressSemantics(value = target)
                .semantics { this.stateDescription = stateDescription },
    ) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(color = track, cornerRadius = radius)
        val border = MoonglishComponentMetrics.ProgressTrackBorder.toPx()
        drawRoundRect(
            color = outline,
            topLeft = Offset(border / 2, border / 2),
            size = Size(size.width - border, size.height - border),
            cornerRadius = CornerRadius(size.height / 2 - border / 2),
            style = Stroke(width = border),
        )
        // Em idioma da direita para a esquerda, o preenchimento começa à direita.
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            val current = fillWidth(fill.value)
            if (fadeIn.value < 1f) {
                drawFill(fillWidth(fadeFrom), brand, onBrand, alpha = 1f)
                drawFill(current, brand, onBrand, alpha = fadeIn.value)
            } else {
                drawFill(current, brand, onBrand, alpha = 1f)
            }
            if (glintOn && current > 0f) drawGlint(current, glint.value, onBrand)
        }
    }
}

/** Largura do preenchimento: zero só no zero; acima disso, nunca menor que a altura (16 dp), para manter a pílula. */
private fun DrawScope.fillWidth(fraction: Float): Float = if (fraction <= 0f) 0f else maxOf(fraction * size.width, size.height)

private fun DrawScope.drawFill(
    width: Float,
    brand: Color,
    onBrand: Color,
    alpha: Float,
) {
    if (width <= 0f) return
    drawRoundRect(color = brand, size = Size(width, size.height), cornerRadius = CornerRadius(size.height / 2), alpha = alpha)
    if (width < MoonglishComponentMetrics.ProgressShineMinFill.toPx()) return
    val inset = MoonglishComponentMetrics.ProgressShineInset.toPx()
    val shine = MoonglishComponentMetrics.ProgressShineHeight.toPx()
    drawRoundRect(
        color = onBrand,
        topLeft = Offset(inset, MoonglishComponentMetrics.ProgressShineTop.toPx()),
        size = Size(width - inset * 2, shine),
        cornerRadius = CornerRadius(shine / 2),
        alpha = MoonglishComponentMetrics.PROGRESS_SHINE_ALPHA * alpha,
    )
}

/** O reflexo de 24 dp, de fora da ponta inicial até passar da final, recortado no formato do preenchimento. */
private fun DrawScope.drawGlint(
    width: Float,
    position: Float,
    onBrand: Color,
) {
    val glint = MoonglishComponentMetrics.ProgressGlintWidth.toPx()
    val shape =
        Path().apply {
            addRoundRect(RoundRect(0f, 0f, width, size.height, CornerRadius(size.height / 2)))
        }
    clipPath(shape) {
        drawRect(
            color = onBrand,
            topLeft = Offset(-glint + position * (width + glint), 0f),
            size = Size(glint, size.height),
            alpha = MoonglishComponentMetrics.PROGRESS_GLINT_ALPHA,
        )
    }
}

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoonglishProgressBarPreview() {
    MoonglishTheme {
        Column(
            modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            listOf(0f, 0.02f, 0.375f, 1f).forEachIndexed { index, value ->
                MoonglishProgressBar(
                    progress = value,
                    stateDescription = stringResource(R.string.placement_progress, index, 8),
                )
            }
        }
    }
}
