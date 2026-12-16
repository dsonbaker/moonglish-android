package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.LastShown
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.progress.StreakRules
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishCardVariant
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Tags estáveis da sequência (avisos e S-16). Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object StreakTestTags {
    /** O cartão do aviso da abertura. */
    const val NOTICE = "streak_notice"
    const val NOTICE_TITLE = "streak_notice_title"
    const val NOTICE_BODY = "streak_notice_body"
    const val NOTICE_CLOSE = "streak_notice_close"
    const val NOTICE_SEE_STREAK = "streak_notice_see_streak"

    /** S-16. */
    const val SHEET = "streak_sheet"
    const val SHEET_TITLE = "streak_sheet_title"

    /** Os dias da sequência com a maior, lidos juntos. */
    const val SHEET_DAYS = "streak_sheet_days"
    const val SHEET_TODAY_GOAL = "streak_sheet_today_goal"
    const val SHEET_EMPTY = "streak_sheet_empty"

    /** O aviso de números da última vez (erro) ou do aparelho (sem internet). */
    const val SHEET_STALE = "streak_sheet_stale"
    const val SHEET_RETRY = "streak_sheet_retry"
    const val SHEET_FREEZES = "streak_sheet_freezes"
    const val SHEET_CLOSE = "streak_sheet_close"

    fun howItem(index: Int): String = "streak_sheet_how_$index"

    /** Um dia de "Esta semana" ([index] 0 é segunda-feira), com o estado: "streak_day_2_today". */
    fun day(
        index: Int,
        state: StreakDayState,
    ): String = "streak_day_${index}_${state.name.lowercase()}"

    /** Um lugar de congelamento: guardado (com floco) ou vago (só contorno). */
    fun freezeSlot(
        index: Int,
        filled: Boolean,
    ): String = "streak_freeze_slot_${index}_${if (filled) "on" else "off"}"
}

/**
 * A quantidade do plural para [count]: zero vai para a forma "outros" ("0 dias"), que é como o design
 * escreve ("Sequência de 0 dias"); o pt do CLDR põe o 0 na forma "um".
 */
internal fun pluralQuantity(count: Int): Int = if (count == 0) ZERO_AS_OTHER else count

/** Um número que cai na forma "outros" em pt e em en. */
private const val ZERO_AS_OTHER = 2

/** Abaixo desta largura útil, com fonte grande, o aviso fica sem o Lumi para o texto caber (seção 6). */
private const val NOTICE_LUMI_MIN_WIDTH_DP = 360

/** O aviso cresce até esta parte da altura da tela e rola por dentro (seção 6). */
private const val NOTICE_MAX_HEIGHT_FRACTION = 0.4f

/** O Lumi do aviso: 56 dp, com o disco de apoio da própria peça. */
private val NoticeMascotSize = MoonglishSize.touchMin + MoonglishSpacing.sm

/**
 * O aviso da abertura numa página de Hoje, com o que fazer quando ele aparece ([onShown], uma vez),
 * "Ver sequência" ([onSeeStreak]) e "Fechar aviso" ([onClose]).
 */
