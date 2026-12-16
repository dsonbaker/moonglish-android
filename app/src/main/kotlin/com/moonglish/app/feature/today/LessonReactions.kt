package com.moonglish.app.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieClipSpec
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentMetrics
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * Reações da Lição com o Lumi novo (identidade nova, ticket 05b), como na prévia aprovada pelo dono
 * (`docs/design/identidade-nova/animacoes/licao/index.html` do hub): a faixa de acerto sobe com quique e o
 * ✓ se desenha; a faixa de erro sobe e treme de leve; "3 seguidas" aparece na barra do painel.
 * Só as curvas do guia ([MoonglishEasing]: entrada 0.2, 0, 0, 1 e saída 0.4, 0, 1, 1), cada etapa entre
 * 150 e 500 ms, nada linear. Com "Remover animações", nada se move: o estado final por esmaecimento de
 * 200 ms. Nada aqui recebe toque.
 */

/** Tags estáveis das reações da Lição. */
object LessonReactionTestTags {
    /** O selo redondo com o ✓ (acerto) ou o ! (erro) da faixa do resultado. */
    const val OUTCOME_BADGE = "lesson_outcome_badge"

    /** A região de "3 seguidas" no topo do painel, com o rótulo. */
    const val IN_A_ROW = "lesson_in_a_row"

    /** A mesma região sem o rótulo: já na árvore, vazia. */
    const val IN_A_ROW_REGION = "lesson_in_a_row_region"

    /** A estrela cadente tocando o trecho [marker] ("seguidas-3", "seguidas-5" ou "seguidas-10"). */
    fun star(marker: String): String = "lesson_in_a_row_star_$marker"
}

/** Durações e passos das reações, tirados da prévia aprovada (05a). */
internal object LessonReactionMotion {
    /** Faixa de acerto: sobe de 120% da própria altura até o lugar, com quique, em 420 ms. */
    const val CORRECT_RISE_MILLIS = 420

    /** O topo do quique: a faixa passa 10% da altura acima do lugar e cai de volta. */
    const val CORRECT_PEAK_MILLIS = 270

    /** A faixa entra de 0 a 100% de opacidade nos primeiros 250 ms da subida. */
    const val BAND_FADE_MILLIS = 250

    /** O ✓ se desenha em 300 ms, começando 260 ms depois da faixa. */
    const val CHECK_DRAW_MILLIS = 300
    const val CHECK_DRAW_DELAY_MILLIS = 260

    /** Faixa de erro: sobe sem quique em 250 ms e depois treme de leve em 400 ms. */
    const val WRONG_RISE_MILLIS = 250
    const val SHAKE_MILLIS = 400

    /** "3 seguidas" cresce de 60% a 100% com um leve passo além, em 320 ms, depois que a faixa assenta. */
    const val IN_A_ROW_POP_MILLIS = 320
    const val IN_A_ROW_POP_PEAK_MILLIS = 220
    const val IN_A_ROW_POP_DELAY_MILLIS = CORRECT_RISE_MILLIS

    /** Estrela cadente (05d): bate na pílula aos 433 ms (quadro 26); o brilho passa em 500 ms a partir de 470 ms. */
    const val STAR_IMPACT_MILLIS = 433
    const val SHEEN_DELAY_MILLIS = 470
    const val SHEEN_MILLIS = 500

    /** De onde a faixa sobe e quanto passa do lugar no quique, em frações da altura dela. */
    const val RISE_FROM = 1.2f
    const val BOUNCE_OVERSHOOT = -0.1f

    /** Os passos do tremor, em múltiplos de `space.xs` (4 dp): -5, 4, -3 e 2 dp, e de volta ao lugar. */
    val SHAKE_STEPS = floatArrayOf(-1.25f, 1f, -0.75f, 0.5f)

    /** Escala inicial e o passo além do "3 seguidas". */
    const val POP_FROM = 0.6f
    const val POP_OVERSHOOT = 1.06f
}

/** Como a faixa do resultado entra: parada (já estava na tela), por esmaecimento ou com movimento. */
private enum class BandEntrance { STILL, FADE, MOTION }

/**
 * O movimento da faixa do resultado: deslocamento vertical em frações da altura da faixa ([rise]),
 * opacidade ([alpha]), tremor em múltiplos de `space.xs` ([shake]) e quanto do ✓ está desenhado ([check]).
 */
