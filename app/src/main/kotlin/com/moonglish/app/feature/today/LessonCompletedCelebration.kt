package com.moonglish.app.feature.today

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.component.MoonglishCardVariant
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import kotlin.math.roundToInt

/*
 * S-11 Lição concluída com a identidade nova (ticket 05d), como na prévia 2 aprovada pelo dono
 * (`docs/design/identidade-nova/animacoes/licao-2/index.html` do hub) e na ficha
 * `celebration-licao-concluida-orbita.motion.json`: a órbita (1,4 s) abre por cima de tudo, em tela
 * cheia; o resultado esmaece a partir de 1050 ms; o Lumi comemora (ou vira a Superlua na lição sem
 * erro) a partir de 1100 ms; os cartões XP, Acertos e Tempo entram um depois do outro e contam até o
 * valor; o botão aparece logo depois. Tudo uma vez, em até 3 s, sem bloquear toque nem deslize; um
 * toque pula para o quadro final. Com "Remover animações" ou falha ao carregar a órbita, o quadro final
 * por esmaecimento de 200 ms.
 */

/** Tags estáveis da comemoração da S-11. */
object LessonCelebrationTestTags {
    /** A órbita em tela cheia, enquanto toca. */
    const val ORBIT = "lesson_done_orbit"

    /** A Superlua tocando por cima do cartão, sem corte. */
    const val SUPERMOON_ANIMATION = "lesson_done_supermoon_animation"

    /** O lugar do Lumi do resultado. */
    const val LUMI_SLOT = "lesson_done_lumi_slot"

    /** O resultado (o cartão), com a opacidade do momento. */
    const val RESULT = "lesson_done_result"

    const val STAT_XP = "lesson_done_stat_xp"
    const val STAT_CORRECT = "lesson_done_stat_correct"
    const val STAT_TIME = "lesson_done_stat_time"
}

/** Qual S-11 abre: o título e o Lumi. */
enum class CompletionVariant(
    @param:StringRes val title: Int,
) {
    /** Lição comum: "Lição concluída", com o Lumi comemorando. */
    COMMON(R.string.done_title),

    /** Primeira lição do app: "Primeira lição concluída", com o Lumi comemorando. */
    FIRST(R.string.done_title_first),

    /** Nenhum erro na lição (D5: todas certas de primeira): "Lição perfeita", com a Superlua. */
    PERFECT(R.string.done_title_perfect),

    /** A primeira lição do app sem nenhum erro: "Primeira lição concluída", com a Superlua (dono, ajuste 1). */
    FIRST_PERFECT(R.string.done_title_first),
    ;

    val supermoon: Boolean get() = this == PERFECT || this == FIRST_PERFECT

    companion object {
        /**
         * A variação da S-11: a primeira lição do app tem o título dela, com a Superlua se foi sem erro; fora
         * dela, sem nenhum erro (também na refeita), a lição perfeita; senão, a comum.
         */
        fun of(
            result: LessonResult,
            firstLesson: Boolean,
        ): CompletionVariant {
            val perfect = result.total > 0 && result.correctCount == result.total
            return when {
                firstLesson && perfect -> FIRST_PERFECT
                firstLesson -> FIRST
                perfect -> PERFECT
                else -> COMMON
            }
        }
    }
}

/** Os tempos da montagem da S-11 (ficha da órbita e prévia 2), em ms desde que a tela abre. */
internal object CompletionTimeline {
    const val ORBIT_MILLIS = 1_400L
    const val RESULT_FADE_START = 1_050L
    const val LUMI_START = 1_100L

    /** O Lumi comemorando dura 700 ms; a Superlua, 1,4 s. */
    const val SUPERMOON_MILLIS = 1_400L

    /** Cada cartão entra em 250 ms, 100 ms depois do anterior, e conta em 900 ms, 50 ms depois de entrar. */
    const val CARD_ENTER_MILLIS = 250L
    const val CARD_STAGGER_MILLIS = 100L
    const val CARD_COUNT_DELAY = 50L
    const val CARD_COUNT_MILLIS = 900L