@Immutable
data class NoticeSlot(
    val notice: StreakNotice,
    val onShown: (StreakNotice) -> Unit = {},
    val onSeeStreak: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * Aviso na abertura seguinte (estados.md do Progresso diário, seção 6): cartão sobre o vídeo, abaixo da
 * faixa do topo, em `media-scrim` com texto `on-media` e `radius.md`. Congelamento usado com o Lumi
 * dormindo; sequência recomeçada com o Lumi encorajando (os dois parados e decorativos). Não pausa o
 * trecho, não some por tempo e não volta: [NoticeSlot.onShown] marca o aviso como mostrado quando ele
 * aparece. "Ver sequência" abre a S-16 e "Fechar aviso" (48 dp) fecha.
 *
 * Leitor de tela: anunciado como mensagem educada, sem tirar o foco da página. Entra descendo em 350 ms;
 * com "Remover animações", por esmaecimento de 200 ms. Com fonte grande, cresce até 40% da altura e rola
 * por dentro; abaixo de 360 dp de largura, fica sem o Lumi.
 */
@Composable
internal fun StreakNoticeCard(
    slot: NoticeSlot,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val notice = slot.notice
    val latest by rememberUpdatedState(slot)
    LaunchedEffect(notice) { latest.onShown(notice) }
    val visible = remember(notice.key) { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        enter =
            if (reducedMotion) {
                fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
            } else {
                slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { height -> -height } + fadeIn(tween(MoonglishMotion.MEDIUM_MILLIS))
            },
        modifier = modifier,
    ) {
        StreakNoticeContent(slot)
    }
}

@Composable
private fun StreakNoticeContent(slot: NoticeSlot) {
    val media = MoonglishTheme.extendedColors
    val density = LocalDensity.current
    val largeFont = density.fontScale >= LARGE_FONT_SCALE
    val maxHeight =
        with(density) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        } * NOTICE_MAX_HEIGHT_FRACTION
    val (title, body) = noticeTexts(slot.notice)
    Surface(
        color = media.mediaScrim,
        contentColor = media.onMedia,
        shape = MoonglishCardShape,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(StreakTestTags.NOTICE),
    ) {
        BoxWithConstraints {
            val showMascot = !largeFont || maxWidth.value >= NOTICE_LUMI_MIN_WIDTH_DP
            Row(
                modifier = Modifier.padding(start = MoonglishSpacing.md, top = MoonglishSpacing.sm, bottom = MoonglishSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                if (showMascot) {
                    Mascot(
                        expression = if (slot.notice is StreakNotice.Reset) MascotExpression.ENCOURAGING else MascotExpression.SLEEPING,
                        play = false,
                        size = NoticeMascotSize,
                        modifier = Modifier.padding(top = MoonglishSpacing.xs),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(max = maxHeight)
                            .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = title,
                        style = MoonglishTypography.body,
                        fontWeight = FontWeight.Bold,
                        color = media.onMedia,
                        modifier = Modifier.padding(top = MoonglishSpacing.xs).testTag(StreakTestTags.NOTICE_TITLE),
                    )
                    Text(
                        text = body,
                        style = MoonglishTypography.supporting,
                        color = media.onMedia,
                        modifier = Modifier.testTag(StreakTestTags.NOTICE_BODY),
                    )
                    TextButton(
                        onClick = slot.onSeeStreak,
                        modifier =
                            Modifier
                                .heightIn(min = MoonglishSize.touchMin)
                                .testTag(StreakTestTags.NOTICE_SEE_STREAK),
                    ) {
                        Text(text = stringResource(R.string.notice_see_streak), style = MoonglishTypography.label, color = media.onMedia)
                    }
                }
                IconButton(
                    onClick = slot.onClose,
                    modifier =
                        Modifier
                            .size(MoonglishSize.touchMin)
                            .testTag(StreakTestTags.NOTICE_CLOSE),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.notice_close_a11y),
                        tint = media.onMedia,
                    )
                }
            }
        }
    }
}

/** O título e o apoio do aviso (textos.md, "Avisos na abertura seguinte"). */
@Composable
private fun noticeTexts(notice: StreakNotice): Pair<String, String> =
    when (notice) {
        is StreakNotice.FreezeUsed -> {
            val days = notice.protectedDays
            val title =
                if (days <= 1) stringResource(R.string.notice_freeze_title) else stringResource(R.string.notice_freeze_title_many, days)
            val happened =
                if (days <= 1) {
                    pluralStringResource(R.plurals.notice_freeze_body, pluralQuantity(notice.streak), notice.streak)
                } else {
                    pluralStringResource(R.plurals.notice_freeze_body_many, pluralQuantity(notice.streak), days, notice.streak)
                }
            val left =
                if (notice.freezesLeft > 0) {
                    pluralStringResource(R.plurals.notice_freeze_left, notice.freezesLeft, notice.freezesLeft)
                } else {
                    stringResource(R.string.notice_freeze_none)
                }
            title to stringResource(R.string.notice_body_join, happened, left)
        }
        is StreakNotice.Reset ->
            stringResource(R.string.notice_reset_title) to
                pluralStringResource(R.plurals.notice_reset_body, pluralQuantity(notice.longest), notice.longest)
    }

