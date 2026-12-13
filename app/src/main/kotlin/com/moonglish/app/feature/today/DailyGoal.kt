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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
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
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.reminder.GoalPageReminderCard
import com.moonglish.app.feature.reminder.ReminderCardSlot

/** Tags estáveis da meta do dia em Hoje. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object DailyGoalTestTags {
    /**
     * A faixa de progresso no topo das páginas e dos estados de Hoje: um elemento só para o leitor de
     * tela, com a frase inteira ("Sequência de 0 dias. Meta de hoje: 0 de 1 lição.") como descrição.
     */
    const val STRIP = "today_goal_strip"

    /** A página "Meta do dia cumprida" do feed. */
    const val STOP_PAGE = "today_goal_page"
    const val STOP_TITLE = "today_goal_page_title"

    /** A área que rola da página da meta, abaixo da faixa e da barra de status. */
    const val STOP_CONTENT = "today_goal_page_content"
    const val STOP_MORE = "today_goal_page_more"

    /** "Sequência: 5 dias" na página da meta. */
    const val STOP_STREAK = "today_goal_page_streak"

    /** "Ver sequência" na página da meta, que abre a S-16. */
    const val STOP_SEE_STREAK = "today_goal_page_see_streak"

    /** A frase das lições refeitas na página da meta, quando as lições novas acabaram junto com ela. */
    const val STOP_REDO = "today_goal_page_redo"
}

/**
 * A sequência na faixa do topo ([days], com a chama) e o que o toque na faixa abre ([onOpen], a S-16).
 * Sem [onOpen], a faixa mostra a sequência mas não é botão (atrás do `scrim` da S-11).
 */
@Immutable
data class StripStreak(
    val days: Int,
    val onOpen: (() -> Unit)? = null,
)

/**
 * Faixa de progresso do topo de Hoje (estados.md do Progresso diário, seção 5): com a sequência
 * ([streak]), a chama e o número de dias, um ponto separador; depois os pontos da meta (um por lição;
 * feitos cheios em `primary`, a fazer só com contorno em `on-media`) e o "1 de 3", sobre `media-scrim`.
 * Com o número na meta, a marca de concluído no lugar dos pontos e "3 de 3". A chama não muda de cor nem
 * apaga antes da meta de hoje: nada na faixa sinaliza risco.
 *
 * Os números trocam sem animação quando descem (o servidor contou menos, H2) e sobem deslizando, a não
 * ser com "Remover animações". Leitor de tela: um elemento só, "Sequência de 5 dias. Meta de hoje: 1 de
 * 3 lições."; com [StripStreak.onOpen], é um botão ("Abre a sequência") de 48 dp de altura (o desenho tem
 * 32), com a dica no toque longo. Com fonte grande, a sequência fica numa linha e a meta na outra.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyGoalStrip(
    progress: DailyGoalProgress,
    modifier: Modifier = Modifier,
    streak: StripStreak? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val media = MoonglishTheme.extendedColors
    val reached = progress.goalReached
    val shown = progress.shownCompleted
    val goalSentence =
        pluralStringResource(
            if (reached) R.plurals.today_goal_progress_met_a11y else R.plurals.today_goal_progress_a11y,
            progress.goal,
            shown,
            progress.goal,
        )
    val description =
        if (streak == null) {
            goalSentence
        } else {
            val streakSentence = pluralStringResource(R.plurals.today_progress_a11y_streak, pluralQuantity(streak.days), streak.days)
            stringResource(R.string.today_progress_a11y_join, streakSentence, goalSentence)
        }
    val hint = stringResource(R.string.today_progress_hint)
    val onOpen = streak?.onOpen
    Box(
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .testTag(DailyGoalTestTags.STRIP)
                .clearAndSetSemantics {
                    contentDescription = description
                    if (onOpen != null) {
                        role = Role.Button
                        onClick(label = hint) {
                            onOpen()
                            true
                        }
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        val content: @Composable () -> Unit = {
            StripContent(progress = progress, streak = streak, onMedia = media.onMedia, reducedMotion = reducedMotion)
        }
        if (onOpen == null) {
            Box(Modifier.clip(MoonglishRadius.full).background(media.mediaScrim)) { content() }
        } else {
            // A dica não entra no que o leitor de tela lê: a faixa já diz "Abre a sequência".
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text(text = hint, style = MoonglishTypography.label) } },
                state = rememberTooltipState(),
            ) {
                Surface(onClick = onOpen, shape = MoonglishRadius.full, color = media.mediaScrim, contentColor = media.onMedia) {
                    content()
                }
            }
        }
    }
}

/** O desenho da faixa (32 dp de altura): a sequência, o separador, os pontos e o número da meta. */
@Composable
private fun StripContent(
    progress: DailyGoalProgress,
    streak: StripStreak?,
    onMedia: Color,
    reducedMotion: Boolean,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val padding =
        Modifier
            .heightIn(min = MoonglishSpacing.xl)
            .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs)
    val streakPart: @Composable () -> Unit = {
        if (streak != null) StripStreakCount(days = streak.days, color = onMedia, reducedMotion = reducedMotion)
    }
    val goalPart: @Composable () -> Unit = { StripGoal(progress = progress, onMedia = onMedia, reducedMotion = reducedMotion) }
    if (largeFont && streak != null) {
        // Fonte grande: a sequência numa linha, a meta na outra.
        Column(modifier = padding, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) { streakPart() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                goalPart()
            }
        }
    } else {
        Row(
            modifier = padding,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            if (streak != null) {
                streakPart()
                // O ponto separador, decorativo.
                Box(Modifier.size(MoonglishSpacing.xs).clip(MoonglishRadius.full).background(onMedia))
            }
            goalPart()
        }
    }
}

