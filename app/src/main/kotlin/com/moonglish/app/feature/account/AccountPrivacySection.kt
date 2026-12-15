package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags

/** Tags estáveis dos grupos da Conta. */
object AccountTestTags {
    const val ANALYTICS_TOGGLE = "account_analytics_toggle"

    /** A linha "Pedir cópia ou correção dos meus dados" do grupo Privacidade e dados, que abre a S-24 com Meus dados. */
    const val DATA_REQUEST = "account_data_request"

    /** A linha "Ajuda" do grupo Ajuda e informações, que abre a S-23. */
    const val HELP = "account_help"

    /** A linha "Sobre" do grupo Ajuda e informações, que abre a S-25. */
    const val ABOUT = "account_about"

    /** A linha "Excluir conta e dados", no grupo dela no fim da Conta, que abre a S-27. */
    const val DELETE = "account_delete"
}

/**
 * Grupo "Privacidade e dados" da Conta (estados.md, seção 9; telas da loja, S-22 dentro da Conta, P2 A): o
 * interruptor "Análise de uso" (Q3), "Pedir cópia ou correção dos meus dados" ([onOpenDataRequest], S-24 com o assunto
 * Meus dados e o prazo de 15 dias, spec H3) e o link para a Política de privacidade (D6). Segue o tema do sistema.
 * Sem [onOpenPrivacyPolicy] (endereço `null` na configuração do servidor, P-D2), a linha da Política some.
 *
 * O interruptor mostra a escolha guardada e muda na hora, sem diálogo. A linha inteira é o alvo
 * (`toggleable` com `Role.Switch`) e o `Switch` não recebe toque próprio, para o TalkBack ler um
 * item só: "Análise de uso, interruptor, desligado" e o apoio.
 */
@Composable
fun AccountPrivacySection(
    analyticsEnabled: Boolean,
    onAnalyticsToggle: (Boolean) -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenDataRequest: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.account_privacy_section),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                    .semantics { heading() },
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MoonglishShapes.medium),
        ) {
            val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ListItem(
                headlineContent = {
                    Text(text = stringResource(R.string.account_analytics_title), style = MoonglishTypography.itemTitle)
                },
                supportingContent = {
                    Text(text = stringResource(R.string.account_analytics_body), style = MoonglishTypography.supporting)
                },
                trailingContent = {
                    Switch(
                        checked = analyticsEnabled,
                        onCheckedChange = null,
                        thumbContent =
                            if (analyticsEnabled) {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                }
                            } else {
                                null
                            },
                    )
                },
                colors = rowColors,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .toggleable(
                            value = analyticsEnabled,
                            role = Role.Switch,
                            onValueChange = onAnalyticsToggle,
                        ).testTag(AccountTestTags.ANALYTICS_TOGGLE),
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.account_data_request_title),
                supporting = stringResource(R.string.account_data_request_body),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenDataRequest,
                modifier = Modifier.testTag(AccountTestTags.DATA_REQUEST),
            )
            if (onOpenPrivacyPolicy != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                PrivacyPolicyRow(onOpenPrivacyPolicy)
            }
        }
    }
}

/** A linha da Política de privacidade: abre a página no navegador do app (S-29). */
@Composable
private fun PrivacyPolicyRow(onOpenPrivacyPolicy: () -> Unit) {
    ListItem(
        headlineContent = {
            // Link da Política em on-surface sublinhado (estados.md 2.12, DD-0003 item 6).
            Text(
                text = stringResource(R.string.account_privacy_link),
                style = MoonglishTypography.body,
                textDecoration = MoonglishComponentDefaults.LinkDecoration,
            )
        },
        trailingContent = {
            // O link abre no navegador do app; o ícone é só indicação visual.
            Icon(
                painter = painterResource(R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        },
        colors =
            ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                headlineColor = MaterialTheme.colorScheme.onSurface,
            ),
        modifier =
            Modifier
                .heightIn(min = MoonglishSize.touchMin)
                .clickable(role = Role.Button, onClick = onOpenPrivacyPolicy)
                .testTag(ComingSoonTestTags.PRIVACY_POLICY),
    )
}

@Preview(name = "Privacidade, claro, desligado", showBackground = true)
@Preview(name = "Privacidade, escuro, desligado", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Privacidade, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun AccountPrivacyOffPreview() {
    MoonglishTheme {
        Surface {
            AccountPrivacySection(analyticsEnabled = false, onAnalyticsToggle = {}, onOpenPrivacyPolicy = {})
        }
    }
}

@Preview(name = "Privacidade, ligado", showBackground = true)
@Composable
private fun AccountPrivacyOnPreview() {
    MoonglishTheme {
        Surface {
            AccountPrivacySection(analyticsEnabled = true, onAnalyticsToggle = {}, onOpenPrivacyPolicy = {})
        }
    }
}
