package com.moonglish.app.feature.widget

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.widget.WIDGET_LARGE_FONT_SCALE
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState

/** Tags estáveis das prévias do widget na folha S-42. */
object WidgetPreviewTestTags {
    /** A prévia de [size], um elemento só para o leitor de tela. */
    fun preview(size: WidgetSize): String = "widget_preview_${size.name.lowercase()}"

    /** O palco em `primary-container` atrás da prévia de [size]. */
    fun stage(size: WidgetSize): String = "widget_preview_stage_${size.name.lowercase()}"

    /** O Lumi desenhado na prévia (para conferir o desenho de fonte grande, que encolhe ou tira o Lumi). */
    const val LUMI = "widget_preview_lumi"

    /** O rótulo "Meta de hoje" / "Meta cumprida" desenhado na prévia. */
    const val LABEL = "widget_preview_label"

    /** A linha da sequência do médio, que some com 0 dia. */
    const val STREAK = "widget_preview_streak"
}

/** A largura de verdade da prévia de cada tamanho (estados.md, seção 2). */
@Composable
private fun previewWidth(size: WidgetSize): Dp =
    dimensionResource(
        if (size == WidgetSize.SMALL) R.dimen.add_widget_preview_small_width else R.dimen.add_widget_preview_medium_width,
    )

/**
 * O palco da prévia (P2): `primary-container` com cantos de 16 dp, 16 dp em cima e embaixo e 8 dp dos lados, no papel
 * do papel de parede. A prévia fica em tamanho real (P1); quando a folha é mais estreita que ela, encolhe inteira,
 * sem mudar o desenho. [a11yTemplate] troca a frase do leitor de tela (ver [WidgetPreview]).
 */
@Composable
internal fun WidgetPreviewStage(
    size: WidgetSize,
    state: WidgetState,
    modifier: Modifier = Modifier,
    @StringRes a11yTemplate: Int? = null,
) {
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MoonglishRadius.card))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.md)
                .testTag(WidgetPreviewTestTags.stage(size)),
        contentAlignment = Alignment.Center,
    ) {
        val width = previewWidth(size)
        val height = dimensionResource(R.dimen.add_widget_preview_height)
        val scale = (maxWidth / width).coerceAtMost(1f)
        Box(Modifier.size(width * scale, height * scale), contentAlignment = Alignment.Center) {
            WidgetPreview(
                size = size,
                state = state,
                a11yTemplate = a11yTemplate,
                modifier =
                    Modifier.requiredSize(width, height).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

/**
 * A prévia do widget de [size] com [state] (estados.md, seção 2): o mesmo desenho do widget de verdade
 * (`widget_small`, `widget_medium` e `widget_medium_large_font`, com as medidas de `widget_dimens.xml` e os mesmos
 * textos), em Compose. No tema do celular ([MoonglishTheme.isPhoneDark]), como o widget de verdade, e não no tema
 * escolhido na Conta (spec tema-do-app, O7): com o app no claro e o celular no escuro, a prévia é escura e o palco e a
 * folha em volta continuam claros. Com a fonte do celular a partir de 130%, o desenho de fonte grande do widget. O Lumi
 * fica parado; nada anima e nada é tocável.
 *
 * Leitor de tela: um elemento só, com papel de imagem e a frase do widget ("Prévia do widget pequeno. Meta de hoje:
 * 1 de 3 lições."); o Lumi, as bolinhas e o "Fazer lição" desenhado fazem parte da imagem. [a11yTemplate] (com `%1$s`
 * para a frase do widget) troca o começo da frase, como na S-43 ("Prévia do widget. Meta de hoje: 0 de 3 lições.").
 */
@Composable
internal fun WidgetPreview(
    size: WidgetSize,
    state: WidgetState,
    modifier: Modifier = Modifier,
    @StringRes a11yTemplate: Int? = null,
) {
    val largeFont = LocalDensity.current.fontScale >= WIDGET_LARGE_FONT_SCALE
    val sentence = previewSentence(size, state, a11yTemplate)
    MoonglishTheme(darkTheme = MoonglishTheme.isPhoneDark) {
        Box(
            modifier =
                modifier
                    // A peça inteira é uma imagem só para o leitor de tela. A tag vem antes do clearAndSetSemantics
                    // (depois dele, ela some com a semântica de dentro) e antes do padding, para medir a peça toda.
                    .testTag(WidgetPreviewTestTags.preview(size))
                    .clearAndSetSemantics {
                        contentDescription = sentence
                        role = Role.Image
                    }.clip(RoundedCornerShape(dimensionResource(R.dimen.widget_corner_radius)))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(dimensionResource(R.dimen.widget_padding)),
        ) {
            when (size) {
                WidgetSize.SMALL -> SmallPreview(state, largeFont)
                WidgetSize.MEDIUM ->
                    when {
                        state is WidgetState.Goal && largeFont -> MediumGoalLargeFont(state)
                        state is WidgetState.Goal -> MediumGoal(state)
                        else -> MediumStart(largeFont)
                    }
            }
        }
    }
}

/** A frase do leitor de tela da prévia (textos.md, "Leitura do TalkBack"). */
@Composable
private fun previewSentence(
    size: WidgetSize,
    state: WidgetState,
    @StringRes a11yTemplate: Int?,
): String {
    val resources = LocalResources.current
    val widgetSentence =
        when (state) {
            WidgetState.Start -> resources.getString(R.string.widget_start_a11y)
            is WidgetState.Goal -> {
                val plural = if (state.met) R.plurals.widget_goal_met_a11y else R.plurals.widget_goal_a11y
                val goal = resources.getQuantityString(plural, state.goal, state.done, state.goal)
                if (size == WidgetSize.MEDIUM && state.showsStreak) {
                    val streak = resources.getQuantityString(R.plurals.widget_streak_a11y, state.streak, state.streak)
                    resources.getString(R.string.widget_a11y_join, goal, streak)
                } else {
                    goal
                }
            }
        }
    val template =
        a11yTemplate ?: if (size == WidgetSize.SMALL) R.string.widget_add_preview_small_a11y else R.string.widget_add_preview_medium_a11y
    return stringResource(template, widgetSentence)
}

/**
 * O pequeno (`widget_small`): o Lumi no canto de cima, as bolinhas (ou a lua) à direita dele e, embaixo, o rótulo e
 * a meta. Fonte grande: o Lumi de 40 dp e sem o rótulo; no estado inicial, sem o Lumi e com o texto menor.
 */
@Composable
private fun SmallPreview(
    state: WidgetState,
    largeFont: Boolean,
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val showsLumi = state is WidgetState.Goal || !largeFont
                if (showsLumi) {
                    PreviewLumi(
                        drawable = state.lumi.drawable,
                        size = dimensionResource(if (largeFont) R.dimen.widget_lumi_large_font else R.dimen.widget_lumi),
                    )
                }
                if (state is WidgetState.Goal) {
                    Spacer(Modifier.weight(1f))
                    if (state.met) Moon() else GoalDots(state)
                }
            }
        }
        when (state) {
            is WidgetState.Goal -> {
                if (!largeFont) GoalLabel(state)
                GoalText(state)
            }
            WidgetState.Start ->
                if (largeFont) {
                    PreviewText(
                        text = stringResource(R.string.widget_start),
                        style = MoonglishTypography.supporting.copy(fontWeight = FontWeight.Medium),
                        maxLines = 4,
                    )
                } else {
                    PreviewText(text = stringResource(R.string.widget_start), style = MoonglishTypography.itemTitle, maxLines = 3)
                }
        }
    }
}

