package com.moonglish.app.feature.account

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.moonglish.app.R
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.designsystem.component.MoonglishCardSkeleton
import com.moonglish.app.designsystem.component.MoonglishTappableCard
import com.moonglish.app.designsystem.component.StaleNumbers
import com.moonglish.app.designsystem.component.StaleNumbersReason
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.component.focusRing
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.progress.ProgressStaleNotice
import com.moonglish.app.feature.progress.formatProgressNumber

/** Tags estáveis da Conta com rosto (S-08, M15). Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AccountFaceTestTags {
    /** O topo: avatar, nome e plano, lido como um grupo. */
    const val TOP = "account_top"

    /** O avatar, botão "Trocar avatar". */
    const val AVATAR = "account_avatar"

    /** Nome e plano, lidos juntos. */
    const val NAME = "account_name"

    /** O cartão tocável dos 3 números, que abre a S-07. */
    const val NUMBERS = "account_numbers"

    /** O esqueleto do cartão dos números (carregando, ou sem números guardados). */
    const val NUMBERS_SKELETON = "account_numbers_skeleton"

    /** A faixa de aviso acima do cartão dos números e o "Tentar de novo" dela. */
    const val NUMBERS_NOTICE = "account_numbers_notice"
    const val NUMBERS_RETRY = "account_numbers_retry"

    /** O cartão tocável da maior sequência, que abre a S-16. */
    const val RECORD = "account_record"

    /** A folha "Escolha seu avatar". */
    const val AVATAR_SHEET = "account_avatar_sheet"

    /** A opção da fase [phase] na folha do avatar. */
    fun avatarOption(phase: AvatarPhase): String = "account_avatar_option_${phase.stored}"
}

/** O nome de cada fase, mostrado na folha e lido pelo TalkBack (assets/illustrations/CATALOG.md). */
@get:StringRes
internal val AvatarPhase.label: Int
    get() =
        when (this) {
            AvatarPhase.NOVA -> R.string.account_avatar_phase_nova
            AvatarPhase.CRESCENTE -> R.string.account_avatar_phase_crescente
            AvatarPhase.QUARTO_CRESCENTE -> R.string.account_avatar_phase_quarto_crescente
            AvatarPhase.GIBOSA -> R.string.account_avatar_phase_gibosa
            AvatarPhase.CHEIA -> R.string.account_avatar_phase_cheia
            AvatarPhase.MINGUANTE -> R.string.account_avatar_phase_minguante
        }

/** O desenho de cada fase, gerado do SVG-fonte (`assets/illustrations/src/avatars/`) pelo `svg2platform.py`. */
@get:DrawableRes
internal val AvatarPhase.drawable: Int
    get() =
        when (this) {
            AvatarPhase.NOVA -> R.drawable.avatar_nova
            AvatarPhase.CRESCENTE -> R.drawable.avatar_crescente
            AvatarPhase.QUARTO_CRESCENTE -> R.drawable.avatar_quarto_crescente
            AvatarPhase.GIBOSA -> R.drawable.avatar_gibosa
            AvatarPhase.CHEIA -> R.drawable.avatar_cheia
            AvatarPhase.MINGUANTE -> R.drawable.avatar_minguante
        }

/**
 * O topo da Conta (conta/estados.md, seções 3 e 7): o avatar de 96 dp com o selo do lápis, o nome em `section-title` e o
 * plano em `supporting`, centrados. O TalkBack lê o topo como um grupo com duas paradas: o avatar ("Trocar avatar, Lua
 * cheia, botão", a fase no `stateDescription`) e nome e plano juntos, com o nome como cabeçalho. O selo é decorativo.
 * Tocar no avatar ([onAvatarClick]) abre a folha; [avatarFocus] devolve o foco a ele quando a folha fecha.
 */
@Composable
internal fun AccountTop(
    avatar: AvatarPhase,
    onAvatarClick: () -> Unit,
    avatarFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val changeLabel = stringResource(R.string.account_avatar_change)
    val phaseName = stringResource(avatar.label)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { isTraversalGroup = true }
                .testTag(AccountFaceTestTags.TOP),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Box(
            modifier =
                Modifier
                    .size(AVATAR_SIZE)
                    .focusRing(focused = focused, color = colors.onSurface, cornerRadius = AVATAR_SIZE / 2)
                    .focusRequester(avatarFocus)
                    .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onAvatarClick)
                    .semantics {
                        contentDescription = changeLabel
                        stateDescription = phaseName
                    }.testTag(AccountFaceTestTags.AVATAR),
        ) {
            // A camada de toque do sistema fica recortada no círculo; o selo, por cima, não é cortado.
            Image(
                painter = painterResource(avatar.drawable),
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clip(MoonglishRadius.full)
                        .indication(interactions, ripple()),
            )
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(MoonglishSpacing.xl)
                        .clip(MoonglishRadius.full)
                        .background(colors.surface)
                        .border(MoonglishSize.border, colors.outline, MoonglishRadius.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(PENCIL_SIZE),
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .semantics(mergeDescendants = true) { heading() }
                    .testTag(AccountFaceTestTags.NAME),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.account_name_default),
                style = MoonglishTypography.sectionTitle,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.account_plan_free),
                style = MoonglishTypography.supporting,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * A faixa de aviso e o cartão dos 3 números (conta/estados.md, seção 5): os números da S-07 num cartão tocável que abre
 * o Progresso ([onOpenProgress]); o esqueleto do tocável no carregando e sem números guardados; a faixa da S-07
 * (`StaleNumbers`) acima do cartão sem internet ou com erro, com "Tentar de novo" ([onRetry]) no erro.
 */
