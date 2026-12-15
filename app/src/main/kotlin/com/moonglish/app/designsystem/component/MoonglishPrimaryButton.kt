package com.moonglish.app.designsystem.component

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentMetrics
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Tags das partes internas dos componentes, para os testes (procure com `useUnmergedTree = true`). */
object MoonglishComponentTestTags {
    const val BUTTON_FACE = "moonglish_button_face"
    const val BUTTON_EDGE = "moonglish_button_edge"
    const val BUTTON_INDICATOR = "moonglish_button_indicator"
    const val OPTION_LAYER = "moonglish_option_layer"
    const val OPTION_FACE = "moonglish_option_face"
    const val OPTION_EDGE = "moonglish_option_edge"
    const val OPTION_MARKER = "moonglish_option_marker"
    const val OPTION_CORRECT_ICON = "moonglish_option_correct_icon"
    const val OPTION_WRONG_ICON = "moonglish_option_wrong_icon"
}

/**
 * Botão principal da identidade nova (componentes.md, seção 1): a ação principal da tela, um por tela.
 * A face (`primary`, texto `on-primary` em caixa normal) fica sobre uma base de 4 dp (`primary-edge`)
 * e afunda 4 dp ao toque, cobrindo a base: desce em 150 ms e volta em 200 ms, os dois com a curva de
 * entrada; num toque rápido a descida termina antes da volta. O clique conta ao soltar, sem esperar a
 * animação. Sem ripple, sem elevação, sem sombra.
 *
 * - Desativado ([enabled] falso): face `surface-container`, base `outline`, texto `on-surface-variant`;
 *   não afunda. Quando a tela explica por quê, passe a dica na semântica do [modifier].
 * - Carregando ([loading]): face `primary`, indicador circular de 20 dp e [loadingText] (o nome passa a
 *   ser ele, anunciado como mensagem de status); não afunda nem responde ao toque.
 * - [reducedMotion] ("Remover animações"): a face não se move; com o dedo em cima, troca para
 *   `primary-edge` e volta ao soltar. O indicador de carregando fica parado.
 * - Feito ([doneText] não nulo): a ação já aconteceu. Sem face nem base, só [doneText] em `on-surface`, centralizado
 *   na mesma altura, entrando por esmaecimento de 200 ms com a curva de entrada; não é alvo de toque e é anunciado
 *   como mensagem de status. Continua sendo o mesmo nó do botão, que só troca de texto: o leitor de tela anuncia a
 *   troca, o que não faz com segurança com um nó novo que entra no lugar do botão.
 *
 * Ocupa 56 dp de altura mínima (face de 52 e base de 4), e o alvo de toque cobre os dois. A largura é a
 * que o [modifier] der (na maioria das telas, `fillMaxWidth()`); o texto quebra e a face cresce, sem
 * reticências.
 */
