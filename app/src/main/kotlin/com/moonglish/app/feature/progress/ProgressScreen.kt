package com.moonglish.app.feature.progress

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.LastShown
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakRules
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.component.MoonglishCardSkeleton
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.MoonglishTappableCard
import com.moonglish.app.designsystem.component.ScreenTitle
import com.moonglish.app.designsystem.component.StaleNumbers
import com.moonglish.app.designsystem.component.StaleNumbersReason
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.component.withoutTop
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.today.Mascot
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.StreakDaysRow
import com.moonglish.app.feature.today.StreakRise
import com.moonglish.app.feature.today.rememberStreakRise
import com.moonglish.app.feature.today.skipOnTap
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
 * S-07 Progresso (estados.md seção 9; componentes-cartao-e-abas, P7): no tema do sistema, o título "Progresso"
 * dentro da tela, logo abaixo da barra de status e rolando com o conteúdo, no mesmo lugar em todos os estados, e o
 * conteúdo do [state]. O bloco da sequência abre a S-16 ([onOpenStreak]); "Tentar de novo" ([onRetry]) busca o
 * progresso de novo; "Ver lições de hoje" ([onSeeTodayLessons]) leva a Hoje. Sem nível CEFR. [streakShown] é o
 * último número de sequência que o bloco mostrou, lido do aparelho pelo ViewModel (06e); [onStreakShown] guarda
 * o de agora depois da leitura.
 */
@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onRetry: () -> Unit,
    onOpenStreak: () -> Unit,
    onSeeTodayLessons: () -> Unit,
    modifier: Modifier = Modifier,
    streakShown: LastShown = LastShown.NONE,
    onStreakShown: (Int) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(ProgressTestTags.SCREEN),
        containerColor = colors.surface,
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
                    streakShown = streakShown,
                    onStreakShown = onStreakShown,
                )
        }
    }
}

/**
 * A coluna que rola, em todos os estados (P7): o recuo da barra de status fica fora da rolagem; dentro, `space.md`
 * acima do título "Progresso", que vem primeiro, e depois o [content], com recuo `space.md` dos lados e entre os itens.
 */
@Composable
private fun ProgressScrollColumn(
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(contentPadding.withoutTop())
                .padding(horizontal = MoonglishSpacing.md)
                .padding(top = MoonglishSpacing.md, bottom = MoonglishSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        // O estilo do título expandido da antiga barra grande: headlineMedium, que é o typography.screen-title.
        ScreenTitle(
            text = stringResource(R.string.progress_title),
            modifier = Modifier.testTag(ProgressTestTags.TITLE),
        )
        content()
    }
}

/** Os grupos abaixo do título ([modifier] leva a tag do estado): recuo `space.md` entre eles. */
@Composable
private fun ProgressColumn(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ProgressScrollColumn(contentPadding = contentPadding) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) { content() }
    }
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
    streakShown: LastShown,
    onStreakShown: (Int) -> Unit,
) {
    ProgressColumn(contentPadding = contentPadding, modifier = Modifier.testTag(ProgressTestTags.CONTENT)) {
        state.notice?.let { notice ->
            StaleNumbers(
                reason = if (notice == ProgressStaleNotice.ERROR) StaleNumbersReason.ERROR else StaleNumbersReason.OFFLINE,
                onRetry = onRetry,
                tag = ProgressTestTags.STALE,
                retryTag = ProgressTestTags.STALE_RETRY,
            )
        }
        state.intro?.let { intro ->
            IntroCard(withTodayAction = intro == ProgressIntro.EXPLAIN_WITH_TODAY, onSeeTodayLessons = onSeeTodayLessons)
        }
        ProgressBlocks(
            streak = state.streak,
            totals = state.totals,
            onOpenStreak = onOpenStreak,
            placeholder = false,
            streakShown = streakShown,
            onStreakShown = onStreakShown,
        )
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
    streakShown: LastShown = LastShown.NONE,
    onStreakShown: (Int) -> Unit = {},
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

    StreakBlock(streak = streak, onOpenStreak = onOpenStreak, placeholder = placeholder, shown = streakShown, onShown = onStreakShown)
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
                    symbol = BlockSymbol.XP,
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
                    symbol = BlockSymbol.XP,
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
                    symbol = BlockSymbol.LESSONS,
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
                    symbol = BlockSymbol.REDUCTIONS,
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

/**
 * Um bloco de leitura (06b): o disco com o símbolo e o número em `screen-title` lado a lado, e o rótulo embaixo, lido como um elemento só ("140 XP esta
 * semana"). O número não encolhe com a fonte grande: quebra a linha se precisar.
 */
@Composable
private fun NumberBlock(
    value: String,
    label: String,
    description: String,
    tag: String,
    placeholder: Boolean,
    symbol: BlockSymbol,
    modifier: Modifier = Modifier,
) {
    val body: @Composable ColumnScope.() -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BLOCK_DISC_GAP),
        ) {
            // O disco com o símbolo, decorativo: o bloco já diz o que é.
            Box(
                Modifier
                    .size(BLOCK_DISC)
                    .clip(MoonglishRadius.full)
                    .background(symbol.disc())
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) { Symbol(symbol.icon, symbol.tint(), MoonglishSpacing.lg) }
            Text(
                text = value,
                style = MoonglishTypography.screenTitle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.readByBlock(ProgressTestTags.value(tag)),
            )
        }
        Text(
            text = label,
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.readByBlock(ProgressTestTags.label(tag), shown = label),
        )
    }
    val arrangement = Arrangement.spacedBy(MoonglishSpacing.sm)
    if (placeholder) {
        MoonglishCardSkeleton(
            modifier =
                modifier
                    .heightIn(min = NUMBER_BLOCK_MIN_HEIGHT)
                    .clearAndSetSemantics { testTag = ProgressTestTags.skeleton(tag) },
            verticalArrangement = arrangement,
            content = body,
        )
    } else {
        MoonglishCard(
            modifier =
                modifier
                    .heightIn(min = NUMBER_BLOCK_MIN_HEIGHT)
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        testTag = tag
                    },
            verticalArrangement = arrangement,
            content = body,
        )
    }
}

