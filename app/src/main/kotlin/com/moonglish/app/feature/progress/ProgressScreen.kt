package com.moonglish.app.feature.progress

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakRules
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LARGE_FONT_SCALE
import com.moonglish.app.feature.today.StaleNumbers
import com.moonglish.app.feature.today.pluralQuantity
import java.text.NumberFormat
import java.util.Locale

/** Tags estáveis da S-07. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object ProgressTestTags {
    const val SCREEN = "progress_screen"
    const val TITLE = "progress_title"
    const val CONTENT = "progress_content"

    /** Esqueleto dos blocos (carregando sem números guardados). */
    const val LOADING = "progress_loading"

    /** Erro sem números: título, apoio e "Tentar de novo". */
    const val ERROR = "progress_error"
    const val ERROR_RETRY = "progress_error_retry"

    /** Aviso de números da última vez (erro) ou do aparelho (sem internet), no topo dos números. */
    const val STALE = "progress_stale"
    const val STALE_RETRY = "progress_stale_retry"

    /** Cartão "O que aparece aqui" da primeira sessão e o "Ver lições de hoje" dele. */
    const val INTRO = "progress_intro"
    const val TODAY_ACTION = "progress_today_action"

    const val STREAK = "progress_streak"
    const val XP_SECTION = "progress_xp_section"
    const val XP_WEEK = "progress_xp_week"
    const val XP_TOTAL = "progress_xp_total"
    const val LESSONS_SECTION = "progress_lessons_section"
    const val LESSONS = "progress_lessons"
    const val REDUCTIONS = "progress_reductions"
    const val REDUCTIONS_HELP = "progress_reductions_help"

    /** O bloco do esqueleto no lugar de [block] ("progress_streak_skeleton"). */
    fun skeleton(block: String): String = "${block}_skeleton"

    /** O número visível de [block] ("progress_xp_week_value"), para conferir o tamanho e o corte. */
    fun value(block: String): String = "${block}_value"

    /** O rótulo visível de [block] ("progress_lessons_label"), com o texto em [ProgressShownText]. */
    fun label(block: String): String = "${block}_label"
}

/**
 * O texto que um rótulo de bloco mostra na tela, só para os testes: o leitor de tela lê o bloco inteiro pela
 * descrição dele, e esta chave não sobe para o bloco (a fusão fica com o valor do pai).
 */
val ProgressShownText = SemanticsPropertyKey<String>(name = "ProgressShownText", mergePolicy = { parent, _ -> parent })
private var SemanticsPropertyReceiver.shownText by ProgressShownText

/** Separador de milhar do pt-BR (1.240), em qualquer idioma do celular: o app é em português (estados.md seção 9). */
private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

/** Um número da S-07 com o separador de milhar do pt-BR: 1240 vira "1.240". */
fun formatProgressNumber(value: Int): String = NumberFormat.getIntegerInstance(PT_BR).format(value)

/**
 * S-07 Progresso (estados.md seção 9): `LargeTopAppBar` que encolhe na rolagem, no tema do sistema, e o
 * conteúdo do [state]. O bloco da sequência abre a S-16 ([onOpenStreak]); "Tentar de novo" ([onRetry]) busca o
 * progresso de novo; "Ver lições de hoje" ([onSeeTodayLessons]) leva a Hoje. Sem nível CEFR.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onRetry: () -> Unit,
    onOpenStreak: () -> Unit,
    onSeeTodayLessons: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier =
            modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .testTag(ProgressTestTags.SCREEN),
        containerColor = colors.surface,
        topBar = {
            // O título grande usa o estilo do próprio LargeTopAppBar: headlineMedium, que é o
            // typography.screen-title dos tokens; encolhido, vira o título pequeno do M3.
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.progress_title),
                        modifier = Modifier.semantics { heading() }.testTag(ProgressTestTags.TITLE),
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface, scrolledContainerColor = colors.surface),
            )
        },
    ) { padding ->
        when (state) {
            ProgressUiState.Loading -> ProgressSkeleton(contentPadding = padding)
            ProgressUiState.Error -> ProgressError(onRetry = onRetry, contentPadding = padding)
            is ProgressUiState.Numbers ->
                ProgressNumbers(
                    state = state,
                    onRetry = onRetry,
                    onOpenStreak = onOpenStreak,
                    onSeeTodayLessons = onSeeTodayLessons,
                    contentPadding = padding,
                )
        }
    }
}

/** A coluna que rola sob a barra: recuo `space.md` dos lados e entre os grupos. */
@Composable
private fun ProgressColumn(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = MoonglishSpacing.md)
                .padding(bottom = MoonglishSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) { content() }
}