    /** Lição comum e primeira lição: cartões a partir de 1250 ms e botão aos 1350 ms; fim em 2,4 s. */
    const val CARDS_START = 1_250L
    const val BUTTON_START = 1_350L

    /** Lição perfeita: cartões a partir de 1800 ms, enquanto a Superlua volta, e botão aos 1900 ms; fim em 2,95 s. */
    const val CARDS_START_PERFECT = 1_800L
    const val BUTTON_START_PERFECT = 1_900L

    const val CARD_COUNT = 3

    fun cardsStart(perfect: Boolean): Long = if (perfect) CARDS_START_PERFECT else CARDS_START

    fun buttonStart(perfect: Boolean): Long = if (perfect) BUTTON_START_PERFECT else BUTTON_START

    fun cardEnterStart(
        perfect: Boolean,
        index: Int,
    ): Long = cardsStart(perfect) + index * CARD_STAGGER_MILLIS

    fun cardCountStart(
        perfect: Boolean,
        index: Int,
    ): Long = cardEnterStart(perfect, index) + CARD_COUNT_DELAY

    /** Quando tudo terminou: 2400 ms na comum e na primeira lição, 2950 ms na perfeita. */
    fun end(perfect: Boolean): Long = maxOf(cardCountStart(perfect, CARD_COUNT - 1) + CARD_COUNT_MILLIS, ORBIT_MILLIS)

    /** A fração de 0 a 1 de uma etapa de [duration] ms que começa em [start], aos [elapsed] ms, com a curva de entrada. */
    fun eased(
        elapsed: Long,
        start: Long,
        duration: Long,
    ): Float = MoonglishEasing.Enter.transform(((elapsed - start).toFloat() / duration).coerceIn(0f, 1f))

    /** O número que um cartão mostra aos [elapsed] ms: de 0 ao [final], com a curva de entrada. */
    fun counted(
        final: Int,
        elapsed: Long,
        start: Long,
    ): Int = (final * eased(elapsed, start, CARD_COUNT_MILLIS)).roundToInt()
}

/** Como a S-11 abre: com a montagem inteira, só esmaecendo para o quadro final, ou já no quadro final. */
internal enum class CelebrationMode {
    /** A órbita e a montagem tocam (a S-11 acabou de abrir). */
    PLAY,

    /** "Remover animações" ou a órbita não carregou: o quadro final por esmaecimento de 200 ms. */
    FADE,

    /** A S-11 já tinha aparecido nesta visita (Activity recriada): o quadro final, parado. */
    STILL,
}

/**
 * O relógio da montagem da S-11: [elapsed] em ms desde que a tela abriu (o fim, [CompletionTimeline.end],
 * quando não toca ou depois de [skip]). Cada peça calcula o próprio momento a partir dele, e pular é só
 * mandar o relógio para o fim.
 */
