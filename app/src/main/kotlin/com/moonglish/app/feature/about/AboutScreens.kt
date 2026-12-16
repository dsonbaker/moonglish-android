package com.moonglish.app.feature.about

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.licenses.OssLibrary
import com.moonglish.app.data.licenses.OssLicense
import com.moonglish.app.designsystem.component.SettingsGroup
import com.moonglish.app.designsystem.component.SettingsRow
import com.moonglish.app.designsystem.component.SettingsRowTrailing
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme

/** Tags estáveis de Sobre, Licenças e da licença aberta. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AboutTestTags {
    const val ABOUT = "about_screen"
    const val ABOUT_BACK = "about_back"
    const val VERSION = "about_version"
    const val TERMS = "about_terms"
    const val PRIVACY_POLICY = "about_privacy_policy"
    const val TAKEDOWN = "about_takedown"
    const val LICENSES = "about_licenses"

    const val LICENSES_SCREEN = "licenses_screen"
    const val LICENSES_BACK = "licenses_back"

    const val LICENSE_SCREEN = "license_screen"
    const val LICENSE_BACK = "license_back"

    /** A linha da biblioteca [coordinates] na S-26. */
    fun library(coordinates: String): String = "licenses_library_$coordinates"

    /** A linha do endereço da licença [id] na tela da licença. */
    fun licenseUrl(id: String): String = "license_url_$id"
}

/** Versão instalada, do build: `versionName` e `versionCode`. */
data class AppVersion(
    val name: String,
    val code: Int,
)

/**
 * S-25 Sobre (telas da loja, estados.md seção 8): versão do app, Termos de uso, Política de privacidade e Pedido de
 * remoção de conteúdo (as três na S-29) e Licenças de código aberto (S-26). Endereço `null` na configuração esconde
 * só o item dele (P-D2): quem chama passa `null` no lugar da ação. Sem carregando, erro nem offline: a falta de rede
 * aparece no navegador. As linhas são peças da lista segmentada, sem divisória (componentes-cartao-e-abas, P6).
 */
@Composable
fun AboutScreen(
    version: AppVersion,
    onBack: () -> Unit,
    onOpenTerms: (() -> Unit)?,
    onOpenPrivacyPolicy: (() -> Unit)?,
    onOpenContentRemoval: (() -> Unit)?,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DestinationScaffold(
        title = stringResource(R.string.about_title),
        backLabel = stringResource(R.string.about_back_a11y),
        onBack = onBack,
        screenTag = AboutTestTags.ABOUT,
        backTag = AboutTestTags.ABOUT_BACK,
        modifier = modifier,
    ) {
        SettingsGroup(header = null) {
            item(key = AboutTestTags.VERSION) {
                SettingsRow(
                    title = stringResource(R.string.about_version_title),
                    supporting = stringResource(R.string.about_version_value, version.name, version.code),
                    modifier = Modifier.testTag(AboutTestTags.VERSION),
                )
            }
            if (onOpenTerms != null) {
                item(key = AboutTestTags.TERMS) {
                    SettingsRow(
                        title = stringResource(R.string.about_terms),
                        trailing = SettingsRowTrailing.OPEN_IN_NEW,
                        onClick = onOpenTerms,
                        modifier = Modifier.testTag(AboutTestTags.TERMS),
                    )
                }
            }
            if (onOpenPrivacyPolicy != null) {
                item(key = AboutTestTags.PRIVACY_POLICY) {
                    SettingsRow(
                        title = stringResource(R.string.account_privacy_link),
                        trailing = SettingsRowTrailing.OPEN_IN_NEW,
                        onClick = onOpenPrivacyPolicy,
                        modifier = Modifier.testTag(AboutTestTags.PRIVACY_POLICY),
                    )
                }
            }
            if (onOpenContentRemoval != null) {
                item(key = AboutTestTags.TAKEDOWN) {
                    SettingsRow(
                        title = stringResource(R.string.about_takedown),
                        supporting = stringResource(R.string.about_takedown_body),
                        trailing = SettingsRowTrailing.OPEN_IN_NEW,
                        onClick = onOpenContentRemoval,
                        modifier = Modifier.testTag(AboutTestTags.TAKEDOWN),
                    )
                }
            }
            item(key = AboutTestTags.LICENSES) {
                SettingsRow(
                    title = stringResource(R.string.about_licenses),
                    trailing = SettingsRowTrailing.CHEVRON,
                    onClick = onOpenLicenses,
                    modifier = Modifier.testTag(AboutTestTags.LICENSES),
                )
            }
        }
    }
}

/**
 * S-26 Licenças: quantas bibliotecas e a lista gerada no build, com o nome da biblioteca e o da licença em cada
 * linha. Tocar abre a licença ([onOpenLibrary]). Enquanto o arquivo local é lido ([libraries] `null`), só o título.
 */
