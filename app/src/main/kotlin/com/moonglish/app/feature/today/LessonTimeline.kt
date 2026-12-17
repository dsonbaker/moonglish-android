package com.moonglish.app.feature.today

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.LoopHandle
import kotlinx.coroutines.flow.first
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Seletor de etapa ([stageSwitcher]) e, abaixo dele, a barra de tempo com as duas bolinhas do pedaço
 * escolhido (P36, estados.md seção 10; P41b na versão 2.11). Ficam juntos porque a área de toque das
 * bolinhas passa 20 dp sobre o seletor, para a página não crescer (P36a):
 *
 * - No layout a barra ocupa 4 dp de trilho e 24 dp até a barra de abas. O seletor segmentado tem 48 dp
 *   de toque e 32 de desenho: os 8 dp transparentes de baixo dele já dão o espaço até o trilho. Com o
 *   menu "Etapa" (fonte grande), [gapAfterSwitcher] mantém os 8 dp de espaço depois do botão. O
 *   trilho tem recuo de 24 dp das bordas da tela, para a bolinha na ponta ter a área de toque inteira
 *   dentro da tela. Esta coluna ocupa a largura toda da página; o seletor recebe o próprio recuo de
 *   quem chama.
 * - A área de toque das bolinhas é a faixa de 48 dp de baixo da coluna: 24 dp abaixo do trilho, o
 *   trilho e 20 dp acima dele, que caem sobre o seletor (os 8 dp transparentes e 12 dp da borda de
 *   baixo do desenho; com o menu "Etapa", os 8 dp de espaço e 12 dp do botão).
 * - Gesto: a coluna olha o toque antes do seletor e do feed (passo inicial). O dedo que desce nos
 *   48 dp de baixo, a menos de 24 dp do centro de uma bolinha, vira arrasto da bolinha quando passa
 *   da distância mínima de toque mais na horizontal que na vertical: a coluna consome o toque, o
 *   seletor cancela o clique e o feed não se move até o dedo soltar. Mais na vertical, é do feed.
 *   Toque sem arrastar não é consumido: no seletor, vale o clique; na barra, nada (P36f). A faixa
 *   da barra também não repassa o toque para o vídeo, onde o toque pausaria.
 * - Bolinhas a menos de 48 dp uma da outra: o arrasto vai para a de centro mais perto do dedo; no
 *   empate, a direção decide (esquerda, a de início; direita, a de fim).
 * - [timelineModifier] vai na faixa da barra de tempo (trilho, bolinhas e os 24 dp de baixo); é o destaque da lição
 *   parada na S-45 ([StillWatchControls]).
 */
