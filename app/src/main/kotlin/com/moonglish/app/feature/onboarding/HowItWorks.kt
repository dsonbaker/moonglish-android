package com.moonglish.app.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.Countdown
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.LessonTiming
import com.moonglish.app.feature.lesson.LoopHandle
import com.moonglish.app.feature.lesson.LoopRange
import com.moonglish.app.feature.today.StillWatchControls
import com.moonglish.app.feature.today.SwipeHint
import com.moonglish.app.feature.today.WatchControl
import com.moonglish.app.feature.today.rememberScreenReaderEnabled
import com.moonglish.app.feature.today.requestFocusAfterFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Tags da S-45. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object HowItWorksTestTags {
    const val SCREEN = "how_screen"
    const val FRAME = "how_frame"
    const val PANEL = "how_panel"
    const val HINT = "how_hint"
    const val GOT_IT = "how_got_it"

    /** O que entra de baixo com o gesto, no lugar da primeira lição, até Hoje aparecer. */
    const val NEXT = "how_next"

    /** "Passo X de 4". */
    const val COUNTER = "how_step_counter"

    /** "Pular", nos passos 1 a 3. */
    const val SKIP = "how_skip"

    /** Título e explicação dos passos 1 a 3. */
    const val STEP_TITLE = "how_step_title"
    const val STEP_BODY = "how_step_body"

    /** "Próximo", nos passos 1 a 3 (no passo 4, o mesmo botão é o "Entendi", [GOT_IT]). */
    const val NEXT_STEP = "how_next_step"

    /** A camada dos controles da S-09 parados (passos 1 a 3); o que ela mostra está em [HowItWorksSemantics.Controls]. */
    const val CONTROLS = "how_controls"

    /** A mão dos passos 2 e 3 (`ic_sym_toque`). */
    const val HAND = "how_hand"

    /** A área do texto dos passos 1 a 3, que rola por dentro do painel com fonte grande. */
    const val STEP_TEXT = "how_step_text"
}

/** O que a camada de controles parados mostra num quadro: o destaque do passo e o estado da demonstração. */
internal data class HowControlsFrame(
    val highlighted: Set<WatchControl>,
    val loopOn: Boolean,
    val loopRange: LoopRange?,
    /** A opacidade da mão: 0 fora da tela, 1 inteira. */
    val handAlpha: Float,
)

/** Propriedades de teste da S-45 (fora do que o leitor de tela lê). */
internal object HowItWorksSemantics {
    val Controls = SemanticsPropertyKey<HowControlsFrame>("HowItWorksControls")
}

private var SemanticsPropertyReceiver.howControls by HowItWorksSemantics.Controls

/** As duas páginas do gesto: a S-45 e, embaixo dela, a entrada da primeira lição. */
private const val HOW_PAGES = 2
private const val LESSON_PAGE = 1

/** Como a S-45 saiu por um botão; sem nenhum, foi o gesto. */
private sealed interface HowExit {
    data object GotIt : HowExit

    data class Skip(
        val step: Int,
    ) : HowExit
}

/**
 * S-45 Como funciona em 4 passos (hub docs/design/onboarding/estados.md, seções 7, 10 a 13; spec H6 e R4.1 a R4.4), de
 * borda a borda, sem o Lumi.
 *
 * - O quadro de exemplo parado (`ill_s45_cena_exemplo`, 9:16) em tela cheia, com corte para preencher (aspect fill), e
 *   `media-background` atrás. Ele não troca com o tema: é o "vídeo" da tela.
 * - Passos 1 a 3: por cima do quadro, os controles da S-09 parados, desenhados pela própria lição
 *   ([StillWatchControls], no tema escuro do feed), com o controle do passo num anel e os outros a 38%
 *   ([HowHighlight]); no pé, o painel em `media-scrim` com "Passo X de 4" e "Pular" na mesma linha, o título, a
 *   explicação e "Próximo". A área do texto tem a altura do maior dos três passos: nada muda de lugar ao avançar. A
 *   200%, o painel cresce até 16 dp abaixo da barra de status e o texto rola por dentro, com a linha do contador e
 *   "Próximo" fixos. "Pular" abre a primeira lição ([onSkip] com o passo); deslizar não faz nada.
 * - A mão ([HowHand]): no passo 2, o toque duplo em Repetir liga o laço; no passo 3, arrasta as bolinhas até 30% e
 *   70%. Começa 400 ms depois do passo, toca duas vezes e para no quadro final, em menos de 5 s. Com Reduzir movimento
 *   ([reducedMotion]) ou o leitor de tela, fica parada no quadro final desde o começo.
 * - Passo 4: a S-45 da revisão 2. Os controles saem, o painel encolhe até a dica de deslizar da S-11 ([SwipeHint], em
 *   `on-media`), a linha e "Entendi", no lugar do "Próximo"; "Pular" some com o lugar guardado. O gesto é o do feed: um
 *   pager vertical com o mesmo `PagerDefaults.flingBehavior` (o mesmo limiar), só no passo 4; deslizar para cima uma
 *   vez leva o quadro com o dedo e a lição entra de baixo; para baixo, nada. [onDone] recebe se foi pelo gesto.
 * - "Entendi" e "Pular" fazem a mesma passagem do gesto; com Reduzir movimento, a troca de passo é direta, o gesto
 *   encaixa sem animação e a saída é um esmaecimento de 200 ms.
 * - Voltar do sistema: nos passos 2 a 4, volta um passo; no passo 1, segue a regra de hoje.
 * - Leitor de tela: o sistema anuncia `onboarding_how_title` ao entrar; o foco vai ao contador a cada passo. Ordem:
 *   contador, título, explicação, o quadro (imagem com o destaque do passo), "Próximo" (ou "Entendi") e "Pular" por
 *   último. Os controles e a mão ficam fora da árvore. Com ele ligado, o pager não rola e os botões são o caminho.
 */
