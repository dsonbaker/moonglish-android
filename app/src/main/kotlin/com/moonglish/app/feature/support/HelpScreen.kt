package com.moonglish.app.feature.support

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.SettingsGroup
import com.moonglish.app.designsystem.component.SettingsRow
import com.moonglish.app.designsystem.component.SettingsRowTrailing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.about.DestinationScaffold

/** Tags estáveis da S-23. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object HelpTestTags {
    const val SCREEN = "help_screen"
    const val BACK = "help_back"
    const val FAQ = "help_faq"
    const val CONTACT = "help_contact"
    const val EMAIL = "help_email"
}

/**
 * S-23 Ajuda (telas-da-loja/estados.md, seção 6; spec H2 "Ajuda"): Perguntas frequentes (S-29), "Falar com o suporte"
 * (S-24 com o assunto Ajuda) e o e-mail do suporte em texto, que abre o app de e-mail no toque e pode ser selecionado
 * com toque longo. Sem carregando, erro nem offline: o endereço e o e-mail vêm da última configuração guardada.
 *
 * Endereço `null` na configuração esconde só o item dele (P-D2): sem [onOpenFaq], a linha das perguntas some; sem
 * [supportEmail], a do e-mail. As linhas são peças da lista segmentada, sem divisória (componentes-cartao-e-abas, P6).
 */
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    onOpenFaq: (() -> Unit)?,
    onOpenSupport: () -> Unit,
    supportEmail: String?,
    onOpenEmail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    DestinationScaffold(
        title = stringResource(R.string.help_title),
        backLabel = stringResource(R.string.help_back_a11y),
        onBack = onBack,
        screenTag = HelpTestTags.SCREEN,
        backTag = HelpTestTags.BACK,
        modifier = modifier,
    ) {
        SettingsGroup(header = null) {
            if (onOpenFaq != null) {
                item(key = HelpTestTags.FAQ) {
                    SettingsRow(
                        title = stringResource(R.string.help_faq),
                        trailing = SettingsRowTrailing.OPEN_IN_NEW,
                        onClick = onOpenFaq,
                        modifier = Modifier.testTag(HelpTestTags.FAQ),
                    )
                }
            }
            item(key = HelpTestTags.CONTACT) {
                SettingsRow(
                    title = stringResource(R.string.help_contact_title),
                    supporting = stringResource(R.string.help_contact_body),
                    trailing = SettingsRowTrailing.CHEVRON,
                    onClick = onOpenSupport,
                    modifier = Modifier.testTag(HelpTestTags.CONTACT),
                )
            }
            if (supportEmail != null) {
                item(key = HelpTestTags.EMAIL) {
                    SettingsRow(
                        title = stringResource(R.string.help_email_title),
                        supporting = supportEmail,
                        onClick = { onOpenEmail(supportEmail) },
                        supportingSelectable = true,
                        modifier = Modifier.testTag(HelpTestTags.EMAIL),
                    )
                }
            }
        }
    }
}

@Preview(name = "Ajuda, claro", showBackground = true)
@Preview(name = "Ajuda, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Ajuda, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun HelpScreenPreview() {
    MoonglishTheme {
        Surface {
            HelpScreen(
                onBack = {},
                onOpenFaq = {},
                onOpenSupport = {},
                supportEmail = "suporte@exemplo.com",
                onOpenEmail = {},
            )
        }
    }
}
