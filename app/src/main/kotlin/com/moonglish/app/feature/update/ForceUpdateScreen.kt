package com.moonglish.app.feature.update

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.launch

/** Tags estáveis da S-28. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object ForceUpdateTestTags {
    const val SCREEN = "force_update_screen"
    const val LUMI = "force_update_lumi"
    const val TITLE = "force_update_title"
    const val BODY = "force_update_body"
    const val ERROR = "force_update_error"
    const val BUTTON = "force_update_button"
}

/** A chave do estado salvável do app enquanto a S-28 o tira da composição. */
private const val CONTENT_KEY = "root"

/** O Lumi neutro da S-28: 96 dp (estados.md, seção 10; P8 A), duas vezes o alvo mínimo. */
private val LumiSize: Dp = MoonglishSize.touchMin * 2

/** O espaço acima do Lumi, que o põe perto de um quarto da altura da tela, como na prévia. */
private val TopGap: Dp = MoonglishSpacing.xl * 2

/**
 * A S-28 sobre o app inteiro, quando [mustUpdate] (a regra da versão mínima, [com.moonglish.app.data.config.MinAppVersionGate]).
 * Com ela na tela, [content] (a primeira abertura, as Boas-vindas ou a casca com as abas) sai da composição: nada do
 * app fica por baixo para receber toque, foco do TalkBack ou o voltar. Sem [mustUpdate], só o [content].
 *
 * O estado salvável do [content] (a aba e as pilhas da casca, por exemplo) fica guardado enquanto a S-28 está na tela:
 * quando ela sai, o app volta como estava, e não do começo.
 *
 * [onBack] é o voltar do sistema na S-28: leva o app para o segundo plano (`moveTaskToBack`), nunca de volta ao app.
 */
@Composable
fun ForceUpdateGate(
    mustUpdate: Boolean,
    updates: PlayUpdates,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val saved = rememberSaveableStateHolder()
    if (mustUpdate) {
        ForceUpdateRoute(updates = updates, onBack = onBack, modifier = modifier)
    } else {
        saved.SaveableStateProvider(CONTENT_KEY) { content() }
    }
}

/**
 * A S-28 com o "Atualizar" ligado à Play por [updates] ([ForceUpdateOpener]). Durante uma tentativa, outro toque não
 * abre outra e a faixa de erro sai; se nada abriu, ela volta (e o TalkBack lê de novo, por ser um nó novo). Abrir a
 * Play tira o erro: fechada a tela da Play sem atualizar, a S-28 volta limpa.
 */
@Composable
internal fun ForceUpdateRoute(
    updates: PlayUpdates,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val packageName = LocalContext.current.packageName
    val opener = remember(updates, packageName) { ForceUpdateOpener(updates, packageName) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    ForceUpdateSystemBars()
    ForceUpdateScreen(
        showError = failed && !opening,
        onUpdate = {
            if (!opening) {
                opening = true
                scope.launch {
                    try {
                        failed = !opener.open()
                    } finally {
                        opening = false
                    }
                }
            }
        },
        modifier = modifier,
    )
}

/**
 * S-28 Atualização obrigatória (telas-da-loja/estados.md, seção 10; textos.md, S-28). Tela cheia em `surface`: Lumi
 * neutro de 96 dp (decorativo), o título (cabeçalho e título do painel), o texto e um botão só, "Atualizar". Sem "Agora
 * não", sem voltar na tela e sem contagem de tempo.
 *
 * - Erro ([showError]): a faixa `update_error` acima do botão, região viva assertiva; o mesmo "Atualizar" tenta de novo.
 * - Fonte grande: tudo rola e o botão vem depois do texto; com espaço sobrando, ele fica no pé da tela, como na prévia.
 */
@Composable
fun ForceUpdateScreen(
    showError: Boolean,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(R.string.update_title)
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag(ForceUpdateTestTags.SCREEN)
                .semantics { paneTitle = title },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
            ) {
                Spacer(Modifier.height(TopGap))
                // Decorativo: sem nome para o TalkBack, que vai direto ao título.
                Image(
                    painter = painterResource(R.drawable.ill_lumi_neutro),
                    contentDescription = null,
                    modifier = Modifier.size(LumiSize).testTag(ForceUpdateTestTags.LUMI),
                )
                Text(
                    text = title,
                    style = MoonglishTypography.screenTitle,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag(ForceUpdateTestTags.TITLE).semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.update_body),
                    style = MoonglishTypography.body,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag(ForceUpdateTestTags.BODY),
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = MoonglishSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                if (showError) UpdateErrorBanner()
                MoonglishPrimaryButton(
                    text = stringResource(R.string.update_button),
                    onClick = onUpdate,
                    modifier = Modifier.fillMaxWidth().testTag(ForceUpdateTestTags.BUTTON),
                )
            }
        }
    }
}

/** A faixa de erro acima do botão (`error-container`, símbolo `aviso`), lida pelo TalkBack como alerta. */
@Composable
private fun UpdateErrorBanner() {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = RoundedCornerShape(MoonglishRadius.md),
        modifier = Modifier.fillMaxWidth().testTag(ForceUpdateTestTags.ERROR),
    ) {
        Row(
            modifier =
                Modifier
                    .padding(MoonglishSpacing.md)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Icon(painter = painterResource(R.drawable.ic_sym_aviso), contentDescription = null, tint = colors.onErrorContainer)
            Text(text = stringResource(R.string.update_error), style = MoonglishTypography.body, color = colors.onErrorContainer)
        }
    }
}

/** Ícones das barras do sistema sobre o `surface` da S-28: escuros no tema claro, claros no escuro. */
@Composable
private fun ForceUpdateSystemBars() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val darkIcons = !isSystemInDarkTheme()
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
    }
}

@Preview(name = "Atualização obrigatória, claro", widthDp = 360, heightDp = 780)
@Preview(name = "Atualização obrigatória, escuro", widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Atualização obrigatória, fonte 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun ForceUpdateScreenPreview() {
    MoonglishTheme { ForceUpdateScreen(showError = false, onUpdate = {}) }
}

@Preview(name = "A Play não abriu, claro", widthDp = 360, heightDp = 780)
@Preview(name = "A Play não abriu, escuro", widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "A Play não abriu, fonte 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun ForceUpdateErrorPreview() {
    MoonglishTheme { ForceUpdateScreen(showError = true, onUpdate = {}) }
}