@Composable
internal fun StageAndTimeline(
    session: LessonStageState,
    actions: LessonActions,
    positionMs: () -> Long,
    gapAfterSwitcher: Boolean,
    timelineModifier: Modifier = Modifier,
    stageSwitcher: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val view = LocalView.current
    val latestSession by rememberUpdatedState(session)
    val latestActions by rememberUpdatedState(actions)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)
    val startFraction = rememberHandleFraction(session, LoopHandle.START, reducedMotion)
    val endFraction = rememberHandleFraction(session, LoopHandle.END, reducedMotion)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                // Chave fixa: o estado muda a cada passo do arrasto e o gesto não pode recomeçar.
                .pointerInput(Unit) {
                    detectLoopHandleDrag(
                        session = { latestSession },
                        onStart = { latestActions.onLoopDragStart(it) },
                        onDrag = { handle, ms -> latestActions.onLoopDrag(handle, ms) },
                        onEnd = { handle ->
                            val settle = if (latestReducedMotion) 0L else MoonglishMotion.SHORT_MILLIS.toLong()
                            if (latestActions.onLoopDragEnd(handle, settle)) view.performSnapHaptic()
                        },
                    )
                },
    ) {
        stageSwitcher()
        if (gapAfterSwitcher) Spacer(Modifier.height(MoonglishSpacing.sm))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(MoonglishSpacing.xs + MoonglishSpacing.lg)
                .then(timelineModifier),
        ) {
            val inset = with(LocalDensity.current) { MoonglishSpacing.lg.toPx() }
            val trackWidth = (constraints.maxWidth - 2 * inset).coerceAtLeast(0f)
            TimelineTrack(
                session = session,
                positionMs = positionMs,
                startFraction = { startFraction.value },
                endFraction = { endFraction.value },
                modifier = Modifier.padding(horizontal = MoonglishSpacing.lg),
            )
            // A faixa das áreas de toque: 48 dp de altura terminando no fim da barra, 20 dp acima do
            // trilho. No layout conta só a altura da barra, para a página não crescer.
            Box(Modifier.fillMaxWidth().touchBand()) {
                LoopHandle.entries.forEach { handle ->
                    LoopHandleThumb(
                        handle = handle,
                        session = session,
                        actions = actions,
                        fraction = { (if (handle == LoopHandle.START) startFraction else endFraction).value },
                        trackStart = inset,
                        trackWidth = trackWidth,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        }
    }
}

/**
 * Trilho da barra de tempo (P34, P36): "Tempo do trecho: 4 de 6 segundos" e, com um pedaço
 * escolhido, seguido de "Pedaço escolhido: de 2 a 5 segundos", numa só descrição (a descrição muda
 * a cada segundo). Desenha o
 * destaque do pedaço (`on-media`, só com um pedaço) e o tempo já tocado (`primary`), do começo do
 * trecho, ou do início do pedaço, até o ponto atual; o tempo já tocado some durante o arrasto.
 *
 * O preenchimento acompanha o vídeo de forma contínua (04p): lê a posição contínua ([positionMs]) e
 * completa entre as leituras quadro a quadro ([rememberTimelineFraction]). Tudo é lido só no desenho,
 * então a página não recompõe a cada quadro, o que deixava o deslizar do feed travado em aparelho
 * lento. Com "Remover animações", o preenchimento anda a cada segundo, pela posição do estado da
 * lição, como antes da 04p (P34e): a barra não se mexe a cada quadro e a tela fica parada entre um
 * segundo e outro. Os fluxos Maestro rodam assim.
 */
@Composable
private fun TimelineTrack(
    session: LessonStageState,
    positionMs: () -> Long,
    startFraction: () -> Float,
    endFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val duration = session.durationMs.coerceAtLeast(1)
    val fraction: () -> Float
    if (rememberReducedMotion()) {
        val perSecond = (session.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        fraction = { perSecond }
    } else {
        val continuous = rememberTimelineFraction(session, positionMs)
        fraction = { continuous.floatValue }
    }
    val totalSeconds = ((duration + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
    val time =
        pluralStringResource(
            R.plurals.lesson_timeline_a11y,
            totalSeconds,
            (session.positionMs / MILLIS_PER_SECOND).toInt(),
            totalSeconds,
        )
    val loop = session.loopRange
    // Uma só descrição: o Android leva ao sistema (TalkBack, Maestro) só o primeiro item da lista.
    val description =
        if (loop == null) {
            time
        } else {
            val range = stringResource(R.string.lesson_loop_range_a11y, secondsText(loop.startMs), secondsText(loop.endMs))
            stringResource(R.string.lesson_timeline_with_loop_a11y, time, range)
        }
    val hasLoop = loop != null
    val dragging = session.loopDragging != null
    // Tempo já tocado em brand (estados.md 2.12): 4,67:1 contra o trilho; primary daria 3,71:1.
    val played = MoonglishTheme.extendedColors.brand
    val highlight = MoonglishTheme.extendedColors.onMedia
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(MoonglishSpacing.xs)
                .clip(MoonglishRadius.full)
                .background(MoonglishTheme.extendedColors.mediaScrim)
                .drawBehind {
                    val width = size.width
                    val from = if (hasLoop) startFraction() else 0f
                    val to = if (hasLoop) endFraction() else 1f
                    if (hasLoop) drawRect(highlight, Offset(from * width, 0f), Size((to - from) * width, size.height))
                    if (!dragging) {
                        val now = fraction().coerceIn(from, to)
                        if (now > from) drawRect(played, Offset(from * width, 0f), Size((now - from) * width, size.height))
                    }
                }.semantics {
                    contentDescription = description
                    traversalIndex = TRAVERSAL_TIMELINE
                }.testTag(LessonTestTags.TIMELINE),
    )
}

/**
 * Uma bolinha (P36a, P36g): círculo de 16 dp centrado no trilho, miolo `on-media` e contorno de 2 dp
 * `media-background`; cresce para 24 dp enquanto é arrastada ou tem o foco do teclado (na hora com
 * "Remover animações"). A área de toque é de 48 x 48 dp, centrada na bolinha na horizontal; na
 * vertical, 20 dp acima do trilho, o trilho e 24 dp abaixo. Fica fora do gesto de voltar do sistema
 * (`systemGestureExclusion`), para puxar a bolinha da ponta não sair do app.
 *
 * No leitor de tela é um controle deslizante ("Início do pedaço", "2 segundos de 7"): cada ajuste
 * anda um passo de 0,5 s, a alternativa ao arrasto (WCAG 2.5.7), também pelo acesso por interruptor.
 * Com o foco do teclado, as setas para a esquerda e para a direita andam o mesmo passo.
 */
@Composable
private fun LoopHandleThumb(
    handle: LoopHandle,
    session: LessonStageState,
    actions: LessonActions,
    fraction: () -> Float,
    trackStart: Float,
    trackWidth: Float,
    reducedMotion: Boolean,
) {
    val valueMs = session.loopHandleMs(handle)
    val label = stringResource(if (handle == LoopHandle.START) R.string.lesson_loop_start_a11y else R.string.lesson_loop_end_a11y)
    val totalSeconds = ((session.durationMs + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
    // "segundo" de 0 a 1,5 (plural pela parte inteira, como manda o português).
    val value = pluralStringResource(R.plurals.lesson_loop_position_a11y, halfSteps(valueMs) / 2, secondsText(valueMs), totalSeconds)
    val seconds = valueMs.toFloat() / MILLIS_PER_SECOND
    val durationSeconds = session.durationMs.toFloat() / MILLIS_PER_SECOND
    val steps = (halfStepsUp(session.durationMs) - 1).coerceAtLeast(0)
    var focused by remember { mutableStateOf(false) }
    val grown = session.loopDragging == handle || focused
    val dot by animateDpAsState(
        targetValue = if (grown) MoonglishSpacing.lg else MoonglishSpacing.md,
        animationSpec = if (reducedMotion) snap() else tween(MoonglishMotion.SHORT_MILLIS),
        label = "loopHandleSize",
    )
    val media = MoonglishTheme.extendedColors
    Box(
        modifier =
            Modifier
                // Lido só no posicionamento: a bolinha desliza sem recompor a página.
                .offset { IntOffset((trackStart + fraction() * trackWidth - MoonglishSize.touchMin.toPx() / 2).roundToInt(), 0) }
                .size(MoonglishSize.touchMin)
                .systemGestureExclusion()
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    val forward =
                        when (event.key) {
                            Key.DirectionRight -> true
                            Key.DirectionLeft -> false
                            else -> return@onKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown) actions.onLoopStep(handle, forward)
                    true
                }.focusable()
                .semantics {
                    contentDescription = label
                    stateDescription = value
                    progressBarRangeInfo = ProgressBarRangeInfo(seconds, 0f..durationSeconds, steps)
                    // Um passo de 0,5 s na direção pedida, qualquer que seja o valor pedido: o leitor
                    // de tela pede o valor atual mais ou menos um passo.
                    setProgress { target ->
                        if (target == seconds) return@setProgress false
                        actions.onLoopStep(handle, forward = target > seconds)
                        true
                    }
                    traversalIndex = if (handle == LoopHandle.START) TRAVERSAL_LOOP_START else TRAVERSAL_LOOP_END
                }.testTag(if (handle == LoopHandle.START) LessonTestTags.LOOP_START else LessonTestTags.LOOP_END)
                .drawBehind {
                    // O centro da bolinha fica no meio do trilho: 20 dp de área acima do trilho, mais
                    // metade dos 4 dp dele.
                    val center = Offset(size.width / 2, (MoonglishSize.touchMin - MoonglishSpacing.lg - MoonglishSpacing.xs / 2).toPx())
                    val radius = dot.toPx() / 2
                    val outline = (MoonglishSpacing.xs / 2).toPx()
                    drawCircle(media.onMedia, radius, center)
                    drawCircle(media.mediaBackground, radius - outline / 2, center, style = Stroke(outline))
                },
    )
}

/**
 * Mede o conteúdo com 48 dp de altura (a área de toque das bolinhas) e o põe com a borda de baixo
 * na borda de baixo do espaço da barra (4 dp de trilho e 24 dp até a barra de abas): os 20 dp de
 * cima ficam sobre o seletor (a faixa transparente de baixo e a borda do desenho), sem a página crescer.
 */
private fun Modifier.touchBand(): Modifier =
    layout { measurable, constraints ->
        val touch = MoonglishSize.touchMin.roundToPx()
        val placeable = measurable.measure(constraints.copy(minHeight = touch, maxHeight = touch))
        layout(placeable.width, constraints.maxHeight) { placeable.place(0, constraints.maxHeight - touch) }
    }

/**
 * Posição na tela da bolinha [handle], de 0 a 1 no trilho. Segue o dedo na hora durante o arrasto;
 * fora dele (encaixe na ponta, volta às pontas na troca de etapa, passo do leitor de tela), desliza
 * em 200 ms; com "Remover animações", na hora (P36, seção 5).
 */
@Composable
private fun rememberHandleFraction(
    session: LessonStageState,
    handle: LoopHandle,
    reducedMotion: Boolean,
): Animatable<Float, AnimationVector1D> {
    val target = session.loopHandleMs(handle).toFloat() / session.durationMs.coerceAtLeast(1)
    val animatable = remember { Animatable(target) }
    val dragging = session.loopDragging == handle
    LaunchedEffect(target, dragging, reducedMotion) {
        if (dragging || reducedMotion) {
            animatable.snapTo(target)
        } else {
            animatable.animateTo(target, tween(MoonglishMotion.SHORT_MILLIS))
        }
    }
    return animatable
}

/**
 * Arrasto das bolinhas (P36b, seção 4.3) visto pela coluna do seletor e da barra, no passo inicial.
 * [session] dá onde estão as bolinhas agora; a trilha vai de 24 dp até 24 dp antes da borda, e a área
 * de toque das bolinhas é a faixa de 48 dp de baixo da coluna.
 */
private suspend fun PointerInputScope.detectLoopHandleDrag(
    session: () -> LessonStageState,
    onStart: (LoopHandle) -> Unit,
    onDrag: (LoopHandle, Long) -> Unit,
    onEnd: (LoopHandle) -> Unit,
) {
    val inset = MoonglishSpacing.lg.toPx()
    val touch = MoonglishSize.touchMin.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val current = session()
        val duration = current.durationMs.toFloat()
        val trackWidth = size.width - 2 * inset
        if (duration <= 0f || trackWidth <= 0f || down.position.y < size.height - touch) return@awaitEachGesture
        val reachable =
            LoopHandle.entries
                .associateWith { inset + current.loopHandleMs(it) / duration * trackWidth }
                .filterValues { abs(down.position.x - it) <= touch / 2 }
        if (reachable.isEmpty()) return@awaitEachGesture
        val moved = awaitHorizontalDrag(down) ?: return@awaitEachGesture
        val handle = closestHandle(reachable, down.position.x, moved.x)

        fun msAt(x: Float): Long = (((x - inset) / trackWidth).coerceIn(0f, 1f) * duration).toLong()
        onStart(handle)
        try {
            onDrag(handle, msAt(down.position.x + moved.x))
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) break
                onDrag(handle, msAt(change.position.x))
            }
        } finally {
            onEnd(handle)
        }
    }
}

/**
 * Espera o dedo [down] passar da distância mínima de toque do sistema. Mais na horizontal que na
 * vertical: consome o toque (o seletor cancela o clique e o feed não pega o arrasto) e devolve o
 * deslocamento. Mais na vertical, dedo solto ou toque já consumido: `null`, e o toque segue para
 * quem estiver embaixo (seletor, feed).
 */
private suspend fun AwaitPointerEventScope.awaitHorizontalDrag(down: PointerInputChange): Offset? {
    var total = Offset.Zero
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed || change.isConsumed) return null
        total += change.position - change.previousPosition
        if (total.getDistance() > viewConfiguration.touchSlop) {
            if (abs(total.x) <= abs(total.y)) return null
            change.consume()
            return total
        }
    }
}

