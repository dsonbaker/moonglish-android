package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.BringIntoViewColumn
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.about.DestinationScaffold

/** Tags estáveis da S-27. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object DeleteAccountTestTags {
    const val SCREEN = "delete_account_screen"
    const val BACK = "delete_account_back"
    const val ITEMS = "delete_account_items"
    const val BUTTON = "delete_account_button"
    const val ERROR = "delete_account_error"
    const val DIALOG = "delete_account_dialog"
    const val CONFIRM = "delete_account_confirm"
    const val CANCEL = "delete_account_cancel"
}

/** O que a exclusão apaga, na ordem da tela (textos.md, S-27). */
private val deletedItems: List<Int> =
    listOf(
        R.string.delete_item_progress,
        R.string.delete_item_answers,
        R.string.delete_item_support,
        R.string.delete_item_device,
        R.string.delete_item_analytics,
    )

/** O marcador de cada item da lista: um ponto decorativo (fora do leitor de tela, que lê a lista como lista). */
private val BulletSize: Dp = MoonglishSpacing.xs * 3 / 2

/**
 * S-27 Excluir conta e dados (telas-da-loja/estados.md, seção 9; textos.md; spec H1 e seção 8). Sem Lumi e sem nada que
 * tente convencer o aluno a ficar: o que é apagado, que é imediato e sem volta, o recomeço do zero e os reportes sem
 * vínculo, e o botão no fim do texto. O botão abre a confirmação (P1); com o erro, ele vira "Tentar de novo".
 *
 * - Excluindo ([DeleteAccountUiState.busy]): botão travado com o indicador e "Excluindo", anunciado como mensagem de
 *   status; o voltar da barra fica travado (o do sistema, quem chama trava).
 * - Erro e sem internet: a faixa acima do botão, anunciada como alerta, diz que nada foi apagado; a tela rola até a
 *   faixa e o botão ficarem inteiros à vista, acima da barra de abas (ajustes-do-galaxy A5).
 * - Fonte grande: o texto rola e o botão vem no fim dele, sem nada fixo cobrindo o texto.
 */
@Composable
fun DeleteAccountScreen(
    state: DeleteAccountUiState,
    onBack: () -> Unit,
    onDeleteClick: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DestinationScaffold(
        title = stringResource(R.string.delete_title),
        backLabel = stringResource(R.string.delete_back_a11y),
        onBack = onBack,
        screenTag = DeleteAccountTestTags.SCREEN,
        backTag = DeleteAccountTestTags.BACK,
        backEnabled = !state.busy,
        modifier = modifier,
    ) {
        BodyText(R.string.delete_intro)
        DeletedItemsList()
        BodyText(R.string.delete_immediate, emphasis = true)
        BodyText(R.string.delete_restart)
        BodyText(R.string.delete_reports)
        Spacer(Modifier.height(MoonglishSpacing.sm))
        // Com a faixa de erro, a tela rola até ela e o "Tentar de novo" ficarem inteiros à vista (A5).
        BringIntoViewColumn(reveal = state.failed, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            if (state.failed) DeleteErrorBanner(offline = state.step == DeleteAccountStep.OFFLINE)
            val deletingA11y = stringResource(R.string.delete_deleting_a11y)
            MoonglishPrimaryButton(
                text = stringResource(if (state.failed) R.string.common_retry else R.string.delete_button),
                onClick = onDeleteClick,
                loading = state.busy,
                loadingText = stringResource(R.string.delete_deleting),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(DeleteAccountTestTags.BUTTON)
                        .semantics { if (state.busy) contentDescription = deletingA11y },
            )
        }
    }
    if (state.confirming) {
        DeleteConfirmDialog(onConfirm = onConfirm, onCancel = onCancel)
    }
}

