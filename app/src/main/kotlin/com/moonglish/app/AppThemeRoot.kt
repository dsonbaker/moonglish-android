package com.moonglish.app

import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.designsystem.theme.MoonglishAppTheme

/**
 * A raiz do tema (spec tema-do-app): [theme] é a escolha da Conta. "Claro" e "Escuro" não olham o celular; "Igual ao
 * celular" segue o tema dele e acompanha quando ele muda. Trocar o [theme] redesenha na hora, na mesma composição: a
 * Activity não é recriada e nada do estado se perde (a [MainActivity] trata `uiMode` sozinha, no manifesto).
 *
 * O fundo da janela acompanha o `surface` do tema do app: o do tema XML foi decidido na criação da Activity e, sem
 * recriá-la, ficaria no tema de antes por trás do conteúdo.
 */
@Composable
internal fun AppThemeRoot(
    theme: AppTheme,
    content: @Composable () -> Unit,
) {
    MoonglishAppTheme(darkTheme = theme.isDark(systemDark = isSystemInDarkTheme())) {
        val window = LocalActivity.current?.window
        val surface = MaterialTheme.colorScheme.surface.toArgb()
        SideEffect { window?.setBackgroundDrawable(ColorDrawable(surface)) }
        content()
    }
}