/** O médio (`widget_medium`): à esquerda o rótulo, a meta com as bolinhas e a sequência; à direita o Lumi e o botão. */
@Composable
private fun MediumGoal(state: WidgetState.Goal) {
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            GoalLabel(state)
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoalText(state, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(dimensionResource(R.dimen.widget_goal_row_gap)))
                if (state.met) Moon() else GoalDots(state)
            }
            Spacer(Modifier.weight(1f))
            if (state.showsStreak) StreakRow(state.streak)
        }
        Spacer(Modifier.width(dimensionResource(R.dimen.widget_medium_gap)))
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.End) {
            Box(Modifier.weight(1f).width(dimensionResource(R.dimen.widget_lumi)), contentAlignment = Alignment.TopEnd) {
                PreviewLumi(drawable = state.lumi.drawable, size = dimensionResource(R.dimen.widget_lumi))
            }
            LessonButton()
        }
    }
}

/** O médio com a fonte grande (`widget_medium_large_font`): meta (com a lua), sequência e botão, um por linha. */
@Composable
private fun MediumGoalLargeFont(state: WidgetState.Goal) {
    val rowGap = dimensionResource(R.dimen.widget_large_font_row_gap)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(rowGap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalText(state, modifier = Modifier.weight(1f, fill = false))
            if (state.met) {
                Spacer(Modifier.width(dimensionResource(R.dimen.widget_goal_row_gap)))
                Moon()
            }
        }
        if (state.showsStreak) StreakRow(state.streak)
        LessonButton()
    }
}

