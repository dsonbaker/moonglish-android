package com.moonglish.app.feature.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import java.time.LocalDate

/** Tags estáveis do +1 dia. */
object StreakDayUpTestTags {
    const val SCREEN = "streak_day_up"
    const val LUMI_ANIMATION = "streak_day_up_lumi_animation"
    const val LUMI_STILL = "streak_day_up_lumi_still"
    const val NUMBER = "streak_day_up_number"
    const val WEEK = "streak_day_up_week"
    const val CONTINUE = "streak_day_up_continue"

    /** Um dia da semana do +1 dia ([index] 0 é segunda), cumprido ou não. */
    fun day(
        index: Int,
        met: Boolean,
    ): String = "streak_day_up_day_${index}_${if (met) "met" else "open"}"
}

/** O que um +1 dia mostra: a sequência, a de antes, a semana e o dia de hoje. */
@Immutable
data class StreakDayUpRequest(
    val days: Int,
    val before: Int,
    val week: List<StreakWeekDay>,
    val today: LocalDate,
)

/**
 * O +1 dia que aparece depois de a S-11 sair sem o botão (decisão do PM na 06b: por qualquer caminho, se a
 * sequência subiu e ele ainda não apareceu nesta visita): deslizando, na última lição ou trocando de aba. Fica
 * acima das abas, com o estado do TodayViewModel ([dayUp], fase [StreakDayUpPhase.AFTER_S11]), então girar o
 * celular, trocar de aba ou mudar o tema não o perdem nem o repetem (06e). No tema escuro de Hoje, como o que
 * vem pelo botão. "Continuar" e o toque só fecham ([onClose]): a página já é a que o deslize levou.
 */
@Composable
internal fun StreakDayUpOverlay(
    dayUp: StreakDayUp?,
    onClose: () -> Unit,
    reducedMotion: Boolean = rememberReducedMotion(),
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_sequencia_mais_um_dia),
) {
    val request = dayUp?.takeIf { it.phase == StreakDayUpPhase.AFTER_S11 }?.request ?: return
    MoonglishTheme(darkTheme = true) {
        StreakDayUpCelebration(
            days = request.days,
            before = request.before,
            week = request.week,
            today = request.today,
            onContinue = onClose,
            reducedMotion = reducedMotion,
            spec = spec,
        )
    }
}

/** Os tempos do +1 dia (entrega.md, seção 6; ficha `celebration-sequencia-mais-um-dia.motion.json`), em ms. */
internal object StreakDayUpMotion {
    const val LUMI_MILLIS = 1_800L
    const val NUMBER_START = 500
    const val NUMBER_MILLIS = 400
    const val TODAY_START = 1_000L
    const val TODAY_UP = 150L
    const val TODAY_DOWN = 150L
    const val TODAY_FROM = 0.6f
    const val TODAY_PEAK = 1.15f
    const val BUTTON_START = 1_200L
    const val BUTTON_MILLIS = 250L

    /** Tudo em 2 s, dentro do limite de 3 s. */
    const val END = 2_000L

    /** Quando a lição fecha a meta e a sequência sobe: o +1 dia aparece (uma vez por dia, como a subida). */
    fun shows(
        metNow: Boolean,
        before: Int?,
        after: Int?,
    ): Boolean = metNow && after != null && after > (before ?: 0)

    /** A semana no fim: hoje ([today]) cumprido, os outros dias como vieram. */
    fun finalWeek(
        week: List<StreakWeekDay>,
        today: LocalDate,
    ): List<StreakWeekDay> = week.map { if (it.date == today) it.copy(state = StreakDayState.MET) else it }
}

