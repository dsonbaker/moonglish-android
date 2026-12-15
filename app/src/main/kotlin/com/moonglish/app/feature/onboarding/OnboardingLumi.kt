package com.moonglish.app.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.awaitOrNull
import com.airbnb.lottie.compose.rememberLottieAnimatable
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishEasing
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/*
 * O Lumi novo na primeira abertura (identidade nova, 07b; prévia aprovada em
 * `docs/design/identidade-nova/animacoes/abertura/` do hub e fichas `.motion.json`): o aceno e o piscar das
 * boas-vindas (S-02), o neutro que respira no carregando demorado entre trechos do teste (S-03) e o quique do nível no
 * resultado (S-04). Decorativo: o leitor de tela lê o texto da tela. Com "Remover animações" ou falha ao
 * carregar, o quadro parado (`ill_lumi_*`). Nada aqui recebe toque.
 */

/** Tags do Lumi da primeira abertura. */
object OnboardingLumiTestTags {
    /** S-02: o aceno de entrada. */
    const val WELCOME_WAVE = "welcome_lumi_wave"

    /** S-02: o Lumi neutro que pisca, depois do aceno. */
    const val WELCOME_BLINK = "welcome_lumi_blink"

    /** S-02: o neutro parado (Reduzir movimento, falha ao carregar, tela recriada). */
    const val WELCOME_STILL = "welcome_lumi_still"

    /** S-02: o balão com a fala do Lumi (`welcome_body`). */
    const val WELCOME_BALLOON = "welcome_balloon"

    /** S-03: o neutro que respira no carregando entre trechos. */
    const val PLACEMENT_BREATHING = "placement_lumi_breathing"

    /** S-03: o neutro parado no carregando entre trechos. */
    const val PLACEMENT_STILL = "placement_lumi_still"
}

/** Quantos piscares o Lumi da S-02 já deu (só para os testes). */
val WelcomeBlinks = SemanticsPropertyKey<Int>("WelcomeBlinks")

/** Os tempos do Lumi da primeira abertura (fichas `.motion.json` da 07a), em ms. */
object OnboardingLumiMotion {
    /** O piscar repete em intervalo aleatório de 3 a 5 s e para depois de 20 s, no olho aberto. */
    const val BLINK_MIN_MILLIS = 3_000L
    const val BLINK_MAX_MILLIS = 5_000L
    const val BLINK_STOP_MILLIS = 20_000L

    /** O balão da fala entra em 250 ms, depois do aceno. */
    const val BALLOON_MILLIS = 250

    /**
     * R4.3: o carregando entre trechos (o neutro e "Carregando o próximo trecho") só aparece se o próximo trecho
     * continuar carregando este tempo depois de chegar (o fim da resposta, decisão do dono de 2026-12-15); pronto
     * antes disso, ele entra direto, sem o Lumi.
     */
    const val PLACEMENT_DELAY_MILLIS = 500L

    /** O neutro do teste respira em laço de 3,6 s e para em 20 s. */
    const val BREATH_MILLIS = 3_600L
    const val BREATH_STOP_MILLIS = 20_000L

    /** Quantos laços cabem até parar: o neutro para no primeiro quadro (o neutro.svg). */
    val breathLoops: Int get() = (BREATH_STOP_MILLIS / BREATH_MILLIS).toInt()

    /** O próximo intervalo entre piscares, de 3 a 5 s. */
    fun randomBlinkDelay(random: Random = Random.Default): Long = random.nextLong(BLINK_MIN_MILLIS, BLINK_MAX_MILLIS + 1)

    /** O selo do nível: entra 150 ms depois de abrir, em 500 ms, subindo 24 dp e crescendo de 60% com um leve passo além. */
    const val BADGE_DELAY_MILLIS = 150
    const val BADGE_MILLIS = 500
    const val BADGE_PEAK_MILLIS = 350
    const val BADGE_FROM_SCALE = 0.6f
    const val BADGE_PEAK_SCALE = 1.06f

