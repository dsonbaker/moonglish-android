package com.moonglish.app.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier

/**
 * Uma coluna que, quando [reveal] passa a verdadeiro, rola a tela até ela ficar inteira à vista (ajustes-do-galaxy A5):
 * a faixa de erro no fim de um formulário com o botão "Tentar de novo" logo abaixo dela. Sem isto, a faixa aparecia
 * fora da tela, abaixo da dobra, e o aluno precisava rolar para ver o que aconteceu e tentar de novo.
 */
@Composable
internal fun BringIntoViewColumn(
    reveal: Boolean,
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(reveal) {
        if (reveal) {
            // Um quadro depois de a faixa entrar, para rolar com ela já medida.
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    Column(
        modifier = modifier.bringIntoViewRequester(requester),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}
