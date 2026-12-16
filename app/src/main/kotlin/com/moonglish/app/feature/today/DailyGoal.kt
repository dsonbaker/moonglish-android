package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.R
import com.moonglish.app.data.progress.CountChange
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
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
 * Faixa de progresso do topo de Hoje (estados.md do Progresso diário, seção 5; identidade nova, 06b): com a
 * sequência ([streak]), a chama e o número de dias, um ponto separador; depois as bolinhas da meta (uma por
 * lição; feitas cheias em `primary`, a fazer só o anel em `on-media`) e o "1 de 3", numa pílula de fundo
 * `media-background` opaco (o vídeo claro não apaga as bolinhas). Com a meta cumprida, a lua cheia do dia
 * cumprido no lugar das bolinhas e "3 de 3". A chama fica acesa (`reward`) com a sequência de pé, também com
 * a meta de hoje aberta (nada sinaliza risco), e apagada (`outline`) com a sequência 0. O feed é sempre escuro:
 * a faixa usa os papéis do tema escuro, igual nos dois temas.
 *
 * Os números trocam na hora quando descem ou ficam iguais (H2) e, quando sobem, a faixa anima uma vez
 * ([StripMotion]): a bolinha nova enche e pula (700 ms); na meta cumprida, as bolinhas viram a lua, a chama
 * pula e o número sobe (850 ms); na primeira meta, a chama acende de baixo para cima (1,2 s). Com "Remover
 * animações", o estado novo esmaece em 200 ms. Leitor de tela: um elemento só, "Sequência de 5 dias. Meta de
 * hoje: 1 de 3 lições."; com [StripStreak.onOpen], é um botão ("Abre a sequência") de 48 dp de altura (o
 * desenho tem 32), com a dica no toque longo. Com fonte grande, a sequência fica numa linha e a meta na outra.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyGoalStrip(
    progress: DailyGoalProgress,
    modifier: Modifier = Modifier,
    streak: StripStreak? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    MoonglishTheme(darkTheme = true) {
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
        // A animação da subida: decidida quando os números mudam, comparando com os da tela até aqui.
        val now = StripValues(days = streak?.days, done = shown, reached = reached)
        var seen by remember { mutableStateOf(now) }
        val rise = remember(now) { StripMotion.rise(seen, now) }
        LaunchedEffect(now) { seen = now }
        val clock = rememberMotionClock(key = now, end = rise?.end ?: 0L, play = rise != null && !reducedMotion)
        val fade = remember(now) { Animatable(if (rise != null && reducedMotion) 0f else 1f) }
        LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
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
                StripContent(
                    progress = progress,
                    streak = streak,
                    onMedia = media.onMedia,
                    reducedMotion = reducedMotion,
                    rise = rise,
                    clock = clock,
                    fade = { fade.value },
                )
            }
            if (onOpen == null) {
                Box(Modifier.clip(MoonglishRadius.full).background(media.mediaBackground)) { content() }
            } else {
                // A dica não entra no que o leitor de tela lê: a faixa já diz "Abre a sequência".
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                    tooltip = { PlainTooltip { Text(text = hint, style = MoonglishTypography.label) } },
                    state = rememberTooltipState(),
                ) {
                    Surface(onClick = onOpen, shape = MoonglishRadius.full, color = media.mediaBackground, contentColor = media.onMedia) {
                        content()
                    }
                }
            }
        }
    }
}

/** Os números que a faixa mostra: a sequência ([days], nula sem ela), as lições feitas e se a meta fechou. */
@Immutable
internal data class StripValues(
    val days: Int?,
    val done: Int,
    val reached: Boolean,
)

/** O que anima quando a faixa sobe (entrega.md, seção 3). */
internal enum class StripRise(
    val end: Long,
) {
    /** Lição feita, meta aberta: a bolinha nova enche e pula, o "1 de 3" sobe. */
    DOT(StripMotion.DOT_END),

    /** A lição que fecha a meta: as bolinhas viram a lua, a chama pula e o número sobe. */
    MET(StripMotion.MET_END),

    /** A primeira meta (sequência 0 para 1): como [MET], e a chama acende de baixo para cima. */
    IGNITE(StripMotion.IGNITE_END),
}