/** A bolinha de centro mais perto de [downX]; no empate, a direção do arrasto ([dx]) decide. */
private fun closestHandle(
    centers: Map<LoopHandle, Float>,
    downX: Float,
    dx: Float,
): LoopHandle {
    val start = centers[LoopHandle.START]
    val end = centers[LoopHandle.END]
    if (start == null || end == null) return centers.keys.first()
    val toStart = abs(downX - start)
    val toEnd = abs(downX - end)
    return when {
        abs(toStart - toEnd) < 1f -> if (dx < 0f) LoopHandle.START else LoopHandle.END
        toStart < toEnd -> LoopHandle.START
        else -> LoopHandle.END
    }
}

/**
 * Vibração leve quando a bolinha encaixa na ponta (P36e, seção 6). Segue a configuração de vibração
 * ao tocar do sistema: sem vibração, o encaixe aparece só na tela.
 */
private fun View.performSnapHaptic() {
    val feedback =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
    performHapticFeedback(feedback)
}

/**
 * Fração do trecho já tocada, para a barra de tempo. Pausado, é a posição lida ([positionMs]).
 * Tocando, a cada quadro: a última posição lida (a cada 50 ms) mais o tempo desde que ela chegou,
 * na velocidade do trecho (0,75x com [LessonStageState.slow]), sem passar da duração nem ir mais de
 * [TIMELINE_MAX_EXTRAPOLATION_MS] além da leitura (se o vídeo travar para carregar, a barra espera).
 * Não volta para trás por diferença pequena entre a estimativa e a leitura; volta quando a leitura
 * recua de verdade (repetir, ou o pedaço escolhido voltando ao início).
 */
