package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.designsystem.component.MoonglishSheetDefaults
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.launch

/**
 * Ordem do leitor de tela no sheet: o grupo do conteúdo (título, campos e "Fechar") vem antes da alça,
 * que é irmã dele no sheet e fica com o índice padrão (0), como na S-40 (18.8).
 */
private const val CREDITS_CONTENT_TRAVERSAL_INDEX = -1f

/**
 * "Créditos do trecho" (P41c, estados.md 2.11 seção 10): sheet aberto a partir de "Mais opções", com
 * obra, origem e o crédito da licença inteiro (`Credit.attribution`). Segue o tema do app, como
 * os outros sheets: fundo `surface-container`, textos em `on-surface` e rótulos em
 * `on-surface-variant`.
 *
 * - Abre expandido (`skipPartiallyExpanded`); com fonte grande, o conteúdo rola e "Fechar" fica à
 *   vista no rodapé.
 * - "Fechar", arrastar para baixo, tocar fora e o voltar do sistema (preditivo) chamam [onDismiss].
 *   Não há Tentativa nem evento: o sheet só mostra texto que já veio com o detalhe da lição.
 * - Leitor de tela: o sheet é anunciado pelo título (`paneTitle`), que é cabeçalho e recebe o foco
 *   ao abrir; cada campo é um elemento só, rótulo e texto juntos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LessonCreditsSheet(
    credit: Credit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            // O conteúdo fica acima da barra de navegação do sistema, como em toda folha do app (A3).
            contentWindowInsets = { MoonglishSheetDefaults.contentWindowInsets },
            // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
            modifier =
                Modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag(LessonTestTags.CREDITS_SHEET),
        ) {
            LessonCreditsContent(
                credit = credit,
                onClose = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
            )
        }
    }
}

/** Conteúdo de "Créditos do trecho" sem o sheet, para prévia. */
@Composable
internal fun LessonCreditsContent(
    credit: Credit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.lesson_credits_title)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                    traversalIndex = CREDITS_CONTENT_TRAVERSAL_INDEX
                },
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            Text(
                text = title,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics { heading() }
                        .testTag(LessonTestTags.CREDITS_TITLE),
            )
            CreditField(R.string.lesson_credits_work, credit.workTitle, LessonTestTags.CREDITS_WORK)
            CreditField(R.string.lesson_credits_origin, credit.origin, LessonTestTags.CREDITS_ORIGIN)
            credit.attribution?.let { CreditField(R.string.lesson_credits_license, it, LessonTestTags.CREDITS_LICENSE) }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
            contentAlignment = Alignment.CenterEnd,
        ) {
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onClose,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(LessonTestTags.CREDITS_CLOSE),
            ) { Text(text = stringResource(R.string.lesson_credits_close), style = MoonglishTypography.label) }
        }
    }
}

/** Um campo do sheet: rótulo e texto inteiro, sem reticências, lidos juntos ("Origem: 0:27"). */
@Composable
private fun CreditField(
    @StringRes labelRes: Int,
    value: String,
    testTag: String,
) {
    val label = stringResource(labelRes)
    val description = stringResource(R.string.lesson_credits_field_a11y, label, value)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                // A tag fica dentro: o que vem depois de clearAndSetSemantics sai da árvore.
                .clearAndSetSemantics {
                    contentDescription = description
                    this.testTag = testTag
                },
    ) {
        Text(text = label, style = MoonglishTypography.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Preview(name = "Créditos do trecho, claro", showBackground = true)
@Preview(name = "Créditos do trecho, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Créditos do trecho, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun LessonCreditsContentPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            LessonCreditsContent(
                credit =
                    Credit(
                        workTitle = "Curta de exemplo 3",
                        origin = "cena 1, 0:42",
                        attribution = "Curta de exemplo 3, Autora de exemplo, licença CC BY 4.0, trecho cortado e reenquadrado",
                    ),
                onClose = {},
            )
        }
    }
}