@Composable
internal fun AccountNumbersBlock(
    numbers: AccountNumbers,
    onOpenProgress: () -> Unit,
    onRetry: () -> Unit,
) {
    val notice: Pair<StaleNumbersReason, Int?>? =
        when (numbers) {
            AccountNumbers.Loading -> null
            is AccountNumbers.Unavailable ->
                if (numbers.offline) {
                    StaleNumbersReason.OFFLINE to R.string.account_numbers_offline_empty
                } else {
                    StaleNumbersReason.ERROR to R.string.account_numbers_error_empty
                }
            is AccountNumbers.Shown ->
                when (numbers.notice) {
                    ProgressStaleNotice.ERROR -> StaleNumbersReason.ERROR to null
                    ProgressStaleNotice.OFFLINE -> StaleNumbersReason.OFFLINE to null
                    null -> null
                }
        }
    notice?.let { (reason, message) ->
        StaleNumbers(
            reason = reason,
            onRetry = onRetry,
            tag = AccountFaceTestTags.NUMBERS_NOTICE,
            retryTag = AccountFaceTestTags.NUMBERS_RETRY,
            message = message,
        )
    }
    when (numbers) {
        AccountNumbers.Loading -> NumbersSkeleton(loading = true)
        is AccountNumbers.Unavailable -> NumbersSkeleton(loading = false)
        is AccountNumbers.Shown -> NumbersCard(totals = numbers.totals, onOpenProgress = onOpenProgress)
    }
}

/** Os 3 números, com os rótulos e o plural da S-07 (o 0 na forma "outros"). */
private class NumberTexts(
    val xp: String,
    val xpLabel: String,
    val lessons: String,
    val lessonsLabel: String,
    val reductions: String,
    val reductionsLabel: String,
)

@Composable
private fun numberTexts(totals: ProgressTotals): NumberTexts =
    NumberTexts(
        xp = formatProgressNumber(totals.xpTotal),
        xpLabel = stringResource(R.string.account_numbers_xp),
        lessons = formatProgressNumber(totals.lessonsCompleted),
        lessonsLabel = pluralStringResource(R.plurals.progress_lessons_done, pluralQuantity(totals.lessonsCompleted)),
        reductions = formatProgressNumber(totals.reductionsUnderstood),
        reductionsLabel = pluralStringResource(R.plurals.progress_reductions, pluralQuantity(totals.reductionsUnderstood)),
    )

/**
 * O cartão tocável dos números: um item só com papel de botão, lido com cada número e o rótulo dele ("1.240 XP no total,
 * 23 lições concluídas, 9 reduções entendidas.") e a ação no `onClickLabel` ("abrir o Progresso"), uma vez só. A pílula
 * "Ver progresso" é parte do cartão.
 */
@Composable
private fun NumbersCard(
    totals: ProgressTotals,
    onOpenProgress: () -> Unit,
) {
    val texts = numberTexts(totals)
    val description =
        stringResource(
            R.string.account_numbers_a11y,
            stringResource(
                R.string.progress_xp_block_a11y,
                texts.xp,
                stringResource(R.string.progress_xp_section),
                stringResource(R.string.progress_xp_total),
            ),
            stringResource(R.string.progress_block_a11y, texts.lessons, texts.lessonsLabel),
            stringResource(R.string.progress_block_a11y, texts.reductions, texts.reductionsLabel),
        )
    MoonglishTappableCard(
        onClick = onOpenProgress,
        onClickLabel = stringResource(R.string.account_numbers_action),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = description }
                .testTag(AccountFaceTestTags.NUMBERS),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) { NumbersContent(texts) }
}

/**
 * O esqueleto do cartão dos números: a forma do tocável em `skeleton`, sem texto e sem toque, do tamanho do cartão real.
 * No carregando ([loading]), lido como "Carregando seu progresso"; sem números guardados, a faixa acima já diz o que houve.
 */
@Composable
private fun NumbersSkeleton(loading: Boolean) {
    val loadingText = stringResource(R.string.progress_loading_a11y)
    MoonglishCardSkeleton(
        modifier =
            Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    if (loading) contentDescription = loadingText
                    testTag = AccountFaceTestTags.NUMBERS_SKELETON
                },
        tappable = true,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        NumbersContent(numberTexts(ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)))
    }
}

