package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.CountChange
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme

/** Tags estáveis da meta do dia em Hoje. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object DailyGoalTestTags {
    /**
     * A faixa de progresso no topo das páginas e dos estados de Hoje: um elemento só para o leitor de
     * tela, com a frase inteira ("Meta de hoje: 0 de 1 lição.") como descrição.
     */
    const val STRIP = "today_goal_strip"

    /** A página "Meta do dia cumprida" do feed. */
    const val STOP_PAGE = "today_goal_page"
    const val STOP_TITLE = "today_goal_page_title"

    /** A área que rola da página da meta, abaixo da faixa e da barra de status. */
    const val STOP_CONTENT = "today_goal_page_content"
    const val STOP_MORE = "today_goal_page_more"
}

/**
 * Faixa de progresso do topo de Hoje (estados.md do Progresso diário, seção 5): os pontos da meta (um por
 * lição; feitos cheios em `primary`, a fazer só com contorno em `on-media`) e o "1 de 3", sobre
 * `media-scrim`. Com o número na meta, a marca de concluído no lugar dos pontos e "3 de 3". Até o ticket
 * 03 a faixa mostra só a meta: sem a sequência e sem o toque que abre a S-16. Nada nela sinaliza risco.
 *
 * O número troca sem animação quando desce (o servidor contou menos, H2) e sobe deslizando, a não ser
 * com "Remover animações". Leitor de tela: um elemento só, "Meta de hoje: 1 de 3 lições."
 *
 * Altura de 48 dp (o desenho tem 32), para não mudar quando a faixa virar botão no ticket 03; com fonte
 * grande, ela cresce com o texto.
 */
@Composable
internal fun DailyGoalStrip(
    progress: DailyGoalProgress,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val media = MoonglishTheme.extendedColors
    val reached = progress.goalReached
    val shown = progress.shownCompleted
    val description =
        pluralStringResource(
            if (reached) R.plurals.today_goal_progress_met_a11y else R.plurals.today_goal_progress_a11y,
            progress.goal,
            shown,
            progress.goal,
        )
    Box(
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .testTag(DailyGoalTestTags.STRIP)
                .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = MoonglishSpacing.xl)
                    .clip(MoonglishRadius.full)
                    .background(media.mediaScrim)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            if (reached) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(MoonglishSpacing.md),
                )
            } else {
                GoalDots(done = shown, goal = progress.goal, todo = media.onMedia)
            }
            GoalCount(
                shown = shown,
                goal = progress.goal,
                color = media.onMedia,
                reducedMotion = reducedMotion,
            )
        }
    }
}

/**
 * Os pontos da meta: [done] cheios em `primary` e o resto só com contorno em [todo]. Cor nunca é o único
 * sinal: cheio contra contorno, e o número está sempre ao lado. Decorativos.
 */
@Composable
internal fun GoalDots(
    done: Int,
    goal: Int,
    todo: Color,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
        repeat(goal) { index ->
            val dot = Modifier.size(MoonglishSpacing.sm).clip(MoonglishRadius.full)
            Box(
                if (index < done) {
                    dot.background(primary)
                } else {
                    dot.border(SegmentedButtonDefaults.BorderWidth, todo, MoonglishRadius.full)
                },
            )
        }
    }
}

/** "1 de 3": sobe deslizando (ou esmaece com "Remover animações"); desce na hora, sem animação de perda. */
@Composable
private fun GoalCount(
    shown: Int,
    goal: Int,
    color: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = shown,
        transitionSpec = { goalCountTransition(initialState, targetState, reducedMotion) },
        label = "goal_count",
        modifier = modifier,
    ) { count ->
        Text(
            text = stringResource(R.string.today_progress_goal, count, goal),
            style = MoonglishTypography.label,
            color = color,
        )
    }
}

/** Subir anima; descer ou ficar igual troca na hora (H2). */
internal fun goalCountTransition(
    from: Int,
    to: Int,
    reducedMotion: Boolean,
): ContentTransform =
    when (DailyGoalRules.countChange(from, to)) {
        CountChange.UP ->
            if (reducedMotion) {
                fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))
            } else {
                (slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { it } + fadeIn(tween(MoonglishMotion.MEDIUM_MILLIS))) togetherWith
                    (slideOutVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { -it } + fadeOut(tween(MoonglishMotion.MEDIUM_MILLIS)))
            }
        CountChange.DOWN, CountChange.SAME -> EnterTransition.None togetherWith ExitTransition.None
    }