@Stable
internal class CompletionCelebration(
    val variant: CompletionVariant,
    initialMode: CelebrationMode,
) {
    val perfect: Boolean get() = variant.supermoon
    val end: Long = CompletionTimeline.end(perfect)

    var mode by mutableStateOf(initialMode)
        private set

    var elapsed by mutableLongStateOf(if (initialMode == CelebrationMode.PLAY) 0L else end)
        private set

    /** A opacidade do resultado fora do [CelebrationMode.PLAY]: esmaece de 0 a 1 em 200 ms no [CelebrationMode.FADE]. */
    val fade = Animatable(if (initialMode == CelebrationMode.FADE) 0f else 1f)

    /** Um toque pulou a montagem. */
    var skipped by mutableStateOf(false)
        private set

    /** A montagem está tocando: nem pulada, nem no fim. */
    val playing: Boolean get() = mode == CelebrationMode.PLAY && !skipped && elapsed < end

    /** Um toque: vai para o quadro final, com os cartões no valor final. */
    fun skip() {
        if (mode != CelebrationMode.PLAY || skipped) return
        skipped = true
        elapsed = end
    }

    /** A órbita não carregou: o resultado entra como em "Remover animações". */
    fun fallBack() {
        if (mode != CelebrationMode.PLAY || skipped || elapsed > 0L) return
        mode = CelebrationMode.FADE
        elapsed = end
    }

    /** Um quadro da montagem: não volta o relógio depois de um toque que já pulou para o fim. */
    internal fun tick(millis: Long) {
        if (playing) elapsed = millis.coerceAtMost(end)
    }

    /** A opacidade do resultado: na montagem, de 1050 a 1250 ms; fora dela, o esmaecimento de 200 ms. */
    fun resultAlpha(): Float =
        if (mode == CelebrationMode.PLAY) {
            CompletionTimeline.eased(elapsed, CompletionTimeline.RESULT_FADE_START, MoonglishMotion.SHORT_MILLIS.toLong())
        } else {
            fade.value
        }

    /**
     * A opacidade do botão dentro do resultado: na montagem, aparece aos 1350 ms (1900 ms na perfeita), em
     * 200 ms, com o resultado já inteiro; fora dela, a do resultado.
     */
    fun buttonAlpha(): Float =
        if (mode == CelebrationMode.PLAY) {
            CompletionTimeline.eased(elapsed, CompletionTimeline.buttonStart(perfect), MoonglishMotion.SHORT_MILLIS.toLong())
        } else {
            1f
        }
}

/**
 * A comemoração da S-11, decidida uma vez quando ela aparece: com [celebrate] (primeira vez nesta
 * visita), toca a montagem; com [reducedMotion], esmaece; sem [celebrate], já no quadro final.
 */
@Composable
internal fun rememberCompletionCelebration(
    variant: CompletionVariant,
    celebrate: Boolean,
    reducedMotion: Boolean,
): CompletionCelebration {
    val celebration =
        remember {
            val mode =
                when {
                    !celebrate -> CelebrationMode.STILL
                    reducedMotion -> CelebrationMode.FADE
                    else -> CelebrationMode.PLAY
                }
            CompletionCelebration(variant, mode)
        }
    LaunchedEffect(celebration, celebration.mode) {
        if (celebration.mode == CelebrationMode.FADE) {
            celebration.fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
        }
    }
    return celebration
}

/**
 * Pula a montagem no primeiro toque em qualquer lugar da S-11, sem consumir o toque: o botão, o card do
 * lembrete e o deslize do feed recebem o mesmo toque normalmente.
 */
internal fun Modifier.skipCelebrationOnTap(celebration: CompletionCelebration): Modifier =
    pointerInput(celebration) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            celebration.skip()
        }
    }

/**
 * A órbita em tela cheia (`celebration-licao-concluida-orbita`, composição 360 por 780 desenhada na
 * largura da tela, centrada na vertical), decorativa e sem receber toque. Quando o arquivo está pronto,
 * o relógio da montagem começa; se não carregar, a S-11 vai direto para o resultado ([CompletionCelebration.fallBack]).
 */
@Composable
internal fun BoxScope.OrbitOverlay(
    celebration: CompletionCelebration,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_licao_concluida_orbita),
) {
    if (celebration.mode != CelebrationMode.PLAY) return
    val result = rememberLottieComposition(spec)
    val composition = result.value
    LaunchedEffect(result.isFailure) { if (result.isFailure) celebration.fallBack() }
    LaunchedEffect(composition, celebration) {
        if (composition == null) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (celebration.playing) {
            val now = withFrameMillis { it }
            celebration.tick(now - start)
        }
    }
    if (composition == null || !celebration.playing || celebration.elapsed >= CompletionTimeline.ORBIT_MILLIS) return
    LottieAnimation(
        composition = composition,
        progress = { (celebration.elapsed.toFloat() / CompletionTimeline.ORBIT_MILLIS).coerceIn(0f, 1f) },
        contentScale = ContentScale.FillWidth,
        alignment = Alignment.Center,
        clipToCompositionBounds = false,
        modifier =
            Modifier
                .matchParentSize()
                .testTag(LessonCelebrationTestTags.ORBIT)
                .clearAndSetSemantics {},
    )
}