/** A chama e o número de dias da sequência; o número sobe deslizando e desce na hora. */
@Composable
private fun StripStreakCount(
    days: Int,
    color: Color,
    reducedMotion: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
        Icon(
            painter = painterResource(R.drawable.ic_local_fire_department),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
        AnimatedContent(
            targetState = days,
            transitionSpec = { goalCountTransition(initialState, targetState, reducedMotion) },
            label = "streak_count",
        ) { count ->
            Text(text = count.toString(), style = MoonglishTypography.label, color = color)
        }
    }
}

/** Os pontos (ou a marca de concluído) e o "1 de 3". */
@Composable
private fun StripGoal(
    progress: DailyGoalProgress,
    onMedia: Color,
    reducedMotion: Boolean,
) {
    val shown = progress.shownCompleted
    if (progress.goalReached) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
    } else {
        GoalDots(done = shown, goal = progress.goal, todo = onMedia)
    }
    GoalCount(shown = shown, goal = progress.goal, color = onMedia, reducedMotion = reducedMotion)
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
    streak: StripStreak?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) return
    DailyGoalStrip(
        progress = progress,
        streak = streak,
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
 *
 * Com [notice] (o aviso da abertura, seção 6), o cartão fica logo abaixo da faixa, por cima do conteúdo.
 */
@Composable
internal fun GoalStripColumn(
    progress: DailyGoalProgress?,
    modifier: Modifier = Modifier,
    streak: StripStreak? = null,
    notice: NoticeSlot? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        TopGoalStrip(progress, streak)
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (progress != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        ) {
            content()
            if (notice != null) {
                StreakNoticeCard(
                    slot = notice,
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .then(if (progress == null) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
                            .padding(horizontal = MoonglishSpacing.md),
                )
            }
        }
    }
}

/**
 * Página "Meta do dia cumprida" do feed (estados.md do Progresso diário, seção 5), logo depois da lição que
 * cumpriu a meta: o Lumi comemorando parado (a comemoração animada já tocou na S-11; decorativo), o título,
 * o apoio e "Mais uma lição". É um ponto de parada (Q2): deslizar para cima não passa dela; só o botão (ou
 * a ação "Próxima lição" do leitor de tela) segue para a próxima lição. Com a sequência ([streak]), a
 * linha "Sequência: 5 dias" e "Ver sequência", que abre a S-16.
 *
 * Com as lições novas esgotadas na mesma lição que cumpriu a meta ([newLessonsEnded]), a página de fim
 * não aparece: o apoio ganha a frase das lições refeitas e "Mais uma lição" leva à primeira refeita.
 *
 * Lembrete (ticket 04, Q7): para quem recusou o lembrete num dia anterior, a oferta única ([reminder]) no
 * fim da página, uma vez.
 */
@Composable
internal fun GoalStopPageContent(
    progress: DailyGoalProgress?,
    onMoreLesson: () -> Unit,
    titleFocus: FocusRequester,
    modifier: Modifier = Modifier,
    streak: StripStreak? = null,
    notice: NoticeSlot? = null,
    newLessonsEnded: Boolean = false,
    reminder: ReminderCardSlot? = null,
) {
    val nextAction = stringResource(R.string.lesson_menu_next)
    GoalStripColumn(
        progress = progress,
        streak = streak,
        notice = notice,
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
        GoalStopColumn(onMoreLesson, titleFocus, streak, newLessonsEnded, reminder)
    }
}

/** O Lumi, o título, o apoio, a sequência, "Mais uma lição" e "Ver sequência", abaixo da barra de status e da faixa. */
@Composable
private fun GoalStopColumn(
    onMoreLesson: () -> Unit,
    titleFocus: FocusRequester,
    streak: StripStreak?,
    newLessonsEnded: Boolean,
    reminder: ReminderCardSlot?,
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
                modifier = if (streak == null && !newLessonsEnded) Modifier.padding(bottom = MoonglishSpacing.sm) else Modifier,
            )
            if (newLessonsEnded) {
                Text(
                    text = stringResource(R.string.today_goal_body_redo),
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .then(if (streak == null) Modifier.padding(bottom = MoonglishSpacing.sm) else Modifier)
                            .testTag(DailyGoalTestTags.STOP_REDO),
                )
            }
            if (streak != null) {
                Text(
                    text = pluralStringResource(R.plurals.today_goal_streak, pluralQuantity(streak.days), streak.days),
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = MoonglishSpacing.sm).testTag(DailyGoalTestTags.STOP_STREAK),
                )
            }
            Button(
                onClick = onMoreLesson,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(DailyGoalTestTags.STOP_MORE),
            ) {
                Text(text = stringResource(R.string.today_goal_more), style = MoonglishTypography.label)
            }
            streak?.onOpen?.let { open ->
                TextButton(
                    colors = MoonglishComponentDefaults.textButtonColors(),
                    onClick = open,
                    modifier =
                        Modifier
                            .heightIn(min = MoonglishSize.touchMin)
                            .testTag(DailyGoalTestTags.STOP_SEE_STREAK),
                ) {
                    Text(text = stringResource(R.string.today_goal_see_streak), style = MoonglishTypography.label)
                }
            }
            // A oferta única do lembrete para quem recusou num dia anterior (seção 7, Q7), no fim da página.
            reminder?.let { GoalPageReminderCard(slot = it, modifier = Modifier.padding(top = MoonglishSpacing.sm)) }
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