/**
 * S-16 Sequência (estados.md seção 8) num `ModalBottomSheet` que abre parcialmente expandido, no tema do
 * sistema (fundo `surface-container`): a sequência e a maior, a meta de hoje, "Esta semana", os
 * congelamentos e "Como funciona", com "Fechar" no rodapé. Arrastar para baixo, tocar fora e o voltar
 * preditivo também fecham ([onDismiss]).
 *
 * Carregando, mostra os números da última vez; com [status] em erro ou sem internet, o aviso no topo do
 * conteúdo (com "Tentar de novo" no erro, [onRetry]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StreakSheet(
    summary: StreakSummary,
    goal: DailyGoalProgress,
    status: ProgressSyncState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    shown: LastShown = LastShown.NONE,
    onShown: (Int) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val scope = rememberCoroutineScope()
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
            modifier =
                Modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag(StreakTestTags.SHEET),
        ) {
            StreakSheetContent(
                summary = summary,
                goal = goal,
                status = status,
                onRetry = onRetry,
                onClose = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                shown = shown,
                onShown = onShown,
            )
        }
    }
}

/** Ordem do leitor de tela no sheet: o conteúdo antes da alça, como nos outros sheets. */
private const val STREAK_CONTENT_TRAVERSAL_INDEX = -1f

/**
 * O conteúdo da S-16 sem o sheet, para prévias e testes. [shown] é o último número que o sheet mostrou, lido
 * do aparelho pelo ViewModel; [onShown] guarda o de agora depois da leitura.
 */
@Composable
internal fun StreakSheetContent(
    summary: StreakSummary,
    goal: DailyGoalProgress,
    status: ProgressSyncState,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    shown: LastShown = LastShown.NONE,
    onShown: (Int) -> Unit = {},
) {
    val title = stringResource(R.string.streak_title)
    // A sequência subiu desde a última vez que o sheet a mostrou: anima uma vez (06b), decidido depois da leitura
    // do aparelho (06e).
    val rise =
        rememberStreakRise(
            key = ShownNumbers.STREAK_SHEET,
            days = summary.current,
            end = StreakRise.SHEET_END,
            reducedMotion = reducedMotion,
            shown = shown,
            onShown = onShown,
        )
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                    traversalIndex = STREAK_CONTENT_TRAVERSAL_INDEX
                },
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            Text(
                text = title,
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics { heading() }
                        .testTag(StreakTestTags.SHEET_TITLE),
            )
            StaleNumbers(status = status, onRetry = onRetry)
            StreakNumbers(summary = summary, goal = goal, rise = rise)
            if (summary.week.isNotEmpty()) StreakWeek(summary.week, rise)
            StreakFreezes(summary.freezes)
            StreakHowItWorks()
        }
        // O rodapé acima da barra de gestos do sistema (06b: no Galaxy, o fim do sheet ficava por baixo dela).
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
            contentAlignment = Alignment.CenterEnd,
        ) {
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onClose,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(StreakTestTags.SHEET_CLOSE),
            ) { Text(text = stringResource(R.string.streak_close), style = MoonglishTypography.label) }
        }
    }
}

/**
 * Erro: "Não deu para atualizar" com "Tentar de novo"; sem internet: "Sem internet", sem ação (06b): o símbolo
 * próprio (`aviso` ou `sem-internet`, 24 dp, `on-surface-variant`, decorativo) e o texto, num cartão
 * `highlight-container` com texto `on-highlight` (número desatualizado não é erro do aluno: sem cor de erro),
 * anunciado como mensagem educada. "Tentar de novo" é um botão de contorno de 2 dp, 40 dp de desenho e 48 de
 * alvo (aqui com os 48 dp no desenho, como os outros botões de 48). A S-07 usa o mesmo aviso, com as tags dela; a
 * S-08 também, e troca o texto ([message]) quando não há números guardados.
 */
