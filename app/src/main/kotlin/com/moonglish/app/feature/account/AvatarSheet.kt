package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LARGE_FONT_SCALE
import kotlinx.coroutines.launch

/**
 * Folha "Escolha seu avatar" (conta/estados.md, seção 5.5), como a da Meta diária: modal, aberta inteira, em
 * `surface-container`. Tocar numa fase aplica na hora ([onSelect]) e fecha; tocar na atual só fecha; fechar sem escolher
 * (arrastar, tocar fora, voltar) não muda nada ([onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvatarSheet(
    selected: AvatarPhase,
    onSelect: (AvatarPhase) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        // A folha abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(AccountFaceTestTags.AVATAR_SHEET),
    ) {
        AvatarSheetContent(
            selected = selected,
            onSelect = { phase ->
                if (phase != selected) onSelect(phase)
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            },
        )
    }
}

/**
 * O conteúdo da folha: o título (também o `paneTitle`, lido ao abrir), o apoio e as 6 fases na ordem do ciclo, numa grade
 * de 3 colunas (2 com fonte grande, e a folha rola). Cada fase é um botão de opção do grupo: "Lua cheia, botão de opção,
 * selecionado". A atual tem dois sinais além da cor: o anel de 3 dp em `primary` a 2 dp do avatar e o disco do `check`.
 */
@Composable
internal fun AvatarSheetContent(
    selected: AvatarPhase,
    onSelect: (AvatarPhase) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.account_avatar_sheet_title)
    val columns = if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) LARGE_FONT_COLUMNS else COLUMNS
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = MoonglishSpacing.md)
                .semantics { paneTitle = title },
    ) {
        Text(
            text = title,
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .padding(horizontal = MoonglishSpacing.lg)
                    .semantics { heading() },
        )
        Text(
            text = stringResource(R.string.account_avatar_sheet_help),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
        )
        Column(
            modifier =
                Modifier
                    .padding(horizontal = MoonglishSpacing.md)
                    .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            AvatarPhase.entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    row.forEach { phase ->
                        AvatarOption(
                            phase = phase,
                            selected = phase == selected,
                            onClick = { onSelect(phase) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Uma fase na folha: o avatar de 64 dp com o nome embaixo; a opção inteira é o alvo. */
@Composable
private fun AvatarOption(
    phase: AvatarPhase,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .clip(MoonglishCardShape)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = MoonglishSpacing.sm)
                .testTag(AccountFaceTestTags.avatarOption(phase)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Box(Modifier.size(OPTION_FRAME)) {
            Box(
                modifier =
                    Modifier
                        .size(OPTION_FRAME)
                        .then(
                            if (selected) Modifier.border(MoonglishSize.focusRing, colors.primary, MoonglishRadius.full) else Modifier,
                        ).padding(MoonglishSize.focusRing + MoonglishSize.focusRingGap),
            ) {
                Image(
                    painter = painterResource(phase.drawable),
                    contentDescription = null,
                    modifier = Modifier.size(OPTION_AVATAR).clip(MoonglishRadius.full),
                )
            }
            if (selected) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(MoonglishSize.icon)
                            .clip(MoonglishRadius.full)
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(MoonglishSpacing.md),
                    )
                }
            }
        }
        Text(
            text = stringResource(phase.label),
            style = MoonglishTypography.label,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/** Grade de 3 colunas; com fonte grande, 2. */
private const val COLUMNS = 3
private const val LARGE_FONT_COLUMNS = 2

/** Avatar de 64 dp na folha, com o lugar do anel (3 dp a 2 dp do avatar) sempre reservado: 74 dp. */
private val OPTION_AVATAR = MoonglishSpacing.xl * 2
private val OPTION_FRAME = OPTION_AVATAR + (MoonglishSize.focusRing + MoonglishSize.focusRingGap) * 2

@Preview(name = "Avatar, folha", showBackground = true)
@Preview(name = "Avatar, folha, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Avatar, folha, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1200)
@Composable
private fun AvatarSheetPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            AvatarSheetContent(selected = AvatarPhase.DEFAULT, onSelect = {})
        }
    }
}
