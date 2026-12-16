package com.moonglish.app.feature.account

import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.moonglish.app.designsystem.component.MoonglishSheetDefaults
import kotlinx.coroutines.launch

/**
 * A folha de escolha da Conta (a Meta diária e "Escolha seu avatar", conta/estados.md, seção 5.5): modal, aberta
 * inteira, em `surface-container`, com a alça de arrastar. O [content] recebe `close`, que fecha a folha depois de uma
 * escolha. Fechar sem escolher (arrastar, tocar fora, voltar) e fechar depois de escolher chamam [onDismiss] só quando a
 * folha some de fato: se o aluno a puxa de volta no meio do fechamento, ela fica aberta e nada muda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChoiceSheet(
    tag: String,
    onDismiss: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    ChoiceSheet(
        tag = tag,
        onDismiss = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        content = content,
    )
}

/** A [ChoiceSheet] com o [sheetState] de fora, para o teste puxar a folha de volta no meio do fechamento. */
@ExperimentalMaterial3Api
@Composable
internal fun ChoiceSheet(
    tag: String,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { cancelled ->
            // Um fechamento cancelado (o aluno puxou a folha de volta) não fecha: no momento do cancelamento, o
            // `isVisible` ainda lê o destino antigo (escondida). Se depois o arrasto a esconder, o próprio
            // ModalBottomSheet chama o `onDismissRequest`.
            if (cancelled == null && !sheetState.isVisible) onDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        // O conteúdo fica acima da barra de navegação do sistema, como em toda folha do app (A3).
        contentWindowInsets = { MoonglishSheetDefaults.contentWindowInsets },
        // A folha abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(tag),
    ) {
        content(close)
    }
}