/**
 * Os números (sucesso, carregando com os guardados, erro ou sem internet com os da última vez). Ordem de
 * leitura: aviso, "O que aparece aqui", sequência, XP da semana, XP total, lições, reduções e o apoio fixo.
 */
@Composable
private fun ProgressNumbers(
    state: ProgressUiState.Numbers,
    onRetry: () -> Unit,
    onOpenStreak: () -> Unit,
    onSeeTodayLessons: () -> Unit,
    contentPadding: PaddingValues,
) {
    ProgressColumn(contentPadding = contentPadding, modifier = Modifier.testTag(ProgressTestTags.CONTENT)) {
        state.notice?.let { notice ->
            StaleNumbers(
                status = if (notice == ProgressStaleNotice.ERROR) ProgressSyncState.FAILED else ProgressSyncState.OFFLINE,
                onRetry = onRetry,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tag = ProgressTestTags.STALE,
                retryTag = ProgressTestTags.STALE_RETRY,
            )
        }
        state.intro?.let { intro ->
            IntroCard(withTodayAction = intro == ProgressIntro.EXPLAIN_WITH_TODAY, onSeeTodayLessons = onSeeTodayLessons)
        }
        ProgressBlocks(streak = state.streak, totals = state.totals, onOpenStreak = onOpenStreak, placeholder = false)
    }
}

/**
 * Os blocos: a sequência (o único que leva a outro lugar), "XP" com a semana e o total e "Lições" com as
 * concluídas e as reduções, em duas colunas; com fonte grande, uma coluna. Com [placeholder], é o esqueleto:
 * os mesmos blocos, do mesmo tamanho, em `skeleton` e sem o texto.
 */
@Composable
private fun ProgressBlocks(
    streak: StreakSummary,
    totals: ProgressTotals,
    onOpenStreak: () -> Unit,
    placeholder: Boolean,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val xp = stringResource(R.string.progress_xp_section)
    val xpWeek = formatProgressNumber(totals.xpWeek)
    val xpTotal = formatProgressNumber(totals.xpTotal)
    val lessons = formatProgressNumber(totals.lessonsCompleted)
    val reductions = formatProgressNumber(totals.reductionsUnderstood)
    val weekLabel = stringResource(R.string.progress_xp_week)
    val totalLabel = stringResource(R.string.progress_xp_total)
    // Plural pelo número do bloco, com o 0 na forma "outros" ("0 lições concluídas").
    val lessonsLabel =
        pluralStringResource(R.plurals.progress_lessons_done, pluralQuantity(totals.lessonsCompleted))
    val reductionsLabel =
        pluralStringResource(R.plurals.progress_reductions, pluralQuantity(totals.reductionsUnderstood))

    StreakBlock(streak = streak, onOpenStreak = onOpenStreak, placeholder = placeholder)
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        SectionTitle(text = xp, tag = ProgressTestTags.XP_SECTION, placeholder = placeholder)
        BlockPair(
            largeFont = largeFont,
            first = { modifier ->
                NumberBlock(
                    value = xpWeek,
                    label = weekLabel,
                    description = stringResource(R.string.progress_xp_block_a11y, xpWeek, xp, weekLabel),
                    tag = ProgressTestTags.XP_WEEK,
                    placeholder = placeholder,
                    modifier = modifier,
                )
            },
            second = { modifier ->
                NumberBlock(
                    value = xpTotal,
                    label = totalLabel,
                    description = stringResource(R.string.progress_xp_block_a11y, xpTotal, xp, totalLabel),
                    tag = ProgressTestTags.XP_TOTAL,
                    placeholder = placeholder,
                    modifier = modifier,
                )
            },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        SectionTitle(
            text = stringResource(R.string.progress_lessons_section),
            tag = ProgressTestTags.LESSONS_SECTION,
            placeholder = placeholder,
        )
        BlockPair(
            largeFont = largeFont,
            first = { modifier ->
                NumberBlock(
                    value = lessons,
                    label = lessonsLabel,
                    description = stringResource(R.string.progress_block_a11y, lessons, lessonsLabel),
                    tag = ProgressTestTags.LESSONS,
                    placeholder = placeholder,
                    modifier = modifier,
                )
            },
            second = { modifier ->
                NumberBlock(
                    value = reductions,
                    label = reductionsLabel,
                    description = stringResource(R.string.progress_block_a11y, reductions, reductionsLabel),
                    tag = ProgressTestTags.REDUCTIONS,
                    placeholder = placeholder,
                    modifier = modifier,
                )
            },
        )
        // Apoio fixo: o que conta como redução entendida.
        Text(
            text = stringResource(R.string.progress_reductions_help),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .alpha(if (placeholder) 0f else 1f)
                    .then(if (placeholder) Modifier.clearAndSetSemantics {} else Modifier)
                    .testTag(ProgressTestTags.REDUCTIONS_HELP),
        )
    }
}

