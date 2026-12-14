package com.moonglish.app.feature.today

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.moonglish.app.R
import com.moonglish.app.data.progress.LastShown
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishEasing

/*
 * Peças da identidade nova de Hoje, Sequência e Progresso (ticket 06b; entrega.md da prévia aprovada em
 * `docs/design/identidade-nova/hoje-sequencia-progresso/` do hub): os símbolos próprios, o disco da chama, o
 * relógio das animações e a decisão de animar pelo "último número mostrado". Só as curvas do guia (entrada e
 * saída), nada linear.
 */

/** Tags das peças da identidade nova. */
object StreakIdentityTestTags {
    /** A chama acesa (disco ou faixa), por cima da apagada. */
    const val FLAME_LIT = "streak_flame_lit"

    /** A chama apagada, cinza, da sequência 0. */
    const val FLAME_OFF = "streak_flame_off"

    /** A lua cheia do dia cumprido no lugar das bolinhas da meta. */
    const val GOAL_MOON = "goal_moon"

    /** Uma bolinha da meta: [index] feita (cheia) ou não (vazia). */
    fun goalDot(
        index: Int,
        done: Boolean,
    ): String = "goal_dot_${index}_${if (done) "done" else "todo"}"
}

/**
 * O número de onde a tela anima, ou nulo: só quando [value] subiu desde a última vez que ela o mostrou ([shown],
 * decisão do PM, 06b). Decidido uma vez, quando a leitura do aparelho termina ([LastShown.loaded], 06e): a tela
 * que abre antes dela espera ([RiseFrom.pending]) e não marca nada. Depois, o número novo fica marcado como
 * mostrado ([onShown]). Sem número guardado (primeira vez), sem animação.
 */
@Composable
internal fun rememberRiseFrom(
    key: String,
    value: Int,
    shown: LastShown,
    onShown: (Int) -> Unit,
): RiseFrom {
    val loaded = shown.loaded
    val decided =
        remember(key, loaded) {
            if (loaded) RiseFrom(from = shown.value?.takeIf { value > it }, pending = false) else RiseFrom.PENDING
        }
    val latestOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(key, value, loaded) { if (loaded) latestOnShown(value) }
    return decided
}

/** A decisão de [rememberRiseFrom]: [from] é o número de onde animar; [pending], a leitura ainda não terminou. */
@Immutable
internal data class RiseFrom(
    val from: Int?,
    val pending: Boolean,
) {
    companion object {
        val PENDING = RiseFrom(from = null, pending = true)
    }
}

/**
 * O relógio de uma animação da 06b: [elapsed] em ms desde o começo, até [end]. Sem [play], já no fim. Um
 * toque ([skip]) leva ao fim. Cada peça calcula o próprio momento a partir dele ([eased], [jump]).
 */
@Stable
internal class MotionClock(
    val end: Long,
    play: Boolean,
) {
    var elapsed by mutableLongStateOf(if (play) 0L else end)
        private set

    var skipped by mutableStateOf(false)
        private set

    val running: Boolean get() = !skipped && elapsed < end

    fun skip() {
        skipped = true
        elapsed = end
    }

    internal fun tick(millis: Long) {
        if (running) elapsed = millis.coerceAtMost(end)
    }

    /** A fração de 0 a 1 da etapa de [duration] ms que começa em [start], com a curva [easing]. */
    fun eased(
        start: Long,
        duration: Long,
        easing: Easing = MoonglishEasing.Enter,
    ): Float = easing.transform(((elapsed - start).toFloat() / duration).coerceIn(0f, 1f))

    /**
     * O pulo: cresce até [peak] em [up] ms (entrada) a partir de [start] e volta em [down] ms (saída).
     */
    fun jump(
        start: Long,
        peak: Float,
        up: Long = JUMP_UP_MILLIS,
        down: Long = JUMP_DOWN_MILLIS,
    ): Float =
        when {
            elapsed < start -> 1f
            elapsed < start + up -> 1f + (peak - 1f) * eased(start, up)
            else -> peak - (peak - 1f) * eased(start + up, down, MoonglishEasing.Exit)
        }

    companion object {
        const val JUMP_UP_MILLIS = 150L
        const val JUMP_DOWN_MILLIS = 200L
    }
}

/** O relógio de uma animação de [end] ms, que toca uma vez com [play] (a chave [key] recomeça). */
@Composable
internal fun rememberMotionClock(
    key: Any?,
    end: Long,
    play: Boolean,
): MotionClock {
    val clock = remember(key) { MotionClock(end, play) }
    LaunchedEffect(clock) {
        if (!clock.running) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (clock.running) {
            val now = withFrameMillis { it }
            clock.tick(now - start)
        }
    }
    return clock
}

/** Pula a animação de [clock] no primeiro toque, sem tirar o toque de quem está embaixo. */
internal fun Modifier.skipOnTap(clock: MotionClock): Modifier =
    pointerInput(clock) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            clock.skip()
        }
    }

/** Um símbolo próprio (`ic_sym_*` ou `ic_stat_xp`), decorativo, pintado com [tint]. */
@Composable
internal fun Symbol(
    @DrawableRes icon: Int,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(painter = painterResource(icon), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/**
 * O disco da chama da Sequência e do Progresso (56 dp, chama de 32 dp): aceso, disco [lit] (`primary`) com a
 * chama [onLit] (`on-primary`); apagado (sequência 0), disco [unlit] com a chama [off] (`outline`). Ao acender,
 * o disco aceso aparece de baixo para cima por cima do apagado ([light], de 0 a 1) e pula ([scale]).
 * Decorativo: o número ao lado diz a sequência.
 */
@Composable
internal fun FlameDisc(
    lit: Boolean,
    unlit: Color,
    off: Color,
    litColor: Color,
    onLit: Color,
    modifier: Modifier = Modifier,
    light: () -> Float = { 1f },
    scale: () -> Float = { 1f },
) {
    Box(
        modifier =
            modifier
                .graphicsLayer {
                    val s = scale()
                    scaleX = s
                    scaleY = s
                }.size(FLAME_DISC)
                .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(FLAME_DISC)
                .clip(MoonglishRadius.full)
                .background(unlit)
                .testTag(StreakIdentityTestTags.FLAME_OFF),
            contentAlignment = Alignment.Center,
        ) { Symbol(R.drawable.ic_sym_chama, off, FLAME_IN_DISC) }
        if (lit) {
            Box(
                Modifier
                    .size(FLAME_DISC)
                    .revealFromBottom(light)
                    .clip(MoonglishRadius.full)
                    .background(litColor)
                    .testTag(StreakIdentityTestTags.FLAME_LIT),
                contentAlignment = Alignment.Center,
            ) { Symbol(R.drawable.ic_sym_chama, onLit, FLAME_IN_DISC) }
        }
    }
}

/** Mostra só a parte de baixo, de [fraction] da altura (0 nada, 1 tudo): a chama acendendo de baixo para cima. */
internal fun Modifier.revealFromBottom(fraction: () -> Float): Modifier =
    drawWithContent {
        val shown = fraction().coerceIn(0f, 1f)
        if (shown >= 1f) {
            drawContent()
        } else if (shown > 0f) {
            clipRect(top = size.height * (1f - shown)) { this@drawWithContent.drawContent() }
        }
    }

/** Disco da chama: 56 dp (o alvo de 48 dp mais `space.sm`); chama de 32 dp (`space.xl`). */
internal val FLAME_DISC: Dp = MoonglishSize.touchMin + MoonglishSpacing.sm
internal val FLAME_IN_DISC: Dp = MoonglishSpacing.xl
