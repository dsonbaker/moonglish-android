package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.reports.CONTENT_REPORT_TEXT_MAX_LENGTH
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ContentReportForm
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.feature.lesson.ReportStatus
import kotlinx.coroutines.launch

/** Tags estáveis da S-12. Com `testTagsAsResourceId`, viram resource-id. */
object ReportTestTags {
    const val SHEET = "report_sheet"
    const val TITLE = "report_title"
    const val CANCEL = "report_cancel"
    const val CATEGORIES = "report_categories"
    const val QUESTION = "report_question"
    const val DETAILS = "report_details"
    const val ERROR = "report_error"
    const val SEND = "report_send"
    const val SENDING_INDICATOR = "report_sending_indicator"
    const val SENT_SNACKBAR = "report_sent_snackbar"

    fun category(category: ContentReportCategory): String = "report_category_${category.apiValue}"
}

/** Ordem do leitor de tela no sheet: o conteúdo antes da alça, como em "Créditos do trecho". */
private const val REPORT_CONTENT_TRAVERSAL_INDEX = -1f

/** Linhas visíveis do campo "Conte mais" antes de rolar. */
private const val DETAILS_MIN_LINES = 3
private const val DETAILS_MAX_LINES = 6

/** O texto de cada categoria, na ordem da S-12. */
@StringRes
internal fun ContentReportCategory.labelRes(): Int =
    when (this) {
        ContentReportCategory.TRANSCRIPT -> R.string.report_category_transcript
        ContentReportCategory.MEDIA -> R.string.report_category_media
        ContentReportCategory.EXPLANATION -> R.string.report_category_explanation
        ContentReportCategory.ANSWER_EVALUATION -> R.string.report_category_evaluation
        ContentReportCategory.OTHER -> R.string.report_category_other
    }

/**
 * "Reportar problema" (S-12, estados.md seção 13): `ModalBottomSheet` aberto pelo menu "Mais opções" ou
 * pelo link da S-10, com o trecho pausado e o feed travado enquanto está aberto. Abre expandido, segue o
 * tema do sistema (fundo `surface-container`) e sobe com o teclado (`imePadding`).
 *
 * - "Cancelar", arrastar para baixo, tocar fora e o voltar do sistema fecham sem enviar
 *   ([LessonActions.onCloseReport]).
 * - Enviando: botão com indicador e "Enviando", campos desativados; o sheet não fecha (nem por arraste,
 *   toque fora ou voltar).
 * - Erro ou sem rede: a mensagem acima do botão, com ícone, anunciada como alerta e com o foco;
 *   categoria e texto continuam e o botão vira "Tentar de novo".
 * - Enviado: o sheet desce e a página mostra "Reporte enviado. Obrigado por avisar." no Snackbar.
 *
 * O texto do campo fica só aqui (salvo na recriação da Activity) e vai ao controlador no envio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportProblemSheet(
    form: ContentReportForm,
    actions: LessonActions,
) {
    val latestActions by rememberUpdatedState(actions)
    val sending by rememberUpdatedState(form.sending)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            // Durante o envio, o arraste não fecha o sheet.
            confirmValueChange = { value -> value != SheetValue.Hidden || !sending },
        )
    val scope = rememberCoroutineScope()
    val details = rememberSaveable(form.openCount, saver = TextFieldState.Saver) { TextFieldState() }
    LaunchedEffect(form.status) {
        // Enviado: o sheet desce e só então sai do estado (a confirmação vem depois dele).
        if (form.status == ReportStatus.Sent) {
            sheetState.hide()
            latestActions.onCloseReport()
        }
    }
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        ModalBottomSheet(
            onDismissRequest = { if (!sending) latestActions.onCloseReport() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            properties =
                ModalBottomSheetProperties(
                    shouldDismissOnBackPress = !form.sending,
                    shouldDismissOnClickOutside = !form.sending,
                ),
            // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
            modifier =
                Modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag(ReportTestTags.SHEET),
        ) {
            ReportProblemContent(
                form = form,
                details = details,
                onCancel = {
                    if (!sending) scope.launch { sheetState.hide() }.invokeOnCompletion { latestActions.onCloseReport() }
                },
                onSelectCategory = { latestActions.onSelectReportCategory(it) },
                onSend = { latestActions.onSendReport(details.text.toString()) },
            )
        }
    }
}

/** Conteúdo da S-12 sem o sheet, para prévia. */
@Composable
internal fun ReportProblemContent(
    form: ContentReportForm,
    details: TextFieldState,
    onCancel: () -> Unit,
    onSelectCategory: (ContentReportCategory) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.report_title)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    val enabled = !form.sending && form.status != ReportStatus.Sent
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .imePadding()
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                    traversalIndex = REPORT_CONTENT_TRAVERSAL_INDEX
                },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onCancel,
                enabled = enabled,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(ReportTestTags.CANCEL),
            ) { Text(text = stringResource(R.string.report_cancel), style = MoonglishTypography.label) }
            Text(
                text = title,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics { heading() }
                        .testTag(ReportTestTags.TITLE),
            )
        }
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            CategoryGroup(selected = form.category, enabled = enabled, onSelect = onSelectCategory)
            OutlinedTextField(
                colors = MoonglishComponentDefaults.outlinedTextFieldColors(),
                state = details,
                enabled = enabled,
                label = { Text(text = stringResource(R.string.report_details_label)) },
                supportingText = { Text(text = stringResource(R.string.report_details_helper)) },
                inputTransformation = InputTransformation.maxLength(CONTENT_REPORT_TEXT_MAX_LENGTH),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = DETAILS_MIN_LINES, maxHeightInLines = DETAILS_MAX_LINES),
                textStyle = MoonglishTypography.body,
                modifier = Modifier.fillMaxWidth().testTag(ReportTestTags.DETAILS),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            (form.status as? ReportStatus.Failed)?.let { failed -> ReportAlert(offline = failed.offline) }
            SendButton(form = form, onSend = onSend)
        }
    }
}