@Composable
internal fun StaleNumbers(
    status: ProgressSyncState,
    onRetry: () -> Unit,
    tag: String = StreakTestTags.SHEET_STALE,
    retryTag: String = StreakTestTags.SHEET_RETRY,
    @StringRes message: Int? = null,
) {
    val (icon, defaultText) =
        when (status) {
            ProgressSyncState.FAILED -> R.drawable.ic_sym_aviso to R.string.progress_stale_error
            ProgressSyncState.OFFLINE -> R.drawable.ic_sym_sem_internet to R.string.progress_stale_offline
            ProgressSyncState.LOADING, ProgressSyncState.FRESH -> return
        }
    val text = message ?: defaultText
    val extended = MoonglishTheme.extendedColors
    Surface(
        color = extended.highlightContainer,
        contentColor = extended.onHighlight,
        shape = MoonglishCardShape,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = MoonglishSpacing.md, vertical = STALE_PADDING_VERTICAL),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Symbol(icon, MaterialTheme.colorScheme.onSurfaceVariant, MoonglishSpacing.lg)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Text(text = stringResource(text), style = MoonglishTypography.supporting, color = extended.onHighlight)
                if (status == ProgressSyncState.FAILED) {
                    OutlinedButton(
                        onClick = onRetry,
                        border = BorderStroke(RING_WIDTH, extended.onHighlight),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.onHighlight),
                        modifier =
                            Modifier
                                .heightIn(min = MoonglishSize.touchMin)
                                .testTag(retryTag),
                    ) { Text(text = stringResource(R.string.common_retry), style = MoonglishTypography.label) }
                }
            }
        }
    }
}

/** O recuo vertical do aviso de números antigos: 12 dp. */
private val STALE_PADDING_VERTICAL = MoonglishSpacing.sm + MoonglishSpacing.xs

/** Anéis de 2 dp: dia de hoje, lugar de congelamento vago, contorno do "Tentar de novo". */
internal val RING_WIDTH = MoonglishSpacing.xs / 2

/** As marcas da semana e dos congelamentos: 36 dp, com o símbolo de 20 dp. */
internal val DAY_MARK = MoonglishSpacing.xl + MoonglishSpacing.xs
internal val DAY_SYMBOL = MoonglishSpacing.md + MoonglishSpacing.xs

/**
 * O cartão do topo (06b), informativo dentro da sheet (`surface`; componentes-cartao-e-abas): o disco da
 * chama, "5 dias" em `screen-title` e "Maior sequência: 12 dias" (lidos juntos), a meta de hoje com as
 * bolinhas (ou a lua cheia, cumprida) e, abaixo do cartão, a frase de começo ou de recomeço (sequência
 * perdida, sem culpa: `streak_restart`). Quando a sequência subiu desde a última vez que o sheet a mostrou
 * ([rise]), o disco acende de baixo para cima e pula e o número sobe.
 */
@Composable
private fun StreakNumbers(
    summary: StreakSummary,
    goal: DailyGoalProgress,
    rise: StreakRise,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(STREAK_CARD_GAP)) {
        MoonglishCard(
            modifier = Modifier.fillMaxWidth().skipOnTap(rise.clock),
            variant = MoonglishCardVariant.IN_SHEET,
            verticalArrangement = Arrangement.spacedBy(STREAK_CARD_GAP),
        ) {
            StreakDaysRow(
                days = summary.current,
                best = pluralStringResource(R.plurals.streak_best, pluralQuantity(summary.longest), summary.longest),
                unlit = colors.surfaceContainer,
                rise = rise,
                daysText = { count -> pluralStringResource(R.plurals.streak_days, pluralQuantity(count), count) },
                tag = StreakTestTags.SHEET_DAYS,
                stacked = LocalDensity.current.fontScale >= LARGE_FONT_SCALE,
            )
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {}.testTag(StreakTestTags.SHEET_TODAY_GOAL),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                if (goal.dayMet) {
                    Symbol(R.drawable.ic_sym_dia_cumprido, colors.primary, STRIP_MOON, Modifier.testTag(StreakIdentityTestTags.GOAL_MOON))
                } else {
                    GoalDots(done = goal.shownCompleted, goal = goal.goal, todo = colors.outline)
                }
                Text(
                    text =
                        if (goal.dayMet) {
                            stringResource(R.string.streak_today_goal_met)
                        } else {
                            pluralStringResource(R.plurals.streak_today_goal, goal.goal, goal.shownCompleted, goal.goal)
                        },
                    style = MoonglishTypography.body,
                    color = colors.onSurface,
                )
            }
        }
        val phrase =
            when {
                summary.current == 0 && summary.longest > 1 -> R.string.streak_restart
                summary.longest > 1 -> null
                summary.current == 0 -> R.string.streak_empty_zero
                summary.current == 1 && goal.dayMet -> R.string.streak_empty_started
                else -> null
            }
        phrase?.let {
            Text(
                text = stringResource(it),
                style = MoonglishTypography.body,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag(StreakTestTags.SHEET_EMPTY),
            )
        }
    }
}

