package com.moonglish.app.designsystem.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Curvas de movimento do guia (tokens `motion.easing.*` do hub, `design/tokens`). O gerador ainda não
 * escreve curvas: os valores ficam aqui, iguais aos tokens. Nada linear (guia de motion, seção 1).
 */
object MoonglishEasing {
    /** `motion.easing.enter` (0.2, 0, 0, 1): começa rápido e desacelera. Entradas, toque e crescimento. */
    val Enter: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** `motion.easing.exit` (0.4, 0, 1, 1): começa devagar e acelera. Saídas e a volta do pulinho. */
    val Exit: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
}

/**
 * "Remover animações" do Android: a escala de duração do animador em zero
 * (`Settings.Global.ANIMATOR_DURATION_SCALE`). É o "Reduzir movimento" dos componentes
 * (`docs/design/identidade-nova/componentes.md`) e das telas.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