/**
 * O bloco da sequência (cartão tocável, função de botão; 06b e componentes-cartao-e-abas): o disco da chama,
 * "5 dias" em `screen-title`, "Maior: 12 dias" e "Congelamentos: 1 de 2" com o cristal, e a pílula "Ver
 * sequência" no canto (decorativa: o toque é do bloco inteiro). Lido como "Sequência de 5 dias. Maior: 12 dias. Congelamentos: 1 de 2. Abre a
 * sequência."; altura mínima de 112 dp. Quando a sequência subiu desde a última vez que o Progresso a mostrou,
 * a chama acende, o disco pula e o número sobe (700 ms); um toque pula. Com fonte grande, o disco fica acima do
 * número e a pílula vai para o fim. A face afunda ao toque sobre a base em `card-edge`; no carregando, o
 * esqueleto do tocável.
 */
@Composable
private fun StreakBlock(
    streak: StreakSummary,
    onOpenStreak: () -> Unit,
    placeholder: Boolean,
    shown: LastShown,
    onShown: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val freezes = streak.freezes.coerceIn(0, StreakRules.MAX_FREEZES)
    val best = pluralStringResource(R.plurals.progress_streak_best, pluralQuantity(streak.longest), streak.longest)
    val freezesText = stringResource(R.string.progress_streak_freezes, freezes)
    val description = pluralStringResource(R.plurals.progress_streak_a11y, pluralQuantity(streak.current), streak.current, best, freezes)
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val rise =
        rememberStreakRise(
            key = ShownNumbers.PROGRESS_STREAK,
            days = streak.current,
            end = StreakRise.PROGRESS_END,
            reducedMotion = rememberReducedMotion(),
            shown = shown,
            onShown = onShown,
            track = !placeholder,
        )
    val pill: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            text = stringResource(R.string.progress_streak_open),
            style = MoonglishTypography.label,
            fontWeight = FontWeight.SemiBold,
            color = colors.onPrimaryContainer,
            modifier =
                modifier
                    .clip(MoonglishRadius.full)
                    .background(colors.primaryContainer)
                    .heightIn(min = MoonglishSpacing.xl)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = PILL_PADDING)
                    .clearAndSetSemantics {},
        )
    }
    val content: @Composable ColumnScope.() -> Unit = {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = STREAK_BLOCK_MIN_HEIGHT)
                .skipOnTap(rise.clock),
        ) {
            Column(Modifier.padding(MoonglishSpacing.md), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                StreakDaysRow(
                    days = streak.current,
                    best = best,
                    // A face do tocável é `surface`: o disco apagado fica em `surface-container`, como na S-16.
                    unlit = colors.surfaceContainer,
                    rise = rise,
                    daysText = { count -> pluralStringResource(R.plurals.progress_streak_days, pluralQuantity(count), count) },
                    tag = null,
                    numberModifier = { shown -> Modifier.readByBlock(ProgressTestTags.value(ProgressTestTags.STREAK), shown = shown) },
                    bestModifier = Modifier.readByBlock(),
                    stacked = largeFont,
                    extra = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(FREEZE_GAP),
                        ) {
                            Symbol(R.drawable.ic_sym_congelamento, colors.primary, MoonglishSpacing.md)
                            Text(
                                text = freezesText,
                                style = MoonglishTypography.supporting,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.readByBlock(),
                            )
                        }
                    },
                )
                if (largeFont) pill(Modifier)
            }
            if (!largeFont) pill(Modifier.align(Alignment.TopEnd).padding(MoonglishSpacing.md))
        }
    }
    // O recuo fica no conteúdo: a pílula se alinha no canto com o mesmo recuo de 16 dp.
    if (placeholder) {
        MoonglishCardSkeleton(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { testTag = ProgressTestTags.skeleton(ProgressTestTags.STREAK) },
            tappable = true,
            contentPadding = PaddingValues(),
            content = content,
        )
    } else {
        MoonglishTappableCard(
            onClick = onOpenStreak,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = description
                        role = Role.Button
                    }.testTag(ProgressTestTags.STREAK),
            contentPadding = PaddingValues(),
            content = content,
        )
    }
}

