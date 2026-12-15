// Arquivo gerado por ./gradlew :app:generateDesignTokens a partir de design/tokens do hub.
// Não edite à mão: mude o token no hub e gere de novo (veja o README).
package com.moonglish.app.designsystem.generated

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Espaçamentos (token space.*). 1 px do token vale 1 dp. */
object MoonglishSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
}

/** Raios de canto (token radius.*). */
object MoonglishRadius {
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val button: Dp = 16.dp
    val card: Dp = 16.dp
    val lg: Dp = 20.dp
    val full: Shape = CircleShape
}

/** Formas do Material 3 a partir dos raios: extraSmall e small = sm, medium = md, large e extraLarge = lg. */
val MoonglishShapes: Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(MoonglishRadius.sm),
        small = RoundedCornerShape(MoonglishRadius.sm),
        medium = RoundedCornerShape(MoonglishRadius.md),
        large = RoundedCornerShape(MoonglishRadius.lg),
        extraLarge = RoundedCornerShape(MoonglishRadius.lg),
    )

/** Tamanhos (token size.*). touchMin é o alvo mínimo de toque. */
object MoonglishSize {
    val touchMin: Dp = 48.dp
    val icon: Dp = 24.dp
    val borderHairline: Dp = 1.dp
    val border: Dp = 2.dp
    val edge: Dp = 4.dp
    val pressDepth: Dp = 4.dp
    val focusRing: Dp = 3.dp
    val focusRingGap: Dp = 2.dp
    val tabIndicatorWidth: Dp = 20.dp
    val tabIndicatorHeight: Dp = 3.dp
    val tabPress: Dp = 40.dp
}

/** Durações de movimento em milissegundos (token motion.duration.*). */
object MoonglishMotion {
    const val XSHORT_MILLIS: Int = 150
    const val SHORT_MILLIS: Int = 200
    const val MEDIUM_MILLIS: Int = 350
}