@Composable
fun HowItWorksScreen(
    onDone: (byGesture: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onSkip: (step: Int) -> Unit = {},
    reducedMotion: Boolean = rememberReducedMotion(),
    screenReader: Boolean = rememberScreenReaderEnabled(),
    initialStep: Int = 1,
) {
    val latestDone by rememberUpdatedState(onDone)
    val latestSkip by rememberUpdatedState(onSkip)
    var step by rememberSaveable { mutableIntStateOf(initialStep.coerceIn(1, HOW_IT_WORKS_STEPS)) }
    val pager = rememberPagerState { HOW_PAGES }
    val scope = rememberCoroutineScope()
    var exit by remember { mutableStateOf<HowExit?>(null) }
    val fade = remember { Animatable(1f) }
    val finish: (HowExit?) -> Unit = { how ->
        when (how) {
            null -> latestDone(true)
            HowExit.GotIt -> latestDone(false)
            is HowExit.Skip -> latestSkip(how.step)
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.first { it == LESSON_PAGE }
        finish(exit)
    }
    val leave: (HowExit) -> Unit = { how ->
        if (exit == null) {
            exit = how
            scope.launch {
                if (reducedMotion) {
                    fade.animateTo(0f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Exit))
                    finish(how)
                } else {
                    pager.animateScrollToPage(LESSON_PAGE)
                }
            }
        }
    }
    // Nos passos 2 a 4, o voltar do sistema volta um passo (como a S-44); no passo 1, a regra de hoje.
    BackHandler(enabled = step > 1 && exit == null) { step -= 1 }
    val pane = stringResource(R.string.onboarding_how_title)
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .semantics { paneTitle = pane }
                .testTag(HowItWorksTestTags.SCREEN),
    ) {
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
            // O gesto só abre a lição no passo 4 (H6); nos outros, deslizar não move nada.
            userScrollEnabled = step == HOW_IT_WORKS_STEPS && !screenReader && exit == null,
            // O mesmo encaixe do feed da lição (o mesmo limiar); com Reduzir movimento, sem animação ao soltar.
            flingBehavior =
                if (reducedMotion) {
                    PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = snap())
                } else {
                    PagerDefaults.flingBehavior(state = pager)
                },
        ) { page ->
            if (page == LESSON_PAGE) {
                Box(Modifier.fillMaxSize().testTag(HowItWorksTestTags.NEXT))
            } else {
                HowItWorksPage(
                    step = step,
                    reducedMotion = reducedMotion,
                    handStill = reducedMotion || screenReader,
                    onNext = { if (exit == null && step < HOW_IT_WORKS_STEPS) step += 1 },
                    onSkip = { leave(HowExit.Skip(step)) },
                    onGotIt = { leave(HowExit.GotIt) },
                )
            }
        }
    }
}

@Composable
private fun HowItWorksPage(
    step: Int,
    reducedMotion: Boolean,
    handStill: Boolean,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onGotIt: () -> Unit,
) {
    val lastStep = step == HOW_IT_WORKS_STEPS
    val frame = stringResource(R.string.onboarding_how_frame_a11y)
    val frameA11y =
        highlightA11yRes(step)?.let { stringResource(R.string.onboarding_how_frame_highlight_a11y, frame, stringResource(it)) } ?: frame
    val demo = remember { HandDemo() }
    LaunchedEffect(step, handStill) { demo.run(step, still = handStill) }
    val highlight = rememberHowHighlight(step, reducedMotion)
    BoxWithConstraints(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        val halfScreen = maxHeight / 2
        Image(
            painter = painterResource(R.drawable.ill_s45_cena_exemplo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .fillMaxSize()
                    // A tag antes do clearAndSetSemantics: depois dele, ela seria apagada junto.
                    .testTag(HowItWorksTestTags.FRAME)
                    // Atrás do painel na tela, mas lido depois da explicação (estados.md, seção 10).
                    .clearAndSetSemantics {
                        contentDescription = frameA11y
                        role = Role.Image
                        traversalIndex = TRAVERSAL_FRAME
                    },
        )
        // A coluna fica a 16 dp da barra de status; o degradê de 32 dp em cima dela (WatchControlsBand) é transparente
        // no alto e pode passar por baixo da barra, como na prévia (estados.md, seções 7.1 e 12). Assim o painel tem a
        // altura do texto inteiro com a fonte padrão no A26 (03f): sem isso, faltavam cerca de 22 dp e o texto rolava.
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(CONTROLS_TOP_INSETS),
        ) {
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(
                visible = !lastStep,
                enter =
                    if (reducedMotion) {
                        EnterTransition.None
                    } else {
                        fadeIn(
                            tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter),
                        )
                    },
                exit =
                    if (reducedMotion) {
                        ExitTransition.None
                    } else {
                        fadeOut(
                            tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Exit),
                        )
                    },
            ) {
                // A lição desenha o feed no tema escuro (TodayScreen): os controles ficam iguais com o aparelho claro.
                MoonglishTheme(darkTheme = true) {
                    StillWatchControls(
                        session = demo.session(),
                        modifier =
                            Modifier
                                .testTag(HowItWorksTestTags.CONTROLS)
                                // A opacidade da mão muda a cada quadro: lida só aqui, sem recompor os controles.
                                .semantics {
                                    howControls =
                                        HowControlsFrame(highlightedControls(step), demo.loopOn, demo.loopRange, demo.handAlpha.value)
                                },
                        controlModifier = highlight::modifierFor,
                    )
                }
            }
            HowPanel(
                step = step,
                reducedMotion = reducedMotion,
                onNext = onNext,
                onSkip = onSkip,
                onGotIt = onGotIt,
                // No passo 4, como a S-45 de hoje: se passar da metade da tela, o texto rola por dentro.
                modifier = if (lastStep) Modifier.heightIn(max = halfScreen) else Modifier,
            )
        }
        HowHighlightAndHand(step = step, highlight = highlight, demo = demo, modifier = Modifier.matchParentSize())
    }
}