/** Os tempos da faixa (ms) e a regra de quando ela anima: só quando o número sobe (H2). */
internal object StripMotion {
    const val FILL_MILLIS = 350L
    const val DOT_END = 700L
    const val SHRINK_START = 350L
    const val SHRINK_MILLIS = 150L
    const val MOON_START = 400L
    const val MOON_MILLIS = 250L
    const val FLAME_JUMP = 500L
    const val NUMBER_START = 500
    const val MET_END = 850L
    const val IGNITE_START = 500L
    const val IGNITE_MILLIS = 350L
    const val IGNITE_JUMP = 850L
    const val IGNITE_END = 1_200L
    const val DOT_JUMP = 1.15f
    const val FLAME_PEAK = 1.25f
    const val MOON_FROM = 0.5f

    /** A animação de [from] para [to], ou nula quando nada subiu (desceu ou ficou igual: troca na hora). */
    fun rise(
        from: StripValues,
        to: StripValues,
    ): StripRise? =
        when {
            to.reached && !from.reached && (from.days ?: 0) == 0 && (to.days ?: 0) > 0 -> StripRise.IGNITE
            to.reached && !from.reached -> StripRise.MET
            !to.reached && to.done > from.done -> StripRise.DOT
            else -> null
        }
}

/** O desenho da faixa (32 dp de altura): a sequência, o separador, as bolinhas e o número da meta. */
@Composable
private fun StripContent(
    progress: DailyGoalProgress,
    streak: StripStreak?,
    onMedia: Color,
    reducedMotion: Boolean,
    rise: StripRise?,
    clock: MotionClock,
    fade: () -> Float,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val padding =
        Modifier
            .heightIn(min = MoonglishSpacing.xl)
            .padding(start = STRIP_PADDING_START, end = STRIP_PADDING_END, top = MoonglishSpacing.xs, bottom = MoonglishSpacing.xs)
            .graphicsLayer { alpha = fade() }
    val streakPart: @Composable () -> Unit = {
        if (streak != null) {
            StripStreakCount(days = streak.days, color = onMedia, reducedMotion = reducedMotion, rise = rise, clock = clock)
        }
    }
    val goalPart: @Composable () -> Unit = {
        StripGoal(progress = progress, onMedia = onMedia, reducedMotion = reducedMotion, rise = rise, clock = clock)
    }
    if (largeFont && streak != null) {
        // Fonte grande: a sequência numa linha, a meta na outra.
        Column(modifier = padding, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) { streakPart() }
            Row(verticalAlignment = Alignment.CenterVertically) { goalPart() }
        }
    } else {
        Row(modifier = padding, verticalAlignment = Alignment.CenterVertically) {
            if (streak != null) {
                streakPart()
                // O ponto separador, decorativo: 4 dp, `on-media` a 70%, 8 dp de cada lado.
                Box(
                    Modifier
                        .padding(horizontal = MoonglishSpacing.sm)
                        .size(MoonglishSpacing.xs)
                        .clip(MoonglishRadius.full)
                        .background(onMedia.copy(alpha = SEPARATOR_ALPHA)),
                )
            }
            goalPart()
        }
    }
}

/**
 * A chama (20 dp) e o número de dias: acesa em `reward` com a sequência de pé, apagada em `outline` com 0. Na
 * meta cumprida, a chama pula e o número sobe; na primeira, a chama acende de baixo para cima antes do pulo.
 */