/**
 * O disco da chama e o número da sequência com a maior, lidos juntos ([tag]); usado na S-16 e no bloco da
 * S-07. Com [StreakRise.from], a chama acende de baixo para cima (0 a 350 ms), o disco pula 12% (350 a 700 ms)
 * e o número sobe do antigo para o novo (200 a 550 ms); com "Remover animações", o estado final esmaece em
 * 200 ms.
 */
@Composable
internal fun StreakDaysRow(
    days: Int,
    best: String,
    unlit: Color,
    rise: StreakRise,
    daysText: @Composable (Int) -> String,
    tag: String?,
    modifier: Modifier = Modifier,
    numberModifier: (String) -> Modifier = { Modifier },
    bestModifier: Modifier = Modifier,
    stacked: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val clock = rise.clock
    val animating = rise.from != null && !rise.reducedMotion
    // Decidido depois da leitura do aparelho (06e): até lá a linha fica invisível, e o número começa de novo
    // quando a decisão chega, sem animar do valor de espera.
    var shownDays by remember(rise.pending) { mutableIntStateOf(if (animating) rise.from ?: days else days) }
    LaunchedEffect(days, rise.pending) { shownDays = days }
    val rowModifier =
        modifier
            .graphicsLayer { alpha = rise.fade() }
            .then(if (tag != null) Modifier.semantics(mergeDescendants = true) {}.testTag(tag) else Modifier)
    val disc: @Composable () -> Unit = {
        FlameDisc(
            lit = days > 0,
            unlit = unlit,
            off = colors.outline,
            litColor = colors.primary,
            onLit = colors.onPrimary,
            light = { if (animating) clock.eased(0L, StreakRise.LIGHT_MILLIS) else 1f },
            scale = { if (animating) clock.jump(StreakRise.LIGHT_MILLIS, StreakRise.DISC_PEAK) else 1f },
        )
    }
    val texts: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            key(rise.pending) {
                AnimatedContent(
                    targetState = shownDays,
                    transitionSpec = {
                        goalCountTransition(initialState, targetState, reducedMotion = !animating, delayMillis = StreakRise.NUMBER_START)
                    },
                    label = "streak_days",
                ) { count ->
                    val text = daysText(count)
                    Text(
                        text = text,
                        style = MoonglishTypography.screenTitle,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = numberModifier(text),
                    )
                }
            }
            Text(text = best, style = MoonglishTypography.body, color = colors.onSurfaceVariant, modifier = bestModifier)
            extra()
        }
    }
    if (stacked) {
        // Fonte grande: o disco acima do número.
        Column(modifier = rowModifier, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
            disc()
            texts()
        }
    } else {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            disc()
            texts()
        }
    }
}

/**
 * A subida da sequência numa tela (S-16 ou S-07): [from] é o número que ela mostrou da última vez, quando o de
 * agora é maior ([rememberRiseFrom]); senão, nulo e sem animação. [pending]: a leitura do aparelho ainda não
 * terminou e nada foi decidido; a linha fica invisível até lá (06e). [clock] conta a animação e um toque a pula;
 * com [reducedMotion], [fade] esmaece o estado final em 200 ms.
 */
@Stable
internal class StreakRise(
    val from: Int?,
    val reducedMotion: Boolean,
    val clock: MotionClock,
    private val fadeIn: Animatable<Float, *>,
    val pending: Boolean = false,
) {
    fun fade(): Float = if (pending) 0f else fadeIn.value

    companion object {
        const val LIGHT_MILLIS = 350L
        const val NUMBER_START = 200
        const val TODAY_START = 550L
        const val TODAY_MILLIS = 250L
        const val DISC_PEAK = 1.12f
        const val TODAY_FROM = 0.6f

        /** S-16: acender, pular, subir e o dia de hoje cumprido: 800 ms. */
        const val SHEET_END = 800L

        /** S-07: sem a semana, 700 ms. */
        const val PROGRESS_END = 700L
    }
}

