package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.designsystem.component.SettingsGroup
import com.moonglish.app.designsystem.component.SettingsRow
import com.moonglish.app.designsystem.component.SettingsRowTrailing
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme

/** Tags estáveis do tema do app na Conta (spec tema-do-app). Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AccountThemeTestTags {
    /** A linha "Tema" do grupo Aparência, que abre a folha. */
    const val ROW = "account_theme"
    const val SHEET = "account_theme_sheet"

    /** A opção [theme] na folha. */
    fun option(theme: AppTheme): String = "account_theme_option_${theme.stored}"
}

/**
 * Grupo "Aparência" da Conta (spec tema-do-app, R1.2), antes de "Privacidade e dados": a linha "Tema" com a opção atual
 * ([theme]) embaixo, na lista segmentada com o disco do ícone, como as outras linhas. O TalkBack lê um item só ("Tema,
 * Igual ao celular, botão"). Tocar abre a folha ([onOpenTheme]); [themeFocus] devolve o foco à linha quando ela fecha.
 */
@Composable
internal fun AccountAppearanceSection(
    theme: AppTheme,
    onOpenTheme: () -> Unit,
    themeFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    SettingsGroup(header = stringResource(R.string.account_appearance_section), modifier = modifier) {
        item(key = AccountThemeTestTags.ROW) {
            SettingsRow(
                title = stringResource(R.string.account_theme_title),
                supporting = stringResource(theme.label),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenTheme,
                leadingIcon = R.drawable.ic_settings_theme,
                modifier =
                    Modifier
                        .focusRequester(themeFocus)
                        .testTag(AccountThemeTestTags.ROW),
            )
        }
    }
}

/**
 * Folha "Tema do app" ([ChoiceSheet], como a da Meta diária): o título, o apoio e as 3 opções como botões de opção num
 * grupo, a atual marcada; tocar numa aplica na hora ([onSelect]) e fecha. Leitor de tela: "Claro, botão de opção, não
 * selecionado".
 */
@Composable
internal fun ThemeSheet(
    selected: AppTheme,
    onSelect: (AppTheme) -> Unit,
    onDismiss: () -> Unit,
) {
    ChoiceSheet(tag = AccountThemeTestTags.SHEET, onDismiss = onDismiss) { close ->
        ThemeSheetContent(
            selected = selected,
            onSelect = { theme ->
                onSelect(theme)
                close()
            },
        )
    }
}

@Composable
internal fun ThemeSheetContent(
    selected: AppTheme,
    onSelect: (AppTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.account_theme_sheet_title)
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
            text = stringResource(R.string.account_theme_help),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
        )
        Column(Modifier.selectableGroup()) {
            AppTheme.entries.forEach { theme ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MoonglishSize.touchMin)
                            .selectable(selected = theme == selected, role = Role.RadioButton, onClick = { onSelect(theme) })
                            .padding(horizontal = MoonglishSpacing.lg)
                            .testTag(AccountThemeTestTags.option(theme)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
                ) {
                    RadioButton(selected = theme == selected, onClick = null)
                    Text(
                        text = stringResource(theme.label),
                        style = MoonglishTypography.body,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Preview(name = "Tema, folha", showBackground = true)
@Preview(name = "Tema, folha, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Tema, folha, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ThemeSheetPreview() {
    MoonglishTheme {
        Surface { Box { ThemeSheetContent(selected = AppTheme.SYSTEM, onSelect = {}) } }
    }
}

@Preview(name = "Aparência, claro", showBackground = true)
@Preview(name = "Aparência, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Aparência, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun AccountAppearancePreview() {
    MoonglishTheme {
        Surface { AccountAppearanceSection(theme = AppTheme.DARK, onOpenTheme = {}, themeFocus = remember { FocusRequester() }) }
    }
}