/** Dois blocos lado a lado, da mesma altura; com fonte grande, um embaixo do outro, na largura toda. */
@Composable
private fun BlockPair(
    largeFont: Boolean,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (largeFont) {
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            first(Modifier.weight(1f).fillMaxHeight())
            second(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** O título de um grupo de blocos ("XP", "Lições"), lido como título. */
@Composable
private fun SectionTitle(
    text: String,
    tag: String,
    placeholder: Boolean,
) {
    Text(
        text = text,
        style = MoonglishTypography.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .alpha(if (placeholder) 0f else 1f)
                .then(if (placeholder) Modifier.clearAndSetSemantics {} else Modifier.semantics { heading() })
                .testTag(tag),
    )
}

/**
 * Um texto de dentro de um bloco: o bloco é lido inteiro pela descrição dele, então o texto sai da leitura
 * (fica só a [tag] dos testes).
 */
private fun Modifier.readByBlock(
    tag: String? = null,
    shown: String? = null,
): Modifier =
    clearAndSetSemantics {
        if (tag != null) testTag = tag
        if (shown != null) shownText = shown
    }

/** A cor dos blocos: `surface-container` sobre o fundo `surface`; no esqueleto, `skeleton`. */
@Composable
private fun blockColor(placeholder: Boolean): Color =
    if (placeholder) MoonglishTheme.extendedColors.skeleton else MaterialTheme.colorScheme.surfaceContainer

/**
 * Um bloco de leitura: o número em `item-title` e o rótulo embaixo, lido como um elemento só ("140 XP esta
 * semana"). O número não encolhe com a fonte grande: quebra a linha se precisar.
 */
@Composable
private fun NumberBlock(
    value: String,
    label: String,
    description: String,
    tag: String,
    placeholder: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = blockColor(placeholder)),
        modifier =
            if (placeholder) {
                modifier.clearAndSetSemantics { testTag = ProgressTestTags.skeleton(tag) }
            } else {
                modifier.semantics(mergeDescendants = true) {
                    contentDescription = description
                    testTag = tag
                }
            },
    ) {
        Column(
            modifier =
                Modifier
                    .padding(MoonglishSpacing.md)
                    .alpha(if (placeholder) 0f else 1f),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
        ) {
            Text(
                text = value,
                style = MoonglishTypography.itemTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.readByBlock(ProgressTestTags.value(tag)),
            )
            Text(
                text = label,
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.readByBlock(ProgressTestTags.label(tag), shown = label),
            )
        }
    }
}

/**
 * O bloco da sequência (`Card(onClick)`, função de botão): a chama e "5 dias", "Maior: 12 dias" e
 * "Congelamentos: 1 de 2", com a seta de que abre a S-16. Lido como "Sequência de 5 dias. Maior: 12 dias.
 * Congelamentos: 1 de 2. Abre a sequência."; o toque tem 48 dp ou mais (na prática, uns 96).
 */
@Composable
private fun StreakBlock(
    streak: StreakSummary,
    onOpenStreak: () -> Unit,
    placeholder: Boolean,
) {
    val freezes = streak.freezes.coerceIn(0, StreakRules.MAX_FREEZES)
    val days = pluralStringResource(R.plurals.progress_streak_days, pluralQuantity(streak.current), streak.current)
    val best = pluralStringResource(R.plurals.progress_streak_best, pluralQuantity(streak.longest), streak.longest)
    val freezesText = stringResource(R.string.progress_streak_freezes, freezes)
    val description = pluralStringResource(R.plurals.progress_streak_a11y, pluralQuantity(streak.current), streak.current, best, freezes)
    val content: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier
                    .padding(MoonglishSpacing.md)
                    .alpha(if (placeholder) 0f else 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_local_fire_department),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(MoonglishSpacing.lg),
                    )
                    Text(
                        text = days,
                        style = MoonglishTypography.itemTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.readByBlock(ProgressTestTags.value(ProgressTestTags.STREAK)),
                    )
                }
                Text(
                    text = best,
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.readByBlock(),
                )
                Text(
                    text = freezesText,
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.readByBlock(),
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (placeholder) {
        Card(
            colors = CardDefaults.cardColors(containerColor = blockColor(placeholder = true)),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MoonglishSize.touchMin)
                    .clearAndSetSemantics { testTag = ProgressTestTags.skeleton(ProgressTestTags.STREAK) },
        ) { content() }
    } else {
        Card(
            onClick = onOpenStreak,
            colors = CardDefaults.cardColors(containerColor = blockColor(placeholder = false)),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MoonglishSize.touchMin)
                    .semantics {
                        contentDescription = description
                        role = Role.Button
                    }.testTag(ProgressTestTags.STREAK),
        ) { content() }
    }
}

