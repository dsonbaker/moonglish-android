package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.reminder.ReminderOfferCard
import kotlinx.coroutines.delay
import java.time.LocalTime

/** Tags estáveis da S-11. */
object LessonCompletedTestTags {
    const val CARD = "lesson_done_card"
    const val TITLE = "lesson_done_title"
    const val SCORE = "lesson_done_score"
    const val REDUCTION = "lesson_done_reduction"
    const val NEXT = "lesson_done_next"
    const val LAST_LESSON = "lesson_done_last_lesson"
    const val SYNC_NOTE = "lesson_done_sync_note"

    /** A região da nota de envio sem nota: já na árvore, vazia, para a nota ser anunciada quando chegar. */
    const val SYNC_NOTE_REGION = "lesson_done_sync_note_region"

    const val SCRIM = "lesson_done_scrim"

    /** "+20 XP": o XP que a lição rendeu (Progresso diário H2). */
    const val XP = "lesson_done_xp"

    /** O bloco "Meta de hoje 2 de 3" da lição comum. */
    const val GOAL = "lesson_done_goal"

    /** A variação da lição que cumpre a meta: "3 de 3 lições hoje". */
    const val GOAL_MET_COUNT = "lesson_done_goal_met_count"

    /** A linha "Lição concluída · Acertos: 2 de 2 · +20 XP" da variação que cumpre a meta. */
    const val GOAL_MET_LESSON = "lesson_done_goal_met_lesson"

    /** "Mais uma lição", na lição que cumpre a meta. */
    const val MORE = "lesson_done_more"

    /** O bloco "Sequência 4 dias" da lição comum, ao lado da meta. */
    const val STREAK = "lesson_done_streak"

    /** A sequência subindo ("4 → 5 dias") na lição que cumpre a meta. */
    const val GOAL_MET_STREAK = "lesson_done_goal_met_streak"
}

/**
 * S-11 Lição concluída (estados.md seção 12): confirmação curta sobre a parte de baixo da página, com o
 * vídeo pausado e escurecido por trás (`scrim`). Não é modal: nada aqui recebe o arrasto, então o feed
 * continua deslizando e o cartão some com a página (a lição recomeça na volta, H9). Sem pedido de avaliação.
 *
 * O cartão traz o Lumi comemorando à esquerda do título (a comemoração toca uma vez, decorativa, sem
 * receber toque), "Lição concluída" com os acertos da primeira tentativa (D5), a redução entendida e
 * "Próxima lição" ([onNextLesson], a seguinte na ordem fixa, D5); na última lição, sem o botão, o aviso
 * de que era a última. Com a conclusão esperando a rede ou o reenvio, a nota discreta acima do botão.
 *
 * Progresso diário (estados.md seção 7): o título traz o XP da lição ([xpEarned], "+20 XP") e, com a meta
 * ([goal]), os blocos "Meta de hoje 2 de 3" e "Sequência 4 dias" lado a lado (um embaixo do outro com
 * fonte grande). Na lição que cumpre a meta ([DailyGoalOutcome.metNow]), o cartão vira "Meta do dia
 * cumprida": o Lumi maior e centralizado, "3 de 3 lições hoje", a sequência subindo, a linha da lição e
 * "Mais uma lição" (em [onNextLesson]), sem "Ou deslize para cima." (deslizar para na página da meta).
 * O cartão não muda enquanto está na tela: [goal] é o cálculo do aparelho no fim da lição e [xpEarned], o XP
 * de quando o cartão apareceu, mesmo que o servidor mande outro número depois. Atrás do
 * `scrim`, a faixa do topo ([goalStrip], com a sequência [stripStreak]), com o selo "Concluída" logo abaixo.
 *
 * Lembrete diário (ticket 04, estados.md seção 7): na 2ª conclusão depois da atualização, o card "Ativar
 * lembrete" ([reminder]) entra abaixo da redução e antes do botão; na lição que cumpre a meta, abaixo de
 * "Meta do dia cumprida" (L9).
 *
 * Lição refeita (Progresso diário H5): o XP é o que veio, inclusive "+0 XP" quando nenhum exercício era novo,
 * sem destaque. Sem [lastLessonNote], uma refeita sem [onNextLesson] não diz que era a última lição nova
 * nem convida a deslizar. No feed de Hoje, a última refeita leva à página "Você fez todas as lições novas"
 * de novo (L32).
 *
 * Entrada: sobe em 350 ms; com "Remover animações", esmaece em 200 ms. O foco vai para o título, lido
 * com os acertos.
 */