@Stable
internal class FeedbackBandMotion(
    rise: Float,
    alpha: Float,
    check: Float,
) {
    val rise = Animatable(rise)
    val alpha = Animatable(alpha)
    val shake = Animatable(0f)
    val check = Animatable(check)

    /** Acerto: sobe com quique (entrada até o topo, saída na queda de volta), esmaece e desenha o ✓. */
    suspend fun playCorrect() {
        coroutineScope {
            launch {
                rise.animateTo(
                    0f,
                    keyframes {
                        durationMillis = LessonReactionMotion.CORRECT_RISE_MILLIS
                        LessonReactionMotion.RISE_FROM at 0 using MoonglishEasing.Enter
                        LessonReactionMotion.BOUNCE_OVERSHOOT at LessonReactionMotion.CORRECT_PEAK_MILLIS using MoonglishEasing.Exit
                    },
                )
            }
            launch { alpha.animateTo(1f, tween(LessonReactionMotion.BAND_FADE_MILLIS, easing = MoonglishEasing.Enter)) }
            check.animateTo(
                1f,
                tween(
                    LessonReactionMotion.CHECK_DRAW_MILLIS,
                    delayMillis = LessonReactionMotion.CHECK_DRAW_DELAY_MILLIS,
                    easing = MoonglishEasing.Enter,
                ),
            )
        }
    }

    /** Erro: sobe sem quique e, assentada, treme de leve para os dois lados e volta ao lugar. */
    suspend fun playWrong() {
        coroutineScope {
            launch { alpha.animateTo(1f, tween(LessonReactionMotion.WRONG_RISE_MILLIS, easing = MoonglishEasing.Enter)) }
            rise.animateTo(0f, tween(LessonReactionMotion.WRONG_RISE_MILLIS, easing = MoonglishEasing.Enter))
        }
        val steps = LessonReactionMotion.SHAKE_STEPS
        val step = LessonReactionMotion.SHAKE_MILLIS / (steps.size + 1)
        shake.animateTo(
            0f,
            keyframes {
                durationMillis = LessonReactionMotion.SHAKE_MILLIS
                0f at 0 using MoonglishEasing.Enter
                steps.forEachIndexed { index, value -> value at step * (index + 1) using MoonglishEasing.Enter }
            },
        )
    }
}

/** Desloca, treme e esmaece a faixa com [motion] sem mudar o lugar dela no layout, nem a área que recebe toque. */
internal fun Modifier.feedbackBandMotion(
    motion: FeedbackBandMotion,
    shakeUnit: Dp,
): Modifier =
    graphicsLayer {
        translationY = motion.rise.value * size.height
        translationX = motion.shake.value * shakeUnit.toPx()
        alpha = motion.alpha.value
    }

/**
 * O movimento da faixa do resultado, decidido na primeira vez que ela aparece: com [play] (o resultado
 * acabou de chegar), sobe com quique no acerto ([correct]) ou sobe e treme no erro; com [reducedMotion],
 * só esmaece em 200 ms com o ✓ inteiro; sem [play] (painel reaberto, Activity recriada), parada.
 */
@Composable
internal fun rememberFeedbackBandMotion(
    correct: Boolean,
    play: Boolean,
    reducedMotion: Boolean,
): FeedbackBandMotion {
    val entrance =
        remember(correct) {
            when {
                !play -> BandEntrance.STILL
                reducedMotion -> BandEntrance.FADE
                else -> BandEntrance.MOTION
            }
        }
    val motion =
        remember(correct) {
            when (entrance) {
                BandEntrance.STILL -> FeedbackBandMotion(rise = 0f, alpha = 1f, check = 1f)
                BandEntrance.FADE -> FeedbackBandMotion(rise = 0f, alpha = 0f, check = 1f)
                BandEntrance.MOTION -> FeedbackBandMotion(rise = LessonReactionMotion.RISE_FROM, alpha = 0f, check = 0f)
            }
        }
    LaunchedEffect(motion) {
        when (entrance) {
            BandEntrance.STILL -> Unit
            BandEntrance.FADE -> motion.alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            BandEntrance.MOTION -> if (correct) motion.playCorrect() else motion.playWrong()
        }
    }
    return motion
}