/** O médio antes do teste de nível: o Lumi e "Abra o Moonglish para começar", sem botão. */
@Composable
private fun MediumStart(largeFont: Boolean) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        PreviewLumi(
            drawable = WidgetState.Start.lumi.drawable,
            size = dimensionResource(if (largeFont) R.dimen.widget_lumi_large_font else R.dimen.widget_lumi_start_medium),
        )
        Spacer(Modifier.width(dimensionResource(R.dimen.widget_medium_gap)))
        PreviewText(
            text = stringResource(R.string.widget_start),
            style = MoonglishTypography.itemTitle,
            maxLines = 3,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PreviewLumi(
    @DrawableRes drawable: Int,
    size: Dp,
) {
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(size).testTag(WidgetPreviewTestTags.LUMI),
    )
}

/** "Meta de hoje" ou "Meta cumprida": `supporting` em `on-surface-variant`, uma linha. */
@Composable
private fun GoalLabel(state: WidgetState.Goal) {
    PreviewText(
        text = stringResource(if (state.met) R.string.widget_goal_met_label else R.string.widget_goal_label),
        style = MoonglishTypography.supporting,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.testTag(WidgetPreviewTestTags.LABEL),
    )
}

/** "1 de 3 lições": `item-title` em `on-surface`, até 2 linhas. */
@Composable
private fun GoalText(
    state: WidgetState.Goal,
    modifier: Modifier = Modifier,
) {
    PreviewText(
        text = pluralStringResource(R.plurals.widget_goal_progress, state.goal, state.done, state.goal),
        style = MoonglishTypography.itemTitle,
        maxLines = 2,
        modifier = modifier,
    )
}

/** Uma bolinha por lição da meta: cheias as feitas, em `primary`; vazias as que faltam, em `outline`. */
@Composable
private fun GoalDots(state: WidgetState.Goal) {
    val dot = dimensionResource(R.dimen.widget_dot)
    Row(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.widget_dot_gap))) {
        // Até 3, a maior meta que o aluno escolhe, como as 3 bolinhas do widget.
        repeat(state.goal.coerceAtMost(DailyGoalRules.GOAL_OPTIONS.max())) { index ->
            val done = index < state.done
            PreviewSymbol(
                icon = if (done) R.drawable.ic_sym_meta_cheia else R.drawable.ic_sym_meta_vazia,
                tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                size = dot,
            )
        }
    }
}

/** A lua da meta cumprida, no lugar das bolinhas. */
@Composable
private fun Moon() {
    PreviewSymbol(R.drawable.ic_sym_dia_cumprido, MaterialTheme.colorScheme.primary, dimensionResource(R.dimen.widget_moon))
}

/** A chama com "N dias" do médio. */
@Composable
private fun StreakRow(days: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.widget_flame_gap)),
        modifier = Modifier.testTag(WidgetPreviewTestTags.STREAK),
    ) {
        PreviewSymbol(R.drawable.ic_sym_chama, MaterialTheme.colorScheme.primary, dimensionResource(R.dimen.widget_flame))
        PreviewText(text = pluralStringResource(R.plurals.widget_streak, days, days), style = MoonglishTypography.body, maxLines = 1)
    }
}

/** O "Fazer lição" desenhado: liso, `primary` com `on-primary` em `label`, 48 dp de altura e cantos de 16 dp. */
@Composable
private fun LessonButton() {
    Box(
        modifier =
            Modifier
                .heightIn(min = dimensionResource(R.dimen.widget_button_min_height))
                .clip(RoundedCornerShape(dimensionResource(R.dimen.widget_button_corner_radius)))
                .background(MaterialTheme.colorScheme.primary)
                .padding(horizontal = dimensionResource(R.dimen.widget_button_padding_horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        PreviewText(
            text = stringResource(R.string.widget_lesson_button),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PreviewSymbol(
    @DrawableRes icon: Int,
    tint: Color,
    size: Dp,
) {
    Icon(painter = painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

@Composable
private fun PreviewText(
    text: String,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(text = text, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

private val previewStates =
    listOf(
        WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5),
        WidgetState.Goal(done = 0, goal = 3, met = false, streak = 0),
        WidgetState.Goal(done = 3, goal = 3, met = true, streak = 6),
        WidgetState.Start,
    )

@Preview(name = "Prévias do widget, claro", showBackground = true, widthDp = 400)
@Preview(name = "Prévias do widget, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, widthDp = 400)
@Preview(name = "Prévias do widget, fonte 200%", fontScale = 2f, showBackground = true, widthDp = 400)
@Composable
private fun WidgetPreviewPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(MoonglishSpacing.md), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
                previewStates.forEach { state ->
                    WidgetPreviewStage(WidgetSize.SMALL, state)
                    WidgetPreviewStage(WidgetSize.MEDIUM, state)
                }
            }
        }
    }
}
