package com.moonglish.app.feature.widget

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.account.ChoiceSheet
import com.moonglish.app.feature.today.requestFocusAfterFrame
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState

/** Tags estáveis da folha S-42. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AddWidgetTestTags {
    const val SHEET = "widget_add_sheet"

    /** O conteúdo da escolha: as prévias com os botões. */
    const val CHOOSE = "widget_add_choose"

    /** O passo a passo, quando a launcher não aceita o pedido do sistema. */
    const val STEPS = "widget_add_steps"

    /** A confirmação, depois que o sistema avisa que o widget entrou. */
    const val DONE = "widget_add_done"
    const val DONE_TITLE = "widget_add_done_title"
    const val DONE_CLOSE = "widget_add_done_close"

    /** O apoio da folha, que troca quando já há widget na tela. */
    const val BODY = "widget_add_body"

    /** A linha "Widget na tela inicial" da Conta (S-08). */
    const val ACCOUNT_ROW = "account_widget"

    /** O bloco de [size]: prévia, nome, descrição e, com o pedido, o botão. */
    fun block(size: WidgetSize): String = "widget_add_block_${size.name.lowercase()}"

    /** O botão "Adicionar o pequeno" ou "Adicionar o médio". */
    fun addButton(size: WidgetSize): String = "widget_add_button_${size.name.lowercase()}"
}

/**
 * S-42 Adicionar widget (hub docs/design/adicionar-widget/estados.md): a folha de escolha comum ([ChoiceSheet], aberta
 * inteira, em `surface-container`), aberta pela Conta ou pela sugestão da S-11. Fecha por arrasto, toque fora, voltar
 * ou "Fechar" na confirmação ([onDismiss], quando ela some de fato).
 */
@Composable
fun AddWidgetSheet(
    sheet: AddWidgetSheetState,
    hasWidget: Boolean,
    onAdd: (WidgetSize) -> Unit,
    onDismiss: () -> Unit,
) {
    ChoiceSheet(tag = AddWidgetTestTags.SHEET, onDismiss = onDismiss) { close ->
        AddWidgetSheetContent(sheet = sheet, hasWidget = hasWidget, onAdd = onAdd, onClose = close)
    }
}

/**
 * O conteúdo da S-42, nos três estados: a escolha (as duas prévias, cada uma com o seu botão tonal), o passo a passo
 * (sem o pedido na launcher) e a confirmação (só quando o sistema avisa, [AddWidgetSheetState.added]). A troca para a
 * confirmação esmaece em 200 ms; com "Remover animações", na hora. Rola quando não cabe (fonte grande).
 */
@Composable
internal fun AddWidgetSheetContent(
    sheet: AddWidgetSheetState,
    hasWidget: Boolean,
    onAdd: (WidgetSize) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val pane = stringResource(R.string.widget_add_title)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = MoonglishSpacing.md)
                .padding(bottom = MoonglishSpacing.md)
                .semantics { paneTitle = pane },
    ) {
        AnimatedContent(
            targetState = sheet.added,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))
                }
            },
            label = "widget_add_content",
        ) { added ->
            when {
                added != null -> AddedContent(size = added, preview = sheet.preview, onClose = onClose)
                sheet.pinSupported -> ChooseContent(preview = sheet.preview, hasWidget = hasWidget, onAdd = onAdd)
                else -> StepsContent(preview = sheet.preview)
            }
        }
    }
}

/** A escolha (seção 2): título, apoio e um bloco por tamanho, um embaixo do outro (P1). */
@Composable
private fun ChooseContent(
    preview: WidgetState,
    hasWidget: Boolean,
    onAdd: (WidgetSize) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag(AddWidgetTestTags.CHOOSE)) {
        SheetTitle()
        Text(
            text = stringResource(if (hasWidget) R.string.widget_add_body_has_widget else R.string.widget_add_body),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = MoonglishSpacing.xs).testTag(AddWidgetTestTags.BODY),
        )
        Column(
            modifier = Modifier.padding(top = MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            WidgetSize.entries.forEach { size -> SizeBlock(size = size, preview = preview, onAdd = { onAdd(size) }) }
        }
    }
}