/**
 * O painel no pé, em `media-scrim` até o fim da tela (por trás da barra de navegação): a linha de 48 dp com "Passo X de
 * 4" e "Pular", o texto do passo e o botão principal ("Próximo" ou "Entendi", no mesmo lugar e com a mesma largura).
 */
@Composable
private fun HowPanel(
    step: Int,
    reducedMotion: Boolean,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onGotIt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lastStep = step == HOW_IT_WORKS_STEPS
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(HowItWorksTestTags.PANEL)
                .background(MoonglishTheme.extendedColors.mediaScrim)
                .windowInsetsPadding(WindowInsets.navigationBars)
                // Do passo 3 para o 4, o painel encolhe em 350 ms até o desenho de hoje; com Reduzir movimento, direto.
                .then(if (reducedMotion) Modifier else Modifier.animateContentSize(tween(MoonglishMotion.MEDIUM_MILLIS)))
                .padding(
                    start = MoonglishSpacing.lg,
                    end = MoonglishSpacing.lg,
                    top = MoonglishSpacing.sm,
                    bottom = MoonglishSpacing.md,
                ),
    ) {
        HowCounterRow(step = step, reducedMotion = reducedMotion, onSkip = onSkip)
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f, fill = false),
            transitionSpec = {
                if (reducedMotion) {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                } else {
                    // O texto sai em 150 ms e o novo entra em 200 ms (estados.md, seção 7.5).
                    (
                        fadeIn(
                            tween(
                                MoonglishMotion.SHORT_MILLIS,
                                delayMillis = MoonglishMotion.XSHORT_MILLIS,
                                easing = MoonglishEasing.Enter,
                            ),
                        ) togetherWith
                            fadeOut(tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit))
                    ).using(null)
                }
            },
            label = "passo da S-45",
        ) { shown ->
            if (shown == HOW_IT_WORKS_STEPS) HowSwipeText(reducedMotion = reducedMotion) else HowStepText(shown)
        }
        Spacer(Modifier.height(MoonglishSpacing.lg))
        MoonglishPrimaryButton(
            text = stringResource(if (lastStep) R.string.onboarding_how_got_it else R.string.onboarding_how_step_next),
            onClick = if (lastStep) onGotIt else onNext,
            onClickLabel =
                stringResource(if (lastStep) R.string.onboarding_how_got_it_click_label else R.string.onboarding_how_step_next_click_label),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { traversalIndex = TRAVERSAL_PRIMARY }
                    .testTag(if (lastStep) HowItWorksTestTags.GOT_IT else HowItWorksTestTags.NEXT_STEP),
        )
    }
}

/**
 * A linha de 48 dp: "Passo X de 4" no início (o foco vai para ele a cada passo) e "Pular" no fim, com o texto na
 * margem de 24 dp, como o "1 de 2 · Pular" da S-44. No passo 4, "Pular" some (esmaece em 150 ms; com Reduzir movimento,
 * direto) e o lugar fica. O leitor de tela o lê por último, depois do botão principal.
 */
@Composable
private fun HowCounterRow(
    step: Int,
    reducedMotion: Boolean,
    onSkip: () -> Unit,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MoonglishSize.touchMin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Um nó novo a cada passo: o pedido de foco move o leitor de tela para ele, que lê o passo novo.
        key(step) {
            val counterFocus = remember { FocusRequester() }
            LaunchedEffect(counterFocus) { counterFocus.requestFocusAfterFrame() }
            Text(
                text = stringResource(R.string.onboarding_how_step_counter, step, HOW_IT_WORKS_STEPS),
                style = MoonglishTypography.label,
                color = onMedia,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(counterFocus)
                        .focusable()
                        .semantics { traversalIndex = TRAVERSAL_COUNTER }
                        .testTag(HowItWorksTestTags.COUNTER),
            )
        }
        HowSkipButton(visible = step < HOW_IT_WORKS_STEPS, reducedMotion = reducedMotion, onSkip = onSkip)
    }
}