/**
 * O +1 dia em tela cheia (identidade nova, 06b; entrega.md, seção 6), depois da Lição concluída na primeira
 * lição do dia que cumpre a meta: fundo `reward`, o Lumi com a chama (Lottie da 05a2, uma vez), o número da
 * sequência subindo de [before] para [days] em `display-number`, "dias seguidos", a semana de segunda a
 * domingo com hoje se enchendo da lua cheia ([week], [today]) e "Continuar" ([onContinue]). Por cima de tudo,
 * sem a barra de abas. Tudo em 2 s; um toque fora do botão pula para o fim, e o botão funciona desde o
 * primeiro quadro. Com "Remover animações" ou falha ao carregar, o Lumi com a chama parado, o número e a
 * semana já no valor novo, por esmaecimento de 200 ms. Leitor de tela: "5 dias seguidos" e a semana num
 * elemento só ("Semana: segunda-feira a sexta-feira com a meta cumprida"); o Lumi é decorativo.
 */
@Composable
internal fun StreakDayUpCelebration(
    days: Int,
    before: Int,
    week: List<StreakWeekDay>,
    today: LocalDate,
    onContinue: () -> Unit,
    reducedMotion: Boolean,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_sequencia_mais_um_dia),
) {
    Dialog(
        onDismissRequest = onContinue,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        StreakDayUpContent(days, before, week, today, onContinue, reducedMotion, spec)
    }
}