@Composable
internal fun LessonCompletedLayout(
    result: LessonResult,
    delivery: CompletionDelivery?,
    reduction: FocusReduction?,
    onNextLesson: (() -> Unit)?,
    completedBadge: Boolean,
    modifier: Modifier = Modifier,
    xpEarned: Int = 0,
    goal: DailyGoalOutcome? = null,
    goalStrip: DailyGoalProgress? = null,
    stripStreak: Int? = null,
    lastLessonNote: Boolean = true,
    reminder: ReminderCardSlot? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    Box(modifier.fillMaxSize()) {
        // A faixa e o selo ficam atrás do scrim, como o vídeo: o cartão é o que importa agora.
        if (goalStrip != null || completedBadge) {
            Column(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(MoonglishSpacing.md),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                // Atrás do scrim a faixa não é botão: o cartão já mostra a meta e a sequência.
                goalStrip?.let { DailyGoalStrip(it, streak = stripStreak?.let(::StripStreak), reducedMotion = reducedMotion) }
                if (completedBadge) DoneBadge()
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim)
                .testTag(LessonCompletedTestTags.SCRIM),
        )
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = visible,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
                } else {
                    slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { fullHeight -> fullHeight }
                },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            LessonCompletedCard(
                result = result,
                delivery = delivery,
                reduction = reduction,
                onNextLesson = onNextLesson,
                xpEarned = xpEarned,
                goal = goal,
                lastLessonNote = lastLessonNote,
                reminder = reminder,
                reducedMotion = reducedMotion,
                modifier = Modifier.padding(MoonglishSpacing.md),
            )
        }
    }
}