/** Onde está o lugar do Lumi do resultado, para a Superlua ser desenhada por cima do cartão, sem corte. */
@Stable
internal class LumiSlotAnchor {
    var origin by mutableStateOf(Offset.Zero)
    var slot by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)

    /** A Superlua não carregou: o cartão mostra o quadro parado dela no lugar. */
    var supermoonFailed by mutableStateOf(false)

    fun offset(): IntOffset = (slot - origin).round()
}

/**
 * O Lumi do resultado no cartão, com o lado [size] ou o que a coluna da S-11 der, se for menor (falta de altura,
 * 08f); a âncora ([anchor]) guarda o lado de verdade. Lição comum e primeira lição: o Lumi comemorando, que toca a partir
 * de 1100 ms. Lição perfeita: o lugar fica reservado enquanto a Superlua toca por cima ([SupermoonOverlay]),
 * e depois mostra o quadro parado dela. Pulada, sem montagem ou com falha, o quadro parado.
 */
@Composable
internal fun CompletionLumi(
    celebration: CompletionCelebration,
    anchor: LumiSlotAnchor,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val slot =
        modifier
            .size(size)
            .onGloballyPositioned {
                anchor.slot = it.positionInRoot()
                anchor.size = it.size
            }.testTag(LessonCelebrationTestTags.LUMI_SLOT)
    Box(slot) {
        val expression = if (celebration.perfect) MascotExpression.SUPERMOON else MascotExpression.CELEBRATING
        val playing = celebration.playing
        when {
            celebration.perfect && playing && !anchor.supermoonFailed -> Unit
            playing && celebration.elapsed < CompletionTimeline.LUMI_START -> Unit
            // O comemorando toca uma vez na montagem e fica no último quadro; o toque que pula troca pelo
            // quadro parado na hora.
            else ->
                key(celebration.skipped) {
                    val play = celebration.mode == CelebrationMode.PLAY && !celebration.skipped && !celebration.perfect
                    Mascot(expression = expression, play = play, size = size, reducedMotion = false)
                }
        }
    }
}

/**
 * A Superlua da lição perfeita (`lumi-superlua`), desenhada por cima do cartão no lugar do Lumi
 * ([anchor]), sem corte: ela cresce até 2,12 vezes o quadro e passa por cima do título e dos cartões,
 * sem receber toque. Toca de 1100 a 2500 ms no relógio da montagem; antes, o primeiro quadro (o Lumi
 * neutro) aparece com o resultado. Se não carregar, o cartão mostra o quadro parado.
 */
@Composable
internal fun BoxScope.SupermoonOverlay(
    celebration: CompletionCelebration,
    anchor: LumiSlotAnchor,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_superlua),
) {
    if (!celebration.perfect || !celebration.playing) return
    val result = rememberLottieComposition(spec)
    LaunchedEffect(result.isFailure) { if (result.isFailure) anchor.supermoonFailed = true }
    val composition = result.value ?: return
    val side = with(LocalDensity.current) { anchor.size.width.toDp() }
    LottieAnimation(
        composition = composition,
        progress = {
            ((celebration.elapsed - CompletionTimeline.LUMI_START).toFloat() / CompletionTimeline.SUPERMOON_MILLIS).coerceIn(0f, 1f)
        },
        clipToCompositionBounds = false,
        modifier =
            Modifier
                .align(Alignment.TopStart)
                .offset { anchor.offset() }
                .size(side)
                .graphicsLayer { alpha = celebration.resultAlpha() }
                .testTag(LessonCelebrationTestTags.SUPERMOON_ANIMATION)
                .clearAndSetSemantics {},
    )
}