/** O símbolo de um bloco de número e as cores do disco dele (06b). */
private enum class BlockSymbol(
    @param:DrawableRes val icon: Int,
) {
    /** XP: `xp` em `on-reward` sobre `reward`. */
    XP(R.drawable.ic_stat_xp),

    /** Lições: `licoes` em `on-primary-container` sobre `primary-container`. */
    LESSONS(R.drawable.ic_sym_licoes),

    /** Reduções: `reducoes` em `on-listen` sobre `listen`. */
    REDUCTIONS(R.drawable.ic_sym_reducoes),
    ;

    @Composable
    fun disc(): Color =
        when (this) {
            XP -> MoonglishTheme.extendedColors.reward
            LESSONS -> MaterialTheme.colorScheme.primaryContainer
            REDUCTIONS -> MoonglishTheme.extendedColors.listen
        }

    @Composable
    fun tint(): Color =
        when (this) {
            XP -> MoonglishTheme.extendedColors.onReward
            LESSONS -> MaterialTheme.colorScheme.onPrimaryContainer
            REDUCTIONS -> MoonglishTheme.extendedColors.onListen
        }
}

/** Bloco da sequência: 112 dp de altura mínima (o alvo de 48 dp duas vezes e `space.md`). */
private val STREAK_BLOCK_MIN_HEIGHT = MoonglishSize.touchMin * 2 + MoonglishSpacing.md

/** Blocos de número: 116 dp de altura mínima; disco de 40 dp e 12 dp até o número. */
private val NUMBER_BLOCK_MIN_HEIGHT = MoonglishSize.touchMin * 2 + MoonglishSpacing.md + MoonglishSpacing.xs
private val BLOCK_DISC = MoonglishSpacing.xl + MoonglishSpacing.sm
private val BLOCK_DISC_GAP = MoonglishSpacing.sm + MoonglishSpacing.xs

/** A pílula "Ver sequência": 12 dp de recuo; 6 dp entre o cristal e "Congelamentos". */
private val PILL_PADDING = MoonglishSpacing.sm + MoonglishSpacing.xs
private val FREEZE_GAP = MoonglishSpacing.xs + MoonglishSpacing.xs / 2

/**
 * "O que aparece aqui" na primeira sessão (06b): o Lumi feliz parado (56 dp, decorativo) e o título na mesma
 * linha, o texto e, com 0 lições, o botão principal "Ver lições de hoje" (vai para Hoje).
 */
@Composable
private fun IntroCard(
    withTodayAction: Boolean,
    onSeeTodayLessons: () -> Unit,
) {
    MoonglishCard(
        modifier = Modifier.fillMaxWidth().testTag(ProgressTestTags.INTRO),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BLOCK_DISC_GAP)) {
            Mascot(expression = MascotExpression.HAPPY, play = false, size = INTRO_LUMI)
            Text(
                text = stringResource(R.string.progress_intro_title),
                style = MoonglishTypography.itemTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            text = stringResource(R.string.progress_intro_body),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (withTodayAction) {
            MoonglishPrimaryButton(
                text = stringResource(R.string.soon_action_today),
                onClick = onSeeTodayLessons,
                modifier =
                    Modifier
                        .padding(top = MoonglishSpacing.sm)
                        .fillMaxWidth()
                        .testTag(ProgressTestTags.TODAY_ACTION),
            )
        }
    }
}

/** O Lumi do cartão "O que aparece aqui": 56 dp; o do erro sem números: 120 dp (2,5 vezes o alvo de 48 dp). */
private val INTRO_LUMI = MoonglishSize.touchMin + MoonglishSpacing.sm
private const val ERROR_LUMI_SCALE = 2.5f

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
    ProgressScrollColumn(contentPadding = contentPadding) {
        // Recuo lateral `space.md` da coluna mais `space.sm` aqui: os `space.lg` de antes, a partir da borda.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xl)
                    .testTag(ProgressTestTags.ERROR),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            // O Lumi pensando parado, decorativo, no lugar do ícone de erro (06b): o título logo abaixo diz o que aconteceu.
            Mascot(expression = MascotExpression.THINKING, play = false, size = MoonglishSize.touchMin * ERROR_LUMI_SCALE)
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
            MoonglishPrimaryButton(
                text = stringResource(R.string.common_retry),
                onClick = onRetry,
                modifier =
                    Modifier
                        .padding(top = MoonglishSpacing.sm)
                        .fillMaxWidth()
                        .testTag(ProgressTestTags.ERROR_RETRY),
            )
        }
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