/**
 * "O que está errado?" e as 5 categorias num grupo de seleção única (`selectableGroup`): o rótulo do
 * grupo é a pergunta, lida antes das opções. Cada linha inteira é o alvo de toque, com 48 dp.
 */
@Composable
private fun CategoryGroup(
    selected: ContentReportCategory?,
    enabled: Boolean,
    onSelect: (ContentReportCategory) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().selectableGroup().testTag(ReportTestTags.CATEGORIES)) {
        Text(
            text = stringResource(R.string.report_question),
            style = MoonglishTypography.itemTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .padding(bottom = MoonglishSpacing.xs)
                    .semantics { heading() }
                    .testTag(ReportTestTags.QUESTION),
        )
        ContentReportCategory.entries.forEach { category ->
            val isSelected = category == selected
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(category) },
                        ).testTag(ReportTestTags.category(category)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                RadioButton(selected = isSelected, onClick = null, enabled = enabled)
                Text(
                    text = stringResource(category.labelRes()),
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * Erro ou sem rede, acima do botão: ícone e o texto que diz que o texto continua, anunciado como alerta
 * e com o foco, para o leitor de tela ler na hora.
 */
@Composable
private fun ReportAlert(offline: Boolean) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocusAfterFrame() }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MoonglishShapes.medium)
                .background(colors.errorContainer)
                .focusRequester(focus)
                .focusable()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                .testTag(ReportTestTags.ERROR),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(if (offline) R.drawable.ic_state_offline else R.drawable.ic_state_error),
            contentDescription = null,
            tint = colors.onErrorContainer,
            modifier = Modifier.size(MoonglishSpacing.lg),
        )
        Text(
            text = stringResource(if (offline) R.string.report_offline else R.string.report_error),
            style = MoonglishTypography.supporting,
            color = colors.onErrorContainer,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * "Enviar reporte", ativo depois de escolher a categoria (desativado, o leitor de tela ouve "Escolha uma
 * categoria"); "Enviando" com indicador durante o envio; "Tentar de novo" depois de um erro.
 */
@Composable
private fun SendButton(
    form: ContentReportForm,
    onSend: () -> Unit,
) {
    val chooseCategory = stringResource(R.string.report_send_disabled_a11y)
    val label =
        when (form.status) {
            ReportStatus.Sending -> R.string.report_sending
            is ReportStatus.Failed -> R.string.common_retry
            else -> R.string.report_send
        }
    Button(
        onClick = onSend,
        enabled = form.canSend,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .semantics { if (form.category == null) stateDescription = chooseCategory }
                .testTag(ReportTestTags.SEND),
    ) {
        if (form.sending) {
            CircularProgressIndicator(
                color = LocalContentColor.current,
                modifier =
                    Modifier
                        .padding(end = MoonglishSpacing.sm)
                        .size(MoonglishSpacing.md)
                        // A tag fica dentro: o que vem depois de clearAndSetSemantics sai da árvore.
                        .clearAndSetSemantics { testTag = ReportTestTags.SENDING_INDICATOR },
            )
        }
        Text(text = stringResource(label), style = MoonglishTypography.label)
    }
}

/**
 * Quantas vezes a S-12 fechou, por origem: o foco volta a "Mais opções" ([menu]) ou ao link "Reportar
 * problema" da S-10 ([explanation]).
 */
@Stable
internal class ReportFocusReturns {
    var menu by mutableIntStateOf(0)
    var explanation by mutableIntStateOf(0)
}

/** Acompanha a S-12 aberta ([openSource], nula fechada) e conta cada fechamento pela origem. */
@Composable
internal fun rememberReportFocusReturns(openSource: ReportSource?): ReportFocusReturns {
    val returns = remember { ReportFocusReturns() }
    var lastSource by remember { mutableStateOf<ReportSource?>(null) }
    LaunchedEffect(openSource) {
        val closed = lastSource
        lastSource = openSource
        if (openSource == null && closed != null) {
            when (closed) {
                ReportSource.MENU -> returns.menu++
                ReportSource.EXPLANATION -> returns.explanation++
            }
        }
    }
    return returns
}

/**
 * "Reporte enviado. Obrigado por avisar." num Snackbar do M3 por 4 s (`SnackbarDuration.Short`; o
 * sistema estende com o "Tempo para agir"), lido como mensagem de status (região viva educada do
 * Snackbar). A confirmação é consumida ao aparecer ([LessonActions.onReportConfirmationShown]); ela roda
 * no escopo de quem mostra (a página ou a S-10), para o consumo não cancelar o Snackbar. [tag] separa o
 * host da página do host da S-10.
 */
@Composable
internal fun ReportSentSnackbar(
    pending: Boolean,
    actions: LessonActions,
    modifier: Modifier = Modifier,
    tag: String = ReportTestTags.SENT_SNACKBAR,
) {
    val hostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message = stringResource(R.string.report_sent)
    val latestActions by rememberUpdatedState(actions)
    LaunchedEffect(pending) {
        if (pending) {
            scope.launch { hostState.showSnackbar(message, duration = SnackbarDuration.Short) }
            latestActions.onReportConfirmationShown()
        }
    }
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(MoonglishSpacing.sm).testTag(tag),
    )
}

@Preview(name = "Reportar problema, claro", showBackground = true)
@Preview(name = "Reportar problema, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Reportar problema, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ReportProblemContentPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ReportProblemContent(
                form = ContentReportForm(source = ReportSource.MENU, exerciseId = null),
                details = TextFieldState(),
                onCancel = {},
                onSelectCategory = {},
                onSend = {},
            )
        }
    }
}

@Preview(name = "Reportar problema, erro com texto", showBackground = true)
@Composable
private fun ReportProblemErrorPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ReportProblemContent(
                form =
                    ContentReportForm(
                        source = ReportSource.MENU,
                        exerciseId = null,
                        category = ContentReportCategory.TRANSCRIPT,
                        status = ReportStatus.Failed(offline = false),
                    ),
                details = TextFieldState("A legenda mostra grab, mas eu ouvi get."),
                onCancel = {},
                onSelectCategory = {},
                onSend = {},
            )
        }
    }
}