/**
 * O passo a passo (seção 3): o cartão "Como pôr o widget" com o aviso e os 3 passos e, embaixo, "Os tamanhos" com as
 * duas prévias, sem botão, para o aluno reconhecer o desenho na lista de widgets do celular.
 */
@Composable
private fun StepsContent(preview: WidgetState) {
    Column(Modifier.fillMaxWidth().testTag(AddWidgetTestTags.STEPS)) {
        SheetTitle()
        StepsCard(Modifier.padding(top = MoonglishSpacing.md))
        Text(
            text = stringResource(R.string.widget_add_sizes_label),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .padding(top = MoonglishSpacing.md)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                    .semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
            WidgetSize.entries.forEach { size -> SizeBlock(size = size, preview = preview, onAdd = null) }
        }
    }
}

/**
 * A confirmação (seção 4): o Lumi feliz, "O widget está na sua tela inicial" (o foco vai para ele e a troca é
 * anunciada), o apoio do tamanho que entrou, a prévia dele e "Fechar". Sem confete nem som.
 */
@Composable
private fun AddedContent(
    size: WidgetSize,
    preview: WidgetState,
    onClose: () -> Unit,
) {
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    Column(
        modifier = Modifier.fillMaxWidth().testTag(AddWidgetTestTags.DONE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        Image(
            painter = painterResource(R.drawable.ill_lumi_feliz),
            contentDescription = null,
            modifier = Modifier.size(MoonglishSize.touchMin * 2),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Text(
                text = stringResource(R.string.widget_add_done_title),
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        }.testTag(AddWidgetTestTags.DONE_TITLE),
            )
            Text(
                text = stringResource(if (size == WidgetSize.SMALL) R.string.widget_add_done_small else R.string.widget_add_done_medium),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        WidgetPreviewStage(size = size, state = preview)
        MoonglishPrimaryButton(
            text = stringResource(R.string.widget_add_done_button),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().testTag(AddWidgetTestTags.DONE_CLOSE),
        )
    }
}

@Composable
private fun SheetTitle() {
    Text(
        text = stringResource(R.string.widget_add_title),
        style = MoonglishTypography.sectionTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
    )
}

/**
 * O bloco de um tamanho, um grupo para o leitor de tela: o nome (cabeçalho) e a descrição lidos primeiro, a prévia
 * como imagem e, com [onAdd], o botão tonal "Adicionar o pequeno" ou "Adicionar o médio" à direita do nome. Com a
 * fonte grande, o botão desce para baixo da descrição, na largura toda.
 */
@Composable
private fun SizeBlock(
    size: WidgetSize,
    preview: WidgetState,
    onAdd: (() -> Unit)?,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val gap = MoonglishSpacing.sm + MoonglishSpacing.xs
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { isTraversalGroup = true }
                .testTag(AddWidgetTestTags.block(size)),
    ) {
        WidgetPreviewStage(size = size, state = preview)
        Spacer(Modifier.height(gap))
        val texts: @Composable (Modifier) -> Unit = { textModifier ->
            Column(textModifier.semantics { traversalIndex = -1f }) {
                Text(
                    text =
                        stringResource(
                            if (size ==
                                WidgetSize.SMALL
                            ) {
                                R.string.widget_add_small_title
                            } else {
                                R.string.widget_add_medium_title
                            },
                        ),
                    style = MoonglishTypography.itemTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text =
                        stringResource(
                            if (size ==
                                WidgetSize.SMALL
                            ) {
                                R.string.widget_add_small_body
                            } else {
                                R.string.widget_add_medium_body
                            },
                        ),
                    style = MoonglishTypography.supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            onAdd == null -> texts(Modifier.fillMaxWidth())
            largeFont ->
                Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    texts(Modifier.fillMaxWidth())
                    AddButton(size = size, onClick = onAdd, modifier = Modifier.fillMaxWidth())
                }
            else ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    texts(Modifier.weight(1f))
                    Spacer(Modifier.width(gap))
                    AddButton(size = size, onClick = onAdd)
                }
        }
    }
}

/** O botão tonal do tamanho (`primary-container` com `on-primary-container`), 48 dp de altura. */
@Composable
private fun AddButton(
    size: WidgetSize,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spoken =
        stringResource(if (size == WidgetSize.SMALL) R.string.widget_add_small_button_a11y else R.string.widget_add_medium_button_a11y)
    FilledTonalButton(
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .semantics { contentDescription = spoken }
                .testTag(AddWidgetTestTags.addButton(size)),
    ) {
        Text(
            text = stringResource(if (size == WidgetSize.SMALL) R.string.widget_add_small_button else R.string.widget_add_medium_button),
            style = MoonglishTypography.label,
        )
    }
}

/**
 * "Como pôr o widget" (seção 3): o cartão em `surface` com o aviso do que aconteceu e do que fazer e os 3 passos como
 * lista ("Toque em Widgets, 2 de 3"), cada um com o número num disco em `primary-container`.
 */
@Composable
private fun StepsCard(modifier: Modifier = Modifier) {
    val steps = listOf(R.string.widget_add_step_1, R.string.widget_add_step_2, R.string.widget_add_step_3)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MoonglishRadius.card))
                .background(MaterialTheme.colorScheme.surface)
                .padding(MoonglishSpacing.md)
                .semantics { isTraversalGroup = true },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.widget_add_steps_title),
            style = MoonglishTypography.itemTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.widget_add_steps_body),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier.semantics { collectionInfo = CollectionInfo(rowCount = steps.size, columnCount = 1) },
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            steps.forEachIndexed { index, step -> Step(number = index + 1, text = stringResource(step), index = index) }
        }
    }
}

