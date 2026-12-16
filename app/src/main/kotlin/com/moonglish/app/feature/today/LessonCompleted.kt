package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.reminder.ReminderOfferCard
import com.moonglish.app.feature.widget.WidgetOfferCard
import com.moonglish.app.feature.widget.WidgetSuggestionSlot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** Tags estáveis da S-11. */
object LessonCompletedTestTags {
    const val CARD = "lesson_done_card"
    const val TITLE = "lesson_done_title"
    const val REDUCTION = "lesson_done_reduction"
    const val NEXT = "lesson_done_next"
    const val LAST_LESSON = "lesson_done_last_lesson"
    const val SYNC_NOTE = "lesson_done_sync_note"

    /** A região da nota de envio sem nota: já na árvore, vazia, para a nota ser anunciada quando chegar. */
    const val SYNC_NOTE_REGION = "lesson_done_sync_note_region"

    const val SCRIM = "lesson_done_scrim"

    /** O bloco "Meta de hoje 2 de 3" da lição comum. */
    const val GOAL = "lesson_done_goal"

    /** A variação da lição que cumpre a meta: "3 de 3 lições hoje". */
    const val GOAL_MET_COUNT = "lesson_done_goal_met_count"

    /** "Mais uma lição", na lição que cumpre a meta. */
    const val MORE = "lesson_done_more"

    /** O bloco "Sequência 4 dias" da lição comum, ao lado da meta. */
    const val STREAK = "lesson_done_streak"

    /** A sequência subindo ("4 → 5 dias") na lição que cumpre a meta. */
    const val GOAL_MET_STREAK = "lesson_done_goal_met_streak"
}