@Composable
private fun rememberTimelineFraction(
    session: LessonStageState,
    positionMs: () -> Long,
): MutableFloatState {
    val duration = session.durationMs.coerceAtLeast(1)
    val latestPosition by rememberUpdatedState(positionMs)

    fun fractionOf(position: Long): Float = (position.toFloat() / duration).coerceIn(0f, 1f)
    val fraction = remember { mutableFloatStateOf(fractionOf(positionMs())) }
    LaunchedEffect(session.playing, session.slow, duration) {
        if (!session.playing) {
            snapshotFlow { latestPosition() }.collect { fraction.floatValue = fractionOf(it) }
            return@LaunchedEffect
        }
        val speed = if (session.slow) TIMELINE_SLOW_SPEED else 1f
        var shown = latestPosition()
        fraction.floatValue = fractionOf(shown)
        while (true) {
            // Anda quadro a quadro enquanto a leitura muda; se ela parar (vídeo carregando, ou nos
            // testes), para de pedir quadros e espera a próxima leitura.
            var sample = latestPosition()
            var sampleNanos = withFrameNanos { it }
            var waiting = false
            while (!waiting) {
                withFrameNanos { now ->
                    val read = latestPosition()
                    if (read != sample) {
                        sample = read
                        sampleNanos = now
                    }
                    val elapsedMs = ((now - sampleNanos) / NANOS_PER_MILLI * speed).toLong()
                    val ahead = elapsedMs.coerceAtMost(TIMELINE_MAX_EXTRAPOLATION_MS)
                    val estimate = (sample + ahead).coerceAtMost(duration)
                    shown = if (estimate < shown - TIMELINE_REWIND_THRESHOLD_MS) estimate else maxOf(shown, estimate)
                    fraction.floatValue = fractionOf(shown)
                    waiting = elapsedMs >= TIMELINE_MAX_EXTRAPOLATION_MS || estimate >= duration
                }
            }
            val stalledAt = sample
            snapshotFlow { latestPosition() }.first { it != stalledAt }
        }
    }
    return fraction
}

