package com.moonglish.app.designsystem.component

import android.content.res.Configuration
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.max
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentMetrics
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.launch

/**
 * Resultado da alternativa depois de conferir. Quais ficam certas ou erradas é regra de cada tela: no
 * teste de nível nada reage a acerto ou erro, então lá não existe resultado.
 */
enum class MoonglishOptionResult {
    /** A certa: fundo `success-container`, contorno e base `success`, ícone de marca. */
    CORRECT,

    /** A errada: fundo `error-container`, contorno e base `error`, ícone de alerta. */
    WRONG,

    /** Respondida, sem marca: como a normal, sem toque, com o texto em `on-surface`. */
    UNMARKED,
}

/**
 * Alternativa do exercício de escolha (S-09) e do teste de nível (S-03), componentes.md, seção 2 e
 * DD-0003 item 7. Funciona como um rádio: ponha as alternativas numa coluna com `selectableGroup()` e
 * `Arrangement.spacedBy(MoonglishSpacing.sm)`.
 *
 * - Normal: fundo `surface`, contorno de 2 dp e base de 4 dp em `outline`, círculo vazio.
 * - Escolhida ([selected]), antes da conferência: fundo neutro; contorno, base e marcador (círculo com
 *   ponto cheio) em `primary`. Nunca o fundo rosado: ele quase se confunde com o de erro.
 * - Depois de conferir ([result]): certa ou errada com fundo, contorno, ícone e texto do resultado,
 *   e o resultado no nome lido pelo leitor de tela; [MoonglishOptionResult.UNMARKED], como a normal.
 * - Desativada ([enabled] falso, sem [result]): texto em `on-surface-variant`, sem toque.
 *
 * Ao ser escolhida pelo toque, a alternativa inteira dá um pulinho de 4 dp (sobe em 150 ms com a curva
 * de entrada, volta em 150 ms com a de saída), só no desenho: nada em volta se mexe. As cores passam em
 * 150 ms; o resultado entra por esmaecimento de 200 ms. Com [reducedMotion], sem pulinho: só as cores
 * mudam, em 200 ms.
 *
 * Com [multiple] (escolha múltipla, como a pergunta 1 da S-44; hub docs/design/onboarding/estados.md, seção 2.3), a
 * opção é uma caixa de seleção (`Role.Checkbox`, marcar e desmarcar) e o marcador vira uma caixa de 18 dp com traço
 * de 2 dp e cantos de 2 dp; marcada, fundo `primary` com o certo em `on-primary`. O resto é igual; o pulinho só vem ao
 * marcar.
 */
@Composable
fun MoonglishOption(
    text: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    result: MoonglishOptionResult? = null,
    multiple: Boolean = false,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hop = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val motion by rememberUpdatedState(!reducedMotion)

    val container =
        when (result) {
            MoonglishOptionResult.CORRECT -> extended.successContainer
            MoonglishOptionResult.WRONG -> colors.errorContainer
            else -> colors.surface
        }
    val accent =
        when (result) {
            MoonglishOptionResult.CORRECT -> extended.success
            MoonglishOptionResult.WRONG -> colors.error
            else -> if (selected) colors.primary else colors.outline
        }
    val content =
        when {
            result == MoonglishOptionResult.CORRECT -> extended.onSuccessContainer
            result == MoonglishOptionResult.WRONG -> colors.onErrorContainer
            result == null && !enabled -> colors.onSurfaceVariant
            else -> colors.onSurface
        }
    // Escolher e perder a escolha: 150 ms; o resultado da conferência e "Remover animações": 200 ms.
    val millis = if (reducedMotion || result != null) MoonglishMotion.SHORT_MILLIS else MoonglishMotion.XSHORT_MILLIS
    val colorSpec = tween<Color>(millis, easing = MoonglishEasing.Enter)
    val containerColor by animateColorAsState(container, colorSpec, label = "fundo da alternativa")
    val accentColor by animateColorAsState(accent, colorSpec, label = "contorno da alternativa")
    val contentColor by animateColorAsState(content, colorSpec, label = "texto da alternativa")
    val dot by animateFloatAsState(if (selected) 1f else 0f, tween(millis, easing = MoonglishEasing.Enter), label = "ponto")

    val name =
        when (result) {
            MoonglishOptionResult.CORRECT -> stringResource(R.string.option_correct_a11y, text)
            MoonglishOptionResult.WRONG -> stringResource(R.string.option_wrong_a11y, text)
            else -> null
        }
    val shape = RoundedCornerShape(MoonglishRadius.button)
    val edge = MoonglishComponentMetrics.Edge
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .focusRing(focused = focused, color = colors.onSurface, cornerRadius = MoonglishRadius.button)
                .then(
                    if (multiple) {
                        Modifier.toggleable(
                            value = selected,
                            interactionSource = interactions,
                            indication = null,
                            enabled = enabled,
                            role = Role.Checkbox,
                            onValueChange = {
                                if (!selected && motion) scope.launch { hop.hop() }
                                onSelect()
                            },
                        )
                    } else {
                        Modifier.selectable(
                            selected = selected,
                            interactionSource = interactions,
                            indication = null,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = {
                                if (!selected && motion) scope.launch { hop.hop() }
                                onSelect()
                            },
                        )
                    },
                ).semantics { if (name != null) contentDescription = name },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    // Só desenho: a alternativa sobe sem empurrar as vizinhas nem o botão.
                    .graphicsLayer { translationY = -hop.value * edge.toPx() }
                    .testTag(MoonglishComponentTestTags.OPTION_LAYER),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(top = edge)
                    .clip(shape)
                    .background(accentColor)
                    .testTag(MoonglishComponentTestTags.OPTION_EDGE),
            )
            Box(
                modifier =
                    Modifier
                        .padding(bottom = edge)
                        .fillMaxWidth()
                        .heightIn(min = MoonglishComponentMetrics.FaceMinHeight)
                        .testTag(MoonglishComponentTestTags.OPTION_FACE)
                        .clip(shape)
                        .background(containerColor)
                        .border(MoonglishComponentMetrics.OptionBorder, accentColor, shape)
                        .indication(interactions, ripple(color = colors.onSurface))
                        .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    // O marcador fica alinhado à primeira linha do texto, mesmo com fonte grande.
                    val style = MoonglishTypography.body
                    val markerBox = MoonglishComponentMetrics.OptionMarkerBox
                    val density = LocalDensity.current
                    var firstLine by remember { mutableStateOf(markerBox) }
                    Box(
                        modifier =
                            Modifier
                                .width(markerBox)
                                .height(max(markerBox, firstLine)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Crossfade(
                            targetState = result?.takeIf { it != MoonglishOptionResult.UNMARKED },
                            animationSpec = tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter),
                            label = "marcador",
                        ) { mark ->
                            when (mark) {
                                MoonglishOptionResult.CORRECT ->
                                    ResultIcon(
                                        R.drawable.ic_check,
                                        contentColor,
                                        MoonglishComponentTestTags.OPTION_CORRECT_ICON,
                                    )
                                MoonglishOptionResult.WRONG ->
                                    ResultIcon(
                                        R.drawable.ic_sym_aviso,
                                        contentColor,
                                        MoonglishComponentTestTags.OPTION_WRONG_ICON,
                                    )
                                else ->
                                    if (multiple) {
                                        CheckMarker(
                                            edge = accentColor,
                                            fill = accentColor.copy(alpha = accentColor.alpha * dot),
                                            check = dot,
                                        )
                                    } else {
                                        RadioMarker(ring = accentColor, dot = accentColor.copy(alpha = accentColor.alpha * dot))
                                    }
                            }
                        }
                    }
                    Text(
                        text = text,
                        style = style,
                        onTextLayout = { layout ->
                            firstLine = with(density) { (layout.getLineBottom(0) - layout.getLineTop(0)).toDp() }
                        },
                        color = contentColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** O pulinho de 4 dp: sobe em 150 ms com a curva de entrada e volta em 150 ms com a de saída. */
private suspend fun Animatable<Float, *>.hop() {
    animateTo(1f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter))
    animateTo(0f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit))
}