/**
 * S-11 Lição concluída (estados.md seção 12; identidade nova, ticket 05d e prévia 2): a conclusão em tela
 * cheia sobre `surface`, no tema do app, como o painel do exercício. Não é modal: nada aqui consome o
 * arrasto (a rolagem só rola quando o conteúdo não cabe), então o feed continua deslizando e a S-11 some
 * com a página (a lição recomeça na volta, H9). Sem pedido de avaliação.
 *
 * De cima para baixo: a faixa do topo ([goalStrip], com a sequência [stripStreak], sem ser botão) e o selo
 * "Concluída" ([completedBadge], lição refeita), o título, o Lumi grande, os cartões XP, Acertos e Tempo
 * ([CompletionStats], [lessonTimeMillis] medido no aparelho), os blocos da meta, a redução entendida e o
 * lembrete; no pé, a nota de envio, "Próxima lição" ([onNextLesson], a seguinte na ordem fixa, D5) ou, na
 * última lição, o aviso de que era a última, e a dica de deslizar. O título é lido com os valores finais
 * dos cartões e recebe o foco.
 *
 * O Lumi diminui quando falta altura na página (08f, [LessonCompletedColumn]): o pé, com a dica de deslizar ou "Ou
 * deslize para cima.", fica inteiro acima da barra de abas; com altura de sobra, o tamanho da entrega.
 *
 * Variações ([CompletionVariant]): "Lição concluída" com o Lumi comemorando; sem nenhum erro, "Lição perfeita"
 * com a Superlua (também na refeita); na primeira lição do app ([firstLesson]), "Primeira lição concluída",
 * com a Superlua se também foi sem erro.
 *
 * Progresso diário (estados.md seção 7): com a meta ([goal]), os blocos "Meta de hoje 2 de 3" e "Sequência 4
 * dias" lado a lado (um embaixo do outro com fonte grande). Na lição que cumpre a meta
 * ([DailyGoalOutcome.metNow]), o título vira "Meta do dia cumprida" com "3 de 3 lições hoje" e a sequência
 * subindo, e o botão, "Mais uma lição", sem "Ou deslize para cima." (deslizar para na página da meta). A
 * S-11 não muda enquanto está na tela: [goal] é o cálculo do aparelho no fim da lição e [xpEarned], o XP
 * de quando ela apareceu, mesmo que o servidor mande outro número depois.
 *
 * Lembrete diário (ticket 04, estados.md seção 7): na 2ª conclusão depois da atualização, o card "Ativar
 * lembrete" ([reminder]) entra abaixo da redução e antes do botão (L9).
 *
 * Lição refeita (Progresso diário H5): o XP é o que veio, inclusive o cartão "+0" quando nenhum exercício
 * era novo, sem destaque. Sem [lastLessonNote], uma refeita sem [onNextLesson] não diz que era a última lição
 * nova nem convida a deslizar. No feed de Hoje, a última refeita leva à página "Você fez todas as lições
 * novas" de novo (L32).
 *
 * Montagem ([CompletionTimeline], ficha da órbita): a órbita abre a tela por cima de `surface`, o resultado
 * esmaece de 1050 a 1250 ms, o Lumi entra aos 1100 ms, os cartões contam e o botão aparece; tudo em até 3 s,
 * uma vez. Um toque em qualquer lugar pula para o quadro final, sem deixar de valer para o que foi tocado.
 * Com "Remover animações" ou falha ao carregar a órbita, o quadro final por esmaecimento de 200 ms; sem
 * [celebrate] (a S-11 já apareceu nesta visita), o quadro final parado.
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
    widgetOffer: WidgetSuggestionSlot? = null,
    firstLesson: Boolean = false,
    lessonTimeMillis: Long? = null,
    swipeHint: Boolean = false,
    celebrate: Boolean = true,
    reducedMotion: Boolean = rememberReducedMotion(),
    orbitSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_licao_concluida_orbita),
    streakWeek: List<StreakWeekDay> = emptyList(),
    today: () -> LocalDate = LocalDate::now,
    dayUpSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_sequencia_mais_um_dia),
    visitId: String = "",
    dayUp: StreakDayUpSlot = rememberStreakDayUpSlot(),
) {
    // O +1 dia (06b): na lição que fecha a meta e faz a sequência subir, ele aparece em tela cheia quando a
    // S-11 fecha, por qualquer caminho, uma vez por visita. É estado de Hoje (06e, [dayUp], do TodayViewModel): a
    // S-11 só avisa que ele é devido e mostra o que vem pelo botão. Pelo botão, aqui mesmo, e "Continuar" segue
    // para onde o botão levaria; deslizando para fora (também na última lição, sem botão) ou trocando de aba, Hoje
    // vê a S-11 sair pelo estado da Lição e o mostra por cima do que veio ([StreakDayUpOverlay]).
    val request =
        goal?.takeIf { StreakDayUpMotion.shows(it.metNow, it.streakBefore, it.streak) }?.let {
            StreakDayUpRequest(days = it.streak ?: 0, before = it.streakBefore ?: 0, week = streakWeek, today = today())
        }
    val latestDayUp by rememberUpdatedState(dayUp)
    LaunchedEffect(visitId, request) { request?.let { latestDayUp.onEarned(visitId, it) } }
    val mine = dayUp.current?.takeIf { it.visitId == visitId }
    val next: (() -> Unit)? =
        onNextLesson?.let { go ->
            {
                // Devido, o +1 dia aparece por cima e o botão espera "Continuar"; um segundo toque antes de ele
                // aparecer não segue.
                if (mine?.phase == StreakDayUpPhase.OWED) dayUp.onButton(visitId) else go()
            }
        }
    if (mine?.phase == StreakDayUpPhase.OVER_S11) {
        StreakDayUpCelebration(
            days = mine.request.days,
            before = mine.request.before,
            week = mine.request.week,
            today = mine.request.today,
            onContinue = {
                dayUp.onClose()
                onNextLesson?.invoke()
            },
            reducedMotion = reducedMotion,
            spec = dayUpSpec,
        )
    }
    val variant = remember { CompletionVariant.of(result, firstLesson) }
    val celebration = rememberCompletionCelebration(variant, celebrate, reducedMotion)
    val anchor = remember { LumiSlotAnchor() }
    MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
        Box(
            modifier
                .fillMaxSize()
                .onGloballyPositioned { anchor.origin = it.positionInRoot() }
                .skipCelebrationOnTap(celebration),
        ) {
            // O fundo `surface` cobre a página desde o início: a órbita passa por cima dele. Não recebe toque.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag(LessonCompletedTestTags.SCRIM),
            )
            // O resultado esmaece no tempo da montagem (ou em 200 ms, sem ela); fica na árvore desde o início,
            // com o foco no título, e o botão já responde.
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = celebration.resultAlpha() }
                    .testTag(LessonCelebrationTestTags.RESULT),
            ) {
                LessonCompletedContent(
                    result = result,
                    delivery = delivery,
                    reduction = reduction,
                    onNextLesson = next,
                    xpEarned = xpEarned,
                    goal = goal,
                    lastLessonNote = lastLessonNote,
                    reminder = reminder,
                    widgetOffer = widgetOffer,
                    reducedMotion = reducedMotion,
                    celebration = celebration,
                    anchor = anchor,
                    lessonTimeMillis = lessonTimeMillis,
                    swipeHint = swipeHint,
                    minHeight = maxHeight,
                    top = {
                        if (goalStrip != null || completedBadge) {
                            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                                // Na S-11 a faixa não é botão: a tela já mostra a meta e a sequência.
                                goalStrip?.let {
                                    DailyGoalStrip(
                                        it,
                                        streak = stripStreak?.let(::StripStreak),
                                        reducedMotion = reducedMotion,
                                    )
                                }
                                if (completedBadge) DoneBadge()
                            }
                        }
                    },
                )
            }
            // Por cima do resultado e de tudo, sem receber toque: a Superlua sem corte e a órbita em tela cheia.
            SupermoonOverlay(celebration, anchor)
            OrbitOverlay(celebration, orbitSpec)
        }
    }
}

/**
 * O resultado da S-11 em tela cheia: o conteúdo em cima, centralizado, e o pé (nota, botão e dica) embaixo,
 * com pelo menos [minHeight] de altura; rola quando não cabe (fonte grande, lembrete).
 */