@Composable
private fun LessonCompletedCard(
    result: LessonResult,
    delivery: CompletionDelivery?,
    reduction: FocusReduction?,
    onNextLesson: (() -> Unit)?,
    xpEarned: Int,
    goal: DailyGoalOutcome?,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    lastLessonNote: Boolean = true,
    reminder: ReminderCardSlot? = null,
) {
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    val goalMet = goal?.metNow == true
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MoonglishShapes.large,
        modifier = modifier.fillMaxWidth().testTag(LessonCompletedTestTags.CARD),
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            if (goal != null && goalMet) {
                GoalMetHeader(goal = goal, result = result, xpEarned = xpEarned, titleFocus = titleFocus, reducedMotion = reducedMotion)
            } else {
                LessonHeader(result = result, xpEarned = xpEarned, titleFocus = titleFocus, reducedMotion = reducedMotion)
                goal?.let { GoalAndStreakBlocks(it) }
            }
            reduction?.let { ReductionUnderstood(it) }
            // Card do lembrete na 2ª conclusão (seção 7): abaixo de "Meta do dia cumprida" quando os dois
            // aparecem (L9), antes do botão.
            reminder?.let { ReminderOfferCard(slot = it) }
            // A nota e o botão juntos, sem espaço entre eles: a região vazia da nota não ocupa nada, e com
            // a nota traz o mesmo espaço de antes.
            Column(Modifier.fillMaxWidth()) {
                SyncNote(delivery)
                if (onNextLesson != null) {
                    Button(
                        onClick = onNextLesson,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = MoonglishSize.touchMin)
                                .testTag(if (goalMet) LessonCompletedTestTags.MORE else LessonCompletedTestTags.NEXT),
                    ) {
                        Text(
                            text = stringResource(if (goalMet) R.string.done_more else R.string.done_next),
                            style = MoonglishTypography.label,
                        )
                    }
                } else if (lastLessonNote) {
                    Text(
                        text = stringResource(R.string.done_last_lesson),
                        style = MoonglishTypography.body,
                        modifier = Modifier.testTag(LessonCompletedTestTags.LAST_LESSON),
                    )
                }
            }
            // Na lição que cumpre a meta, deslizar leva à página da meta, o ponto de parada: sem a dica. Sem
            // destino e sem a nota da última lição nova, também sem a dica.
            if (!goalMet && (onNextLesson != null || lastLessonNote)) {
                Text(
                    text = stringResource(R.string.done_swipe_hint),
                    style = MoonglishTypography.supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Lição comum: o Lumi à esquerda de "Lição concluída", com os acertos e o XP, lidos juntos com o título. */
@Composable
private fun LessonHeader(
    result: LessonResult,
    xpEarned: Int,
    titleFocus: FocusRequester,
    reducedMotion: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Mascot(expression = MascotExpression.CELEBRATING, play = true, reducedMotion = reducedMotion)
        Column(
            modifier =
                Modifier
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics(mergeDescendants = true) { heading() }
                    .testTag(LessonCompletedTestTags.TITLE),
        ) {
            Text(text = stringResource(R.string.done_title), style = MoonglishTypography.sectionTitle)
            Text(
                text = stringResource(R.string.done_score, result.correctCount, result.total),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(LessonCompletedTestTags.SCORE),
            )
            // "+0 XP" sem destaque e sem lamento (lição sem acerto, ou refeita sem exercício novo).
            Text(
                text = stringResource(R.string.done_xp, xpEarned),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(LessonCompletedTestTags.XP),
            )
        }
    }
}

/**
 * "Meta de hoje" e, com a sequência, "Sequência" lado a lado; com fonte grande, um embaixo do outro. A
 * sequência é a atual: a de ontem, enquanto a meta de hoje não foi cumprida.
 */
@Composable
private fun GoalAndStreakBlocks(goal: DailyGoalOutcome) {
    val streak = goal.streak
    if (streak == null) {
        GoalBlock(goal, Modifier.fillMaxWidth())
        return
    }
    if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) {
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            GoalBlock(goal, Modifier.fillMaxWidth())
            StreakBlock(streak, Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            GoalBlock(goal, Modifier.weight(1f).fillMaxHeight())
            StreakBlock(streak, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Um bloco da S-11 em `surface-container-high` sobre o cartão, lido como um elemento só. */
@Composable
private fun DoneBlock(
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .clip(MoonglishShapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(MoonglishSpacing.sm)
                .semantics(mergeDescendants = true) {}
                .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Text(text = label, style = MoonglishTypography.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) { content() }
    }
}

/** "Meta de hoje" com os pontos e "2 de 3". */
@Composable
private fun GoalBlock(
    goal: DailyGoalOutcome,
    modifier: Modifier = Modifier,
) {
    val shown = goal.completedToday.coerceAtMost(goal.goal)
    DoneBlock(label = stringResource(R.string.done_goal_label), tag = LessonCompletedTestTags.GOAL, modifier = modifier) {
        GoalDots(done = shown, goal = goal.goal, todo = MaterialTheme.colorScheme.outline)
        Text(text = stringResource(R.string.done_goal_value, shown, goal.goal), style = MoonglishTypography.itemTitle)
    }
}

/** "Sequência" com a chama e "4 dias". */
@Composable
private fun StreakBlock(
    days: Int,
    modifier: Modifier = Modifier,
) {
    DoneBlock(label = stringResource(R.string.done_streak_label), tag = LessonCompletedTestTags.STREAK, modifier = modifier) {
        Icon(
            painter = painterResource(R.drawable.ic_local_fire_department),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
        Text(text = pluralStringResource(R.plurals.done_streak_value, pluralQuantity(days), days), style = MoonglishTypography.itemTitle)
    }
}

/**
 * Na lição que cumpre a meta, a sequência sobe de [before] para [after] quando o Lumi pousa (700 ms): o
 * número antigo sai para cima e o novo entra, em 350 ms. Com "Remover animações", troca por esmaecimento
 * de 200 ms, sem subir. O leitor de tela lê só o valor final ("Sequência: 5 dias").
 */
@Composable
private fun RisingStreak(
    before: Int,
    after: Int,
    reducedMotion: Boolean,
) {
    var shown by remember { mutableIntStateOf(before) }
    LaunchedEffect(after) {
        delay(if (reducedMotion) MoonglishMotion.SHORT_MILLIS.toLong() else LUMI_LANDING_MILLIS)
        shown = after
    }
    val spoken = pluralStringResource(R.plurals.done_goal_met_streak_a11y, pluralQuantity(after), after)
    Row(
        modifier =
            Modifier
                .testTag(LessonCompletedTestTags.GOAL_MET_STREAK)
                .clearAndSetSemantics { text = AnnotatedString(spoken) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_local_fire_department),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
        AnimatedContent(
            targetState = shown,
            transitionSpec = { goalCountTransition(initialState, targetState, reducedMotion) },
            label = "done_streak",
        ) { days ->
            Text(
                text = pluralStringResource(R.plurals.done_streak_value, pluralQuantity(days), days),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Quando o Lumi pousa na comemoração (ficha `celebration-licao-concluida`): a sequência sobe aí. */
private const val LUMI_LANDING_MILLIS = 700L

/**
 * Lição que cumpre a meta: o Lumi comemorando centralizado e maior (96 dp; 64 com fonte grande),
 * "Meta do dia cumprida" com "3 de 3 lições hoje" (o título recebe o foco), o divisor e a linha da lição.
 * Com "Remover animações", o Lumi aparece por esmaecimento ([Mascot]).
 */
@Composable
private fun GoalMetHeader(
    goal: DailyGoalOutcome,
    result: LessonResult,
    xpEarned: Int,
    titleFocus: FocusRequester,
    reducedMotion: Boolean,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val shown = goal.completedToday.coerceAtMost(goal.goal)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Mascot(
            expression = MascotExpression.CELEBRATING,
            play = true,
            reducedMotion = reducedMotion,
            size = if (largeFont) MoonglishSpacing.xl * 2 else MoonglishSize.touchMin * 2,
        )
        Column(
            modifier =
                Modifier
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics(mergeDescendants = true) { heading() }
                    .testTag(LessonCompletedTestTags.TITLE),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.done_goal_met_title),
                style = MoonglishTypography.sectionTitle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = pluralStringResource(R.plurals.done_goal_met_count, goal.goal, shown, goal.goal),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag(LessonCompletedTestTags.GOAL_MET_COUNT),
            )
            // Lida junto com o título: "Meta do dia cumprida. 3 de 3 lições hoje. Sequência: 5 dias."
            goal.streak?.let { after -> RisingStreak(before = goal.streakBefore ?: after, after = after, reducedMotion = reducedMotion) }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        text = stringResource(R.string.done_goal_met_lesson, result.correctCount, result.total, xpEarned),
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(LessonCompletedTestTags.GOAL_MET_LESSON),
    )
}

/**
 * "Redução entendida", a forma e a forma completa e a frase do trecho, em inglês. O leitor de tela lê
 * "Redução entendida: gonna, forma completa going to", com as partes em inglês marcadas como inglês.
 */
@Composable
private fun ReductionUnderstood(reduction: FocusReduction) {
    val spoken = stringResource(R.string.done_reduction_a11y, reduction.form, reduction.fullForm)
    val description = spoken.withEnglish(reduction.form, reduction.fullForm)
    Column(
        modifier =
            Modifier
                .testTag(LessonCompletedTestTags.REDUCTION)
                .clearAndSetSemantics { text = description },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.done_reduction_label),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.done_reduction_value, reduction.form, reduction.fullForm),
            style = MoonglishTypography.itemTitle.copy(localeList = LocaleList(LOCALE_ENGLISH)),
        )
        reduction.phrase?.let { phrase ->
            Text(
                text = stringResource(R.string.done_reduction_phrase, phrase),
                style = MoonglishTypography.body.copy(localeList = LocaleList(LOCALE_ENGLISH)),
            )
        }
    }
}

/**
 * Nota discreta do envio pendente (seção 12, Erro e Offline), anunciada como mensagem de status
 * educada. A região viva já está no cartão desde que ele aparece (a conclusão ainda sem resposta) e a
 * nota entra nela quando o primeiro envio responde: assim o leitor de tela a anuncia.
 */
@Composable
private fun SyncNote(delivery: CompletionDelivery?) {
    val note =
        when (delivery) {
            CompletionDelivery.WAITING_FOR_NETWORK -> R.string.done_sync_offline
            CompletionDelivery.RETRYING -> R.string.done_sync_error
            CompletionDelivery.SENT, CompletionDelivery.REFUSED, null -> null
        }
    PoliteStatusRegion(
        shownTag = LessonCompletedTestTags.SYNC_NOTE,
        emptyTag = LessonCompletedTestTags.SYNC_NOTE_REGION,
        content =
            note?.let { text ->
                {
                    Text(
                        text = stringResource(text),
                        style = MoonglishTypography.supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(MoonglishSpacing.sm))
                }
            },
    )
}

/** [this] com as ocorrências de [parts] marcadas como inglês, para o leitor de tela usar a voz certa. */
private fun String.withEnglish(vararg parts: String): AnnotatedString =
    buildAnnotatedString {
        append(this@withEnglish)
        var from = 0
        parts.forEach { part ->
            val start = this@withEnglish.indexOf(part, startIndex = from)
            if (start >= 0) {
                addStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH)), start, start + part.length)
                from = start + part.length
            }
        }
    }

private const val LOCALE_ENGLISH = "en-US"

private val previewResult = LessonResult(correctCount = 2, total = 2)
private val previewReduction = FocusReduction(id = "previa", form = "gonna", fullForm = "going to")

/** S-11 da lição comum: "Lição concluída", o XP e "Meta de hoje 2 de 3". */
@Preview(name = "S-11 comum", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-11 comum, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun LessonCompletedPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonCompletedCard(
            result = previewResult,
            delivery = CompletionDelivery.SENT,
            reduction = previewReduction,
            onNextLesson = {},
            xpEarned = 20,
            goal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 4, streakBefore = 4),
            reducedMotion = true,
        )
    }
}