    /** Quanto o selo passa do lugar na subida (2 dp acima, em frações dos 24 dp da subida), antes de assentar. */
    const val BADGE_OVERSHOOT = -1f / 12f
}

/**
 * O Lumi das boas-vindas (S-02): com [play], acena uma vez (`lumi-acenando`, 800 ms) e, ao terminar, avisa
 * [onWaved] (o balão da fala entra) e passa a piscar (`lumi-piscando`, 300 ms) em intervalos de
 * [nextBlinkDelay] (3 a 5 s), até 20 s, parando no olho aberto. Com [reducedMotion], sem [play] ou se a
 * animação não carregar, o neutro parado (com "Remover animações", por esmaecimento de 200 ms) e o balão
 * já na tela.
 */
@Composable
internal fun WelcomeLumi(
    size: Dp,
    play: Boolean,
    reducedMotion: Boolean,
    onWaved: () -> Unit,
    modifier: Modifier = Modifier,
    nextBlinkDelay: () -> Long = { OnboardingLumiMotion.randomBlinkDelay() },
    waveSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_acenando),
    blinkSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_piscando),
) {
    val wave = rememberLottieComposition(waveSpec)
    val blink = rememberLottieComposition(blinkSpec)
    val animatable = rememberLottieAnimatable()
    val latestWaved by rememberUpdatedState(onWaved)
    val latestDelay by rememberUpdatedState(nextBlinkDelay)
    var phase by remember { mutableStateOf(if (play && !reducedMotion) WelcomePhase.WAVE else WelcomePhase.STILL) }
    var blinks by remember { mutableIntStateOf(0) }
    LaunchedEffect(phase == WelcomePhase.STILL) { if (phase == WelcomePhase.STILL) latestWaved() }
    LaunchedEffect(wave.isFailure) { if (wave.isFailure) phase = WelcomePhase.STILL }
    LaunchedEffect(wave.value) {
        val waving = wave.value ?: return@LaunchedEffect
        if (phase != WelcomePhase.WAVE) return@LaunchedEffect
        animatable.animate(waving, iterations = 1, ignoreSystemAnimationsDisabled = true)
        latestWaved()
        // O piscar assume depois do aceno; sem ele, o neutro parado.
        val blinking =
            blink.awaitOrNull() ?: run {
                phase = WelcomePhase.STILL
                return@LaunchedEffect
            }
        animatable.snapTo(blinking, progress = 0f)
        phase = WelcomePhase.BLINK
        var elapsed = 0L
        while (true) {
            val wait = latestDelay()
            if (elapsed + wait >= OnboardingLumiMotion.BLINK_STOP_MILLIS) break
            delay(wait)
            animatable.animate(blinking, iterations = 1, ignoreSystemAnimationsDisabled = true)
            blinks++
            elapsed += wait + blinking.duration.toLong()
        }
        // Para no olho aberto.
        animatable.snapTo(blinking, progress = 0f)
    }
    val fade = remember { Animatable(if (reducedMotion && play) 0f else 1f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    Box(
        modifier
            .size(size)
            .graphicsLayer { alpha = fade.value }
            .testTag(
                when (phase) {
                    WelcomePhase.WAVE -> OnboardingLumiTestTags.WELCOME_WAVE
                    WelcomePhase.BLINK -> OnboardingLumiTestTags.WELCOME_BLINK
                    WelcomePhase.STILL -> OnboardingLumiTestTags.WELCOME_STILL
                },
            ).clearAndSetSemantics { this[WelcomeBlinks] = blinks },
    ) {
        val composition = animatable.composition
        if (phase == WelcomePhase.STILL || composition == null) {
            if (phase == WelcomePhase.STILL) {
                Image(painter = painterResource(R.drawable.ill_lumi_neutro), contentDescription = null, modifier = Modifier.size(size))
            }
        } else {
            LottieAnimation(composition = composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}

private enum class WelcomePhase { WAVE, BLINK, STILL }

/**
 * O Lumi neutro do teste de nível (S-03), só no carregando entre um trecho e outro que demora mais de
 * [OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS] (quem espera é a tela, R4.3): respira em laço de 3,6 s
 * (`lumi-neutro-teste`) e para no neutro depois de 20 s. É o mesmo depois de qualquer resposta: nunca reage a
 * acerto ou erro (D-05). Com [reducedMotion] ou se não carregar, o neutro parado.
 */
@Composable
internal fun PlacementLumi(
    size: Dp,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_neutro_teste),
) {
    val result = rememberLottieComposition(spec)
    val animatable = rememberLottieAnimatable()
    val composition = result.value
    LaunchedEffect(composition, reducedMotion) {
        if (composition == null || reducedMotion) return@LaunchedEffect
        animatable.animate(composition, iterations = OnboardingLumiMotion.breathLoops, ignoreSystemAnimationsDisabled = true)
        animatable.snapTo(composition, progress = 0f)
    }
    val still = reducedMotion || result.isFailure
    Box(
        modifier
            .size(size)
            .testTag(if (still) OnboardingLumiTestTags.PLACEMENT_STILL else OnboardingLumiTestTags.PLACEMENT_BREATHING)
            .clearAndSetSemantics {},
    ) {
        if (still) {
            Image(painter = painterResource(R.drawable.ill_lumi_neutro), contentDescription = null, modifier = Modifier.size(size))
        } else if (animatable.composition != null) {
            LottieAnimation(composition = animatable.composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}

/**
 * A entrada do selo do nível (S-04): com [play], 150 ms depois de abrir, sobe 24 dp e cresce de 60% a 100% em
 * 500 ms, com um leve passo além (o quique), só com as curvas do guia (entrada até o pico, saída ao assentar; a
 * curva com rebote da prévia não está no guia). Com [reducedMotion], só esmaece em 200 ms; sem [play], parado.
 */
@Stable
internal class LevelBadgeEntrance(
    play: Boolean,
    private val reducedMotion: Boolean,
) {
    private val animate = play && !reducedMotion
    val rise = Animatable(if (animate) 1f else 0f)
    val scale = Animatable(if (animate) OnboardingLumiMotion.BADGE_FROM_SCALE else 1f)
    val alpha = Animatable(if (play) 0f else 1f)

    suspend fun run() {
        if (alpha.value >= 1f) return
        if (reducedMotion) {
            alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            return
        }
        delay(OnboardingLumiMotion.BADGE_DELAY_MILLIS.toLong())
        coroutineScope {
            launch { alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
            launch {
                rise.animateTo(
                    0f,
                    keyframes {
                        durationMillis = OnboardingLumiMotion.BADGE_MILLIS
                        1f at 0 using MoonglishEasing.Enter
                        OnboardingLumiMotion.BADGE_OVERSHOOT at OnboardingLumiMotion.BADGE_PEAK_MILLIS using
                            MoonglishEasing.Exit
                    },
                )
            }
            scale.animateTo(
                1f,
                keyframes {
                    durationMillis = OnboardingLumiMotion.BADGE_MILLIS
                    OnboardingLumiMotion.BADGE_FROM_SCALE at 0 using MoonglishEasing.Enter
                    OnboardingLumiMotion.BADGE_PEAK_SCALE at OnboardingLumiMotion.BADGE_PEAK_MILLIS using MoonglishEasing.Exit
                },
            )
        }
    }

    /** Desloca e cresce o selo sem mudar o lugar dele no layout. */
    fun Modifier.badgeEntrance(): Modifier =
        graphicsLayer {
            translationY = rise.value * BADGE_RISE.toPx()
            scaleX = scale.value
            scaleY = scale.value
            alpha = this@LevelBadgeEntrance.alpha.value
        }

    companion object {
        /** A subida do selo: 24 dp (`space.lg`). */
        val BADGE_RISE: Dp = MoonglishSpacing.lg
    }
}