/** As 3 colunas e a pílula; com fonte grande, 3 linhas com o disco à esquerda e a pílula no fim, à esquerda. */
@Composable
private fun ColumnScope.NumbersContent(texts: NumberTexts) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val items =
        listOf(
            NumberItem(R.drawable.ic_stat_xp, extended.reward, extended.onReward, texts.xp, texts.xpLabel),
            NumberItem(R.drawable.ic_sym_licoes, colors.primaryContainer, colors.onPrimaryContainer, texts.lessons, texts.lessonsLabel),
            NumberItem(R.drawable.ic_sym_reducoes, extended.listen, extended.onListen, texts.reductions, texts.reductionsLabel),
        )
    if (largeFont) {
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Disc(item.icon, item.disc, item.tint)
                Column { NumberTextPair(item) }
            }
        }
        Pill(text = stringResource(R.string.account_numbers_open))
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            items.forEach { item ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                    Disc(item.icon, item.disc, item.tint)
                    NumberTextPair(item)
                }
            }
        }
        Pill(text = stringResource(R.string.account_numbers_open), modifier = Modifier.align(Alignment.End))
    }
}

private class NumberItem(
    @param:DrawableRes val icon: Int,
    val disc: Color,
    val tint: Color,
    val value: String,
    val label: String,
)

/** O número em `screen-title` negrito e o rótulo em `supporting`; lidos pelo cartão, não um a um. */
@Composable
private fun NumberTextPair(item: NumberItem) {
    Text(
        text = item.value,
        style = MoonglishTypography.screenTitle,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clearAndSetSemantics {},
    )
    Text(
        text = item.label,
        style = MoonglishTypography.supporting,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

/** O disco de 40 dp com o símbolo de 24 dp, decorativo (os mesmos da S-07). */
@Composable
private fun Disc(
    @DrawableRes icon: Int,
    disc: Color,
    tint: Color,
) {
    Box(
        Modifier
            .size(DISC_SIZE)
            .clip(MoonglishRadius.full)
            .background(disc)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Symbol(icon, tint, MoonglishSize.icon) }
}

/** A pílula do cartão ("Ver progresso", "Ver sequência"), como a da S-07: parte do cartão, fora da leitura. */
@Composable
private fun Pill(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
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

/**
 * O cartão tocável da maior sequência (conta/estados.md, seções 1 e 5): o disco da chama em `primary`, "Maior sequência"
 * e o número de dias, o apoio e a pílula "Ver sequência". Abre a S-16 ([onOpenStreak]). Em 0 dias, o apoio explica o
 * número sem pedir nada; com 1 ou mais, diz que o recorde fica guardado. Lido como um item só com papel de botão, com a
 * ação no `onClickLabel` ("abrir a sequência"). Com fonte grande, o disco fica em cima, o texto embaixo e a pílula no fim.
 */
@Composable
internal fun RecordCard(
    longest: Int,
    onOpenStreak: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val days = pluralStringResource(R.plurals.streak_days, pluralQuantity(longest), longest)
    val body = stringResource(if (longest > 0) R.string.account_record_body else R.string.account_record_body_new)
    val best = pluralStringResource(R.plurals.streak_best, pluralQuantity(longest), longest)
    val description = stringResource(R.string.account_record_a11y, best, body)
    val title: @Composable () -> Unit = {
        Column {
            Text(
                text = stringResource(R.string.account_record_title),
                style = MoonglishTypography.label,
                color = colors.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Text(
                text = days,
                style = MoonglishTypography.screenTitle,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
    val open = stringResource(R.string.progress_streak_open)
    MoonglishTappableCard(
        onClick = onOpenStreak,
        onClickLabel = stringResource(R.string.account_record_action),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = description }
                .testTag(AccountFaceTestTags.RECORD),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        if (largeFont) {
            Disc(R.drawable.ic_sym_chama, colors.primary, colors.onPrimary)
            title()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Disc(R.drawable.ic_sym_chama, colors.primary, colors.onPrimary)
                Box(Modifier.weight(1f)) { title() }
                Pill(text = open)
            }
        }
        Text(
            text = body,
            style = MoonglishTypography.supporting,
            color = colors.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (largeFont) Pill(text = open)
    }
}

/** Avatar do topo: 96 dp (o alvo de 48 dp duas vezes). Lápis do selo: 18 dp. */
private val AVATAR_SIZE = MoonglishSize.touchMin * 2
private val PENCIL_SIZE = MoonglishSpacing.md + MoonglishSpacing.xs / 2

/** Discos dos números e do recorde: 40 dp. Recuo da pílula: 12 dp. */
private val DISC_SIZE = MoonglishSpacing.xl + MoonglishSpacing.sm
private val PILL_PADDING = MoonglishSpacing.sm + MoonglishSpacing.xs