/** "Pular" no fim da linha do contador; no passo 4 ([visible] falso), some e o lugar fica. */
@Composable
private fun HowSkipButton(
    visible: Boolean,
    reducedMotion: Boolean,
    onSkip: () -> Unit,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    val skipLabel = stringResource(R.string.onboarding_how_step_skip_click_label)
    Box(modifier = Modifier.offset(x = SKIP_INSET), contentAlignment = Alignment.CenterEnd) {
        // O lugar reservado: o mesmo botão, invisível e fora do leitor de tela.
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
            TextButton(onClick = {}, enabled = false, contentPadding = SKIP_PADDING) {
                Text(stringResource(R.string.onboarding_how_step_skip), style = MoonglishTypography.label)
            }
        }
        AnimatedVisibility(
            visible = visible,
            enter =
                if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(
                        tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter),
                    )
                },
            exit =
                if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(
                        tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit),
                    )
                },
        ) {
            TextButton(
                onClick = onSkip,
                colors = MoonglishComponentDefaults.textButtonColors(contentColor = onMedia),
                contentPadding = SKIP_PADDING,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .semantics {
                            traversalIndex = TRAVERSAL_SKIP
                            onClick(label = skipLabel) {
                                onSkip()
                                true
                            }
                        }.testTag(HowItWorksTestTags.SKIP),
            ) { Text(stringResource(R.string.onboarding_how_step_skip), style = MoonglishTypography.label) }
        }
    }
}

/**
 * O texto dos passos 1 a 3: título (`item-title`, cabeçalho, 4 dp abaixo da linha) e, 8 dp abaixo, a explicação
 * (`supporting`, um nó só). A área tem a altura do maior dos três (as cópias invisíveis, fora do leitor de tela) e
 * rola por dentro quando o painel não cabe (fonte grande).
 */
@Composable
private fun HowStepText(step: Int) {
    Box {
        (1 until HOW_IT_WORKS_STEPS).forEach { reserved ->
            StepTitleAndBody(reserved, Modifier.alpha(0f).clearAndSetSemantics {})
        }
        Box(
            Modifier
                .matchParentSize()
                .verticalScroll(rememberScrollState())
                .semantics { traversalIndex = TRAVERSAL_TITLE }
                .testTag(HowItWorksTestTags.STEP_TEXT),
        ) {
            StepTitleAndBody(
                step = step,
                titleModifier = Modifier.semantics { heading() }.testTag(HowItWorksTestTags.STEP_TITLE),
                bodyModifier = Modifier.testTag(HowItWorksTestTags.STEP_BODY),
            )
        }
    }
}

@Composable
private fun StepTitleAndBody(
    step: Int,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    bodyModifier: Modifier = Modifier,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Column(modifier.fillMaxWidth().padding(top = MoonglishSpacing.xs)) {
        Text(
            text = stringResource(stepTitleRes(step)),
            style = MoonglishTypography.itemTitle,
            color = onMedia,
            modifier = titleModifier.fillMaxWidth().semantics { traversalIndex = TRAVERSAL_TITLE },
        )
        Spacer(Modifier.height(MoonglishSpacing.sm))
        Text(
            text = stringResource(stepBodyRes(step)),
            style = MoonglishTypography.supporting,
            color = onMedia,
            modifier = bodyModifier.fillMaxWidth().semantics { traversalIndex = TRAVERSAL_BODY },
        )
    }
}

/** O texto do passo 4, o da S-45 de hoje: a dica de deslizar da S-11 (cabeçalho) e a linha, centradas. */
@Composable
private fun HowSwipeText(reducedMotion: Boolean) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SwipeHint(
            visible = true,
            reducedMotion = reducedMotion,
            color = onMedia,
            text = stringResource(R.string.onboarding_how_hint),
            textStyle = MoonglishTypography.itemTitle,
            textModifier =
                Modifier
                    .semantics {
                        heading()
                        traversalIndex = TRAVERSAL_TITLE
                    }.testTag(HowItWorksTestTags.HINT),
        )
        Text(
            text = stringResource(R.string.onboarding_how_body),
            style = MoonglishTypography.supporting,
            color = onMedia,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { traversalIndex = TRAVERSAL_BODY },
        )
    }
}

/**
 * O destaque do passo (estados.md, seção 7.3): onde cada controle está na tela, para o anel, e a opacidade de cada um
 * (o do passo inteiro, os outros a 38%, o valor de conteúdo desativado do Material 3). A troca leva 200 ms; com
 * Reduzir movimento, é direta.
 */
@Stable
private class HowHighlight(
    private val alphas: Map<WatchControl, State<Float>>,
    val ringAlphas: Map<HowRing, State<Float>>,
) {
    /** Onde cada controle está, na raiz. */
    val bounds = mutableStateMapOf<WatchControl, Rect>()

    fun modifierFor(control: WatchControl): Modifier =
        Modifier
            .onGloballyPositioned { bounds[control] = Rect(it.positionInRoot(), it.size.toSize()) }
            .graphicsLayer { alpha = alphas.getValue(control).value }
}

/** Os anéis: no passo 1, o seletor e o círculo Seguir; no 2, Repetir e 0,75x num só; no 3, a barra de tempo. */
private enum class HowRing(
    val step: Int,
) {
    STAGE(1),
    FOLLOW(1),
    REPEAT_AND_SLOW(2),
    TIMELINE(3),
}

