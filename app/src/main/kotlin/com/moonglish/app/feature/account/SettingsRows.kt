package com.moonglish.app.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography

/** Tags estáveis das linhas de ajustes. */
internal object SettingsRowTestTags {
    /** O apoio que pode ser selecionado com toque longo (o e-mail do suporte na S-23). */
    const val SELECTABLE = "settings_row_selectable"
}

/** O que fica no fim da linha (telas da loja, estados.md seção 4): seta abre tela do app, `open_in_new` abre página web. */
internal enum class SettingsRowTrailing {
    NONE,
    CHEVRON,
    OPEN_IN_NEW,
}

/**
 * Grupo de linhas como os da Conta: cabeçalho opcional em `label` com `heading()`, e as linhas em `surface-container`
 * com cantos `radius.md`. Quem chama põe as divisórias entre as linhas ([SettingsDivider]).
 */
@Composable
internal fun SettingsGroup(
    header: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            Text(
                text = header,
                style = MoonglishTypography.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                        .semantics { heading() },
            )
        }
        Column(modifier = Modifier.fillMaxWidth().clip(MoonglishShapes.medium), content = content)
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}

/**
 * Uma linha da lista: título e apoio lidos juntos pelo TalkBack ("Sobre. Versão, termos e licenças. Botão."), alvo de
 * 48 dp no mínimo, e título e apoio que quebram linha com fonte grande em vez de cortar. Sem [onClick], a linha é só
 * informação (a versão do app) e não tem função de botão. Os ícones do fim são decorativos. Com [supportingSelectable],
 * o apoio pode ser selecionado com toque longo (o e-mail do suporte na S-23); o toque curto continua sendo da linha.
 */
@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: SettingsRowTrailing = SettingsRowTrailing.NONE,
    onClick: (() -> Unit)? = null,
    supportingSelectable: Boolean = false,
) {
    val interaction =
        if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
    ListItem(
        headlineContent = { Text(text = title, style = MoonglishTypography.itemTitle) },
        supportingContent =
            supporting?.let {
                {
                    if (supportingSelectable) {
                        SelectionContainer(Modifier.testTag(SettingsRowTestTags.SELECTABLE)) {
                            Text(text = it, style = MoonglishTypography.supporting)
                        }
                    } else {
                        Text(text = it, style = MoonglishTypography.supporting)
                    }
                }
            },
        trailingContent =
            when (trailing) {
                SettingsRowTrailing.NONE -> null
                SettingsRowTrailing.CHEVRON -> {
                    { Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null) }
                }
                SettingsRowTrailing.OPEN_IN_NEW -> {
                    {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .then(interaction),
    )
}