@Composable
fun LicensesScreen(
    libraries: List<OssLibrary>?,
    onBack: () -> Unit,
    onOpenLibrary: (OssLibrary) -> Unit,
    modifier: Modifier = Modifier,
) {
    DestinationScaffold(
        title = stringResource(R.string.licenses_title),
        backLabel = stringResource(R.string.licenses_back_a11y),
        onBack = onBack,
        screenTag = AboutTestTags.LICENSES_SCREEN,
        backTag = AboutTestTags.LICENSES_BACK,
        modifier = modifier,
    ) {
        if (libraries == null) return@DestinationScaffold
        Text(
            text = pluralStringResource(R.plurals.licenses_intro, libraries.size, libraries.size),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (libraries.isEmpty()) return@DestinationScaffold
        SettingsGroup(header = null) {
            libraries.forEach { library ->
                item(key = AboutTestTags.library(library.coordinates)) {
                    SettingsRow(
                        title = library.name,
                        supporting = library.licenses.joinToString { it.name },
                        trailing = SettingsRowTrailing.CHEVRON,
                        onClick = { onOpenLibrary(library) },
                        modifier = Modifier.testTag(AboutTestTags.library(library.coordinates)),
                    )
                }
            }
        }
    }
}

/**
 * A licença de uma biblioteca, aberta pela S-26: o nome, as coordenadas e, para cada licença, o nome, o endereço
 * (abre na S-29) e o texto quando ele é o mesmo para todo projeto (Apache 2.0). Licenças como MIT e BSD levam o
 * copyright de cada projeto, que fica na página do endereço.
 */
@Composable
fun LicenseScreen(
    library: OssLibrary,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    DestinationScaffold(
        title = library.name,
        backLabel = stringResource(R.string.licenses_back_a11y),
        onBack = onBack,
        screenTag = AboutTestTags.LICENSE_SCREEN,
        backTag = AboutTestTags.LICENSE_BACK,
        modifier = modifier,
    ) {
        Text(
            text = library.coordinates,
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        library.licenses.forEach { license ->
            Text(
                text = license.name,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = MoonglishSpacing.sm).semantics { heading() },
            )
            license.url?.let { url ->
                SettingsGroup(header = null) {
                    item(key = AboutTestTags.licenseUrl(license.id)) {
                        SettingsRow(
                            title = url,
                            trailing = SettingsRowTrailing.OPEN_IN_NEW,
                            onClick = { onOpenUrl(url) },
                            modifier = Modifier.testTag(AboutTestTags.licenseUrl(license.id)),
                        )
                    }
                }
            }
            license.text?.let { text ->
                Text(text = text, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/**
 * Destino empilhado na Conta (telas da loja, estados.md seção 3): barra em `surface` só com o voltar e o título no
 * começo do conteúdo, em `screen-title`, cabeçalho e título do painel, quebrando linha em vez de cortar. O conteúdo
 * rola inteiro. Com [backEnabled] falso (a S-27 excluindo), o voltar fica travado. Sem [showTitle] (a confirmação da
 * S-24), o conteúdo traz o próprio cabeçalho e o título do painel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DestinationScaffold(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    screenTag: String,
    backTag: String,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    showTitle: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag(screenTag),
    ) {
        TopAppBar(
            title = {},
            navigationIcon = {
                // Alvo de 48 dp (size.touch-min), como os outros botões de ícone do app.
                IconButton(
                    onClick = onBack,
                    enabled = backEnabled,
                    modifier = Modifier.size(MoonglishSize.touchMin).testTag(backTag),
                ) {
                    Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = backLabel)
                }
            },
            windowInsets = WindowInsets(0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.md)
                    .padding(bottom = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            if (showTitle) {
                Text(
                    text = title,
                    style = MoonglishTypography.screenTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .padding(bottom = MoonglishSpacing.xs)
                            .semantics {
                                heading()
                                paneTitle = title
                            },
                )
            }
            content()
        }
    }
}

private val previewLibraries =
    listOf(
        OssLibrary(
            name = "OkHttp",
            coordinates = "com.squareup.okhttp3:okhttp:5.5.1",
            licenses =
                listOf(
                    OssLicense("Apache-2.0", "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0", "Apache License"),
                ),
        ),
        OssLibrary(
            name = "posthog-android",
            coordinates = "com.posthog:posthog-android:4.1.0",
            licenses = listOf(OssLicense("MIT", "MIT License", "https://opensource.org/licenses/MIT")),
        ),
    )

@Preview(name = "Sobre, claro", showBackground = true)
@Preview(name = "Sobre, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Sobre, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun AboutScreenPreview() {
    MoonglishTheme {
        Surface {
            AboutScreen(
                version = AppVersion("0.1.0", 1),
                onBack = {},
                onOpenTerms = {},
                onOpenPrivacyPolicy = {},
                onOpenContentRemoval = {},
                onOpenLicenses = {},
            )
        }
    }
}

@Preview(name = "Licenças, claro", showBackground = true)
@Preview(name = "Licenças, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Licenças, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun LicensesScreenPreview() {
    MoonglishTheme {
        Surface { LicensesScreen(libraries = previewLibraries, onBack = {}, onOpenLibrary = {}) }
    }
}

@Preview(name = "Licença, claro", showBackground = true)
@Preview(name = "Licença, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun LicenseScreenPreview() {
    MoonglishTheme {
        Surface { LicenseScreen(library = previewLibraries.first(), onBack = {}, onOpenUrl = {}) }
    }
}