/**
 * O selo da faixa do resultado (prévia 05a): círculo de 40 dp com contorno de 3 dp e, dentro, o ✓ do
 * acerto, que se desenha conforme [check] (de 0 a 1), ou o ! do erro, sempre inteiro. Decorativo: o texto
 * ao lado diz o resultado. Na cor [color]: `success` no acerto, `error` (o laranja do tema) no erro.
 */
@Composable
internal fun OutcomeBadge(
    correct: Boolean,
    color: Color,
    check: () -> Float,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier =
            modifier
                .size(OUTCOME_BADGE_SIZE)
                .testTag(LessonReactionTestTags.OUTCOME_BADGE)
                .clearAndSetSemantics {},
    ) {
        val ring = OUTCOME_BADGE_RING.toPx()
        drawCircle(color = color, radius = (size.minDimension - ring) / 2, style = Stroke(width = ring))
        val unit = OUTCOME_GLYPH.toPx() / GLYPH_VIEWPORT
        val origin = Offset((size.width - OUTCOME_GLYPH.toPx()) / 2, (size.height - OUTCOME_GLYPH.toPx()) / 2)
        val stroke = Stroke(width = GLYPH_STROKE * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (correct) {
            drawCheck(origin, unit, check().coerceIn(0f, 1f), color, stroke)
        } else {
            drawAlert(origin, unit, color, stroke)
        }
    }
}

/** O ✓ da prévia (`M5 12.5 l4.5 4.5 L19 7.5`, grade de 24), desenhado até a fração [drawn] do traço. */
private fun DrawScope.drawCheck(
    origin: Offset,
    unit: Float,
    drawn: Float,
    color: Color,
    stroke: Stroke,
) {
    if (drawn <= 0f) return
    val full =
        Path().apply {
            moveTo(origin.x + CHECK_X[0] * unit, origin.y + CHECK_Y[0] * unit)
            for (i in 1 until CHECK_X.size) lineTo(origin.x + CHECK_X[i] * unit, origin.y + CHECK_Y[i] * unit)
        }
    val measure = PathMeasure().apply { setPath(full, false) }
    val part = Path()
    measure.getSegment(0f, measure.length * drawn, part, true)
    drawPath(part, color = color, style = stroke)
}

/** O ! da prévia (`M12 6.5 v7` e `M12 17.5 v.5`, grade de 24). */
private fun DrawScope.drawAlert(
    origin: Offset,
    unit: Float,
    color: Color,
    stroke: Stroke,
) {
    val x = origin.x + ALERT_X * unit
    drawLine(
        color,
        Offset(x, origin.y + ALERT_BAR_TOP * unit),
        Offset(x, origin.y + ALERT_BAR_BOTTOM * unit),
        stroke.width,
        StrokeCap.Round,
    )
    drawLine(
        color,
        Offset(x, origin.y + ALERT_DOT_TOP * unit),
        Offset(x, origin.y + ALERT_DOT_BOTTOM * unit),
        stroke.width,
        StrokeCap.Round,
    )
}

/**
 * "3 seguidas" no topo do painel do exercício, à esquerda da seta (o estados.md da Lição tirou a barra de
 * progresso do topo; o dono escolheu a pílula, opção 1 da prévia 2): uma pílula `reward` com a estrela de
 * 4 pontas e o número ([count], a partir de 3), que some quando [count] é nulo. A região fica sempre na
 * árvore, vazia sem o rótulo; não anuncia sozinha: o número entra no anúncio da faixa de acerto (05h). Com [play] (o
 * acerto acabou de chegar), cresce com um leve passo além depois que a faixa assenta; no marco ([milestone]:
 * 3, 5 ou 10, com a estrela cadente), no impacto da estrela, com um brilho que passa por ela. Com
 * [reducedMotion], só esmaece em 200 ms; sem [play], parada. [onStarTarget] recebe o centro da estrela da
 * pílula na tela, o alvo da estrela cadente. Não recebe toque.
 */
@Composable
internal fun InARowRegion(
    count: Int?,
    play: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    milestone: Boolean = false,
    onStarTarget: (Offset) -> Unit = {},
) {
    Box(
        modifier =
            modifier
                // Sem região viva (05h): o número entra no anúncio da faixa de acerto, que muda no mesmo quadro.
                .semantics(mergeDescendants = count != null) {}
                .testTag(if (count != null) LessonReactionTestTags.IN_A_ROW else LessonReactionTestTags.IN_A_ROW_REGION),
    ) {
        if (count != null) {
            key(count) { InARowBadge(count, play, reducedMotion, milestone, onStarTarget) }
        }
    }
}

