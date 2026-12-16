package com.moonglish.app.feature.consent

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishSheetDefaults
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.launch

/** Tags estáveis da S-40. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object ConsentTestTags {
    const val SHEET = "consent_sheet"
    const val TITLE = "consent_title"
    const val ACCEPT = "consent_accept"
    const val DECLINE = "consent_decline"
    const val POLICY = "consent_policy"
}

/**
 * Ordem do leitor de tela na S-40 (18.8): o grupo do conteúdo, com o título no começo, vem antes
 * da alça, que é irmã dele no sheet e fica com o índice padrão (0). O índice só ordena irmãos do
 * mesmo grupo de travessia.
 */
internal const val CONSENT_CONTENT_TRAVERSAL_INDEX = -1f

/** A partir desta escala de fonte, os dois botões empilham em largura total (seção 18.7). */
private const val STACKED_BUTTONS_FONT_SCALE = 1.5f

internal val consentItems =
    listOf(
        R.string.analytics_consent_item_lessons,
        // Os eventos do teste de nível (decisão L5), entre as lições e as respostas.
        R.string.analytics_consent_item_placement,
        R.string.analytics_consent_item_answers,
        R.string.analytics_consent_item_stages,
        R.string.analytics_consent_item_reports,
        // Telas da loja, E1: primeiro o que acontece dentro da lição, depois o que acontece fora dela.
        R.string.analytics_consent_item_goal,
        R.string.analytics_consent_item_reminder,
        R.string.analytics_consent_item_widget,
    )

/**
 * S-40 Consentimento de análise de uso (estados.md, seção 18), sobre Hoje na primeira abertura.
 *
 * - "Agora não" e "Aceitar" com o mesmo componente, cor, tipografia, altura e largura; nenhum é o
 *   principal nem recebe foco de início (18.4).
 * - Arrastar, tocar fora ou o voltar (preditivo) chamam [onDismiss]: conta como "Agora não", com
 *   uma reaparição na próxima abertura (Q2).
 * - O leitor de tela começa no título e termina na alça (18.8).
 *
 * A escolha só é entregue depois que o sheet desce, para o trecho tocar 300 ms depois de ele sair.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsentSheet(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onDismiss: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
) {
    // Abre na altura do conteúdo, sem meio-termo que esconda os botões (seção 18.7).
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val hideThen: (() -> Unit) -> Unit = { choice ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { choice() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        // A alça fica com o índice padrão (0) e vem depois do conteúdo, que tem -1 (18.8). Um
        // índice na própria DragHandle não serve: o Material 3 a envolve num nó que funde os
        // filhos, e o índice do filho se perde na fusão.
        dragHandle = { BottomSheetDefaults.DragHandle() },
        // O conteúdo fica acima da barra de navegação do sistema, como em toda folha do app (A3).
        contentWindowInsets = { MoonglishSheetDefaults.contentWindowInsets },
        // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca
        // (MoonglishApp): sem isto, as tags consent_* não viram resource-id para o Maestro.
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(ConsentTestTags.SHEET),
    ) {
        ConsentSheetContent(
            onAccept = { hideThen(onAccept) },
            onDecline = { hideThen(onDecline) },
            onOpenPrivacyPolicy = onOpenPrivacyPolicy,
        )
    }
}

/** Conteúdo da S-40 sem o sheet, para prévia e teste. */
@Composable
fun ConsentSheetContent(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.analytics_consent_title)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                    // O grupo inteiro vem antes da alça; sem isto, ela é lida primeiro por estar
                    // no topo do sheet.
                    traversalIndex = CONSENT_CONTENT_TRAVERSAL_INDEX
                },
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Text(
                text = title,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .semantics {
                            heading()
                            // Primeiro foco dentro do grupo do conteúdo.
                            traversalIndex = CONSENT_CONTENT_TRAVERSAL_INDEX
                        }.testTag(ConsentTestTags.TITLE),
            )
            BodyText(R.string.analytics_consent_intro)
            ConsentItemList()
            BodyText(R.string.analytics_consent_private)
            BodyText(R.string.analytics_consent_why)
            BodyText(R.string.analytics_consent_choice)
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onOpenPrivacyPolicy,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(ConsentTestTags.POLICY),
            ) {
                // Link da Política em on-surface sublinhado (estados.md 2.12, DD-0003 item 6).
                Text(
                    text = stringResource(R.string.analytics_consent_policy),
                    style = MoonglishTypography.label,
                    textDecoration = MoonglishComponentDefaults.LinkDecoration,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        ConsentButtons(
            onAccept = onAccept,
            onDecline = onDecline,
            modifier = Modifier.padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
        )
    }
}

@Composable
private fun BodyText(
    @StringRes textRes: Int,
) {
    Text(
        text = stringResource(textRes),
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Os 4 dados que vão (eventos da H11), lidos como lista de 4 itens. */
@Composable
private fun ConsentItemList() {
    Column(
        modifier = Modifier.semantics { collectionInfo = CollectionInfo(rowCount = consentItems.size, columnCount = 1) },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        consentItems.forEachIndexed { index, item ->
            Row(
                modifier =
                    Modifier.semantics(mergeDescendants = true) {
                        collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
                    },
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                // Marcador da lista, desenhado: o texto fica só no strings.xml.
                Box(
                    modifier =
                        Modifier
                            .padding(top = MoonglishSpacing.sm + MoonglishSpacing.xs / 2)
                            .size(MoonglishSpacing.xs + MoonglishSpacing.xs / 2)
                            .clip(MoonglishRadius.full)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant),
                )
                BodyText(item)
            }
        }
    }
}

/** Mesmo peso visual (18.4): "Agora não" no começo, "Aceitar" no fim; empilham com fonte grande. */
@Composable
private fun ConsentButtons(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stacked = LocalDensity.current.fontScale >= STACKED_BUTTONS_FONT_SCALE
    val declineDescription = stringResource(R.string.analytics_consent_decline_a11y)
    val acceptDescription = stringResource(R.string.analytics_consent_accept_a11y)
    val decline: @Composable (Modifier) -> Unit = { buttonModifier ->
        ConsentButton(
            textRes = R.string.analytics_consent_decline,
            description = declineDescription,
            onClick = onDecline,
            modifier = buttonModifier.testTag(ConsentTestTags.DECLINE),
        )
    }
    val accept: @Composable (Modifier) -> Unit = { buttonModifier ->
        ConsentButton(
            textRes = R.string.analytics_consent_accept,
            description = acceptDescription,
            onClick = onAccept,
            modifier = buttonModifier.testTag(ConsentTestTags.ACCEPT),
        )
    }
    if (stacked) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            decline(Modifier.fillMaxWidth())
            accept(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            decline(Modifier.weight(1f))
            accept(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ConsentButton(
    @StringRes textRes: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .semantics { contentDescription = description },
    ) {
        Text(text = stringResource(textRes), style = MoonglishTypography.label)
    }
}

@Preview(name = "S-40, claro", showBackground = true)
@Preview(name = "S-40, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-40, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ConsentSheetContentPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ConsentSheetContent(onAccept = {}, onDecline = {}, onOpenPrivacyPolicy = {})
        }
    }
}