/**
 * A faixa no lugar dela: canto de cima à esquerda da página, abaixo da barra de status, com o recuo das
 * outras linhas do topo. Usada nas páginas de fim e nos estados de Hoje (vazio, carregando, erro,
 * offline), sempre com os números da última vez, por [GoalStripColumn].
 */
@Composable
private fun TopGoalStrip(
    progress: DailyGoalProgress?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) return
    DailyGoalStrip(
        progress = progress,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
    )
}

/**
 * A faixa da meta ([TopGoalStrip]) no topo e [content] logo abaixo, numa coluna: com fonte grande a faixa
 * cresce e empurra o conteúdo, que nunca fica por baixo dela. A faixa já ocupa a barra de status, então
 * o conteúdo recebe essa margem como consumida: `statusBars` ou `safeDrawing` aplicados dentro dele não a
 * somam de novo. Sem [progress], só o conteúdo, que cuida da barra de status sozinho.
 */
@Composable
internal fun GoalStripColumn(
    progress: DailyGoalProgress?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        TopGoalStrip(progress)
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (progress != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
            content = content,
        )
    }
}

/**
 * Página "Meta do dia cumprida" do feed (estados.md do Progresso diário, seção 5), logo depois da lição que
 * cumpriu a meta: o Lumi comemorando parado (a comemoração animada já tocou na S-11; decorativo), o título,
 * o apoio e "Mais uma lição". É um ponto de parada (Q2): deslizar para cima não passa dela; só o botão (ou
 * a ação "Próxima lição" do leitor de tela) segue para a próxima lição. "Ver sequência" e a linha da
 * sequência entram com o ticket 03.
 */
@Composable
internal fun GoalStopPageContent(
    progress: DailyGoalProgress?,
    onMoreLesson: () -> Unit,
    titleFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val nextAction = stringResource(R.string.lesson_menu_next)
    GoalStripColumn(
        progress = progress,
        modifier =
            modifier
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .testTag(DailyGoalTestTags.STOP_PAGE)
                .semantics {
                    isTraversalGroup = true
                    customActions =
                        listOf(
                            CustomAccessibilityAction(nextAction) {
                                onMoreLesson()
                                true
                            },
                        )
                },
    ) {
        GoalStopColumn(onMoreLesson, titleFocus)
    }
}

/** O Lumi, o título, o apoio e "Mais uma lição", abaixo da barra de status e da faixa. */
@Composable
private fun GoalStopColumn(
    onMoreLesson: () -> Unit,
    titleFocus: FocusRequester,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag(DailyGoalTestTags.STOP_CONTENT),
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm, Alignment.CenterVertically),
        ) {
            Mascot(
                expression = MascotExpression.CELEBRATING,
                play = false,
                size = MoonglishSize.touchMin * STOP_PAGE_MASCOT_SCALE,
            )
            Text(
                text = stringResource(R.string.today_goal_title),
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics { heading() }
                        .testTag(DailyGoalTestTags.STOP_TITLE),
            )
            Text(
                text = stringResource(R.string.today_goal_body),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = MoonglishSpacing.sm),
            )
            Button(
                onClick = onMoreLesson,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(DailyGoalTestTags.STOP_MORE),
            ) {
                Text(text = stringResource(R.string.today_goal_more), style = MoonglishTypography.label)
            }
        }
    }
}

/** O Lumi da página "Meta do dia cumprida": 120 dp (2,5 vezes o alvo mínimo). */
private const val STOP_PAGE_MASCOT_SCALE = 2.5f

@Preview(name = "Faixa, 1 de 3")
@Composable
private fun DailyGoalStripPreview() {
    MoonglishTheme(darkTheme = true) {
        DailyGoalStrip(DailyGoalProgress(completed = 1, goal = 3, dayMet = false), reducedMotion = true)
    }
}

@Preview(name = "Faixa, meta cumprida, fonte 200%", fontScale = 2f)
@Composable
private fun DailyGoalStripMetPreview() {
    MoonglishTheme(darkTheme = true) {
        DailyGoalStrip(DailyGoalProgress(completed = 3, goal = 3, dayMet = true), reducedMotion = true)
    }
}

@Preview(name = "Meta do dia cumprida", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Meta do dia cumprida, fonte 200%", fontScale = 2f)
@Composable
private fun GoalStopPagePreview() {
    MoonglishTheme(darkTheme = true) {
        GoalStopPageContent(
            progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
            onMoreLesson = {},
            titleFocus = remember { FocusRequester() },
        )
    }
}