/**
 * Um cartão da S-11: o ícone e a cor dele, o rótulo, o valor final e como mostrar o número da contagem. Com
 * [highlight], é o cartão de destaque (o XP, D3 de componentes-cartao-e-abas): `reward` com tudo em `on-reward`.
 */
private class StatCard(
    val tag: String,
    @param:DrawableRes val icon: Int,
    val tint: Color,
    @param:StringRes val label: Int,
    val final: Int,
    val shown: @Composable (Int) -> String,
    val highlight: Boolean = false,
)

/**
 * Os cartões XP, Acertos e Tempo (prévia 2): o XP é o cartão de destaque, em `reward` com o ícone, o rótulo e o
 * número em `on-reward` (D3 de componentes-cartao-e-abas); Acertos e Tempo são informativos, com o ícone pintado
 * com a cor do tema (`success` e `listen`). Entram um depois do outro e contam de 0 até o valor. O Tempo mostra só m:ss,
 * sem palavra sobre velocidade. O leitor de tela lê os valores finais junto com o título
 * ([completionStatsSpoken], [titleReadWithStats]), não o número da contagem. Com fonte grande, um
 * embaixo do outro. Sem [timeMillis] (tempo desconhecido), só XP e Acertos.
 */
@Composable
internal fun CompletionStats(
    celebration: CompletionCelebration,
    result: LessonResult,
    xpEarned: Int,
    timeMillis: Long?,
    modifier: Modifier = Modifier,
) {
    val extended = MoonglishTheme.extendedColors
    val seconds = timeMillis?.let { (it / MILLIS_PER_SECOND).toInt() }
    val cards =
        buildList {
            add(
                StatCard(
                    tag = LessonCelebrationTestTags.STAT_XP,
                    icon = R.drawable.ic_stat_xp,
                    tint = extended.onReward,
                    label = R.string.done_stat_xp,
                    final = xpEarned,
                    shown = { stringResource(R.string.done_stat_xp_value, it) },
                    highlight = true,
                ),
            )
            add(
                StatCard(
                    tag = LessonCelebrationTestTags.STAT_CORRECT,
                    icon = R.drawable.ic_stat_acertos,
                    tint = extended.success,
                    label = R.string.done_stat_correct,
                    final = result.correctCount,
                    shown = { stringResource(R.string.done_stat_correct_value, it, result.total) },
                ),
            )
            if (seconds != null) {
                add(
                    StatCard(
                        tag = LessonCelebrationTestTags.STAT_TIME,
                        icon = R.drawable.ic_stat_tempo,
                        tint = extended.listen,
                        label = R.string.done_stat_time,
                        final = seconds,
                        shown = { stringResource(R.string.done_stat_time_value, it / SECONDS_PER_MINUTE, it % SECONDS_PER_MINUTE) },
                    ),
                )
            }
        }
    if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            cards.forEachIndexed { index, card -> StatCardView(card, index, celebration, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            cards.forEachIndexed { index, card -> StatCardView(card, index, celebration, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** "1 minuto e 24 segundos" (sem minutos, só os segundos), para o leitor de tela. */
@Composable
private fun spokenDuration(seconds: Int): String {
    val minutes = seconds / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    val secondsText = pluralStringResource(R.plurals.done_stat_seconds, pluralQuantity(rest), rest)
    if (minutes == 0) return secondsText
    val minutesText = pluralStringResource(R.plurals.done_stat_minutes, minutes, minutes)
    return stringResource(R.string.done_stat_time_join, minutesText, secondsText)
}

/**
 * Um cartão: entra em 250 ms (sobe `space.sm` e esmaece, curva de entrada) e o número conta em 900 ms,
 * 50 ms depois. O leitor de tela não para nele: o valor final é lido com o título.
 */
@Composable
private fun StatCardView(
    card: StatCard,
    index: Int,
    celebration: CompletionCelebration,
    modifier: Modifier,
) {
    val perfect = celebration.perfect
    val enterStart = CompletionTimeline.cardEnterStart(perfect, index)
    val countStart = CompletionTimeline.cardCountStart(perfect, index)
    val playing = celebration.mode == CelebrationMode.PLAY
    val value = if (playing) CompletionTimeline.counted(card.final, celebration.elapsed, countStart) else card.final
    val shown = card.shown(value)
    val colors = MaterialTheme.colorScheme
    val onReward = MoonglishTheme.extendedColors.onReward
    MoonglishCard(
        modifier =
            modifier
                .graphicsLayer {
                    if (playing) {
                        val entered = CompletionTimeline.eased(celebration.elapsed, enterStart, CompletionTimeline.CARD_ENTER_MILLIS)
                        alpha = entered
                        translationY = (1f - entered) * MoonglishSpacing.sm.toPx()
                    }
                }.testTag(card.tag)
                // Lido junto com o título ([titleReadWithStats]), com o valor final: o cartão em si não é lido.
                .clearAndSetSemantics { this[StatShownValue] = shown },
        variant = if (card.highlight) MoonglishCardVariant.HIGHLIGHT else MoonglishCardVariant.INFORMATIVE,
        // Os cartões de número da S-11 têm 8 dp de recuo, como antes (componentes.md, seção 1.1).
        contentPadding = PaddingValues(MoonglishSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Icon(
            painter = painterResource(card.icon),
            contentDescription = null,
            tint = card.tint,
            modifier = Modifier.size(MoonglishSize.icon),
        )
        Text(
            text = stringResource(card.label),
            style = MoonglishTypography.label,
            color = if (card.highlight) onReward else colors.onSurfaceVariant,
        )
        Text(text = shown, style = MoonglishTypography.itemTitle, color = if (card.highlight) onReward else colors.onSurface)
    }
}

/**
 * O número que o cartão mostra agora, enquanto conta (só para os testes: o leitor de tela lê o valor
 * final com o título, [titleReadWithStats]).
 */
val StatShownValue = SemanticsPropertyKey<String>("StatShownValue")

/**
 * O Lumi do resultado, grande como na prévia 2 (cerca de 180 dp): 176 dp (o alvo de 48 dp três vezes e
 * `space.xl`); com fonte grande, 96 dp, para o texto caber sem corte. É o tamanho da entrega: quando falta altura na
 * página, a coluna da S-11 ([LessonCompletedColumn]) dá menos, até [CompletionLumiMinSize] (08f).
 */
@Composable
internal fun completionLumiSize(): Dp =
    if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) MoonglishSize.touchMin * 2 else MoonglishSize.touchMin * 3 + MoonglishSpacing.xl

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60

/**
 * Os valores finais dos cartões, na ordem deles, como o leitor de tela lê: "+20 XP", "Acertos: 7 de 8" e
 * "Tempo: 1 minuto e 24 segundos" (sem o tempo, quando ele não é conhecido).
 */
@Composable
internal fun completionStatsSpoken(
    result: LessonResult,
    xpEarned: Int,
    timeMillis: Long?,
): List<String> =
    listOfNotNull(
        stringResource(R.string.done_xp, xpEarned),
        stringResource(R.string.done_score, result.correctCount, result.total),
        timeMillis?.let { stringResource(R.string.done_stat_time_a11y, spokenDuration((it / MILLIS_PER_SECOND).toInt())) },
    )

/**
 * O que o leitor de tela lê no título da S-11, num item só e num nó real (a descrição do próprio título):
 * as partes em [parts] (o título, na meta cumprida a meta e a sequência, e os valores finais dos cartões),
 * juntas por `done_a11y_join`. Ex.: "Lição concluída, +20 XP, Acertos: 7 de 8, Tempo: 1 minuto e 24 segundos".
 */
@Composable
internal fun titleReadWithStats(parts: List<String>): String {
    val resources = LocalContext.current.resources
    return remember(parts, resources) { parts.reduce { read, part -> resources.getString(R.string.done_a11y_join, read, part) } }
}