@Composable
private fun InARowBadge(
    count: Int,
    play: Boolean,
    reducedMotion: Boolean,
    milestone: Boolean,
    onStarTarget: (Offset) -> Unit,
) {
    val extended = MoonglishTheme.extendedColors
    val animate = remember { play }
    val star = remember { play && milestone && !reducedMotion }
    val scale = remember { Animatable(if (animate && !reducedMotion) LessonReactionMotion.POP_FROM else 1f) }
    val alpha = remember { Animatable(if (animate) 0f else 1f) }
    val sheen = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        if (reducedMotion) {
            alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            return@LaunchedEffect
        }
        if (star) {
            launch {
                delay(LessonReactionMotion.SHEEN_DELAY_MILLIS.toLong())
                sheen.animateTo(1f, tween(LessonReactionMotion.SHEEN_MILLIS, easing = MoonglishEasing.Enter))
            }
        }
        // Depois que a faixa do acerto assenta ou, no marco, quando a estrela cadente bate na pílula.
        delay(if (star) LessonReactionMotion.STAR_IMPACT_MILLIS.toLong() else LessonReactionMotion.IN_A_ROW_POP_DELAY_MILLIS.toLong())
        launch { alpha.animateTo(1f, tween(LessonReactionMotion.IN_A_ROW_POP_PEAK_MILLIS, easing = MoonglishEasing.Enter)) }
        scale.animateTo(
            1f,
            keyframes {
                durationMillis = LessonReactionMotion.IN_A_ROW_POP_MILLIS
                LessonReactionMotion.POP_FROM at 0 using MoonglishEasing.Enter
                LessonReactionMotion.POP_OVERSHOOT at LessonReactionMotion.IN_A_ROW_POP_PEAK_MILLIS using MoonglishEasing.Exit
            },
        )
    }
    val spoken = pluralStringResource(R.plurals.lesson_in_a_row_a11y, count, count)
    val shine = extended.onBrand
    Row(
        modifier =
            Modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }.clip(MoonglishRadius.full)
                .background(extended.reward)
                .drawWithContent {
                    drawContent()
                    val position = sheen.value
                    if (position > 0f && position < 1f) {
                        val width = IN_A_ROW_SHEEN_WIDTH.toPx()
                        drawRect(
                            color = shine,
                            topLeft = Offset(-width + position * (size.width + width), 0f),
                            size = Size(width, size.height),
                            alpha = MoonglishComponentMetrics.PROGRESS_SHINE_ALPHA,
                        )
                    }
                }.padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_stat_xp),
            contentDescription = null,
            tint = extended.onReward,
            modifier =
                Modifier
                    .size(IN_A_ROW_ICON)
                    .onGloballyPositioned { onStarTarget(it.boundsInRoot().center) },
        )
        Text(
            text = pluralStringResource(R.plurals.lesson_in_a_row, count, count),
            style = MoonglishTypography.label,
            color = extended.onReward,
        )
    }
}

/** Onde a estrela cadente bate: o centro da estrela da pílula e o canto da página, na tela. */
@Stable
internal class InARowStarAnchor {
    var origin by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<Offset?>(null)
}

/** Onde desenhar a estrela cadente (em px, relativo à página) e se ela vem espelhada. */
internal data class StarPlacement(
    val left: Float,
    val top: Float,
    val mirrored: Boolean,
)

/**
 * Regras da estrela cadente das seguidas (`seguidas-estrela-cadente.motion.json`): o trecho de cada marco
 * e onde a composição fica para a estrela cair no alvo.
 */
internal object InARowStarRules {
    /** O ponto de impacto (300, 80) da composição de 360 por 240, em frações dela. */
    const val IMPACT_X_FRACTION = 300f / 360f
    const val IMPACT_Y_FRACTION = 80f / 240f

    /** O trecho do marco: 3, 5 e 10 seguidas; nos outros números, nenhum (só a pílula). */
    fun markerFor(count: Int?): String? =
        when (count) {
            3 -> "seguidas-3"
            5 -> "seguidas-5"
            10 -> "seguidas-10"
            else -> null
        }

