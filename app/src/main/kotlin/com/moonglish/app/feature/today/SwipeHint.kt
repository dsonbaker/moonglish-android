package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/** Tags estáveis da dica de deslizar (08b). */
object SwipeHintTestTags {
    const val HINT = "lesson_swipe_hint"
    const val SYMBOL = "lesson_swipe_hint_symbol"
}

/**
 * O movimento da dica (guia de motion: entrada com `motion.easing.enter`, saída com `motion.easing.exit`, nada
 * linear). A fase vai de [BELOW] (a mão abaixo do lugar, apagada) a [REST] (no lugar, inteira) e a [ABOVE] (acima,
 * apagada): sobe em `motion.duration.medium`, fica no lugar outro `medium` e sai para cima em `short`. Repete
 * [CYCLES] vezes e para no lugar.
 */
internal object SwipeHintMotion {
    const val BELOW: Float = 0f
    const val REST: Float = 1f
    const val ABOVE: Float = 2f

    /** Quantas vezes a mão sobe antes de parar no lugar. */
    const val CYCLES: Int = 3

    /** Quanto a mão anda para cima e para baixo do lugar. */
    val RISE: Dp = MoonglishSpacing.sm

    /** Subir até o lugar. */
    const val RISE_MILLIS: Int = MoonglishMotion.MEDIUM_MILLIS

    /** Ficar no lugar. */
    const val HOLD_MILLIS: Int = MoonglishMotion.MEDIUM_MILLIS

    /** Sair para cima, apagando. */
    const val LEAVE_MILLIS: Int = MoonglishMotion.SHORT_MILLIS

    /** Um ciclo inteiro: subir, ficar e sair. */
    const val CYCLE_MILLIS: Int = RISE_MILLIS + HOLD_MILLIS + LEAVE_MILLIS

    /** O movimento todo, até parar no lugar (o último ciclo não sai). */
    const val TOTAL_MILLIS: Int = CYCLE_MILLIS * (CYCLES - 1) + RISE_MILLIS
}

/**
 * A dica de deslizar na Lição concluída (S-11) da 1ª e da 2ª lição concluída no app (identidade nova, 08b, R4.4, com
 * o ajuste do dono): o símbolo próprio (`ic_sym_deslize`, 24 dp) em `primary` e "Deslize para cima para a próxima
 * lição" em semibold, na cor do conteúdo da S-11 (`on-surface`), como na folha de símbolos (fundo claro em primary).
 * A mão com a seta sobe ([SwipeHintMotion]); com "Remover animações" ([reducedMotion]), entra e fica parada. Não
 * recebe toque nem foco: é só para ver. Com o leitor de tela ligado, o controlador nem a mostra (o caminho é o botão
 * "Próxima lição"). Espaço em cima e embaixo do tamanho do movimento: a mão nunca sai do lugar da dica.
 *
 * Sobre o quadro da S-45 (onboarding), a mesma dica com o mesmo movimento, em [color] `on-media` (`primary` sobre o
 * `media-scrim` fica abaixo de 3:1), com o texto e o estilo da tela ([text], [textStyle]) e a semântica dela
 * ([textModifier]: cabeçalho). Os padrões são os da S-11.
 */
@Composable
internal fun SwipeHint(
    visible: Boolean,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    color: Color? = null,
    text: String = stringResource(R.string.lesson_done_swipe_hint),
    textStyle: TextStyle? = null,
    textModifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit)),
        modifier = modifier,
    ) {
        SwipeHintContent(
            moving = !reducedMotion,
            symbolColor = color ?: MaterialTheme.colorScheme.primary,
            textColor = color ?: MaterialTheme.colorScheme.onSurface,
            text = text,
            textStyle = textStyle,
            textModifier = textModifier,
        )
    }
}

/**
 * O lugar da dica na S-11: uma vez com ela, fica com ela enquanto a S-11 está na tela. Quando a dica sai (o feed
 * começou a deslizar), o lugar fica vazio, sem voltar ao "Ou deslize para cima.".
 */
@Composable
internal fun rememberSwipeHintSlot(shows: Boolean): State<Boolean> {
    val slot = remember { mutableStateOf(shows) }
    LaunchedEffect(shows) { if (shows) slot.value = true }
    return slot
}

@Composable
private fun SwipeHintContent(
    moving: Boolean,
    modifier: Modifier = Modifier,
    symbolColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    text: String = stringResource(R.string.lesson_done_swipe_hint),
    textStyle: TextStyle? = null,
    textModifier: Modifier = Modifier,
) {
    val rise = with(LocalDensity.current) { SwipeHintMotion.RISE.toPx() }
    val phase = remember { Animatable(if (moving) SwipeHintMotion.BELOW else SwipeHintMotion.REST) }
    LaunchedEffect(moving) {
        if (!moving) {
            phase.snapTo(SwipeHintMotion.REST)
            return@LaunchedEffect
        }
        repeat(SwipeHintMotion.CYCLES) { cycle ->
            phase.snapTo(SwipeHintMotion.BELOW)
            if (cycle < SwipeHintMotion.CYCLES - 1) {
                phase.animateTo(
                    SwipeHintMotion.ABOVE,
                    keyframes {
                        durationMillis = SwipeHintMotion.CYCLE_MILLIS
                        SwipeHintMotion.BELOW at 0 using MoonglishEasing.Enter
                        SwipeHintMotion.REST at SwipeHintMotion.RISE_MILLIS using MoonglishEasing.Enter
                        SwipeHintMotion.REST at SwipeHintMotion.RISE_MILLIS + SwipeHintMotion.HOLD_MILLIS using MoonglishEasing.Exit
                    },
                )
            } else {
                phase.animateTo(SwipeHintMotion.REST, tween(SwipeHintMotion.RISE_MILLIS, easing = MoonglishEasing.Enter))
            }
        }
    }
    Column(
        modifier =
            modifier
                .padding(vertical = SwipeHintMotion.RISE)
                .testTag(SwipeHintTestTags.HINT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        // Decorativo: o texto abaixo diz o gesto.
        Symbol(
            icon = R.drawable.ic_sym_deslize,
            tint = symbolColor,
            size = MoonglishSpacing.lg,
            modifier =
                Modifier
                    // Abaixo do lugar na fase 0, no lugar na 1, acima na 2; lido só no layout e no desenho.
                    .offset { IntOffset(0, (rise * (SwipeHintMotion.REST - phase.value)).roundToInt()) }
                    .graphicsLayer { alpha = (1f - abs(SwipeHintMotion.REST - phase.value)).coerceIn(0f, 1f) }
                    .testTag(SwipeHintTestTags.SYMBOL),
        )
        Text(
            text = text,
            // Na S-11, `label` em semibold.
            style = textStyle ?: MoonglishTypography.label.copy(fontWeight = FontWeight.SemiBold),
            color = textColor,
            textAlign = TextAlign.Center,
            modifier = textModifier,
        )
    }
}

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fonte grande", fontScale = 2f)
@Composable
private fun SwipeHintPreview() {
    MoonglishTheme {
        Box(Modifier.background(MaterialTheme.colorScheme.surface).padding(MoonglishSpacing.md)) {
            SwipeHintContent(moving = false)
        }
    }
}
