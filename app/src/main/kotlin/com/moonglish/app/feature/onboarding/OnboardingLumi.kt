package com.moonglish.app.feature.onboarding

import androidx.annotation.DrawableRes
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.compose.LottieAnimatable
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieClipSpec
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.awaitOrNull
import com.airbnb.lottie.compose.rememberLottieAnimatable
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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

    /** S-02: o balão da página 1, com a frase do problema (`welcome_problem`). */
    const val WELCOME_BALLOON = "welcome_balloon"

    /** S-02: o Lumi do carrossel numa troca de pose ou parado no ouvindo, pela animação (`lumi-ouvindo`). */
    const val WELCOME_LISTEN = "welcome_lumi_listen"

    /** S-44: o Lumi neutro, parado ou piscando. */
    const val ABOUT_YOU = "about_you_lumi"

    /** S-04: o balão do Lumi (abertura por objetivo e reação à meta). */
    const val RESULT_BALLOON = "level_result_balloon"

    /** S-03: o neutro que respira no carregando entre trechos. */
    const val PLACEMENT_BREATHING = "placement_lumi_breathing"

    /** S-03: o neutro parado no carregando entre trechos. */
    const val PLACEMENT_STILL = "placement_lumi_still"

    /** S-43: o Lumi assentando ao chegar e depois piscando no neutro. */
    const val HABIT = "habit_lumi"

    /** S-43: o neutro parado (Reduzir movimento, falha ao carregar, tela recriada). */
    const val HABIT_STILL = "habit_lumi_still"

    /** S-43: o balão do Lumi (`onboarding_habit_bubble`). */
    const val HABIT_BALLOON = "habit_balloon"
}

/** Quantos piscares o Lumi da S-02 já deu (só para os testes). */
val WelcomeBlinks = SemanticsPropertyKey<Int>("WelcomeBlinks")

/** A pose em que o Lumi do carrossel está ou para a qual vai (só para os testes). */
val CarouselLumiPose = SemanticsPropertyKey<LumiPose>("CarouselLumiPose")

/** Quantas reações à meta o Lumi da S-04 já tocou (`lumi-combinado`; só para os testes). */
val ResultLumiReactions = SemanticsPropertyKey<Int>("ResultLumiReactions")

/** As poses do Lumi no carrossel da S-02 (lumi.md, seção 4): neutro nas páginas 1 e 3, ouvindo na 2. */
enum class LumiPose(
    @param:DrawableRes val still: Int,
) {
    NEUTRAL(R.drawable.ill_lumi_neutro),
    LISTENING(R.drawable.ill_lumi_ouvindo),
}

/**
 * O Lumi do onboarding (S-02, S-44, S-04): 96 dp, e 64 dp com fonte grande (escolha 1 da 01d; lumi.md, seção 2). O
 * mesmo quadro, no mesmo lugar, em todas as telas com o Lumi.
 */
internal fun onboardingLumiSize(largeFont: Boolean): Dp = if (largeFont) MoonglishSpacing.xl * 2 else MoonglishSize.touchMin * 2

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

    /** A página do carrossel em que o Lumi fica ouvindo (a página 2, índice 1). */
    const val LISTENING_PAGE = 1

    /** Os trechos do `lumi-ouvindo`: neutro para ouvindo (400 ms) e de volta (300 ms). */
    const val LISTEN_IN_MARKER = "entra"
    const val LISTEN_OUT_MARKER = "sai"

    /** O selo do nível: entra 150 ms depois de abrir, em 500 ms, subindo 24 dp e crescendo de 60% com um leve passo além. */
    const val BADGE_DELAY_MILLIS = 150
    const val BADGE_MILLIS = 500
    const val BADGE_PEAK_MILLIS = 350
    const val BADGE_FROM_SCALE = 0.6f
    const val BADGE_PEAK_SCALE = 1.06f

    /** Quanto o selo passa do lugar na subida (2 dp acima, em frações dos 24 dp da subida), antes de assentar. */
    const val BADGE_OVERSHOOT = -1f / 12f
}

private enum class WelcomePhase { WAVE, BLINK, LISTEN, STILL }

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

/**
 * Toca [clip] uma vez ([clipSpec]: só um trecho dele). Cancelada no meio (a tela saiu), para no quadro final ([end]),
 * no lugar de ficar num quadro do meio do movimento.
 */
private suspend fun LottieAnimatable.playOnce(
    clip: LottieComposition,
    clipSpec: LottieClipSpec? = null,
    end: Float = 1f,
) {
    var finished = false
    try {
        animate(clip, iterations = 1, clipSpec = clipSpec, ignoreSystemAnimationsDisabled = true)
        finished = true
    } finally {
        if (!finished) snapTo(clip, progress = end)
    }
}