/**
 * A subida da sequência na tela [key], que dura [end] ms, a partir do último número que ela mostrou ([shown],
 * lido pelo ViewModel); [onShown] guarda o número de agora depois da leitura.
 */
@Composable
internal fun rememberStreakRise(
    key: String,
    days: Int,
    end: Long,
    reducedMotion: Boolean,
    shown: LastShown,
    onShown: (Int) -> Unit,
    track: Boolean = true,
): StreakRise {
    // Sem [track] (o esqueleto), nada é lido nem marcado como mostrado.
    val decided = if (track) rememberRiseFrom(key, days, shown, onShown) else RiseFrom(from = null, pending = false)
    val from = decided.from
    val clock = rememberMotionClock(key = key to decided.pending, end = end, play = from != null && !reducedMotion)
    val fade = remember(key, decided) { Animatable(if (from != null && reducedMotion) 0f else 1f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    return remember(key, decided, clock, fade) { StreakRise(from, reducedMotion, clock, fade, decided.pending) }
}

/** Entre a linha do número e a da meta, e do cartão até a frase: 12 dp. */
private val STREAK_CARD_GAP = MoonglishSpacing.sm + MoonglishSpacing.xs

/** O título de uma seção do sheet ("Esta semana", "Congelamentos", "Como funciona"). */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MoonglishTypography.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() },
    )
}

/**
 * "Esta semana": segunda a domingo, cada dia com uma forma: cumprida (círculo cheio com a marca),
 * protegida (círculo com o floco), hoje sem meta (anel, rótulo em negrito), sem meta ou futuro (só o
 * rótulo). Nunca um "X" nem cor de erro. Cada dia é um elemento com o nome inteiro e o estado; com
 * fonte grande, a semana vira uma lista com o nome e o estado escritos.
 */
@Composable
private fun StreakWeek(
    week: List<StreakWeekDay>,
    rise: StreakRise,
) {
    val short = stringArrayResource(R.array.streak_weekday_short)
    val full = stringArrayResource(R.array.streak_weekday_full)
    val today = week.firstOrNull { it.state == StreakDayState.TODAY }?.date ?: week.lastOrNull { it.state != StreakDayState.FUTURE }?.date
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    // Na subida, o dia de hoje cumprido cresce de 60% a 100% sobre o anel (550 a 800 ms).
    val todayScale: (StreakWeekDay) -> (() -> Float) = { day ->
        if (rise.from != null && !rise.reducedMotion && day.date == today && day.state == StreakDayState.MET) {
            { StreakRise.TODAY_FROM + (1f - StreakRise.TODAY_FROM) * rise.clock.eased(StreakRise.TODAY_START, StreakRise.TODAY_MILLIS) }
        } else {
            { 1f }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        SectionTitle(stringResource(R.string.streak_week_title))
        if (largeFont) {
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                week.forEachIndexed { index, day ->
                    val description = dayDescription(day.state, full[index % full.size])
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = MoonglishSize.touchMin)
                                .clearAndSetSemantics {
                                    contentDescription = description
                                    testTag = StreakTestTags.day(index, day.state)
                                },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
                    ) {
                        DayMark(day.state, todayScale(day))
                        Text(
                            text = description,
                            style = MoonglishTypography.body,
                            fontWeight = if (day.date == today) FontWeight.Bold else null,
                            color =
                                if (day.date ==
                                    today
                                ) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                week.forEachIndexed { index, day ->
                    val description = dayDescription(day.state, full[index % full.size])
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .clearAndSetSemantics {
                                    contentDescription = description
                                    testTag = StreakTestTags.day(index, day.state)
                                },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
                    ) {
                        Text(
                            text = short[index % short.size],
                            style = MoonglishTypography.label,
                            fontWeight = if (day.date == today) FontWeight.Bold else null,
                            color =
                                if (day.date ==
                                    today
                                ) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            textAlign = TextAlign.Center,
                        )
                        DayMark(day.state, todayScale(day))
                    }
                }
            }
        }
    }
}