@Composable
private fun rememberHowHighlight(
    step: Int,
    reducedMotion: Boolean,
): HowHighlight {
    val spec = if (reducedMotion) snap() else tween<Float>(MoonglishMotion.SHORT_MILLIS)
    val highlighted = highlightedControls(step)
    val alphas =
        WatchControl.entries.associateWith { control ->
            animateFloatAsState(if (control in highlighted) 1f else DIMMED_ALPHA, spec, label = "destaque")
        }
    val rings = HowRing.entries.associateWith { ring -> animateFloatAsState(if (ring.step == step) 1f else 0f, spec, label = "anel") }
    return remember { HowHighlight(alphas, rings) }
}

/** O que fica inteiro em cada passo (estados.md, seção 7.3); no passo 4, a camada sai. */
private fun highlightedControls(step: Int): Set<WatchControl> =
    when (step) {
        1 -> setOf(WatchControl.STAGE, WatchControl.FOLLOW)
        2 -> setOf(WatchControl.REPEAT, WatchControl.SLOW)
        3 -> setOf(WatchControl.TIMELINE)
        else -> emptySet()
    }

/**
 * Por cima de tudo, sem nada para o leitor de tela e sem toque: os anéis do destaque e a mão. O anel tem 3 dp em
 * `on-media`, a 2 dp do controle, com 2 dp de `media-background` na folga e por fora; cantos de 20 dp em volta de botão
 * e rótulo, pílula no seletor e na barra de tempo.
 */
@Composable
private fun HowHighlightAndHand(
    step: Int,
    highlight: HowHighlight,
    demo: HandDemo,
    modifier: Modifier = Modifier,
) {
    val colors = MoonglishTheme.extendedColors
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        Canvas(Modifier.matchParentSize()) {
            fun at(control: WatchControl): Rect? = highlight.bounds[control]?.translate(-origin)
            HowRing.entries.forEach { ring ->
                val alpha = highlight.ringAlphas.getValue(ring).value
                if (alpha <= 0f) return@forEach
                val target =
                    when (ring) {
                        HowRing.STAGE ->
                            at(
                                WatchControl.STAGE,
                            )?.let { if (largeFont) it else it.deflateVertically(MoonglishSpacing.sm.toPx()) }
                        HowRing.FOLLOW -> at(WatchControl.FOLLOW)
                        HowRing.REPEAT_AND_SLOW ->
                            at(WatchControl.REPEAT)?.let { repeat ->
                                at(WatchControl.SLOW)?.let { repeat.around(it) }
                            }
                        HowRing.TIMELINE -> at(WatchControl.TIMELINE)?.let { timelineRingTarget(it) }
                    } ?: return@forEach
                val pill = ring == HowRing.STAGE || ring == HowRing.TIMELINE
                drawHighlightRing(target, pill, alpha, colors.onMedia, colors.mediaBackground)
            }
            if (step == 2 && demo.arcs) {
                at(
                    WatchControl.REPEAT,
                )?.let { drawDoubleTapArcs(repeatAnchor(it), demo.handAlpha.value, colors.onMedia, colors.mediaBackground) }
            }
        }
        val target =
            when (step) {
                2 -> highlight.bounds[WatchControl.REPEAT]
                3 -> highlight.bounds[WatchControl.TIMELINE]
                else -> null
            }?.translate(-origin)
        if (target != null) {
            // A posição da mão na barra de tempo muda a cada quadro: lida só no posicionamento ([HowHand]).
            HowHand(
                anchor = { if (step == 2) repeatAnchor(target) else timelineAnchor(target, demo.handFraction.value) },
                tilted = step == 2,
                demo = demo,
            )
        }
    }
}

/**
 * A mão `ic_sym_toque` (lumi.md, seção 4): a grade de 24 desenhada a 68 dp (a mão fica com cerca de 40 dp), ancorada
 * pela ponta do dedo em [anchor] (lido no posicionamento, não na composição), em duas camadas: os três caminhos com preenchimento e traço de 1,5 unidade em
 * `media-background` e, por cima, o miolo em `on-media`. No passo 2 ([tilted]), inclinada 60 graus em volta da ponta,
 * vindo de baixo e da esquerda para não cobrir 0,75x. Decorativa.
 */
@Composable
private fun HowHand(
    anchor: Density.() -> Offset,
    tilted: Boolean,
    demo: HandDemo,
) {
    val colors = MoonglishTheme.extendedColors
    val hand = rememberOutlinedHand(fill = colors.onMedia, outline = colors.mediaBackground)
    val tipX = HAND_TIP_X / hand.viewportWidth
    val tipY = HAND_TIP_Y / hand.viewportHeight
    Image(
        painter = rememberVectorPainter(hand),
        contentDescription = null,
        modifier =
            Modifier
                .size(HAND_GRID)
                .offset {
                    val grid = HAND_GRID.toPx()
                    val tip = anchor()
                    IntOffset((tip.x - tipX * grid).roundToInt(), (tip.y - tipY * grid).roundToInt())
                }.graphicsLayer {
                    alpha = demo.handAlpha.value
                    scaleX = demo.press.value
                    scaleY = demo.press.value
                    rotationZ = if (tilted) HAND_TILT_DEGREES else 0f
                    transformOrigin = TransformOrigin(tipX, tipY)
                }.testTag(HowItWorksTestTags.HAND)
                // Decorativa: a tag antes, para os testes; nada dela para o leitor de tela.
                .clearAndSetSemantics {},
    )
}