/** O fim do trecho [marker], em progresso de 0 a 1; sem o trecho, o fim do arquivo. */
private fun LottieComposition.markerEnd(marker: String): Float {
    val found = getMarker(marker) ?: return 1f
    return ((found.startFrame + found.durationFrames - startFrame) / durationFrames).coerceIn(0f, 1f)
}

/**
 * Pisca o neutro ([blinking]) em intervalos de [nextDelay] (3 a 5 s) até 20 s, contando [onBlink], e para no olho
 * aberto.
 */
private suspend fun LottieAnimatable.blinkUntilStop(
    blinking: LottieComposition,
    nextDelay: () -> Long,
    onBlink: () -> Unit,
) {
    snapTo(blinking, progress = 0f)
    var elapsed = 0L
    while (true) {
        val wait = nextDelay()
        if (elapsed + wait >= OnboardingLumiMotion.BLINK_STOP_MILLIS) break
        delay(wait)
        animate(blinking, iterations = 1, ignoreSystemAnimationsDisabled = true)
        onBlink()
        elapsed += wait + blinking.duration.toLong()
    }
    snapTo(blinking, progress = 0f)
}

/**
 * O Lumi do carrossel da S-02 (lumi.md, seção 4, e ficha `lumi-ouvindo`), fora do pager: não desliza com a página.
 *
 * - Com [play], acena uma vez ao abrir (`lumi-acenando`) e avisa [onWaved] (o balão da página 1 entra); depois
 *   pisca no neutro até 20 s. Sem [play] (tela recriada), já parado e com o balão na tela.
 * - A pose segue a página encaixada ([settledPage]), nunca o arrasto: na página 2, o trecho `entra` do
 *   `lumi-ouvindo` (400 ms); ao sair dela, o `sai` (300 ms). Um trecho tocando termina antes do outro, e só toca se
 *   a pose não bater com a página. Encaixar outra página durante o aceno leva o aceno ao fim (neutro).
 * - Com [reducedMotion], o quadro parado da pose troca direto com a página, sem trecho nem esmaecimento entre as
 *   poses. Se o `lumi-ouvindo` não carregar, o neutro nas três páginas.
 *
 * Decorativo: fora do leitor de tela.
 */