@Preview(name = "Faixa com a sequência, 5 dias e 1 de 3")
@Composable
private fun DailyGoalStripStreakPreview() {
    MoonglishTheme(darkTheme = true) {
        DailyGoalStrip(
            DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
            streak = StripStreak(5, onOpen = {}),
            reducedMotion = true,
        )
    }
}

@Preview(name = "Faixa com a sequência, aluno novo, fonte 200%", fontScale = 2f)
@Composable
private fun DailyGoalStripStreakLargeFontPreview() {
    MoonglishTheme(darkTheme = true) {
        DailyGoalStrip(DailyGoalProgress.NEW_LEARNER, streak = StripStreak(0, onOpen = {}), reducedMotion = true)
    }
}

@Preview(name = "Meta do dia cumprida, com a sequência", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GoalStopPageStreakPreview() {
    MoonglishTheme(darkTheme = true) {
        GoalStopPageContent(
            progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
            onMoreLesson = {},
            titleFocus = remember { FocusRequester() },
            streak = StripStreak(5, onOpen = {}),
        )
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

@Preview(name = "Meta do dia cumprida com as lições novas esgotadas", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Meta do dia cumprida com as lições novas esgotadas, fonte 200%", fontScale = 2f)
@Composable
private fun GoalStopPageRedoPreview() {
    MoonglishTheme(darkTheme = true) {
        GoalStopPageContent(
            progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
            onMoreLesson = {},
            titleFocus = remember { FocusRequester() },
            streak = StripStreak(5, onOpen = {}),
            newLessonsEnded = true,
        )
    }
}
