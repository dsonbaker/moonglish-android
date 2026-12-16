package com.moonglish.app.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishM3Typography
import com.moonglish.app.designsystem.generated.MoonglishShapes

private val LocalMoonglishExtendedColors = staticCompositionLocalOf { MoonglishLightExtendedColors }

/** O tema escolhido no [MoonglishTheme]: escuro ou claro. */
private val LocalMoonglishDarkTheme = staticCompositionLocalOf { false }

/**
 * Esquema de cores do app. Sempre o gerado dos tokens: a cor dinâmica do Android 12+ fica
 * desligada (decisão T2, mantida na DD-0003), porque acerto, erro e destaque da redução têm sentido
 * fixo e o vermelho é a marca.
 */
fun moonglishColorScheme(darkTheme: Boolean): ColorScheme = if (darkTheme) MoonglishDarkColorScheme else MoonglishLightColorScheme

fun moonglishExtendedColors(darkTheme: Boolean): MoonglishExtendedColors =
    if (darkTheme) MoonglishDarkExtendedColors else MoonglishLightExtendedColors

/** Tema do Moonglish: Material 3 com cores, formas e tipografia gerados de `design/tokens` do hub. */
@Composable
fun MoonglishTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalMoonglishExtendedColors provides moonglishExtendedColors(darkTheme),
        LocalMoonglishDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = moonglishColorScheme(darkTheme),
            typography = MoonglishM3Typography,
            shapes = MoonglishShapes,
            content = content,
        )
    }
}

/**
 * Acesso aos papéis de cor fora do Material 3: marca (`brand`, `onBrand`), base do botão principal
 * (`primaryEdge`), apoio (`listen`, `reward`, `premium` e os `on-` deles), acerto, destaque da
 * redução e mídia. Uso: `MoonglishTheme.extendedColors.brand`. A regra de cada papel está na
 * DD-0003 do hub (por exemplo, `brand` não é cor de texto pequeno nem de erro).
 */
object MoonglishTheme {
    val extendedColors: MoonglishExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMoonglishExtendedColors.current

    /**
     * O tema atual é o escuro: o `darkTheme` do [MoonglishTheme] mais próximo (a barra de abas, por exemplo, é sempre
     * escura). Para o componente que muda de forma no escuro, como o contorno do cartão sobre o feed.
     */
    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalMoonglishDarkTheme.current
}