@Composable
private fun BodyText(
    @StringRes text: Int,
    emphasis: Boolean = false,
) {
    val style = MoonglishTypography.body
    Text(
        text = stringResource(text),
        // "A exclusão é imediata e não tem volta" em peso 500: o destaque é do texto, que também diz isso em palavras.
        style = if (emphasis) style.copy(fontWeight = FontWeight.Medium) else style,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** A lista do que é apagado, lida pelo TalkBack como lista de 5 itens, cada item um foco só. */
@Composable
private fun DeletedItemsList() {
    val style = MoonglishTypography.body
    val lineHeight = with(LocalDensity.current) { (if (style.lineHeight.isSpecified) style.lineHeight else style.fontSize).toDp() }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(DeleteAccountTestTags.ITEMS)
                .semantics { collectionInfo = CollectionInfo(rowCount = deletedItems.size, columnCount = 1) },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        deletedItems.forEachIndexed { index, item ->
            Row(
                modifier =
                    Modifier.semantics(mergeDescendants = true) {
                        collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                    },
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                // O ponto no meio da primeira linha do item, que pode quebrar em várias com fonte grande.
                Box(
                    Modifier
                        .padding(start = MoonglishSpacing.xs, top = (lineHeight - BulletSize) / 2)
                        .size(BulletSize)
                        .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                )
                Text(text = stringResource(item), style = style, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** A faixa de erro acima do botão (`error-container`, símbolo `aviso` ou `sem-internet`), anunciada como alerta. */
@Composable
private fun DeleteErrorBanner(offline: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = MoonglishCardShape,
        modifier = Modifier.fillMaxWidth().testTag(DeleteAccountTestTags.ERROR),
    ) {
        Row(
            modifier =
                Modifier
                    .padding(MoonglishSpacing.md)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Icon(
                painter = painterResource(if (offline) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso),
                contentDescription = null,
                tint = colors.onErrorContainer,
            )
            Text(
                text = stringResource(if (offline) R.string.delete_offline else R.string.delete_error),
                style = MoonglishTypography.body,
                color = colors.onErrorContainer,
            )
        }
    }
}

/**
 * "Excluir conta e dados agora?" (P1 A): o foco vai para o título; depois o texto, "Cancelar" e "Excluir". "Excluir" é
 * botão cheio em `primary` (o `primary` como texto não passa no contraste sobre o diálogo) e "Cancelar" é `TextButton`
 * em `on-surface`. Voltar e tocar fora fecham sem excluir.
 */
@Composable
private fun DeleteConfirmDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val title = stringResource(R.string.delete_confirm_title)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(text = title, modifier = Modifier.semantics { heading() }) },
        text = { Text(text = stringResource(R.string.delete_confirm_body), style = MoonglishTypography.body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(DeleteAccountTestTags.CONFIRM),
            ) {
                Text(text = stringResource(R.string.delete_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(DeleteAccountTestTags.CANCEL),
            ) {
                Text(text = stringResource(R.string.delete_confirm_cancel))
            }
        },
        // O diálogo abre numa janela própria e não herda o `testTagsAsResourceId` da casca (MoonglishApp): sem isto, as
        // tags delete_account_* do diálogo não viram resource-id para o Maestro (como no ConsentSheet).
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(DeleteAccountTestTags.DIALOG)
                .semantics { paneTitle = title },
    )
}

@Preview(name = "Excluir conta, claro", showBackground = true)
@Preview(name = "Excluir conta, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Excluir conta, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun DeleteAccountScreenPreview() {
    MoonglishTheme {
        Surface { DeleteAccountScreen(DeleteAccountUiState(), onBack = {}, onDeleteClick = {}, onConfirm = {}, onCancel = {}) }
    }
}

@Preview(name = "Excluir conta, confirmação", showBackground = true)
@Composable
private fun DeleteAccountConfirmPreview() {
    MoonglishTheme {
        Surface {
            DeleteAccountScreen(DeleteAccountUiState(confirming = true), onBack = {}, onDeleteClick = {}, onConfirm = {}, onCancel = {})
        }
    }
}

@Preview(name = "Excluir conta, excluindo", showBackground = true)
@Composable
private fun DeleteAccountDeletingPreview() {
    DeleteAccountStepPreview(DeleteAccountStep.DELETING)
}

@Preview(name = "Excluir conta, erro do servidor", showBackground = true)
@Preview(name = "Excluir conta, erro do servidor, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DeleteAccountErrorPreview() {
    DeleteAccountStepPreview(DeleteAccountStep.ERROR)
}

@Preview(name = "Excluir conta, sem internet", showBackground = true)
@Preview(name = "Excluir conta, sem internet, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DeleteAccountOfflinePreview() {
    DeleteAccountStepPreview(DeleteAccountStep.OFFLINE)
}

@Composable
private fun DeleteAccountStepPreview(step: DeleteAccountStep) {
    MoonglishTheme {
        Surface {
            DeleteAccountScreen(DeleteAccountUiState(step = step), onBack = {}, onDeleteClick = {}, onConfirm = {}, onCancel = {})
        }
    }
}