/** A mão em duas camadas: o contorno em [outline] por baixo e o miolo em [fill] por cima. */
@Composable
private fun rememberOutlinedHand(
    fill: Color,
    outline: Color,
): ImageVector {
    val source = ImageVector.vectorResource(R.drawable.ic_sym_toque)
    return remember(source, fill, outline) {
        val paths = source.root.paths()
        ImageVector
            .Builder(
                name = "mao_com_contorno",
                defaultWidth = source.defaultWidth,
                defaultHeight = source.defaultHeight,
                viewportWidth = source.viewportWidth,
                viewportHeight = source.viewportHeight,
            ).apply {
                paths.forEach {
                    addPath(
                        pathData = it.pathData,
                        fill = SolidColor(outline),
                        stroke = SolidColor(outline),
                        strokeLineWidth = HAND_OUTLINE_UNITS,
                        strokeLineJoin = StrokeJoin.Round,
                    )
                }
                paths.forEach { addPath(pathData = it.pathData, fill = SolidColor(fill)) }
            }.build()
    }
}

private fun VectorGroup.paths(): List<VectorPath> =
    flatMap { node ->
        when (node) {
            is VectorPath -> listOf(node)
            is VectorGroup -> node.paths()
        }
    }

/** A ponta do dedo no centro do botão Repetir (o botão de 48 dp fica no alto do item, com o rótulo embaixo). */
private fun Density.repeatAnchor(item: Rect): Offset = Offset(item.center.x, item.top + MoonglishSize.touchMin.toPx() / 2)

/** A ponta do dedo sobre a bolinha em [fraction] do trilho (24 dp das bordas; o centro no meio dos 4 dp do trilho). */
private fun Density.timelineAnchor(
    band: Rect,
    fraction: Float,
): Offset {
    val inset = MoonglishSpacing.lg.toPx()
    return Offset(band.left + inset + fraction * (band.width - 2 * inset), band.top + MoonglishSpacing.xs.toPx() / 2)
}

/** O que o anel da barra de tempo cerca: o trilho com as duas bolinhas de 16 dp nas pontas. */
private fun DrawScope.timelineRingTarget(band: Rect): Rect {
    val inset = MoonglishSpacing.lg.toPx()
    val dot = MoonglishSpacing.md.toPx() / 2
    val centerY = band.top + MoonglishSpacing.xs.toPx() / 2
    return Rect(band.left + inset - dot, centerY - dot, band.right - inset + dot, centerY + dot)
}

private fun Rect.deflateVertically(by: Float): Rect = Rect(left, top + by, right, bottom - by)

/** O menor retângulo com este e [other] dentro. */
private fun Rect.around(other: Rect): Rect =
    Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

private fun DrawScope.drawHighlightRing(
    target: Rect,
    pill: Boolean,
    alpha: Float,
    ring: Color,
    border: Color,
) {
    val ringWidth = MoonglishSize.focusRing.toPx()
    val gap = MoonglishSize.focusRingGap.toPx()
    val outside = MoonglishSize.border.toPx()
    // A borda escura: da folga até 2 dp por fora do anel.
    val band = gap + ringWidth + outside
    val bandRect = target.inflate(band / 2)
    val ringRect = target.inflate(gap + ringWidth / 2)

    fun corner(rect: Rect): CornerRadius =
        if (pill) {
            CornerRadius(rect.height / 2)
        } else {
            CornerRadius(MoonglishRadius.lg.toPx() + (rect.width - target.width) / 2)
        }
    drawRoundRect(
        color = border,
        topLeft = bandRect.topLeft,
        size = bandRect.size,
        cornerRadius = corner(bandRect),
        style = Stroke(band),
        alpha = alpha,
    )
    drawRoundRect(
        color = ring,
        topLeft = ringRect.topLeft,
        size = ringRect.size,
        cornerRadius = corner(ringRect),
        style = Stroke(ringWidth),
        alpha = alpha,
    )
}

/** Os dois arcos do toque duplo, em volta da ponta do dedo, do lado oposto à mão. */
private fun DrawScope.drawDoubleTapArcs(
    tip: Offset,
    alpha: Float,
    arc: Color,
    border: Color,
) {
    val line = MoonglishSize.border.toPx()
    val outline = MoonglishSize.edge.toPx() + line
    listOf(
        MoonglishSize.touchMin / 2 + MoonglishSpacing.xs,
        MoonglishSize.touchMin / 2 + MoonglishSpacing.sm + MoonglishSpacing.xs,
    ).forEach { radius ->
        val r = radius.toPx()
        val topLeft = Offset(tip.x - r, tip.y - r)
        val size = Size(2 * r, 2 * r)
        listOf(border to Stroke(outline, cap = StrokeCap.Round), arc to Stroke(line, cap = StrokeCap.Round)).forEach { (color, stroke) ->
            drawArc(
                color = color,
                startAngle = ARC_START_DEGREES,
                sweepAngle = ARC_SWEEP_DEGREES,
                useCenter = false,
                topLeft = topLeft,
                size = size,
                alpha = alpha,
                style = stroke,
            )
        }
    }
}