/**
 * Caixa de 18 dp com traço de 2 dp e cantos de 2 dp, centrada nos 24 dp do marcador; marcada, cheia em [fill] com o
 * certo em `on-primary` ([check] é quanto o certo aparece). Só desenho.
 */
@Composable
private fun CheckMarker(
    edge: Color,
    fill: Color,
    check: Float,
) {
    val tick = MaterialTheme.colorScheme.onPrimary
    Box(
        Modifier.size(MoonglishComponentMetrics.OptionMarkerBox).testTag(MoonglishComponentTestTags.OPTION_MARKER),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(MoonglishComponentMetrics.OptionCheckBox)) {
            val stroke = MoonglishComponentMetrics.OptionMarkerStroke.toPx()
            val corner = CornerRadius(MoonglishComponentMetrics.OptionCheckCorner.toPx())
            drawRoundRect(color = fill, cornerRadius = corner)
            drawRoundRect(
                color = edge,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = corner,
                style = Stroke(width = stroke),
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = tick.copy(alpha = tick.alpha * check),
            modifier = Modifier.size(MoonglishComponentMetrics.OptionCheckBox),
        )
    }
}

/** Círculo de 20 dp com traço de 2 dp e, escolhida, o ponto cheio de 10 dp. Só desenho. */
@Composable
private fun RadioMarker(
    ring: Color,
    dot: Color,
) {
    Canvas(Modifier.size(MoonglishComponentMetrics.OptionMarkerBox).testTag(MoonglishComponentTestTags.OPTION_MARKER)) {
        val stroke = MoonglishComponentMetrics.OptionMarkerStroke.toPx()
        drawCircle(
            color = ring,
            radius = (MoonglishComponentMetrics.OptionMarkerCircle.toPx() - stroke) / 2,
            style = Stroke(width = stroke),
        )
        drawCircle(color = dot, radius = MoonglishComponentMetrics.OptionMarkerDot.toPx() / 2)
    }
}

@Composable
private fun ResultIcon(
    icon: Int,
    tint: Color,
    tag: String,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(MoonglishComponentMetrics.OptionMarkerBox).testTag(tag),
    )
}

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fonte 2x", fontScale = 2f, widthDp = 360)
@Composable
private fun MoonglishOptionPreview() {
    MoonglishTheme {
        val sample = stringResource(R.string.exercise_choice_prompt_fallback)
        Column(
            modifier =
                Modifier
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(MoonglishSpacing.md)
                    .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            MoonglishOption(text = sample, selected = false, onSelect = {})
            MoonglishOption(text = sample, selected = true, onSelect = {})
            MoonglishOption(text = sample, selected = true, onSelect = {}, enabled = false, result = MoonglishOptionResult.CORRECT)
            MoonglishOption(text = sample, selected = true, onSelect = {}, enabled = false, result = MoonglishOptionResult.WRONG)
            MoonglishOption(text = sample, selected = false, onSelect = {}, enabled = false)
        }
    }
}