@Composable
internal fun CarouselLumi(
    size: Dp,
    settledPage: Int,
    play: Boolean,
    reducedMotion: Boolean,
    onWaved: () -> Unit,
    modifier: Modifier = Modifier,
    nextBlinkDelay: () -> Long = { OnboardingLumiMotion.randomBlinkDelay() },
    waveSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_acenando),
    listenSpec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.lumi_ouvindo),
) {
    val listen = rememberLottieComposition(listenSpec)
    val target =
        if (settledPage == OnboardingLumiMotion.LISTENING_PAGE && !listen.isFailure) LumiPose.LISTENING else LumiPose.NEUTRAL
    val latestWaved by rememberUpdatedState(onWaved)
    if (reducedMotion) {
        LaunchedEffect(Unit) { latestWaved() }
        val fade = remember { Animatable(if (play) 0f else 1f) }
        LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
        Box(
            modifier
                .size(size)
                .graphicsLayer { alpha = fade.value }
                .testTag(OnboardingLumiTestTags.WELCOME_STILL)
                .clearAndSetSemantics { this[CarouselLumiPose] = target },
        ) {
            Image(painter = painterResource(target.still), contentDescription = null, modifier = Modifier.size(size))
        }
        return
    }
    val wave = rememberLottieComposition(waveSpec)
    val blink = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_piscando))
    val animatable = rememberLottieAnimatable()
    val latestDelay by rememberUpdatedState(nextBlinkDelay)
    val latestTarget by rememberUpdatedState(target)
    var shown by remember { mutableStateOf(LumiPose.NEUTRAL) }
    var phase by remember { mutableStateOf(if (play) WelcomePhase.WAVE else WelcomePhase.STILL) }
    var waved by remember { mutableStateOf(!play) }
    var blinks by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { if (waved) latestWaved() }
    LaunchedEffect(Unit) {
        val effect = this
        var change: Job? = null
        snapshotFlow { latestTarget }.collectLatest { goal ->
            // A troca de pose termina mesmo que a página encaixada mude de novo no meio dela: ela roda no efeito, fora
            // deste bloco (que a página nova cancela), e a próxima espera por ela. Só a saída da tela a cancela.
            change?.join()
            if (goal != shown) {
                if (!waved) {
                    waved = true
                    latestWaved()
                }
                val changing =
                    effect.launch(start = CoroutineStart.UNDISPATCHED) {
                        val clip = listen.awaitOrNull()
                        if (clip != null) {
                            phase = WelcomePhase.LISTEN
                            val marker =
                                if (goal ==
                                    LumiPose.LISTENING
                                ) {
                                    OnboardingLumiMotion.LISTEN_IN_MARKER
                                } else {
                                    OnboardingLumiMotion.LISTEN_OUT_MARKER
                                }
                            animatable.playOnce(clip, LottieClipSpec.Marker(marker), end = clip.markerEnd(marker))
                        }
                        shown = goal
                    }
                change = changing
                changing.join()
            }
            if (shown == LumiPose.LISTENING) return@collectLatest
            if (!waved) {
                val waving = wave.awaitOrNull()
                if (waving != null) animatable.animate(waving, iterations = 1, ignoreSystemAnimationsDisabled = true)
                waved = true
                latestWaved()
                if (waving == null) {
                    // Sem o aceno, o neutro parado.
                    phase = WelcomePhase.STILL
                    return@collectLatest
                }
            }
            // O piscar é desenhado sobre o rosto do neutro: só nas páginas 1 e 3. Cada página encaixada volta a contar os 20 s.
            val blinking =
                blink.awaitOrNull() ?: run {
                    phase = WelcomePhase.STILL
                    return@collectLatest
                }
            phase = WelcomePhase.BLINK
            animatable.blinkUntilStop(blinking, latestDelay) { blinks++ }
        }
    }
    Box(
        modifier
            .size(size)
            .testTag(
                when (phase) {
                    WelcomePhase.WAVE -> OnboardingLumiTestTags.WELCOME_WAVE
                    WelcomePhase.BLINK -> OnboardingLumiTestTags.WELCOME_BLINK
                    WelcomePhase.LISTEN -> OnboardingLumiTestTags.WELCOME_LISTEN
                    WelcomePhase.STILL -> OnboardingLumiTestTags.WELCOME_STILL
                },
            ).clearAndSetSemantics {
                this[WelcomeBlinks] = blinks
                this[CarouselLumiPose] = target
            },
    ) {
        val composition = animatable.composition
        if (phase == WelcomePhase.STILL || composition == null) {
            if (phase != WelcomePhase.WAVE) {
                Image(painter = painterResource(shown.still), contentDescription = null, modifier = Modifier.size(size))
            }
        } else {
            LottieAnimation(composition = composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}

/**
 * O Lumi neutro da S-44 (lumi.md, seção 4): entra parado com a tela e pisca (`lumi-piscando`) até 20 s; volta a contar
 * quando [question] muda. Sem reação às respostas. Com [reducedMotion] ou se o piscar não carregar, o neutro parado.
 * Decorativo.
 */
@Composable
internal fun AboutYouLumi(
    size: Dp,
    question: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    nextBlinkDelay: () -> Long = { OnboardingLumiMotion.randomBlinkDelay() },
) {
    val blink = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_piscando))
    val animatable = rememberLottieAnimatable()
    val latestDelay by rememberUpdatedState(nextBlinkDelay)
    LaunchedEffect(question, blink.value, reducedMotion) {
        val blinking = blink.value ?: return@LaunchedEffect
        if (reducedMotion) return@LaunchedEffect
        animatable.blinkUntilStop(blinking, latestDelay) {}
    }
    Box(modifier.size(size).testTag(OnboardingLumiTestTags.ABOUT_YOU).clearAndSetSemantics {}) {
        val composition = animatable.composition
        if (reducedMotion || composition == null) {
            Image(painter = painterResource(R.drawable.ill_lumi_neutro), contentDescription = null, modifier = Modifier.size(size))
        } else {
            LottieAnimation(composition = composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}

/**
 * O Lumi feliz da S-04 (lumi.md, seção 4): com [play], o `lumi-feliz` uma vez ao abrir, e avisa [onEntered] (o balão
 * entra); a cada reação nova ([reactionCount] sobe), o `lumi-combinado` (400 ms), igual para 1, 2 e 3 lições. Uma
 * reação que chega com outra tocando não reinicia nada. Com [reducedMotion] ou se não carregar, o feliz parado e
 * nenhuma reação. Decorativo.
 */
@Composable
internal fun ResultLumi(
    size: Dp,
    play: Boolean,
    reactionCount: Int,
    reducedMotion: Boolean,
    onEntered: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestEntered by rememberUpdatedState(onEntered)
    val happy = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_feliz))
    val nod = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_combinado))
    val animatable = rememberLottieAnimatable()
    val animate = !reducedMotion
    var running by remember { mutableStateOf(false) }
    var still by remember { mutableStateOf(!play || reducedMotion) }
    var lastReaction by remember { mutableIntStateOf(reactionCount) }
    var reactions by remember { mutableIntStateOf(0) }
    val fade = remember { Animatable(if (reducedMotion && play) 0f else 1f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    LaunchedEffect(Unit) {
        if (still) {
            latestEntered()
            return@LaunchedEffect
        }
        val entering = happy.awaitOrNull()
        if (entering == null) {
            still = true
        } else {
            running = true
            animatable.animate(entering, iterations = 1, ignoreSystemAnimationsDisabled = true)
            running = false
        }
        latestEntered()
    }
    // O aceno de cabeça roda neste escopo, que só a saída da tela cancela: uma reação nova reinicia o efeito abaixo,
    // mas não corta o aceno que está tocando.
    val nodScope = rememberCoroutineScope()
    LaunchedEffect(reactionCount) {
        if (reactionCount <= lastReaction) return@LaunchedEffect
        lastReaction = reactionCount
        if (!animate || running) return@LaunchedEffect
        val nodding = nod.awaitOrNull() ?: return@LaunchedEffect
        running = true
        still = false
        reactions++
        nodScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                animatable.playOnce(nodding)
            } finally {
                running = false
            }
        }
    }
    val composition = animatable.composition
    Box(
        modifier
            .size(size)
            .graphicsLayer { alpha = fade.value }
            .testTag(
                when {
                    still -> MascotTestTags.still(MascotExpression.HAPPY)
                    composition == null -> MascotTestTags.loading(MascotExpression.HAPPY)
                    else -> MascotTestTags.animation(MascotExpression.HAPPY)
                },
            ).clearAndSetSemantics { this[ResultLumiReactions] = reactions },
    ) {
        if (still || composition == null) {
            if (still) {
                Image(
                    painter = painterResource(R.drawable.ill_lumi_feliz),
                    contentDescription = null,
                    modifier = Modifier.size(size),
                )
            }
        } else {
            LottieAnimation(composition = composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}

/**
 * O Lumi da S-43 (lumi.md, seção 4): com [play] (chegando da S-04), o `lumi-assentando` uma vez (300 ms, do feliz ao
 * neutro) e depois o `lumi-piscando` até 20 s; a contagem dos 20 s recomeça a cada [blinkKey] novo (a volta da S-42
 * ou da S-21). Sem [play] (tela recriada), o neutro já parado, piscando. Não reage a nada da tela: nem às marcas,
 * nem à recusa. Com [reducedMotion] ou se não carregar, o neutro parado. Decorativo.
 */
@Composable
internal fun HabitLumi(
    size: Dp,
    play: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    blinkKey: Int = 0,
    nextBlinkDelay: () -> Long = { OnboardingLumiMotion.randomBlinkDelay() },
) {
    val settle = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_assentando))
    val blink = rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.lumi_piscando))
    val animatable = rememberLottieAnimatable()
    val latestDelay by rememberUpdatedState(nextBlinkDelay)
    var settled by remember { mutableStateOf(!play || reducedMotion) }
    LaunchedEffect(Unit) {
        if (settled) return@LaunchedEffect
        settle.awaitOrNull()?.let { animatable.animate(it, iterations = 1, ignoreSystemAnimationsDisabled = true) }
        settled = true
    }
    LaunchedEffect(settled, blinkKey, reducedMotion) {
        if (!settled || reducedMotion) return@LaunchedEffect
        val blinking = blink.awaitOrNull() ?: return@LaunchedEffect
        animatable.blinkUntilStop(blinking, latestDelay) {}
    }
    val composition = animatable.composition
    val still = reducedMotion || (settled && composition == null) || (settled && blink.isFailure)
    Box(
        modifier
            .size(size)
            .testTag(if (still) OnboardingLumiTestTags.HABIT_STILL else OnboardingLumiTestTags.HABIT)
            .clearAndSetSemantics {},
    ) {
        if (still) {
            Image(painter = painterResource(R.drawable.ill_lumi_neutro), contentDescription = null, modifier = Modifier.size(size))
        } else if (composition != null) {
            LottieAnimation(composition = composition, progress = { animatable.progress }, modifier = Modifier.size(size))
        }
    }
}
