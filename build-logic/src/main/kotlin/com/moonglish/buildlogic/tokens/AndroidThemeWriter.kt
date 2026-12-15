package com.moonglish.buildlogic.tokens

import java.util.Locale

/**
 * Escreve o código Kotlin (Compose + Material 3) e os recursos XML gerados a partir de [DesignTokenSet].
 *
 * A saída é determinística (mesma entrada, mesmos bytes), para o diff do repositório mostrar só
 * mudanças reais de token.
 */
object AndroidThemeWriter {
    private const val HEADER =
        "// Arquivo gerado por ./gradlew :app:generateDesignTokens a partir de design/tokens do hub.\n" +
            "// Não edite à mão: mude o token no hub e gere de novo (veja o README).\n"

    /**
     * Papel de cor de cada slot do `ColorScheme` do Material 3.
     *
     * Base: tabela "Android (02c)" de `docs/design/decisions/2026-11-28-tokens-base.md` (hub). Todo
     * slot recebe um papel para nenhum componente cair no roxo padrão do M3. Os slots que a tabela
     * não cita (inverse*, surfaceBright, surfaceDim, on*Container de secondary e tertiary e as cores
     * fixed) usam o papel mais próximo e estão marcados com "complementar".
     *
     * `onError` usa `surface` desde a DD-0003 (hub): o branco de `on-primary` sobre o `error` laranja do
     * escuro dá 2,01:1; `surface` passa nos dois temas (4,57:1 no claro, 9,26:1 no escuro).
     */
    val COLOR_SCHEME_SLOTS: List<Pair<String, String>> =
        listOf(
            "primary" to "primary",
            "onPrimary" to "on-primary",
            "primaryContainer" to "primary-container",
            "onPrimaryContainer" to "on-primary-container",
            "inversePrimary" to "primary-container", // complementar
            "secondary" to "primary",
            "onSecondary" to "on-primary",
            "secondaryContainer" to "primary-container",
            "onSecondaryContainer" to "on-primary-container", // complementar
            "tertiary" to "primary",
            "onTertiary" to "on-primary",
            "tertiaryContainer" to "primary-container",
            "onTertiaryContainer" to "on-primary-container", // complementar
            "background" to "surface",
            "onBackground" to "on-surface",
            "surface" to "surface",
            "onSurface" to "on-surface",
            "surfaceVariant" to "surface-container",
            "onSurfaceVariant" to "on-surface-variant",
            "surfaceTint" to "primary",
            "inverseSurface" to "on-surface", // complementar
            "inverseOnSurface" to "surface", // complementar
            "error" to "error",
            "onError" to "surface",
            "errorContainer" to "error-container",
            "onErrorContainer" to "on-error-container",
            "outline" to "outline",
            "outlineVariant" to "outline",
            "scrim" to "scrim",
            "surfaceBright" to "surface", // complementar
            "surfaceContainer" to "surface-container",
            "surfaceContainerHigh" to "surface-container",
            "surfaceContainerHighest" to "surface-container",
            "surfaceContainerLow" to "surface-container",
            "surfaceContainerLowest" to "surface",
            "surfaceDim" to "surface-container", // complementar
            "primaryFixed" to "primary-container", // complementar
            "primaryFixedDim" to "primary-container", // complementar
            "onPrimaryFixed" to "on-primary-container", // complementar
            "onPrimaryFixedVariant" to "on-primary-container", // complementar
            "secondaryFixed" to "primary-container", // complementar
            "secondaryFixedDim" to "primary-container", // complementar
            "onSecondaryFixed" to "on-primary-container", // complementar
            "onSecondaryFixedVariant" to "on-primary-container", // complementar
            "tertiaryFixed" to "primary-container", // complementar
            "tertiaryFixedDim" to "primary-container", // complementar
            "onTertiaryFixed" to "on-primary-container", // complementar
            "onTertiaryFixedVariant" to "on-primary-container", // complementar
        )

    /**
     * Papéis fora do Material 3, expostos pela classe de cores estendidas via `CompositionLocal`.
     *
     * Desde a DD-0003 (hub) entram a marca (`brand`, `on-brand`), a base do botão principal
     * (`primary-edge`) e as cores de apoio (`listen`, `reward`, `premium` e os `on-` delas). A regra de
     * uso de cada um está na `$description` do token.
     *
     * Desde componentes-cartao-e-abas (hub, CHANGELOG de 2026-12-15) entram os papéis de componente
     * `card-edge` (contorno e base do cartão tocável), `tab-indicator` (traço da aba atual) e
     * `tab-pressed` (círculo de toque da aba).
     */
    val EXTENDED_ROLES: List<String> =
        listOf(
            "brand",
            "on-brand",
            "primary-edge",
            "listen",
            "on-listen",
            "reward",
            "on-reward",
            "premium",
            "on-premium",
            "success",
            "success-container",
            "on-success-container",
            "highlight-container",
            "on-highlight",
            "skeleton",
            "media-background",
            "media-scrim",
            "on-media",
            "card-edge",
            "tab-indicator",
            "tab-pressed",
        )