@Composable
private fun LessonCompletedContent(
    result: LessonResult,
    delivery: CompletionDelivery?,
    reduction: FocusReduction?,
    onNextLesson: (() -> Unit)?,
    xpEarned: Int,
    goal: DailyGoalOutcome?,
    reducedMotion: Boolean,
    minHeight: Dp,
    modifier: Modifier = Modifier,
    lastLessonNote: Boolean = true,
    reminder: ReminderCardSlot? = null,
    widgetOffer: WidgetSuggestionSlot? = null,
    celebration: CompletionCelebration =
        remember { CompletionCelebration(CompletionVariant.of(result, firstLesson = false), CelebrationMode.STILL) },
    anchor: LumiSlotAnchor = remember { LumiSlotAnchor() },
    lessonTimeMillis: Long? = null,
    swipeHint: Boolean = false,
    top: @Composable () -> Unit = {},
) {
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    // "Agora não" na sugestão do widget tira o cartão e leva o foco a "Mais uma lição" (adicionar-widget, seção 8).
    val buttonFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val goalMet = goal?.metNow == true
    val stats = completionStatsSpoken(result, xpEarned, lessonTimeMillis)
    val fullLumi = completionLumiSize()
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        // O Lumi fica entre o título e os cartões e diminui quando falta altura, para o pé com a dica de deslizar
        // caber acima da barra de abas (08f, [LessonCompletedColumn]).
        LessonCompletedColumn(
            fullLumi = fullLumi,
            modifier =
                modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(MoonglishSpacing.md)
                    .testTag(LessonCompletedTestTags.CARD),
            aboveLumi = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
                    top()
                    if (goal != null && goalMet) {
                        GoalMetHeader(
                            goal = goal,
                            titleFocus = titleFocus,
                            stats = stats,
                            reducedMotion = reducedMotion,
                            // Na montagem da 05d, a sequência sobe quando o Lumi do resultado pousa; um toque sobe na hora.
                            riseDelayMillis =
                                when {
                                    celebration.skipped -> 0L
                                    celebration.mode == CelebrationMode.PLAY -> CompletionTimeline.LUMI_START + LUMI_LANDING_MILLIS
                                    reducedMotion -> MoonglishMotion.SHORT_MILLIS.toLong()
                                    else -> LUMI_LANDING_MILLIS
                                },
                        )
                    } else {
                        LessonHeader(titleFocus = titleFocus, title = celebration.variant.title, stats = stats)
                    }
                }
            },
            lumi = { CompletionLumi(celebration, anchor, fullLumi) },
            belowLumi = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
                    // Na meta cumprida, o divisor abaixo do Lumi; abaixo dele, os cartões da lição (XP, acertos e tempo), no
                    // lugar da antiga linha da lição.
                    if (goalMet) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CompletionStats(celebration, result, xpEarned, lessonTimeMillis)
                    if (!goalMet) goal?.let { GoalAndStreakBlocks(it) }
                    reduction?.let { ReductionUnderstood(it) }
                    // Card do lembrete na 2ª conclusão (seção 7): abaixo de "Meta do dia cumprida" quando os dois
                    // aparecem (L9), antes do botão.
                    reminder?.let { ReminderOfferCard(slot = it) }
                    // A sugestão única do widget (adicionar-widget, seção 6): no mesmo lugar do card do lembrete, que
                    // nunca aparece junto. Entra com o botão, quando a comemoração da meta termina, sem animação própria.
                    widgetOffer?.let { offer ->
                        WidgetOfferCard(
                            onOpen = offer.onOpen,
                            onLater = {
                                offer.onLater()
                                scope.launch { buttonFocus.requestFocusAfterFrame() }
                            },
                            modifier = Modifier.graphicsLayer { alpha = celebration.buttonAlpha() },
                        )
                    }
                }
            },
            footer = {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = MoonglishSpacing.md)
                            .graphicsLayer { alpha = celebration.buttonAlpha() },
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    // A nota e o botão juntos, sem espaço entre eles: a região vazia da nota não ocupa nada, e com
                    // a nota traz o mesmo espaço de antes.
                    Column(Modifier.fillMaxWidth()) {
                        SyncNote(delivery)
                        if (onNextLesson != null) {
                            MoonglishPrimaryButton(
                                text = stringResource(if (goalMet) R.string.done_more else R.string.done_next),
                                onClick = onNextLesson,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .focusRequester(buttonFocus)
                                        .testTag(if (goalMet) LessonCompletedTestTags.MORE else LessonCompletedTestTags.NEXT),
                            )
                        } else if (lastLessonNote) {
                            Text(
                                text = stringResource(R.string.done_last_lesson),
                                style = MoonglishTypography.body,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag(LessonCompletedTestTags.LAST_LESSON),
                            )
                        }
                    }
                    // Na lição que cumpre a meta, deslizar leva à página da meta, o ponto de parada: sem a dica. Sem
                    // destino e sem a nota da última lição nova, também sem a dica. Quando a lição a traz ([swipeHint], nas 2
                    // primeiras vezes em que ela pode aparecer no app, 08e), com a próxima lição logo abaixo, a dica animada
                    // (08b) fica no lugar do texto: abaixo do botão, sem cobri-lo; ao sair (o feed começou a deslizar), o
                    // lugar fica vazio, sem trocar pelo texto.
                    val hintShows = swipeHint && !goalMet && onNextLesson != null
                    val hintSlot = rememberSwipeHintSlot(hintShows)
                    if (hintSlot.value) {
                        SwipeHint(visible = hintShows, reducedMotion = reducedMotion, modifier = Modifier.fillMaxWidth())
                    } else if (!goalMet && (onNextLesson != null || lastLessonNote)) {
                        Text(
                            text = stringResource(R.string.done_swipe_hint),
                            style = MoonglishTypography.supporting,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
        )
    }
}

