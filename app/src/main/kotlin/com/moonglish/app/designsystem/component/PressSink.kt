package com.moonglish.app.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.theme.MoonglishEasing
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quanto a face de um componente com base afundou, de 0 (em cima) a 1 (cobrindo a base): o botão principal
 * (identidade-nova/componentes.md, seção 1) e o cartão tocável (componentes-cartao-e-abas/componentes.md,
 * seção 1.3). Desce em 150 ms ao encostar e volta em 200 ms ao soltar ou cancelar, os dois com a curva de
 * entrada; num toque rápido, a volta espera a descida terminar, então o afundar fica sempre visível.
 *
 * Sem [active] (desativado, carregando), a face volta em 200 ms e fica parada; com [reducedMotion], fica
 * parada em cima na hora (quem chama troca a cor da face enquanto pressionada).
 */
@Composable
internal fun rememberPressSink(
    interactions: InteractionSource,
    active: Boolean,
    reducedMotion: Boolean,
): Animatable<Float, AnimationVector1D> {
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
    return sink
}