/**
 * A demonstração da mão (estados.md, seção 7.4), que muda o estado parado dos controles: no passo 2, o laço; no 3, o
 * pedaço escolhido e a bolinha arrastada. Fora dela, os controles ficam no estado parado (etapa 1, trecho pausado em
 * 40%, o anel do círculo Seguir parado em 60%, sem laço e sem pedaço).
 */
@Stable
private class HandDemo {
    val handAlpha = Animatable(0f)
    val press = Animatable(1f)
    val handFraction = Animatable(0f)
    var loopOn by mutableStateOf(false)
    var loopRange by mutableStateOf<LoopRange?>(null)
    var dragging by mutableStateOf<LoopHandle?>(null)
    var arcs by mutableStateOf(false)

    /** O estado da lição que os controles parados mostram agora. */
    fun session(): LessonStageState =
        LessonStageState(
            lessonId = "",
            durationMs = DEMO_DURATION_MS,
            clipStatus = ClipStatus.Ready,
            countdown =
                Countdown(
                    target = CountdownTarget.ENGLISH_STAGE,
                    totalMillis = LessonTiming.FOLLOW_COUNTDOWN_MILLIS,
                    remainingMillis = LessonTiming.FOLLOW_COUNTDOWN_MILLIS - (LessonTiming.FOLLOW_COUNTDOWN_MILLIS * DEMO_RING).toLong(),
                    paused = true,
                ),
            positionMs = DEMO_POSITION_MS,
            loopOn = loopOn,
            loopRange = loopRange,
            loopDragging = dragging,
        )

    /** O passo [step] começou: tudo volta ao parado; com [still], o quadro final na hora; senão, a mão toca duas vezes. */
    suspend fun run(
        step: Int,
        still: Boolean,
    ) {
        reset()
        when (step) {
            2 -> if (still) finalDoubleTap() else playDoubleTap()
            3 -> if (still) finalDrag() else playDrag()
        }
    }

    private suspend fun reset() {
        handAlpha.snapTo(0f)
        press.snapTo(1f)
        handFraction.snapTo(0f)
        loopOn = false
        loopRange = null
        dragging = null
        arcs = false
    }

    private suspend fun finalDoubleTap() {
        loopOn = true
        arcs = true
        handAlpha.snapTo(1f)
    }

    private suspend fun finalDrag() {
        loopRange = LoopRange(DEMO_LOOP_START_MS, DEMO_LOOP_END_MS)
        handFraction.snapTo(DEMO_LOOP_END)
        handAlpha.snapTo(1f)
    }

    /** Passo 2: entra, dois toques em Repetir (o segundo liga o laço), fica, sai; na segunda vez, para no quadro final. */
    private suspend fun playDoubleTap() {
        pauseFor(DEMO_START_DELAY_MS)
        repeat(DEMO_RUNS) { run ->
            handAlpha.animateTo(1f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter))
            tap()
            pauseFor(DOUBLE_TAP_GAP_MS)
            // Na lição, o laço liga quando o segundo dedo encosta.
            loopOn = true
            tap()
            arcs = true
            if (run == DEMO_RUNS - 1) return
            pauseFor(DEMO_HOLD_MS)
            arcs = false
            // A mão sai em 150 ms e Repetir volta ao desligado com a troca de 200 ms da própria lição.
            loopOn = false
            handAlpha.animateTo(0f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit))
        }
    }

    private suspend fun tap() {
        press.animateTo(HAND_PRESS_SCALE, tween(TAP_HALF_MS, easing = MoonglishEasing.Enter))
        press.animateTo(1f, tween(TAP_HALF_MS, easing = MoonglishEasing.Exit))
    }

    /**
     * Passo 3: encosta na bolinha do início e a arrasta até 30%, vai à do fim e a arrasta até 70% (a bolinha arrastada
     * cresce, como na lição); fica, sai e as bolinhas voltam às pontas; na segunda vez, para no quadro final.
     */
    private suspend fun playDrag() {
        pauseFor(DEMO_START_DELAY_MS)
        repeat(DEMO_RUNS) { run ->
            handFraction.snapTo(0f)
            handAlpha.animateTo(1f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter))
            dragging = LoopHandle.START
            handFraction.animateTo(DEMO_LOOP_START, tween(DRAG_MILLIS, easing = MoonglishEasing.Enter)) {
                loopRange = LoopRange(msAt(value), DEMO_DURATION_MS)
            }
            loopRange = LoopRange(DEMO_LOOP_START_MS, DEMO_DURATION_MS)
            dragging = null
            handFraction.animateTo(1f, tween(HAND_MOVE_MILLIS, easing = MoonglishEasing.Enter))
            dragging = LoopHandle.END
            handFraction.animateTo(DEMO_LOOP_END, tween(DRAG_MILLIS, easing = MoonglishEasing.Enter)) {
                loopRange = LoopRange(DEMO_LOOP_START_MS, msAt(value))
            }
            loopRange = LoopRange(DEMO_LOOP_START_MS, DEMO_LOOP_END_MS)
            dragging = null
            if (run == DEMO_RUNS - 1) return
            pauseFor(DEMO_HOLD_MS)
            // As bolinhas voltam às pontas em 200 ms, com o deslizar da própria lição.
            loopRange = null
            handAlpha.animateTo(0f, tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit))
        }
    }

    private fun msAt(fraction: Float): Long = (fraction * DEMO_DURATION_MS).roundToLong()
}