/**
 * Lição comum, perfeita ou a primeira (prévia 2): o título ([title]: "Lição concluída", "Lição perfeita" ou
 * "Primeira lição concluída") centralizado; o Lumi grande vem logo abaixo, na coluna da S-11
 * ([LessonCompletedColumn]). O leitor de tela lê a descrição do título: ele e os valores finais dos cartões
 * ([stats]: XP, acertos e tempo), num nó real.
 */
@Composable
private fun LessonHeader(
    titleFocus: FocusRequester,
    @StringRes title: Int,
    stats: List<String>,
) {
    val titleText = stringResource(title)
    // O título junta o que está nele, e o Android lê os filhos: a descrição vai no próprio texto do título.
    val read = titleReadWithStats(listOf(titleText) + stats)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
                text = titleText,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { contentDescription = read },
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

/**
 * Um bloco da S-11, cartão informativo (componentes-cartao-e-abas) lido como um elemento só. Recuo de 8 dp, como
 * antes e como os cartões de número da mesma tela.
 */
@Composable
private fun DoneBlock(
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    MoonglishCard(
        modifier =
            modifier
                .semantics(mergeDescendants = true) {}
                .testTag(tag),
        contentPadding = PaddingValues(MoonglishSpacing.sm),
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
        // A chama própria (06d), acesa em `primary` com a sequência de pé e apagada em `outline` com 0, como na S-16.
        Symbol(
            R.drawable.ic_sym_chama,
            if (days > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            MoonglishSpacing.md,
        )
        Text(text = pluralStringResource(R.plurals.done_streak_value, pluralQuantity(days), days), style = MoonglishTypography.itemTitle)
    }
}

/**
 * Na lição que cumpre a meta, a sequência sobe de [before] para [after] quando o Lumi pousa ([riseDelayMillis]): o
 * número antigo sai para cima e o novo entra, em 350 ms. Com "Remover animações", troca por esmaecimento
 * de 200 ms, sem subir. O leitor de tela lê só o valor final ("Sequência: 5 dias") e, depois dele, os valores
 * finais dos cartões da lição ([stats]).
 */
@Composable
private fun RisingStreak(
    before: Int,
    after: Int,
    reducedMotion: Boolean,
    riseDelayMillis: Long,
    stats: List<String> = emptyList(),
) {
    var shown by remember { mutableIntStateOf(before) }
    LaunchedEffect(after, riseDelayMillis) {
        delay(riseDelayMillis)
        shown = after
    }
    val spoken = pluralStringResource(R.plurals.done_goal_met_streak_a11y, pluralQuantity(after), after)
    val read = titleReadWithStats(listOf(spoken) + stats)
    Row(
        modifier =
            Modifier
                .testTag(LessonCompletedTestTags.GOAL_MET_STREAK)
                .clearAndSetSemantics {
                    text = AnnotatedString(spoken)
                    // Com os valores dos cartões da lição ([stats]), lidos depois da sequência.
                    if (stats.isNotEmpty()) contentDescription = read
                },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        // A chama própria (06d), acesa em `primary`: a sequência acabou de subir.
        Symbol(R.drawable.ic_sym_chama, MaterialTheme.colorScheme.primary, MoonglishSpacing.md)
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
 * Lição que cumpre a meta: o título centralizado, "Meta do dia cumprida" com "3 de 3 lições hoje" (o título recebe
 * o foco, lido com os valores dos cartões). Abaixo, na coluna da S-11 ([LessonCompletedColumn]), o Lumi grande
 * (comemorando ou a Superlua), o divisor e os cartões da lição.
 * Com "Remover animações", o Lumi aparece por esmaecimento ([Mascot]).
 */
@Composable
private fun GoalMetHeader(
    goal: DailyGoalOutcome,
    titleFocus: FocusRequester,
    reducedMotion: Boolean,
    stats: List<String>,
    riseDelayMillis: Long = LUMI_LANDING_MILLIS,
) {
    val shown = goal.completedToday.coerceAtMost(goal.goal)
    val titleText = stringResource(R.string.done_goal_met_title)
    val countText = pluralStringResource(R.plurals.done_goal_met_count, goal.goal, shown, goal.goal)
    // O título junta o que está nele, e o Android lê os filhos: os valores dos cartões entram na descrição do
    // último filho (a sequência ou, sem ela, a meta), depois da meta e da sequência.
    val countRead = titleReadWithStats(listOf(countText) + stats)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
                text = titleText,
                style = MoonglishTypography.sectionTitle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = countText,
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .testTag(LessonCompletedTestTags.GOAL_MET_COUNT)
                        .then(if (goal.streak == null) Modifier.semantics { contentDescription = countRead } else Modifier),
            )
            // Lida pela descrição do título: "Meta do dia cumprida, 3 de 3 lições hoje, Sequência: 5 dias" e
            // os valores dos cartões da lição ([stats]).
            goal.streak?.let { after ->
                RisingStreak(
                    before = goal.streakBefore ?: after,
                    after = after,
                    reducedMotion = reducedMotion,
                    riseDelayMillis = riseDelayMillis,
                    stats = stats,
                )
            }
        }
    }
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
private const val PREVIEW_TIME_MILLIS = 84_000L
private val previewReduction = FocusReduction(id = "previa", form = "gonna", fullForm = "going to")

/** S-11 da lição comum: "Lição concluída", o XP e "Meta de hoje 2 de 3". */
@Preview(name = "S-11 comum, claro")
@Preview(name = "S-11 comum", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-11 comum, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun LessonCompletedPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonCompletedLayout(
            completedBadge = false,
            celebrate = false,
            lessonTimeMillis = PREVIEW_TIME_MILLIS,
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
        LessonCompletedLayout(
            completedBadge = false,
            celebrate = false,
            lessonTimeMillis = PREVIEW_TIME_MILLIS,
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
        LessonCompletedLayout(
            completedBadge = false,
            celebrate = false,
            lessonTimeMillis = PREVIEW_TIME_MILLIS,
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
        LessonCompletedLayout(
            completedBadge = false,
            celebrate = false,
            lessonTimeMillis = PREVIEW_TIME_MILLIS,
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
