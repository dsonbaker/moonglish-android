package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.SettingsGroup
import com.moonglish.app.designsystem.component.SettingsItem
import com.moonglish.app.designsystem.component.SettingsRow
import com.moonglish.app.designsystem.component.SettingsRowTrailing
import com.moonglish.app.designsystem.component.SettingsSwitchRow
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
 * ([SettingsSwitchRow], com `Role.Switch`) e o `Switch` não recebe toque próprio, para o TalkBack ler um
 * item só: "Análise de uso, interruptor, desligado" e o apoio. As linhas são peças da lista segmentada, sem
 * divisória, cada uma com o disco do ícone (componentes-cartao-e-abas, P6).
 */
@Composable
fun AccountPrivacySection(
    analyticsEnabled: Boolean,
    onAnalyticsToggle: (Boolean) -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenDataRequest: () -> Unit = {},
) {
    SettingsGroup(header = stringResource(R.string.account_privacy_section), modifier = modifier) {
        item(key = AccountTestTags.ANALYTICS_TOGGLE) {
            SettingsSwitchRow(
                title = stringResource(R.string.account_analytics_title),
                supporting = stringResource(R.string.account_analytics_body),
                checked = analyticsEnabled,
                onCheckedChange = onAnalyticsToggle,
                leadingIcon = R.drawable.ic_settings_analytics,
                modifier = Modifier.testTag(AccountTestTags.ANALYTICS_TOGGLE),
            )
        }
        item(key = AccountTestTags.DATA_REQUEST) {
            SettingsRow(
                title = stringResource(R.string.account_data_request_title),
                supporting = stringResource(R.string.account_data_request_body),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenDataRequest,
                leadingIcon = R.drawable.ic_settings_description,
                modifier = Modifier.testTag(AccountTestTags.DATA_REQUEST),
            )
        }
        if (onOpenPrivacyPolicy != null) item(key = R.string.account_privacy_link) { PrivacyPolicyRow(onOpenPrivacyPolicy) }
    }
}

/** A linha da Política de privacidade: abre a página no navegador do app (S-29). */
@Composable
private fun PrivacyPolicyRow(onOpenPrivacyPolicy: () -> Unit) {
    SettingsItem(
        headline = {
            // Link da Política em on-surface sublinhado (estados.md 2.12, DD-0003 item 6).
            Text(
                text = stringResource(R.string.account_privacy_link),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurface,
                textDecoration = MoonglishComponentDefaults.LinkDecoration,
            )
        },
        trailing = {
            // O link abre no navegador do app; o ícone é só indicação visual.
            Icon(
                painter = painterResource(R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        },
        leadingIcon = R.drawable.ic_settings_policy,
        onClick = onOpenPrivacyPolicy,
        modifier = Modifier.testTag(ComingSoonTestTags.PRIVACY_POLICY),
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