@Composable
private fun dayDescription(
    state: StreakDayState,
    name: String,
): String =
    when (state) {
        StreakDayState.MET -> stringResource(R.string.streak_day_met_a11y, name)
        StreakDayState.PROTECTED -> stringResource(R.string.streak_day_frozen_a11y, name)
        StreakDayState.TODAY -> stringResource(R.string.streak_day_today_a11y, name)
        StreakDayState.NONE -> stringResource(R.string.streak_day_none_a11y, name)
        StreakDayState.FUTURE -> stringResource(R.string.streak_day_future_a11y, name)
    }

/**
 * A marca do dia, de 36 dp (06b): cumprido, círculo `primary` com a lua cheia em `on-primary`; protegido, círculo
 * `primary-container` com o cristal; hoje sem meta, anel de 2 dp em `outline`; sem meta e futuro, só o espaço.
 * Decorativa (o estado está no nome lido). [scale] é o crescimento do dia de hoje cumprido na subida.
 */
@Composable
private fun DayMark(
    state: StreakDayState,
    scale: () -> Float = { 1f },
) {
    val colors = MaterialTheme.colorScheme
    val circle = Modifier.size(DAY_MARK).clip(MoonglishRadius.full)
    when (state) {
        StreakDayState.MET ->
            Box(Modifier.size(DAY_MARK), contentAlignment = Alignment.Center) {
                if (scale() < 1f) Box(Modifier.size(DAY_MARK).border(RING_WIDTH, colors.outline, MoonglishRadius.full))
                MarkWithIcon(
                    circle
                        .graphicsLayer {
                            val s = scale()
                            scaleX = s
                            scaleY = s
                        }.background(colors.primary),
                    R.drawable.ic_sym_dia_cumprido,
                    colors.onPrimary,
                )
            }
        StreakDayState.PROTECTED ->
            MarkWithIcon(
                circle.background(colors.primaryContainer),
                R.drawable.ic_sym_congelamento,
                colors.onPrimaryContainer,
            )
        StreakDayState.TODAY -> Box(circle.border(RING_WIDTH, colors.outline, MoonglishRadius.full))
        // Sem meta e futuro: só o rótulo; o espaço fica para a semana não pular.
        StreakDayState.NONE, StreakDayState.FUTURE -> Box(Modifier.size(DAY_MARK))
    }
}

@Composable
private fun MarkWithIcon(
    modifier: Modifier,
    @DrawableRes icon: Int,
    tint: Color,
) {
    Box(modifier, contentAlignment = Alignment.Center) { Symbol(icon, tint, DAY_SYMBOL) }
}

/**
 * "Congelamentos": os 2 lugares (floco nos guardados, só o contorno no vago) e "1 de 2", com "Você ganha 1
 * toda segunda-feira." ou, com 2, "Você está com o máximo de 2.". Lido como um elemento só:
 * "Congelamentos: 1 de 2. Você ganha 1 toda segunda-feira."
 */
@Composable
private fun StreakFreezes(freezes: Int) {
    val shown = freezes.coerceIn(0, StreakRules.MAX_FREEZES)
    val sectionTitle = stringResource(R.string.streak_freezes_title)
    val count = stringResource(R.string.streak_freezes_count, shown)
    val note = stringResource(if (shown >= StreakRules.MAX_FREEZES) R.string.streak_freezes_full else R.string.streak_freezes_next)
    val description = stringResource(R.string.streak_freezes_a11y, sectionTitle, count, note)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier.clearAndSetSemantics {
                contentDescription = description
                testTag = StreakTestTags.SHEET_FREEZES
            },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        SectionTitle(sectionTitle)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            repeat(StreakRules.MAX_FREEZES) { index ->
                val filled = index < shown
                // Guardado: círculo `primary-container` com o cristal; vago: anel de 2 dp em `outline` (06b).
                val slot =
                    Modifier
                        .size(DAY_MARK)
                        .clip(MoonglishRadius.full)
                        .then(
                            if (filled) {
                                Modifier.background(colors.primaryContainer)
                            } else {
                                Modifier.border(RING_WIDTH, colors.outline, MoonglishRadius.full)
                            },
                        ).testTag(StreakTestTags.freezeSlot(index, filled))
                Box(slot, contentAlignment = Alignment.Center) {
                    if (filled) Symbol(R.drawable.ic_sym_congelamento, colors.onPrimaryContainer, DAY_SYMBOL)
                }
            }
            Text(text = count, style = MoonglishTypography.body, fontWeight = FontWeight.Bold, color = colors.onSurface)
        }
        Text(text = note, style = MoonglishTypography.body, color = colors.onSurfaceVariant)
    }
}