/** Espera [millis] pelo relógio de quadros (o mesmo das animações). */
private suspend fun pauseFor(millis: Long) {
    val start = withFrameMillis { it }
    do {
        val now = withFrameMillis { it }
    } while (now - start < millis)
}

private fun stepTitleRes(step: Int): Int =
    when (step) {
        1 -> R.string.onboarding_how_step1_title
        2 -> R.string.onboarding_how_step2_title
        else -> R.string.onboarding_how_step3_title
    }

private fun stepBodyRes(step: Int): Int =
    when (step) {
        1 -> R.string.onboarding_how_step1_body
        2 -> R.string.onboarding_how_step2_body
        else -> R.string.onboarding_how_step3_body
    }

private fun highlightA11yRes(step: Int): Int? =
    when (step) {
        1 -> R.string.onboarding_how_step1_highlight_a11y
        2 -> R.string.onboarding_how_step2_highlight_a11y
        3 -> R.string.onboarding_how_step3_highlight_a11y
        else -> null
    }

/** A ordem do leitor de tela (textos.md): passo, controle, explicação, quadro, ações, "Pular" por último. */
private const val TRAVERSAL_COUNTER = 0f
private const val TRAVERSAL_TITLE = 1f
private const val TRAVERSAL_BODY = 2f
private const val TRAVERSAL_FRAME = 3f
private const val TRAVERSAL_PRIMARY = 4f
private const val TRAVERSAL_SKIP = 5f

/**
 * O espaço acima dos controles dos passos 1 a 3: a barra de status e 16 dp até a coluna de controles, descontado o
 * degradê de 32 dp que a lição põe em cima da coluna (`WatchControlsBand`, padding de cima `space.xl`). Nunca negativo.
 */
private val CONTROLS_TOP_INSETS: WindowInsets
    @Composable get() =
        WindowInsets.statusBars
            .add(WindowInsets(top = MoonglishSpacing.md))
            .exclude(WindowInsets(top = MoonglishSpacing.xl))

/** Opacidade dos controles fora do destaque: a de conteúdo desativado do Material 3. */
private const val DIMMED_ALPHA = 0.38f

/** "Pular" com 12 dp de recuo, empurrado para o texto ficar na margem de 24 dp. */
private val SKIP_INSET = MoonglishSpacing.sm + MoonglishSpacing.xs
private val SKIP_PADDING = PaddingValues(horizontal = SKIP_INSET)

/** A grade de 24 do `ic_sym_toque` a 68 dp: a mão fica com cerca de 40 dp (lumi.md, seção 4). */
private val HAND_GRID = MoonglishSize.touchMin + MoonglishSpacing.md + MoonglishSpacing.xs

/** A ponta do dedo na grade de 24 (lumi.md, seção 4): a âncora e o centro da rotação. */
private const val HAND_TIP_X = 11.4f
private const val HAND_TIP_Y = 8.7f

/** O contorno, em unidades da grade (cerca de 2 dp para fora, a 68 dp). */
private const val HAND_OUTLINE_UNITS = 1.5f
private const val HAND_TILT_DEGREES = 60f

/** A mão afunda 8% no toque. */
private const val HAND_PRESS_SCALE = 0.92f

/** Os arcos do toque duplo: do lado de cima e de fora, longe da mão. */
private const val ARC_START_DEGREES = -80f
private const val ARC_SWEEP_DEGREES = 60f

/** Tempos da demonstração (estados.md, seção 7.4): cada uma termina em menos de 5 s. */
private const val DEMO_START_DELAY_MS = 400L
private const val DEMO_HOLD_MS = 700L
private const val DOUBLE_TAP_GAP_MS = 120L
private const val TAP_HALF_MS = 100
private const val DRAG_MILLIS = 600
private const val HAND_MOVE_MILLIS = 300
private const val DEMO_RUNS = 2

/** O trecho de exemplo: 10 s, pausado em 40%, o anel em 60%, o pedaço de 30% a 70%. */
private const val DEMO_DURATION_MS = 10_000L
private const val DEMO_POSITION_MS = 4_000L
private const val DEMO_RING = 0.6f
private const val DEMO_LOOP_START = 0.3f
private const val DEMO_LOOP_END = 0.7f
private const val DEMO_LOOP_START_MS = 3_000L
private const val DEMO_LOOP_END_MS = 7_000L

@Preview(name = "S-45, passo 1", showSystemUi = true)
@Preview(name = "S-45, passo 1, fonte 200%", fontScale = 2f, showSystemUi = true)
@Composable
private fun HowItWorksStep1Preview() {
    MoonglishTheme {
        HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false)
    }
}

@Preview(name = "S-45, passo 2", showSystemUi = true)
@Composable
private fun HowItWorksStep2Preview() {
    MoonglishTheme {
        HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false, initialStep = 2)
    }
}

@Preview(name = "S-45, passo 3", showSystemUi = true)
@Preview(name = "S-45, passo 3, escuro", showSystemUi = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HowItWorksStep3Preview() {
    MoonglishTheme {
        HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false, initialStep = 3)
    }
}

@Preview(name = "S-45, passo 4", showSystemUi = true)
@Preview(name = "S-45, passo 4, fonte 200%", fontScale = 2f, showSystemUi = true)
@Composable
private fun HowItWorksStep4Preview() {
    MoonglishTheme {
        HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false, initialStep = 4)
    }
}
