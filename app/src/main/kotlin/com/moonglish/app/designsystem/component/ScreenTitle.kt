package com.moonglish.app.designsystem.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.moonglish.app.designsystem.generated.MoonglishTypography

/**
 * Título de tela dentro do conteúdo que rola (componentes-cartao-e-abas, P7): o primeiro item da coluna, no estilo que o
 * título expandido da `LargeTopAppBar` tinha (`typography.screen-title`, que é o `headlineMedium`, em `on-surface`), lido
 * como cabeçalho pelo TalkBack. As margens vêm da coluna: `space.md` acima, abaixo da barra de status, e dos lados, a
 * mesma do conteúdo.
 */
@Composable
internal fun ScreenTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MoonglishTypography.screenTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * O recuo do `Scaffold` sem o topo. Sem barra no topo, o topo do recuo é o inset da barra de status: ele fica fora da
 * rolagem (o conteúdo some sob a barra de status, sem passar por baixo do relógio) e o resto, dentro, como antes.
 */
@Composable
internal fun PaddingValues.withoutTop(): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(layoutDirection),
        end = calculateEndPadding(layoutDirection),
        bottom = calculateBottomPadding(),
    )
}