/** "Como funciona": lista; cada item é um elemento. */
@Composable
private fun StreakHowItWorks() {
    val items =
        listOf(R.string.streak_how_1, R.string.streak_how_2, R.string.streak_how_3, R.string.streak_how_4, R.string.streak_how_5)
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm), modifier = Modifier.padding(bottom = MoonglishSpacing.md)) {
        SectionTitle(stringResource(R.string.streak_how_title))
        items.forEachIndexed { index, item ->
            Row(
                modifier =
                    Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag(StreakTestTags.howItem(index)),
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                // O marcador da lista, decorativo.
                Box(
                    Modifier
                        .padding(top = MoonglishSpacing.sm)
                        .size(MoonglishSpacing.xs + MoonglishSpacing.xs / 2)
                        .clip(MoonglishRadius.full)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant),
                )
                Text(text = stringResource(item), style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

private val previewMonday = LocalDate.parse("2026-12-07")

private fun previewWeek(vararg states: StreakDayState): List<StreakWeekDay> =
    states.mapIndexed { index, state -> StreakWeekDay(previewMonday.plusDays(index.toLong()), state) }

private val previewSummary =
    StreakSummary(
        current = 5,
        longest = 12,
        freezes = 1,
        week =
            previewWeek(
                StreakDayState.MET,
                StreakDayState.PROTECTED,
                StreakDayState.NONE,
                StreakDayState.TODAY,
                StreakDayState.FUTURE,
                StreakDayState.FUTURE,
                StreakDayState.FUTURE,
            ),
    )

@Preview(name = "S-16, claro", showBackground = true)
@Preview(name = "S-16, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-16, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1600)
@Composable
private fun StreakSheetPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            StreakSheetContent(
                summary = previewSummary,
                goal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                status = ProgressSyncState.FRESH,
                onRetry = {},
                onClose = {},
            )
        }
    }
}

@Preview(name = "S-16, aluno novo, sem internet", showBackground = true)
@Composable
private fun StreakSheetEmptyOfflinePreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            StreakSheetContent(
                summary =
                    StreakSummary(
                        current = 0,
                        longest = 0,
                        freezes = 1,
                        week = previewWeek(*Array(3) { StreakDayState.NONE }, StreakDayState.TODAY, *Array(3) { StreakDayState.FUTURE }),
                    ),
                goal = DailyGoalProgress.NEW_LEARNER,
                status = ProgressSyncState.OFFLINE,
                onRetry = {},
                onClose = {},
            )
        }
    }
}

@Preview(name = "S-16, começou hoje, erro", showBackground = true)
@Composable
private fun StreakSheetStartedErrorPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            StreakSheetContent(
                summary =
                    StreakSummary(
                        current = 1,
                        longest = 1,
                        freezes = 2,
                        week = previewWeek(*Array(3) { StreakDayState.NONE }, StreakDayState.MET, *Array(3) { StreakDayState.FUTURE }),
                    ),
                goal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                status = ProgressSyncState.FAILED,
                onRetry = {},
                onClose = {},
            )
        }
    }
}

@Preview(name = "Aviso, congelamento usado", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Aviso, congelamento usado, fonte 200%", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun FreezeNoticePreview() {
    MoonglishTheme(darkTheme = true) {
        StreakNoticeContent(NoticeSlot(StreakNotice.FreezeUsed(key = "previa", protectedDays = 1, streak = 12, freezesLeft = 1)))
    }
}

@Preview(name = "Aviso, 2 congelamentos, nenhum guardado", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FreezeManyNoticePreview() {
    MoonglishTheme(darkTheme = true) {
        StreakNoticeContent(NoticeSlot(StreakNotice.FreezeUsed(key = "previa", protectedDays = 2, streak = 12, freezesLeft = 0)))
    }
}

@Preview(name = "Aviso, sequência recomeçada", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ResetNoticePreview() {
    MoonglishTheme(darkTheme = true) {
        StreakNoticeContent(NoticeSlot(StreakNotice.Reset(key = "previa", longest = 12)))
    }
}