@Composable
private fun Step(
    number: Int,
    text: String,
    index: Int,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val disc = dimensionResource(if (largeFont) R.dimen.add_widget_step_disc_large_font else R.dimen.add_widget_step_disc)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        // O número é desenho: o leitor de tela diz a posição pela lista ("1 de 3").
        Box(
            modifier =
                Modifier
                    .sizeIn(minWidth = disc, minHeight = disc)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(text = number.toString(), style = MoonglishTypography.label, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text = text, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

private val previewState = WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5)

@Composable
private fun SheetPreviewFrame(
    sheet: AddWidgetSheetState,
    hasWidget: Boolean = false,
) {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            AddWidgetSheetContent(sheet = sheet, hasWidget = hasWidget, onAdd = {}, onClose = {})
        }
    }
}

@Preview(name = "S-42, escolha, claro", showBackground = true, heightDp = 900)
@Preview(name = "S-42, escolha, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, heightDp = 900)
@Preview(name = "S-42, escolha, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1600)
@Composable
private fun AddWidgetChoosePreview() {
    SheetPreviewFrame(AddWidgetSheetState(origin = WidgetOrigin.ACCOUNT, preview = previewState, pinSupported = true))
}

@Preview(name = "S-42, aluno novo e já com widget", showBackground = true, heightDp = 900)
@Composable
private fun AddWidgetNewLearnerPreview() {
    SheetPreviewFrame(
        AddWidgetSheetState(origin = WidgetOrigin.ACCOUNT, preview = WidgetState.Goal(0, 3, met = false), pinSupported = true),
        hasWidget = true,
    )
}

@Preview(name = "S-42, passo a passo", showBackground = true, heightDp = 1100)
@Preview(name = "S-42, passo a passo, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, heightDp = 1100)
@Composable
private fun AddWidgetStepsPreview() {
    SheetPreviewFrame(AddWidgetSheetState(origin = WidgetOrigin.ACCOUNT, preview = previewState, pinSupported = false))
}

@Preview(name = "S-42, confirmação", showBackground = true, heightDp = 700)
@Preview(name = "S-42, confirmação, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, heightDp = 700)
@Composable
private fun AddWidgetDonePreview() {
    SheetPreviewFrame(
        AddWidgetSheetState(
            origin = WidgetOrigin.TODAY,
            preview = WidgetState.Goal(3, 3, met = true, streak = 6),
            pinSupported = true,
            added = WidgetSize.MEDIUM,
        ),
    )
}