/** O conteúdo do +1 dia, sem a janela, para prévias e testes. */
@Composable
internal fun StreakDayUpContent(
    days: Int,
    before: Int,
    week: List<StreakWeekDay>,
    today: LocalDate,
    onContinue: () -> Unit,
    reducedMotion: Boolean,
    spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_sequencia_mais_um_dia),
) {
    val result = rememberLottieComposition(spec)
    val still = reducedMotion || result.isFailure
    val clock = rememberMotionClock(key = Unit, end = StreakDayUpMotion.END, play = !reducedMotion)
    LaunchedEffect(result.isFailure) { if (result.isFailure) clock.skip() }
    val fade = remember { Animatable(if (reducedMotion) 0f else 1f) }
    LaunchedEffect(fade) { fade.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    val extended = MoonglishTheme.extendedColors
    // Lido por derivedStateOf (06e): a tela só recompõe quando a animação para, não a cada quadro do relógio. O
    // relógio em si é lido só nos lambdas de desenho (Lottie, semana, botão).
    val playing by remember(clock, still) { derivedStateOf { clock.running && !still } }
    var shownDays by remember { mutableIntStateOf(if (reducedMotion) days else before) }
    LaunchedEffect(days) { shownDays = days }
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocusAfterFrame() }
    Box(
        Modifier
            .fillMaxSize()
            .background(extended.reward)
            .skipOnTap(clock)
            .testTag(StreakDayUpTestTags.SCREEN),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .graphicsLayer { alpha = fade.value },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.size(DAY_UP_TOP))
            Box(Modifier.size(DAY_UP_LUMI).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                val composition = result.value
                if (still || composition == null) {
                    if (still) {
                        Image(
                            painter = painterResource(R.drawable.ill_lumi_chama),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().testTag(StreakDayUpTestTags.LUMI_STILL),
                        )
                    }
                } else {
                    LottieAnimation(
                        composition = composition,
                        progress = { (clock.elapsed.toFloat() / StreakDayUpMotion.LUMI_MILLIS).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxSize().testTag(StreakDayUpTestTags.LUMI_ANIMATION),
                    )
                }
            }
            val spoken = pluralStringResource(R.plurals.streak_celebration_a11y, pluralQuantity(days), days)
            Column(
                modifier =
                    Modifier
                        .padding(top = DAY_UP_NUMBER_GAP)
                        .focusRequester(focus)
                        .focusable()
                        .testTag(StreakDayUpTestTags.NUMBER)
                        .clearAndSetSemantics {
                            contentDescription = spoken
                            heading()
                        },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = shownDays,
                    transitionSpec = {
                        if (targetState > initialState && playing) {
                            val move =
                                tween<IntOffset>(
                                    StreakDayUpMotion.NUMBER_MILLIS,
                                    delayMillis = StreakDayUpMotion.NUMBER_START,
                                    easing = MoonglishEasing.Enter,
                                )
                            val alpha =
                                tween<Float>(
                                    StreakDayUpMotion.NUMBER_MILLIS,
                                    delayMillis = StreakDayUpMotion.NUMBER_START,
                                    easing = MoonglishEasing.Enter,
                                )
                            (slideInVertically(move) { it } + fadeIn(alpha)) togetherWith
                                (slideOutVertically(move) { -it } + fadeOut(alpha))
                        } else {
                            goalCountTransition(initialState, targetState, reducedMotion = true)
                        }
                    },
                    label = "day_up_number",
                ) { count ->
                    Text(
                        text = count.toString(),
                        style = MoonglishTypography.displayNumber,
                        fontWeight = FontWeight.ExtraBold,
                        color = extended.onReward,
                    )
                }
                Text(
                    text = pluralStringResource(R.plurals.streak_celebration_days, pluralQuantity(days)),
                    style = MoonglishTypography.sectionTitle,
                    fontWeight = FontWeight.Bold,
                    color = extended.onReward,
                    textAlign = TextAlign.Center,
                )
            }
            DayUpWeek(
                week = week,
                today = today,
                todayScale = {
                    when {
                        !playing && clock.elapsed >= clock.end -> 1f
                        clock.elapsed < StreakDayUpMotion.TODAY_START -> 0f
                        clock.elapsed < StreakDayUpMotion.TODAY_START + StreakDayUpMotion.TODAY_UP -> {
                            val grown = clock.eased(StreakDayUpMotion.TODAY_START, StreakDayUpMotion.TODAY_UP)
                            StreakDayUpMotion.TODAY_FROM + (StreakDayUpMotion.TODAY_PEAK - StreakDayUpMotion.TODAY_FROM) * grown
                        }
                        else -> {
                            val back =
                                clock.eased(
                                    StreakDayUpMotion.TODAY_START + StreakDayUpMotion.TODAY_UP,
                                    StreakDayUpMotion.TODAY_DOWN,
                                    MoonglishEasing.Exit,
                                )
                            StreakDayUpMotion.TODAY_PEAK - (StreakDayUpMotion.TODAY_PEAK - 1f) * back
                        }
                    }
                },
                modifier = Modifier.padding(top = MoonglishSpacing.lg, start = MoonglishSpacing.md, end = MoonglishSpacing.md),
            )
            Spacer(Modifier.weight(1f))
            // Funciona desde o primeiro quadro; aparece aos 1200 ms.
            MoonglishPrimaryButton(
                text = stringResource(R.string.streak_celebration_continue),
                onClick = onContinue,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = MoonglishSpacing.md, end = MoonglishSpacing.md, bottom = DAY_UP_BOTTOM)
                        .graphicsLayer {
                            alpha = if (still) 1f else clock.eased(StreakDayUpMotion.BUTTON_START, StreakDayUpMotion.BUTTON_MILLIS)
                        }.testTag(StreakDayUpTestTags.CONTINUE),
            )
        }
    }
}

/**
 * A semana do +1 dia: segunda a domingo, marcas de 36 dp e o nome curto em negrito embaixo. Cumprido, círculo
 * `primary` com a lua cheia em `on-primary`; protegido, o cristal; o que falta, anel de 2 dp em `on-reward`.
 * Hoje ([today]) entra cumprido crescendo de 60% a 115% e voltando a 100% ([todayScale]). Lida como um
 * elemento só: "Semana: segunda-feira a sexta-feira com a meta cumprida".
 */