@Composable
fun MoonglishPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingText: String = text,
    doneText: String? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val done = doneText != null
    val active = enabled && !loading && !done
    val sink = remember { Animatable(0f) }
    LaunchedEffect(interactions, active, reducedMotion) {
        if (!active || reducedMotion) {
            if (reducedMotion) sink.snapTo(0f) else sink.animateTo(0f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            return@LaunchedEffect
        }
        var descent: Job? = null
        var rise: Job? = null
        interactions.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    rise?.cancel()
                    descent = launch { sink.animateTo(1f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    // A volta espera a descida terminar: o afundar fica sempre visível, mesmo num toque rápido.
                    val pending = descent
                    rise =
                        launch {
                            pending?.join()
                            sink.animateTo(0f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
                        }
                }
            }
        }
    }
    val disabledLook = !enabled && !loading
    val face =
        when {
            disabledLook -> colors.surfaceContainer
            reducedMotion && pressed && active -> extended.primaryEdge
            else -> colors.primary
        }
    val edge = if (disabledLook) colors.outline else extended.primaryEdge
    val content = if (disabledLook) colors.onSurfaceVariant else colors.onPrimary
    val shape = RoundedCornerShape(MoonglishRadius.button)
    val edgeHeight = MoonglishComponentMetrics.Edge
    // O mesmo nó nos dois estados (só os modificadores mudam), para o leitor de tela anunciar a troca de texto.
    Box(
        modifier =
            modifier.then(
                if (done) {
                    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                } else {
                    Modifier
                        .focusRing(focused = focused, color = colors.onSurface, cornerRadius = MoonglishRadius.button)
                        .clickable(
                            interactionSource = interactions,
                            indication = null,
                            enabled = active,
                            role = Role.Button,
                            onClick = onClick,
                        ).semantics { if (loading) liveRegion = LiveRegionMode.Polite }
                },
            ),
        propagateMinConstraints = true,
    ) {
        if (doneText != null) {
            DoneText(text = doneText, color = colors.onSurface)
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(top = edgeHeight)
                    .clip(shape)
                    .background(edge)
                    .testTag(MoonglishComponentTestTags.BUTTON_EDGE),
            )
            Box(
                modifier =
                    Modifier
                        .padding(bottom = edgeHeight)
                        .offset { IntOffset(0, (sink.value * edgeHeight.toPx()).roundToInt()) }
                        .heightIn(min = MoonglishComponentMetrics.FaceMinHeight)
                        .testTag(MoonglishComponentTestTags.BUTTON_FACE)
                        .clip(shape)
                        .background(face)
                        .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                    ) {
                        LoadingIndicator(color = content, still = reducedMotion)
                        ButtonText(text = loadingText, color = content)
                    }
                } else {
                    ButtonText(text = text, color = content)
                }
            }
        }
    }
}

/** O texto do estado feito: a altura toda do botão, centralizado, entrando por esmaecimento de 200 ms. */
@Composable
private fun DoneText(
    text: String,
    color: Color,
) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(alpha) { alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    Box(
        modifier =
            Modifier
                .heightIn(min = MoonglishComponentMetrics.TotalMinHeight)
                .graphicsLayer { this.alpha = alpha.value },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MoonglishTypography.itemTitle,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ButtonText(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        // Caixa normal, sem espaçamento extra entre letras (componentes.md, seção 1).
        style = MoonglishTypography.itemTitle.copy(letterSpacing = 0.sp),
        color = color,
        textAlign = TextAlign.Center,
    )
}

/** Indicador de 20 dp; parado com "Remover animações" ([still]), um arco fixo em vez do giro. */
@Composable
private fun LoadingIndicator(
    color: Color,
    still: Boolean,
) {
    val modifier =
        Modifier
            .size(MoonglishComponentMetrics.ButtonIndicator)
            .clearAndSetSemantics { testTag = MoonglishComponentTestTags.BUTTON_INDICATOR }
    if (still) {
        CircularProgressIndicator(
            progress = { STILL_ARC },
            modifier = modifier,
            color = color,
            strokeWidth = MoonglishComponentMetrics.ButtonIndicatorStroke,
            trackColor = Color.Transparent,
        )
    } else {
        CircularProgressIndicator(
            modifier = modifier,
            color = color,
            strokeWidth = MoonglishComponentMetrics.ButtonIndicatorStroke,
        )
    }
}

/** Quanto do círculo o indicador parado desenha. */
private const val STILL_ARC = 0.75f

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fonte 2x", fontScale = 2f, widthDp = 360)
@Composable
private fun MoonglishPrimaryButtonPreview() {
    MoonglishTheme {
        Column(
            modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            val check = stringResource(R.string.exercise_check)
            MoonglishPrimaryButton(text = check, onClick = {}, modifier = Modifier.fillMaxWidth())
            MoonglishPrimaryButton(text = check, onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
            MoonglishPrimaryButton(
                text = stringResource(R.string.report_send),
                loadingText = stringResource(R.string.report_sending),
                loading = true,
                onClick = {},
                reducedMotion = true,
                modifier = Modifier.fillMaxWidth(),
            )
            MoonglishPrimaryButton(
                text = stringResource(R.string.placement_answer),
                doneText = stringResource(R.string.placement_answer_sent),
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
