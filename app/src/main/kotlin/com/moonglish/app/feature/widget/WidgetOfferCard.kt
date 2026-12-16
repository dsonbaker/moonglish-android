package com.moonglish.app.feature.widget

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme

/** Tags estáveis da sugestão do widget na S-11. */
object WidgetOfferTestTags {
    const val CARD = "widget_offer_card"
    const val OPEN = "widget_offer_open"
    const val LATER = "widget_offer_later"
}

/**
 * A sugestão do widget na S-11 (spec adicionar-widget, H3), de Hoje para a página da lição:
 * - [onCompletionShown] avisa que a S-11 da visita apareceu, com a meta da conclusão e se é a primeira lição do app;
 *   quem decide se a sugestão aparece são as regras de [com.moonglish.app.widget.WidgetSuggestionRules];
 * - [visitId] é a visita da S-11 que mostra o cartão agora (nula sem ele);
 * - [onOpen] ("Ver os tamanhos") abre a folha S-42 e [onLater] ("Agora não") tira o cartão.
 */
data class WidgetSuggestionSlot(
    val visitId: String?,
    val onCompletionShown: (visitId: String, goal: DailyGoalOutcome?, firstLesson: Boolean) -> Unit,
    val onOpen: () -> Unit,
    val onLater: () -> Unit,
)

/**
 * O cartão da sugestão (estados.md, seção 6), igual ao "Ativar lembrete" da S-11: cartão informativo com o ícone
 * `widgets` em `primary` e "Widget na tela inicial" (cabeçalho), o texto, "Ver os tamanhos" (tonal) e "Agora não"
 * (texto), lado a lado quando cabem; com fonte grande, um embaixo do outro, na largura toda. O toque é dos botões.
 * Um grupo para o leitor de tela. Sem ponto vermelho, contagem nem culpa.
 */
@Composable
fun WidgetOfferCard(
    onOpen: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    MoonglishCard(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { isTraversalGroup = true }
                .testTag(WidgetOfferTestTags.CARD),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_settings_widgets),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.widget_add_offer_title),
                style = MoonglishTypography.itemTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            text = stringResource(R.string.widget_add_offer_body),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val open: @Composable (Modifier) -> Unit = { buttonModifier ->
            FilledTonalButton(
                onClick = onOpen,
                modifier = buttonModifier.heightIn(min = MoonglishSize.touchMin).testTag(WidgetOfferTestTags.OPEN),
            ) { Text(text = stringResource(R.string.widget_add_offer_open), style = MoonglishTypography.label) }
        }
        val later: @Composable (Modifier) -> Unit = { buttonModifier ->
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onLater,
                modifier = buttonModifier.heightIn(min = MoonglishSize.touchMin).testTag(WidgetOfferTestTags.LATER),
            ) { Text(text = stringResource(R.string.widget_add_offer_later), style = MoonglishTypography.label) }
        }
        if (largeFont) {
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                open(Modifier.fillMaxWidth())
                later(Modifier.fillMaxWidth())
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
            ) {
                open(Modifier)
                later(Modifier)
            }
        }
    }
}

@Preview(name = "Sugestão do widget, claro", showBackground = true)
@Preview(name = "Sugestão do widget, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Sugestão do widget, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun WidgetOfferCardPreview() {
    MoonglishTheme {
        Surface { WidgetOfferCard(onOpen = {}, onLater = {}, modifier = Modifier.padding(MoonglishSpacing.md)) }
    }
}