/** S-11 da lição que cumpre a meta: "Meta do dia cumprida", "3 de 3 lições hoje" e "Mais uma lição". */
@Preview(name = "S-11 meta cumprida", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-11 meta cumprida, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun LessonCompletedGoalMetPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonCompletedCard(
            result = previewResult,
            delivery = CompletionDelivery.WAITING_FOR_NETWORK,
            reduction = previewReduction,
            onNextLesson = {},
            xpEarned = 20,
            goal = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 5, streakBefore = 4),
            reducedMotion = true,
        )
    }
}

/** S-11 da 2ª conclusão que cumpre a meta: "Meta do dia cumprida" e, embaixo, o card do lembrete (L9). */
@Preview(name = "S-11 meta cumprida com lembrete", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-11 meta cumprida com lembrete, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun LessonCompletedReminderPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonCompletedCard(
            result = previewResult,
            delivery = CompletionDelivery.SENT,
            reduction = previewReduction,
            onNextLesson = {},
            xpEarned = 20,
            goal = DailyGoalOutcome(completedToday = 2, goal = 2, metNow = true, streak = 1, streakBefore = 0),
            reducedMotion = true,
            reminder = ReminderCardSlot(LocalTime.of(19, 30), onEnable = {}, onLater = {}),
        )
    }
}

/** S-11 de uma lição refeita sem exercício novo: "+0 XP", sem destaque, e a meta do dia que ela contou. */
@Preview(name = "S-11 lição refeita, +0 XP", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-11 lição refeita, +0 XP, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun LessonCompletedRedoPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonCompletedCard(
            result = previewResult,
            delivery = CompletionDelivery.SENT,
            reduction = previewReduction,
            onNextLesson = {},
            xpEarned = 0,
            goal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 4, streakBefore = 4),
            reducedMotion = true,
        )
    }
}