    private val M3_TEXT_STYLES =
        setOf(
            "displayLarge", "displayMedium", "displaySmall",
            "headlineLarge", "headlineMedium", "headlineSmall",
            "titleLarge", "titleMedium", "titleSmall",
            "bodyLarge", "bodyMedium", "bodySmall",
            "labelLarge", "labelMedium", "labelSmall",
        )

    private val M3_SHAPE_SLOTS =
        listOf(
            "extraSmall" to "sm",
            "small" to "sm",
            "medium" to "md",
            "large" to "lg",
            "extraLarge" to "lg",
        )

    fun colorSchemesKotlin(
        packageName: String,
        tokens: DesignTokenSet,
    ): String {
        val missing =
            (COLOR_SCHEME_SLOTS.map { it.second } + EXTENDED_ROLES).toSet() - tokens.light.keys
        if (missing.isNotEmpty()) {
            throw DesignTokenException("Papéis de cor ausentes nos tokens: ${missing.sorted()}")
        }
        val unused = tokens.light.keys - COLOR_SCHEME_SLOTS.map { it.second }.toSet() - EXTENDED_ROLES.toSet()
        if (unused.isNotEmpty()) {
            throw DesignTokenException(
                "Papéis de cor sem destino no Android: ${unused.sorted()}. " +
                    "Inclua no mapa do gerador (AndroidThemeWriter).",
            )
        }
        val sb = StringBuilder(HEADER)
        sb.appendLine("package $packageName")
        sb.appendLine()
        sb.appendLine("import androidx.compose.material3.ColorScheme")
        sb.appendLine("import androidx.compose.material3.darkColorScheme")
        sb.appendLine("import androidx.compose.material3.lightColorScheme")
        sb.appendLine("import androidx.compose.runtime.Immutable")
        sb.appendLine("import androidx.compose.ui.graphics.Color")
        sb.appendLine()
        sb.appendLine("/** Esquema de cores Material 3 do tema claro (tokens semantic.light). */")
        sb.appendLine("val MoonglishLightColorScheme: ColorScheme =")
        appendScheme(sb, "lightColorScheme", tokens.light)
        sb.appendLine()
        sb.appendLine("/** Esquema de cores Material 3 do tema escuro (tokens semantic.dark). */")
        sb.appendLine("val MoonglishDarkColorScheme: ColorScheme =")
        appendScheme(sb, "darkColorScheme", tokens.dark)
        sb.appendLine()
        sb.appendLine("/** Papéis de cor do Moonglish que não existem no Material 3 (marca, base do botão, apoio, acerto, destaque da redução, mídia). */")
        sb.appendLine("@Immutable")
        sb.appendLine("data class MoonglishExtendedColors(")
        EXTENDED_ROLES.forEach { sb.appendLine("    val ${camel(it)}: Color,") }
        sb.appendLine(")")
        sb.appendLine()
        sb.appendLine("/** Cores estendidas do tema claro. */")
        sb.appendLine("val MoonglishLightExtendedColors: MoonglishExtendedColors =")
        appendExtended(sb, tokens.light)
        sb.appendLine()
        sb.appendLine("/** Cores estendidas do tema escuro. */")
        sb.appendLine("val MoonglishDarkExtendedColors: MoonglishExtendedColors =")
        appendExtended(sb, tokens.dark)
        return sb.toString()
    }

    fun dimensionsKotlin(
        packageName: String,
        tokens: DesignTokenSet,
    ): String {
        val sb = StringBuilder(HEADER)
        sb.appendLine("package $packageName")
        sb.appendLine()
        sb.appendLine("import androidx.compose.foundation.shape.CircleShape")
        sb.appendLine("import androidx.compose.foundation.shape.RoundedCornerShape")
        sb.appendLine("import androidx.compose.material3.Shapes")
        sb.appendLine("import androidx.compose.ui.graphics.Shape")
        sb.appendLine("import androidx.compose.ui.unit.Dp")
        sb.appendLine("import androidx.compose.ui.unit.dp")
        sb.appendLine()
        sb.appendLine("/** Espaçamentos (token space.*). 1 px do token vale 1 dp. */")
        sb.appendLine("object MoonglishSpacing {")
        tokens.spacing.forEach { (name, value) -> sb.appendLine("    val ${camel(name)}: Dp = ${dp(value)}") }
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("/** Raios de canto (token radius.*). */")
        sb.appendLine("object MoonglishRadius {")
        tokens.radius.forEach { (name, value) -> sb.appendLine("    val ${camel(name)}: Dp = ${dp(value)}") }
        tokens.radiusShapes.forEach { (name, shape) ->
            if (shape != "CircleShape") throw DesignTokenException("radius.$name: forma Android $shape não suportada")
            sb.appendLine("    val ${camel(name)}: Shape = CircleShape")
        }
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("/** Formas do Material 3 a partir dos raios: extraSmall e small = sm, medium = md, large e extraLarge = lg. */")
        sb.appendLine("val MoonglishShapes: Shapes =")
        sb.appendLine("    Shapes(")
        M3_SHAPE_SLOTS.forEach { (slot, radius) ->
            if (radius !in tokens.radius) throw DesignTokenException("radius.$radius ausente para Shapes.$slot")
            sb.appendLine("        $slot = RoundedCornerShape(MoonglishRadius.${camel(radius)}),")
        }
        sb.appendLine("    )")
        sb.appendLine()
        sb.appendLine("/** Tamanhos (token size.*). touchMin é o alvo mínimo de toque. */")
        sb.appendLine("object MoonglishSize {")
        tokens.size.forEach { (name, value) -> sb.appendLine("    val ${camel(name)}: Dp = ${dp(value)}") }
        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("/** Durações de movimento em milissegundos (token motion.duration.*). */")
        sb.appendLine("object MoonglishMotion {")
        tokens.durationsMillis.forEach { (name, value) ->
            sb.appendLine("    const val ${constant(name)}_MILLIS: Int = $value")
        }
        sb.appendLine("}")
        return sb.toString()
    }

