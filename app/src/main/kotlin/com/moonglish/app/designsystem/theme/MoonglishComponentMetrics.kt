package com.moonglish.app.designsystem.theme

import androidx.compose.ui.unit.Dp
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing

/**
 * Medidas do botão principal, da alternativa e da barra de progresso
 * (`docs/design/identidade-nova/componentes.md` do hub), tiradas dos tokens gerados. A base, o contorno e o
 * anel de foco vêm dos `size.*` de componentes-cartao-e-abas (CHANGELOG de 2026-12-15, mesmos valores); as
 * que a especificação dá sem token (marcador de 20 dp, indicador do botão) saem de `space.xs`.
 */
object MoonglishComponentMetrics {
    /** Altura da base que aparece embaixo da face e quanto a face afunda ou a alternativa sobe (`size.edge`). */
    val Edge: Dp = MoonglishSize.edge

    /** Face do botão e da alternativa: o alvo de 48 dp mais a folga da base (`size.touch-min` + `space.xs`). */
    val FaceMinHeight: Dp = MoonglishSize.touchMin + MoonglishSpacing.xs

    /** Ocupação total do botão e da alternativa, face e base: 56 dp. */
    val TotalMinHeight: Dp = FaceMinHeight + Edge

    /** Anel de foco: 3 dp em `on-surface`, a 2 dp da face e da base (`size.focus-ring`, `size.focus-ring-gap`). */
    val FocusRingWidth: Dp = MoonglishSize.focusRing
    val FocusRingGap: Dp = MoonglishSize.focusRingGap

    /** Indicador circular do botão carregando: 20 dp, traço de 2 dp, a 8 dp do texto. */
    val ButtonIndicator: Dp = MoonglishSpacing.lg - MoonglishSpacing.xs
    val ButtonIndicatorStroke: Dp = MoonglishSpacing.xs / 2

    /** Contorno da alternativa: 2 dp, por dentro da face (`size.border`). */
    val OptionBorder: Dp = MoonglishSize.border

    /** Caixa do marcador da alternativa (24 dp), o círculo de 20 dp com traço de 2 dp e o ponto de 10 dp. */
    val OptionMarkerBox: Dp = MoonglishSpacing.lg
    val OptionMarkerCircle: Dp = MoonglishSpacing.lg - MoonglishSpacing.xs
    val OptionMarkerStroke: Dp = MoonglishSpacing.xs / 2
    val OptionMarkerDot: Dp = (MoonglishSpacing.lg - MoonglishSpacing.xs) / 2

    /** Caixa da alternativa de escolha múltipla: 18 dp, cantos de 2 dp (o traço é o mesmo do círculo). */
    val OptionCheckBox: Dp = MoonglishSpacing.lg - MoonglishSpacing.xs - MoonglishSpacing.xs / 2
    val OptionCheckCorner: Dp = MoonglishSpacing.xs / 2

    /** Barra de progresso: 16 dp de altura, contorno do trilho de 1 dp. */
    val ProgressHeight: Dp = MoonglishSpacing.md
    val ProgressTrackBorder: Dp = MoonglishSpacing.xs / 4

    /** Brilho da barra: 4 dp de altura, a 4 dp do topo e a 8 dp das pontas; só com o preenchimento de 32 dp ou mais. */
    val ProgressShineHeight: Dp = MoonglishSpacing.xs
    val ProgressShineTop: Dp = MoonglishSpacing.xs
    val ProgressShineInset: Dp = MoonglishSpacing.sm
    val ProgressShineMinFill: Dp = MoonglishSpacing.xl

    /** Reflexo que passa uma vez a cada aumento: 24 dp de largura (`space.lg`). */
    val ProgressGlintWidth: Dp = MoonglishSpacing.lg

    /** Opacidades de `on-brand` no brilho (40%) e no reflexo (30%) da barra. */
    const val PROGRESS_SHINE_ALPHA: Float = 0.4f
    const val PROGRESS_GLINT_ALPHA: Float = 0.3f
}
