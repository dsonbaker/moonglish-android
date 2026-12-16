package com.moonglish.app

import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.PhoneTheme
import com.moonglish.app.designsystem.theme.MoonglishAppTheme

/**
 * A raiz do tema (spec tema-do-app): [theme] é a escolha da Conta. "Claro" e "Escuro" não olham o celular; "Igual ao
 * celular" segue o tema dele e acompanha quando ele muda. Trocar o [theme] redesenha na hora, na mesma composição: a
 * Activity não é recriada e nada do estado se perde (a [MainActivity] trata `uiMode` sozinha, no manifesto).
 *
 * O fundo da janela acompanha o `surface` do tema do app: o do tema XML foi decidido na criação da Activity e, sem
 * recriá-la, ficaria no tema de antes por trás do conteúdo.
 *
 * A raiz também sabe o tema do celular ([PhoneTheme]), para a prévia do widget (O7). Com "Claro" ou "Escuro" no
 * Android 12+, a troca do celular não chega como configuração (a do app fica na escolha): ele é lido de novo quando o
 * app volta para a frente e quando a janela volta ao foco (o painel rápido fechado, uma folha aberta).
 */
@Composable
internal fun AppThemeRoot(
    theme: AppTheme,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val phoneTheme = remember(context) { PhoneTheme(context) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    val phoneDark = remember(theme, systemDark, lifecycle, focused) { phoneTheme.isDark(theme, configDark = systemDark) }
    MoonglishAppTheme(darkTheme = theme.isDark(systemDark = systemDark), phoneDark = phoneDark) {
        val window = LocalActivity.current?.window
        val surface = MaterialTheme.colorScheme.surface.toArgb()
        SideEffect { window?.setBackgroundDrawable(ColorDrawable(surface)) }
        content()
    }
}