    fun typographyKotlin(
        packageName: String,
        tokens: DesignTokenSet,
    ): String {
        val sb = StringBuilder(HEADER)
        sb.appendLine("package $packageName")
        sb.appendLine()
        sb.appendLine("import androidx.compose.material3.MaterialTheme")
        sb.appendLine("import androidx.compose.material3.Typography")
        sb.appendLine("import androidx.compose.runtime.Composable")
        sb.appendLine("import androidx.compose.runtime.ReadOnlyComposable")
        sb.appendLine("import androidx.compose.ui.text.TextStyle")
        sb.appendLine()
        sb.appendLine("/** Escala tipográfica padrão do Material 3 (em sp, acompanha a fonte do sistema). Sem tamanho fixo. */")
        sb.appendLine("val MoonglishM3Typography: Typography = Typography()")
        sb.appendLine()
        sb.appendLine("/** Papéis de tipografia do Moonglish (token typography.*) mapeados para a escala M3. */")
        sb.appendLine("object MoonglishTypography {")
        tokens.typography.forEach { (role, style) ->
            if (style !in M3_TEXT_STYLES) throw DesignTokenException("typography.$role: estilo M3 desconhecido $style")
            sb.appendLine("    val ${camel(role)}: TextStyle")
            sb.appendLine("        @Composable @ReadOnlyComposable")
            sb.appendLine("        get() = MaterialTheme.typography.$style")
        }
        sb.appendLine("}")
        return sb.toString()
    }

    /**
     * Recursos de cor para o que o Compose não alcança (splash do sistema, fundo da janela, ícone).
     * [themedRoles] entram em `values` (claro) e `values-night` (escuro); [coreColors] só em `values`.
     */
    fun colorResourcesXml(
        tokens: DesignTokenSet,
        dark: Boolean,
        themedRoles: List<String>,
        coreColors: List<String>,
    ): String {
        val roles = if (dark) tokens.dark else tokens.light
        val sb = StringBuilder()
        sb.appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        sb.appendLine("<!-- Arquivo gerado por ./gradlew :app:generateDesignTokens. Não edite à mão. -->")
        sb.appendLine("<resources>")
        themedRoles.forEach { role ->
            val color = roles[role] ?: throw DesignTokenException("Papel de cor $role não existe nos tokens")
            sb.appendLine("    <color name=\"moonglish_${snake(role)}\">#${color.hex}</color>")
        }
        if (!dark) {
            coreColors.forEach { path ->
                val color = tokens.coreColors[path] ?: throw DesignTokenException("Cor $path não existe no núcleo")
                sb.appendLine("    <color name=\"moonglish_${snake(path.removePrefix("color."))}\">#${color.hex}</color>")
            }
        }
        sb.appendLine("</resources>")
        return sb.toString()
    }

    private fun appendScheme(
        sb: StringBuilder,
        factory: String,
        roles: Map<String, ArgbColor>,
    ) {
        sb.appendLine("    $factory(")
        COLOR_SCHEME_SLOTS.forEach { (slot, role) ->
            sb.appendLine("        $slot = Color(0x${roles.getValue(role).hex}), // $role")
        }
        sb.appendLine("    )")
    }

    private fun appendExtended(
        sb: StringBuilder,
        roles: Map<String, ArgbColor>,
    ) {
        sb.appendLine("    MoonglishExtendedColors(")
        EXTENDED_ROLES.forEach { role ->
            sb.appendLine("        ${camel(role)} = Color(0x${roles.getValue(role).hex}),")
        }
        sb.appendLine("    )")
    }

    private fun dp(value: Double): String =
        if (value == Math.floor(value)) "${value.toLong()}.dp" else "$value.dp"

    private fun words(name: String): List<String> = name.split('-', '_', '.').filter { it.isNotEmpty() }

    internal fun camel(name: String): String =
        words(name).mapIndexed { i, w -> if (i == 0) w.lowercase(Locale.ROOT) else w.replaceFirstChar { it.uppercase(Locale.ROOT) } }.joinToString("")

    internal fun constant(name: String): String = words(name).joinToString("_") { it.uppercase(Locale.ROOT) }

    internal fun snake(name: String): String = words(name).joinToString("_") { it.lowercase(Locale.ROOT) }
}