@Composable
private fun StripStreakCount(
    days: Int,
    color: Color,
    reducedMotion: Boolean,
    rise: StripRise?,
    clock: MotionClock,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val jumpAt = if (rise == StripRise.IGNITE) StripMotion.IGNITE_JUMP else StripMotion.FLAME_JUMP
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.graphicsLayer {
                val s = if (rise == StripRise.MET || rise == StripRise.IGNITE) clock.jump(jumpAt, StripMotion.FLAME_PEAK) else 1f
                scaleX = s
                scaleY = s
            },
        ) {
            Symbol(R.drawable.ic_sym_chama, colors.outline, STRIP_FLAME, Modifier.testTag(StreakIdentityTestTags.FLAME_OFF))
            if (days > 0) {
                Symbol(
                    R.drawable.ic_sym_chama,
                    extended.reward,
                    STRIP_FLAME,
                    Modifier
                        .revealFromBottom {
                            if (rise == StripRise.IGNITE) clock.eased(StripMotion.IGNITE_START, StripMotion.IGNITE_MILLIS) else 1f
                        }.testTag(StreakIdentityTestTags.FLAME_LIT),
                )
            }
        }
        AnimatedContent(
            targetState = days,
            transitionSpec = {
                goalCountTransition(
                    initialState,
                    targetState,
                    reducedMotion,
                    delayMillis = if (rise == StripRise.MET || rise == StripRise.IGNITE) StripMotion.NUMBER_START else 0,
                )
            },
            label = "streak_count",
            modifier = Modifier.padding(start = STRIP_FLAME_GAP),
        ) { count ->
            Text(text = count.toString(), style = MoonglishTypography.label, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

/** As bolinhas (ou a lua cheia do dia cumprido) e o "1 de 3". */
@Composable
private fun StripGoal(
    progress: DailyGoalProgress,
    onMedia: Color,
    reducedMotion: Boolean,
    rise: StripRise?,
    clock: MotionClock,
) {
    val shown = progress.shownCompleted
    val reward = MoonglishTheme.extendedColors.reward
    val closes = rise == StripRise.MET || rise == StripRise.IGNITE
    // Lidos por derivedStateOf (06e): a faixa só recompõe quando a animação muda de fase, não a cada quadro do
    // relógio; o momento de cada peça é lido nos lambdas de desenho.
    val closing by remember(clock, closes) { derivedStateOf { closes && clock.running } }
    val shrinking by remember(clock, closes) {
        derivedStateOf { closes && clock.running && clock.elapsed < StripMotion.SHRINK_START + StripMotion.SHRINK_MILLIS }
    }
    Box(
        modifier = Modifier.animateContentSize(tween(STRIP_WIDTH_MILLIS, easing = MoonglishEasing.Enter)),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (!progress.goalReached || shrinking) {
            // Na lição que fecha a meta, as bolinhas cheias encolhem presas na esquerda e esmaecem.
            GoalDots(
                done = if (progress.goalReached) progress.goal else shown,
                goal = progress.goal,
                todo = onMedia,
                modifier =
                    Modifier.graphicsLayer {
                        val shrink =
                            if (closing) 1f - clock.eased(StripMotion.SHRINK_START, StripMotion.SHRINK_MILLIS, MoonglishEasing.Exit) else 1f
                        scaleX = shrink
                        scaleY = shrink
                        alpha = shrink
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
                filling = if (rise == StripRise.DOT || closing) (if (progress.goalReached) progress.goal else shown) - 1 else null,
                fill = { clock.eased(0L, StripMotion.FILL_MILLIS) },
                jump = { if (rise == StripRise.DOT) clock.jump(StripMotion.FILL_MILLIS, StripMotion.DOT_JUMP) else 1f },
            )
        }
        if (progress.goalReached) {
            Symbol(
                R.drawable.ic_sym_dia_cumprido,
                reward,
                STRIP_MOON,
                Modifier
                    .graphicsLayer {
                        if (closing) {
                            val grown = clock.eased(StripMotion.MOON_START, StripMotion.MOON_MILLIS)
                            val s = StripMotion.MOON_FROM + (1f - StripMotion.MOON_FROM) * grown
                            scaleX = s
                            scaleY = s
                            alpha = grown
                        }
                    }.testTag(StreakIdentityTestTags.GOAL_MOON),
            )
        }
    }
    GoalCount(
        shown = shown,
        goal = progress.goal,
        color = onMedia,
        reducedMotion = reducedMotion,
        modifier = Modifier.padding(start = STRIP_GOAL_GAP),
    )
}

/**
 * As bolinhas da meta (14 dp, 4 dp entre elas): [done] cheias (`meta-cheia` em `primary`) e o resto vazias
 * (`meta-vazia` em [todo]). Cor nunca é o único sinal: cheia contra anel, e o número está sempre ao lado.
 * Decorativas. [filling] é a bolinha que está enchendo agora: o disco cheio cresce de 0 a 100% ([fill]) por
 * cima do anel, que esmaece, e depois pula ([jump]).
 */
@Composable
internal fun GoalDots(
    done: Int,
    goal: Int,
    todo: Color,
    modifier: Modifier = Modifier,
    filling: Int? = null,
    fill: () -> Float = { 1f },
    jump: () -> Float = { 1f },
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
        repeat(goal) { index ->
            val isDone = index < done
            Box(Modifier.testTag(StreakIdentityTestTags.goalDot(index, isDone)), contentAlignment = Alignment.Center) {
                if (index == filling) {
                    Symbol(R.drawable.ic_sym_meta_vazia, todo, GOAL_DOT, Modifier.graphicsLayer { alpha = 1f - fill() })
                    Symbol(
                        R.drawable.ic_sym_meta_cheia,
                        primary,
                        GOAL_DOT,
                        Modifier.graphicsLayer {
                            val s = fill() * jump()
                            scaleX = s
                            scaleY = s
                        },
                    )
                } else if (isDone) {
                    Symbol(R.drawable.ic_sym_meta_cheia, primary, GOAL_DOT)
                } else {
                    Symbol(R.drawable.ic_sym_meta_vazia, todo, GOAL_DOT)
                }
            }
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
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

/**
 * Subir anima (o antigo sai para cima e o novo entra de baixo, 350 ms com a curva de entrada, a partir de
 * [delayMillis]); descer ou ficar igual troca na hora (H2). Com "Remover animações", esmaece em 200 ms.
 */
internal fun goalCountTransition(
    from: Int,
    to: Int,
    reducedMotion: Boolean,
    delayMillis: Int = 0,
): ContentTransform =
    when (DailyGoalRules.countChange(from, to)) {
        CountChange.UP ->
            if (reducedMotion) {
                fadeIn(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) togetherWith
                    fadeOut(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            } else {
                val move = tween<IntOffset>(MoonglishMotion.MEDIUM_MILLIS, delayMillis = delayMillis, easing = MoonglishEasing.Enter)
                val fadeSpec = tween<Float>(MoonglishMotion.MEDIUM_MILLIS, delayMillis = delayMillis, easing = MoonglishEasing.Enter)
                (slideInVertically(move) { it } + fadeIn(fadeSpec)) togetherWith (slideOutVertically(move) { -it } + fadeOut(fadeSpec))
            }
        CountChange.DOWN, CountChange.SAME -> EnterTransition.None togetherWith ExitTransition.None
    }

/** Recuo da pílula: 10 dp à esquerda e 14 dp à direita (entrega.md, seção 3). */
private val STRIP_PADDING_START = MoonglishSpacing.sm + MoonglishSpacing.xs / 2
private val STRIP_PADDING_END = MoonglishSpacing.md - MoonglishSpacing.xs / 2

/** Chama de 20 dp com 6 dp até o número; bolinhas de 14 dp; lua de 18 dp; 6 dp até o "2 de 3". */
private val STRIP_FLAME = MoonglishSpacing.md + MoonglishSpacing.xs
private val STRIP_FLAME_GAP = MoonglishSpacing.xs + MoonglishSpacing.xs / 2
internal val GOAL_DOT = MoonglishSpacing.md - MoonglishSpacing.xs / 2
internal val STRIP_MOON = MoonglishSpacing.md + MoonglishSpacing.xs / 2
private val STRIP_GOAL_GAP = MoonglishSpacing.xs + MoonglishSpacing.xs / 2

/** A largura do grupo da meta indo das bolinhas à lua: 300 ms. */
private const val STRIP_WIDTH_MILLIS = 300

/** O ponto separador: `on-media` a 70%. */
private const val SEPARATOR_ALPHA = 0.7f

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
                expression = MascotExpression.LESSON_CELEBRATION,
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
            MoonglishPrimaryButton(
                text = stringResource(R.string.today_goal_more),
                onClick = onMoreLesson,
                modifier = Modifier.testTag(DailyGoalTestTags.STOP_MORE),
            )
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
