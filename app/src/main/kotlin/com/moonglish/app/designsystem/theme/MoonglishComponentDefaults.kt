package com.moonglish.app.designsystem.theme

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration

/**
 * Cores dos componentes do Material 3 que, no padrão, escrevem texto em `primary`.
 *
 * DD-0003 (hub), itens 3 e 6: `primary` como texto só passa 4,5:1 sobre `surface` do tema claro
 * (4,97:1). Sobre `surface-container` do claro dá 4,46:1 e, no escuro, 3,74:1 sobre `surface` e
 * 3,34:1 sobre `surface-container`. Por isso o botão de texto e o rótulo do campo com foco escrevem
 * em `on-surface`, e o link soma o sublinhado ([LinkDecoration]), para não depender só da cor
 * (WCAG 1.4.1). O único `OutlinedButton` do app (S-09) já escreve em `on-media`. `primary` continua
 * no que é componente: borda e cursor do campo com foco, trilho do interruptor, marcador da opção.
 */
object MoonglishComponentDefaults {
    /** Sublinhado do link de texto (Política de privacidade na Conta e na S-40), em `on-surface`. */
    val LinkDecoration: TextDecoration = TextDecoration.Underline

    /**
     * `TextButton` com o texto em [contentColor], `on-surface` por padrão. Dentro de uma faixa
     * colorida, passe a cor do texto da faixa (por exemplo `LocalContentColor.current`).
     */
    @Composable
    fun textButtonColors(contentColor: Color = MaterialTheme.colorScheme.onSurface): ButtonColors =
        ButtonDefaults.textButtonColors(contentColor = contentColor)

    /** `OutlinedTextField` com o rótulo em `on-surface` quando tem foco; borda e cursor seguem em `primary`. */
    @Composable
    fun outlinedTextFieldColors(): TextFieldColors =
        OutlinedTextFieldDefaults.colors(focusedLabelColor = MaterialTheme.colorScheme.onSurface)
}