@Composable
private fun DayUpWeek(
    week: List<StreakWeekDay>,
    today: LocalDate,
    todayScale: () -> Float,
    modifier: Modifier = Modifier,
) {
    val extended = MoonglishTheme.extendedColors
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val short = stringArrayResource(R.array.streak_weekday_short)
    val full = stringArrayResource(R.array.streak_weekday_full)
    val finalWeek = StreakDayUpMotion.finalWeek(week, today)
    val metNames = finalWeek.mapIndexedNotNull { index, day -> index.takeIf { day.state == StreakDayState.MET } }
    val resources = LocalContext.current.resources
    val spokenDays = remember(metNames, full.toList()) { weekRange(metNames, full, resources) }
    val spoken = stringResource(R.string.streak_celebration_week_a11y, spokenDays)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(StreakDayUpTestTags.WEEK)
                .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        finalWeek.forEachIndexed { index, day ->
            val isToday = day.date == today
            val met = day.state == StreakDayState.MET
            Column(
                modifier = Modifier.testTag(StreakDayUpTestTags.day(index, met)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DAY_UP_LABEL_GAP),
            ) {
                Box(Modifier.size(DAY_MARK), contentAlignment = Alignment.Center) {
                    if (!met || isToday) Box(Modifier.size(DAY_MARK).border(RING_WIDTH, extended.onReward, MoonglishRadius.full))
                    when (day.state) {
                        StreakDayState.MET ->
                            Box(
                                Modifier
                                    .size(DAY_MARK)
                                    .graphicsLayer {
                                        val s = if (isToday) todayScale() else 1f
                                        scaleX = s
                                        scaleY = s
                                    }.clip(MoonglishRadius.full)
                                    .background(colors.primary),
                                contentAlignment = Alignment.Center,
                            ) { Symbol(R.drawable.ic_sym_dia_cumprido, colors.onPrimary, DAY_SYMBOL) }
                        StreakDayState.PROTECTED ->
                            Box(
                                Modifier.size(DAY_MARK).clip(MoonglishRadius.full).background(colors.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) { Symbol(R.drawable.ic_sym_congelamento, colors.onPrimaryContainer, DAY_SYMBOL) }
                        StreakDayState.TODAY, StreakDayState.NONE, StreakDayState.FUTURE -> Unit
                    }
                }
                Text(
                    text = short[index % short.size],
                    style = MoonglishTypography.label,
                    fontWeight = FontWeight.Bold,
                    color = extended.onReward,
                )
            }
        }
    }
}

/**
 * Os dias cumpridos para o leitor de tela: uma sequência contínua vira "segunda-feira a sexta-feira"; dias
 * soltos, "segunda-feira, quarta-feira e sexta-feira"; um só, o nome dele.
 */
private fun weekRange(
    indices: List<Int>,
    names: Array<String>,
    resources: android.content.res.Resources,
): String {
    if (indices.isEmpty()) return ""
    val name: (Int) -> String = { names[it % names.size] }
    if (indices.size == 1) return name(indices.first())
    val contiguous = indices.zipWithNext().all { (a, b) -> b == a + 1 }
    if (contiguous) return resources.getString(R.string.streak_celebration_week_range, name(indices.first()), name(indices.last()))
    val head = indices.dropLast(1).map(name).reduce { acc, next -> resources.getString(R.string.done_a11y_join, acc, next) }
    return resources.getString(R.string.streak_celebration_week_join, head, name(indices.last()))
}

/** O Lumi a 96 dp do topo, num quadro de 220 dp; o número 20 dp abaixo; o botão a 40 dp do fundo; 6 dp até o nome do dia. */
private val DAY_UP_TOP = MoonglishSize.touchMin * 2
private val DAY_UP_LUMI = MoonglishSize.touchMin * 4 + MoonglishSpacing.lg + MoonglishSpacing.xs
private val DAY_UP_NUMBER_GAP = MoonglishSpacing.md + MoonglishSpacing.xs
private val DAY_UP_BOTTOM = MoonglishSpacing.xl + MoonglishSpacing.sm
private val DAY_UP_LABEL_GAP = MoonglishSpacing.xs + MoonglishSpacing.xs / 2
