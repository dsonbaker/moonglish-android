package com.moonglish.app.feature.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishEasing

/*
 * O Lumi com o balão ou com o título ao lado (hub docs/design/onboarding/estados.md, seção 2.2; lumi.md, seções 2 e
 * 3): o mesmo arranjo na página 1 do carrossel, nas páginas 2 e 3, na S-44 e na S-04.
 */

/**
 * O balão ou o título fica ao lado do Lumi enquanto sobram pelo menos 180 dp para ele; com menos (fonte grande, tela
 * estreita), o Lumi fica em cima (lumi.md, seção 2).
 */
private val MIN_SIDE_COLUMN: Dp = MoonglishSize.touchMin * 3 + MoonglishSpacing.xl + MoonglishSpacing.xs

/** O Lumi fica em cima do balão ou do título quando a coluna ao lado dele teria menos de 180 dp em [width]. */
internal fun lumiStacked(
    width: Dp,
    lumiSize: Dp,
): Boolean = width - lumiSize - MoonglishSpacing.sm < MIN_SIDE_COLUMN

/**
 * A linha do Lumi: [lumi] (de [lumiSize], ou um espaço reservado do mesmo tamanho, quando o Lumi é desenhado fora,
 * como no carrossel) e, 8 dp depois, [content] (o balão ou o título). O conteúdo mais baixo que o Lumi fica centrado
 * nele; mais alto, alinha pelo topo e cresce para baixo. Com [stacked], o Lumi em cima e o conteúdo 8 dp abaixo.
 */
@Composable
internal fun LumiRow(
    lumiSize: Dp,
    stacked: Boolean,
    modifier: Modifier = Modifier,
    lumi: @Composable () -> Unit = { Spacer(Modifier.size(lumiSize)) },
    content: @Composable () -> Unit,
) {
    if (stacked) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            lumi()
            content()
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            lumi()
            // Mais baixo que o Lumi, centrado nele; mais alto, a partir do topo do Lumi.
            Box(Modifier.weight(1f).heightIn(min = lumiSize), contentAlignment = Alignment.CenterStart) { content() }
        }
    }
}

/** [LumiRow] que decide sozinho se o Lumi fica em cima, pela largura que recebe. */
@Composable
internal fun AdaptiveLumiRow(
    lumiSize: Dp,
    modifier: Modifier = Modifier,
    lumi: @Composable () -> Unit = { Spacer(Modifier.size(lumiSize)) },
    content: @Composable (stacked: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = lumiStacked(maxWidth, lumiSize)
        LumiRow(lumiSize = lumiSize, stacked = stacked, lumi = lumi) { content(stacked) }
    }
}

/**
 * A fala do Lumi num balão (estados.md, seção 2.2; identidade nova, 07b): fundo `surface-container`, cantos de 20 dp,
 * 12 dp em cima e embaixo, 16 dp dos lados, texto `body` em `on-surface`, lido pelo leitor de tela como texto da tela.
 * A ponta (16 dp a 45 graus) fica do lado do Lumi, com o centro na altura do centro dele ([lumiSize]); com [stacked],
 * na borda de cima, embaixo do centro do Lumi.
 *
 * - Entra em 250 ms (cresce de 90% a partir da ponta e esmaece) quando [shown] passa a valer, se [animate]; senão, já
 *   está lá.
 * - Com [animateTextChange], a troca de [text] esmaece (sai em 150 ms, entra em 200 ms) e o balão acompanha a altura;
 *   sem, troca direto.
 * - [textModifier] vai no nó do texto (cabeçalho, região viva). Não recebe toque.
 */
@Composable
internal fun SpeechBalloon(
    text: String,
    lumiSize: Dp,
    tag: String,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    shown: Boolean = true,
    animate: Boolean = false,
    animateTextChange: Boolean = false,
    textModifier: Modifier = Modifier,
) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    val enter = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(shown) {
        if (shown) enter.animateTo(1f, tween(OnboardingLumiMotion.BALLOON_MILLIS, easing = MoonglishEasing.Enter))
    }
    val density = LocalDensity.current
    var heightPx by remember { mutableIntStateOf(0) }
    val lumiPx = with(density) { lumiSize.roundToPx() }
    val tailPx = with(density) { BALLOON_TAIL.roundToPx() }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .onSizeChanged { heightPx = it.height }
                .graphicsLayer {
                    alpha = enter.value
                    val scale = BALLOON_FROM_SCALE + (1f - BALLOON_FROM_SCALE) * enter.value
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = if (stacked) TransformOrigin(0f, 0f) else TransformOrigin(0f, BALLOON_ORIGIN_Y)
                }.testTag(tag),
    ) {
        // A ponta: um quadrado virado 45 graus, metade para fora da borda do lado do Lumi.
        Box(
            Modifier
                .offset {
                    if (stacked) {
                        IntOffset(lumiPx / 2 - tailPx / 2, 0)
                    } else {
                        IntOffset(0, (minOf(heightPx, lumiPx) / 2 - tailPx / 2).coerceAtLeast(0))
                    }
                }.size(BALLOON_TAIL)
                .rotate(BALLOON_TAIL_DEGREES)
                .background(container, RoundedCornerShape(MoonglishSpacing.xs / 2)),
        )
        Box(
            modifier =
                Modifier
                    .then(if (stacked) Modifier.padding(top = BALLOON_TAIL / 2) else Modifier.padding(start = BALLOON_TAIL / 2))
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MoonglishRadius.lg))
                    .background(container)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm + MoonglishSpacing.xs),
        ) {
            if (animateTextChange) {
                // Um nó só para o leitor de tela, com o texto que está entrando.
                AnimatedContent(
                    targetState = text,
                    transitionSpec = {
                        fadeIn(
                            tween(
                                MoonglishMotion.SHORT_MILLIS,
                                delayMillis = MoonglishMotion.XSHORT_MILLIS,
                                easing = MoonglishEasing.Enter,
                            ),
                        ) togetherWith fadeOut(tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit))
                    },
                    label = "balão",
                    modifier = Modifier.semantics(mergeDescendants = true) {}.then(textModifier),
                ) { shownText ->
                    BalloonText(
                        shownText,
                        if (shownText !=
                            text
                        ) {
                            Modifier.semantics { hideFromAccessibility() }
                        } else {
                            Modifier
                        },
                    )
                }
            } else {
                BalloonText(text, textModifier)
            }
        }
    }
}

@Composable
private fun BalloonText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    )
}

private val BALLOON_TAIL = MoonglishSpacing.md
private const val BALLOON_TAIL_DEGREES = 45f
private const val BALLOON_FROM_SCALE = 0.9f

/** O balão cresce a partir da altura da ponta, perto do meio da borda do lado do Lumi. */
private const val BALLOON_ORIGIN_Y = 0.5f