    /**
     * A estrela vem do lado mais longe do alvo ([target], em px): com o alvo na metade direita da página
     * ([pageWidth]), na posição normal; na metade esquerda, espelhada, com o impacto em 60 de 360. A
     * composição tem [width] por [height] px.
     */
    fun placement(
        target: Offset,
        pageWidth: Float,
        width: Float,
        height: Float,
    ): StarPlacement {
        val mirrored = target.x < pageWidth / 2
        val impactX = if (mirrored) (1f - IMPACT_X_FRACTION) * width else IMPACT_X_FRACTION * width
        return StarPlacement(left = target.x - impactX, top = target.y - IMPACT_Y_FRACTION * height, mirrored = mirrored)
    }
}

/**
 * A estrela cadente do marco [marker] (3, 5 ou 10 seguidas): o trecho do arquivo, uma vez, desenhado em
 * 1 unidade = 1 dp por cima da página, sem corte e sem receber toque, caindo no centro da estrela da
 * pílula ([anchor]) aos 433 ms. Decorativa: o número das seguidas é anunciado com a faixa de acerto. Se o arquivo não
 * carregar, nada (só a pílula).
 */
@Composable
internal fun BoxScope.InARowStar(
    marker: String,
    anchor: InARowStarAnchor,
    pageWidth: Float,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.seguidas_estrela_cadente),
) {
    val target = anchor.target ?: return
    val composition = rememberLottieComposition(spec).value ?: return
    val progress by animateLottieCompositionAsState(
        composition,
        clipSpec = LottieClipSpec.Marker(marker),
        iterations = 1,
        ignoreSystemAnimatorScale = true,
    )
    val bounds = composition.bounds
    val placement =
        InARowStarRules.placement(target - anchor.origin, pageWidth, bounds.width().toFloat(), bounds.height().toFloat())
    val density = LocalDensity.current
    LottieAnimation(
        composition = composition,
        progress = { progress },
        clipToCompositionBounds = false,
        modifier =
            Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(placement.left.roundToInt(), placement.top.roundToInt()) }
                .size(with(density) { bounds.width().toDp() }, with(density) { bounds.height().toDp() })
                // Espelha só o desenho, em volta do centro da composição: o lugar na página não muda.
                .drawWithContent { scale(scaleX = if (placement.mirrored) -1f else 1f, scaleY = 1f) { this@drawWithContent.drawContent() } }
                .testTag(LessonReactionTestTags.star(marker))
                .clearAndSetSemantics {},
    )
}

/** Selo da faixa: 40 dp (`space.xl` + `space.sm`), contorno de 3 dp, símbolo na grade de 24 dp (`space.lg`). */
private val OUTCOME_BADGE_SIZE: Dp = MoonglishSpacing.xl + MoonglishSpacing.sm
private val OUTCOME_BADGE_RING: Dp = MoonglishSpacing.xs * 3 / 4
private val OUTCOME_GLYPH: Dp = MoonglishSpacing.lg

/** A estrela do "3 seguidas": 18 dp, como na prévia (`space.md` + `space.xs` / 2). */
private val IN_A_ROW_ICON: Dp = MoonglishSpacing.md + MoonglishSpacing.xs / 2

/** O brilho que passa pela pílula no marco: 32 dp (`space.xl`). */
private val IN_A_ROW_SHEEN_WIDTH: Dp = MoonglishSpacing.xl

/**
 * O Lumi ao lado da faixa do resultado, sobre o vídeo (05g): 72 dp (o alvo de 48 dp mais `space.lg`), maior
 * que os 56 dp do painel; com fonte grande, 48 dp, para a faixa caber entre os controles sem corte.
 */
@Composable
internal fun resultMascotSize(): Dp =
    if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) MoonglishSize.touchMin else MoonglishSize.touchMin + MoonglishSpacing.lg

/** Grade dos símbolos da prévia (24 unidades) e o traço de 3 unidades. */
private const val GLYPH_VIEWPORT = 24f
private const val GLYPH_STROKE = 3f
private val CHECK_X = floatArrayOf(5f, 9.5f, 19f)
private val CHECK_Y = floatArrayOf(12.5f, 17f, 7.5f)
private const val ALERT_X = 12f
private const val ALERT_BAR_TOP = 6.5f
private const val ALERT_BAR_BOTTOM = 13.5f
private const val ALERT_DOT_TOP = 17.5f
private const val ALERT_DOT_BOTTOM = 18f