/** "O que aparece aqui" na primeira sessão; com 0 lições, também "Ver lições de hoje" (vai para Hoje). */
@Composable
private fun IntroCard(
    withTodayAction: Boolean,
    onSeeTodayLessons: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().testTag(ProgressTestTags.INTRO),
    ) {
        Column(
            modifier = Modifier.padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.progress_intro_title),
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.progress_intro_body),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (withTodayAction) {
                FilledTonalButton(
                    onClick = onSeeTodayLessons,
                    modifier =
                        Modifier
                            .heightIn(min = MoonglishSize.touchMin)
                            .testTag(ProgressTestTags.TODAY_ACTION),
                ) { Text(text = stringResource(R.string.soon_action_today)) }
            }
        }
    }
}

/**
 * Carregando, sem números guardados: os mesmos blocos em `skeleton`, do mesmo tamanho dos reais. Sem brilho
 * animado (como o esqueleto de Hoje), então nada muda com "Remover animações". O leitor de tela ouve só
 * "Carregando seu progresso".
 */
@Composable
private fun ProgressSkeleton(contentPadding: PaddingValues) {
    val loading = stringResource(R.string.progress_loading_a11y)
    ProgressColumn(
        contentPadding = contentPadding,
        modifier =
            Modifier.semantics {
                contentDescription = loading
                liveRegion = LiveRegionMode.Polite
                testTag = ProgressTestTags.LOADING
            },
    ) {
        ProgressBlocks(
            streak = remember { StreakSummary.NEW_LEARNER },
            totals = remember { ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0) },
            onOpenStreak = {},
            placeholder = true,
        )
    }
}

/** Erro sem números guardados: ícone, "Não deu para carregar seu progresso", o apoio e "Tentar de novo". */
@Composable
private fun ProgressError(
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl)
                .testTag(ProgressTestTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        // Decorativo: o título logo abaixo diz o que aconteceu.
        Icon(
            painter = painterResource(R.drawable.ic_state_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.progress_error_title),
                style = MoonglishTypography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.progress_error_body),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        FilledTonalButton(
            onClick = onRetry,
            modifier =
                Modifier
                    .padding(top = MoonglishSpacing.sm)
                    .heightIn(min = MoonglishSize.touchMin)
                    .testTag(ProgressTestTags.ERROR_RETRY),
        ) { Text(text = stringResource(R.string.common_retry)) }
    }
}

private val previewStreak = StreakSummary(current = 5, longest = 12, freezes = 1)
private val previewTotals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)

@Composable
private fun ProgressPreviewFrame(state: ProgressUiState) {
    MoonglishTheme {
        ProgressScreen(state = state, onRetry = {}, onOpenStreak = {}, onSeeTodayLessons = {})
    }
}

@Preview(name = "S-07, claro", showBackground = true)
@Preview(name = "S-07, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-07, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1600)
@Composable
private fun ProgressNumbersPreview() {
    ProgressPreviewFrame(ProgressUiState.Numbers(streak = previewStreak, totals = previewTotals))
}

@Preview(name = "S-07 1ª sessão, 0 lições, claro", showBackground = true)
@Preview(name = "S-07 1ª sessão, 0 lições, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-07 1ª sessão, 0 lições, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1800)
@Composable
private fun ProgressFirstSessionPreview() {
    ProgressPreviewFrame(
        ProgressUiState.Numbers(
            streak = StreakSummary.NEW_LEARNER,
            totals = ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0),
            intro = ProgressIntro.EXPLAIN_WITH_TODAY,
        ),
    )
}

@Preview(name = "S-07 erro com números, claro", showBackground = true)
@Preview(name = "S-07 sem internet, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-07 erro com números, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1800)
@Composable
private fun ProgressStalePreview() {
    ProgressPreviewFrame(
        ProgressUiState.Numbers(streak = previewStreak, totals = previewTotals, notice = ProgressStaleNotice.ERROR),
    )
}

@Preview(name = "S-07 carregando, claro", showBackground = true)
@Preview(name = "S-07 carregando, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-07 carregando, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 1600)
@Composable
private fun ProgressLoadingPreview() {
    ProgressPreviewFrame(ProgressUiState.Loading)
}

@Preview(name = "S-07 erro sem números, claro", showBackground = true)
@Preview(name = "S-07 erro sem números, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-07 erro sem números, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ProgressErrorPreview() {
    ProgressPreviewFrame(ProgressUiState.Error)
}