/** Meios segundos em [ms], arredondados para o mais perto (o valor anunciado anda de 0,5 em 0,5). */
private fun halfSteps(ms: Long): Int = ((ms + LOOP_HALF_SECOND_MS / 2) / LOOP_HALF_SECOND_MS).toInt()

/** Meios segundos que cabem em [ms], arredondados para cima. */
private fun halfStepsUp(ms: Long): Int = ((ms + LOOP_HALF_SECOND_MS - 1) / LOOP_HALF_SECOND_MS).toInt()

/** "2", "2,5": segundos em passos de 0,5, com vírgula, como o resto do texto do app (pt-BR). */
private fun secondsText(ms: Long): String =
    NumberFormat
        .getNumberInstance(Locale.forLanguageTag(TEXT_LOCALE))
        .apply { maximumFractionDigits = 1 }
        .format(halfSteps(ms) / 2.0)

/** Velocidade do trecho com 0,75x ligado (a mesma do player). */
private const val TIMELINE_SLOW_SPEED = 0.75f

/** Quanto a barra pode andar além da última posição lida, se a leitura parar de mudar. */
private const val TIMELINE_MAX_EXTRAPOLATION_MS = 250L

/** Recuo da leitura que conta como volta de verdade (repetir), e não diferença da estimativa. */
private const val TIMELINE_REWIND_THRESHOLD_MS = 300L

private const val NANOS_PER_MILLI = 1_000_000f
private const val MILLIS_PER_SECOND = 1_000L
private const val LOOP_HALF_SECOND_MS = 500L

/** O texto do app é em português do Brasil (strings.xml). */
private const val TEXT_LOCALE = "pt-BR"

/** Ordem de leitura da seção 10: barra de tempo, Início do pedaço, Fim do pedaço, depois o vídeo. */
private const val TRAVERSAL_LOOP_START = TRAVERSAL_TIMELINE + 0.25f
private const val TRAVERSAL_LOOP_END = TRAVERSAL_TIMELINE + 0.5f
