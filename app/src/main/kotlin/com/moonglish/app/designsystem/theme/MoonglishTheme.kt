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
 * O tema do app (a escolha "Tema" da Conta, spec tema-do-app), decidido uma vez na raiz ([MoonglishAppTheme]). Fica o
 * mesmo dentro das partes sempre escuras (Hoje), para as folhas e painéis delas voltarem ao tema do app. `null` fora da
 * raiz (previews e testes de tela): o tema do celular.
 */
private val LocalMoonglishAppDarkTheme = staticCompositionLocalOf<Boolean?> { null }

/**
 * O tema do celular, decidido na raiz ([MoonglishAppTheme]) mesmo quando a escolha da Conta sobrescreve a configuração
 * do app. `null` fora da raiz (previews e testes de tela): o tema da configuração.
 */
private val LocalMoonglishPhoneDarkTheme = staticCompositionLocalOf<Boolean?> { null }

/**
 * Esquema de cores do app. Sempre o gerado dos tokens: a cor dinâmica do Android 12+ fica
 * desligada (decisão T2, mantida na DD-0003), porque acerto, erro e destaque da redução têm sentido
 * fixo e o vermelho é a marca.
 */
fun moonglishColorScheme(darkTheme: Boolean): ColorScheme = if (darkTheme) MoonglishDarkColorScheme else MoonglishLightColorScheme

fun moonglishExtendedColors(darkTheme: Boolean): MoonglishExtendedColors =
    if (darkTheme) MoonglishDarkExtendedColors else MoonglishLightExtendedColors

/**
 * Tema do Moonglish: Material 3 com cores, formas e tipografia gerados de `design/tokens` do hub. Sem [darkTheme], segue
 * o tema do app ([MoonglishTheme.isAppDark]).
 */
@Composable
fun MoonglishTheme(
    darkTheme: Boolean = MoonglishTheme.isAppDark,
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
 * A raiz do app: o tema do app ([darkTheme], já decidido pela escolha da Conta) vale para tudo o que está dentro, e
 * trocá-lo redesenha na hora, sem recriar a Activity nem perder estado. [phoneDark] é o tema do celular, para o pouco
 * que segue o celular dentro do app ([MoonglishTheme.isPhoneDark]).
 */
@Composable
fun MoonglishAppTheme(
    darkTheme: Boolean,
    phoneDark: Boolean,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalMoonglishAppDarkTheme provides darkTheme,
        LocalMoonglishPhoneDarkTheme provides phoneDark,
    ) {
        MoonglishTheme(darkTheme = darkTheme, content = content)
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

    /**
     * O tema do app é o escuro: a escolha da Conta ([MoonglishAppTheme]), mesmo dentro de uma parte sempre escura, ou o
     * tema do celular fora da raiz. Para voltar ao tema do app dentro de Hoje (folhas, painéis) e para os ícones das
     * barras do sistema. Use no lugar de `isSystemInDarkTheme()`, que não sabe da escolha.
     */
    val isAppDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalMoonglishAppDarkTheme.current ?: isSystemInDarkTheme()

    /**
     * O celular está no escuro, qualquer que seja a escolha da Conta. Só para o que mostra algo do jeito que o celular
     * vai desenhar fora do app, como a prévia do widget na S-42 (spec tema-do-app, O7); o resto segue [isAppDark].
     */
    val isPhoneDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalMoonglishPhoneDarkTheme.current ?: isSystemInDarkTheme()
}
