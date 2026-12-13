package com.moonglish.app.feature.today

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress

/**
 * Expressões do Lumi (`mascot`, CONTEXT.md) usadas na lição e na primeira abertura: a animação aprovada no hub (identidade
 * nova, 05a; Lottie em `res/raw`, cópia byte a byte de `animations/lottie/`) e o quadro parado, convertido do SVG-mestre
 * de `assets/illustrations/characters/lumi/` pelo `svg2platform.py`. O último quadro de cada animação é
 * igual ao quadro parado. Expressão sem [animation] só aparece parada.
 */
enum class MascotExpression(
    @param:RawRes val animation: Int?,
    @param:DrawableRes val still: Int,
    /** Nome do estado no glossário, para as tags de teste. */
    val state: String,
) {
    /**
     * Resultado do nível (S-04): o Lumi feliz, só o quadro parado. A animação do Lumi novo para esta tela vem
     * no ticket 07 da identidade nova; o `lumi-feliz` antigo saiu do app.
     */
    HAPPY(null, R.drawable.ill_lumi_feliz, "happy"),

    /** Acerto no exercício (S-09): `lumi-comemorando`, 700 ms, ao lado da faixa de acerto (guia 2.0). */
    CELEBRATING(R.raw.lumi_comemorando, R.drawable.ill_lumi_comemorando, "celebrating"),

    /** Erro no exercício (S-09): `lumi-encorajando`, 750 ms. Calor, nunca culpa (D-16). */
    ENCOURAGING(R.raw.lumi_encorajando, R.drawable.ill_lumi_encorajando, "encouraging"),

    /**
     * S-11 e a página da meta cumprida: a comemoração `celebration-licao-concluida` (2,2 s), que termina no
     * Lumi comemorando.
     */
    LESSON_CELEBRATION(R.raw.celebration_licao_concluida, R.drawable.ill_lumi_comemorando, "lesson_celebration"),

    /**
     * S-11 da lição sem nenhum erro ("Lição perfeita"): a Superlua (`lumi-superlua`, 1,4 s), que cresce
     * até 2,12 vezes o quadro e volta com a medalha. A S-11 desenha a animação sem corte, por cima dos
     * cartões ([LessonCompletedLayout]); aqui fica o quadro parado.
     */
    SUPERMOON(R.raw.lumi_superlua, R.drawable.ill_lumi_superlua, "supermoon"),

    /**
     * S-10, ao lado de "Por que soa assim": `lumi-pensando` (06e), 750 ms. Pensa junto com o aluno,
     * nunca culpa (D-16, D-25).
     */
    THINKING(R.raw.lumi_pensando, R.drawable.ill_lumi_pensando, "thinking"),

    /**
     * Aviso de congelamento usado (Progresso diário, seção 6): o Lumi dormindo, só o quadro parado (sem
     * animação aprovada). Descansa, nunca culpa (D-16).
     */
    SLEEPING(null, R.drawable.ill_lumi_dormindo, "sleeping"),

    /**
     * S-02 Boas-vindas (Teste de nível, estados.md seção 6): o Lumi ouvindo, só o quadro parado. As antenas
     * apontam para o som: o problema da tela é ouvir.
     */
    LISTENING(null, R.drawable.ill_lumi_ouvindo, "listening"),
}

/** Vibração leve da reação: uma para o acerto e outra, diferente, para o erro (D-25, estados.md seção 6). */
enum class ReactionHaptic {
    CONFIRM,
    REJECT,
}

/** O que o Lumi faz depois de uma resposta: a expressão e a vibração. */
data class MascotReaction(
    val expression: MascotExpression,
    val haptic: ReactionHaptic,
) {
    /** O som que acompanha: o de acerto com o Lumi comemorando; no erro, nenhum (R3.3, D-16). */
    val sound: ReactionSound?
        get() = if (expression == MascotExpression.CELEBRATING) ReactionSound.CORRECT else null
}

/**
 * A reação ao resultado da resposta na tela: "comemorando" com a vibração de confirmação no acerto,
 * "encorajando" com a de recusa no erro. Só com o resultado na tela (a pausa do D1 e depois dela).
 */
fun ExerciseProgress.mascotReaction(): MascotReaction? {
    val result = outcome ?: return null
    if (phase != ExercisePhase.FEEDBACK && phase != ExercisePhase.ANSWERED) return null
    return if (result.correct) {
        MascotReaction(MascotExpression.CELEBRATING, ReactionHaptic.CONFIRM)
    } else {
        MascotReaction(MascotExpression.ENCOURAGING, ReactionHaptic.REJECT)
    }
}

/** Tags estáveis do Lumi: qual expressão e se é a animação ou o quadro parado. */
object MascotTestTags {
    fun animation(expression: MascotExpression): String = "mascot_animation_${expression.state}"

    fun still(expression: MascotExpression): String = "mascot_still_${expression.state}"

    /** O espaço do Lumi enquanto a animação carrega, sem nada desenhado. */
    fun loading(expression: MascotExpression): String = "mascot_loading_${expression.state}"
}

/**
 * A constante de vibração da reação, ou `null` para não vibrar: com a vibração ao tocar desligada no
 * sistema ([systemHapticsOn] falso) ou antes do Android 11, onde `CONFIRM` e `REJECT` não existem
 * (estados.md seção 6: "abaixo disso, nenhum").
 */
internal fun reactionHapticFeedback(
    haptic: ReactionHaptic,
    systemHapticsOn: Boolean,
): Int? =
    when {
        !systemHapticsOn -> null
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> null
        haptic == ReactionHaptic.CONFIRM -> HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.REJECT
    }

/** "Vibração ao tocar" das configurações do sistema; sem valor guardado, ligada (padrão do Android). */
internal fun systemHapticsEnabled(context: Context): Boolean =
    Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0

/** Quem vibra na reação. O real usa a [android.view.View] da tela; os testes trocam por um falso. */
fun interface ReactionHaptics {
    fun perform(haptic: ReactionHaptic)
}

/** Vibra pela `View` da tela, só com a vibração ao tocar ligada no sistema e na própria `View`. */
@Composable
fun rememberReactionHaptics(): ReactionHaptics {
    val view = LocalView.current
    return remember(view) {
        ReactionHaptics { haptic ->
            val on = view.isHapticFeedbackEnabled && systemHapticsEnabled(view.context)
            reactionHapticFeedback(haptic, on)?.let(view::performHapticFeedback)
        }
    }
}

/**
 * A chave da reação na tela: a visita ([visitId]) e o exercício aberto ([ExerciseProgress.openCount]),
 * só na fase [ExercisePhase.FEEDBACK], quando a reação toca e vibra. Nula fora dela.
 */
internal fun ExerciseProgress?.reactionKey(visitId: String): String? =
    this?.takeIf { it.phase == ExercisePhase.FEEDBACK && it.mascotReaction() != null }?.let { "$visitId:${it.openCount}" }

/**
 * A última reação do Lumi que já apareceu (a chave de [reactionKey]), guardada com o estado salvo da
 * tela: recriar a Activity no resultado não toca a animação nem vibra de novo.
 */
@Composable
internal fun rememberShownReaction(): MutableState<String?> = rememberSaveable { mutableStateOf(null) }

/**
 * Vibra uma vez quando o resultado de uma resposta aparece (fase [ExercisePhase.FEEDBACK]) e, no
 * acerto, toca o som de acerto pelos [sounds] (no erro, só a vibração). Cada exercício aberto tem um
 * [ExerciseProgress.openCount] novo e cada visita um [visitId] novo: recompor, recolher o painel,
 * recriar a Activity ([shown], salvo) ou chegar à fase seguinte não vibra nem toca de novo.
 */
@Composable
internal fun MascotHapticEffect(
    progress: ExerciseProgress?,
    visitId: String = "",
    shown: MutableState<String?> = rememberShownReaction(),
    haptics: ReactionHaptics = rememberReactionHaptics(),
    sounds: ReactionSounds = ReactionSounds.Silent,
) {
    val reaction = progress?.takeIf { it.phase == ExercisePhase.FEEDBACK }?.mascotReaction()
    val key = progress.reactionKey(visitId)
    LaunchedEffect(key) {
        if (reaction == null || key == null || key == shown.value) return@LaunchedEffect
        shown.value = key
        haptics.perform(reaction.haptic)
        reaction.sound?.let(sounds::play)
    }
}

/**
 * Deixa as animações do Lumi lidas e no cache do Lottie antes da primeira reação, para a animação
 * começar sem esperar o arquivo; também a órbita da S-11 e a estrela cadente das seguidas (05d).
 */
@Composable
internal fun PreloadMascotAnimations() {
    val context = LocalContext.current
    LaunchedEffect(context) {
        val animations = MascotExpression.entries.mapNotNull { it.animation } + LESSON_ANIMATIONS
        animations.forEach { LottieCompositionFactory.fromRawRes(context, it) }
    }
}

/**
 * O Lumi, decorativo: o leitor de tela não o lê, porque o acerto, o erro e a lição concluída estão no
 * texto da tela (guia de ilustração, seção 7). Não recebe toque nem gesto: os botões e o deslize do
 * feed continuam valendo por cima e em volta dele.
 *
 * Com [play] na primeira vez que aparece, a animação de [expression] toca uma vez e para no último
 * quadro (a expressão); enquanto o arquivo carrega, o espaço fica vazio (o quadro parado é o último
 * quadro, e mostrá-lo antes faria o Lumi piscar). Sem [play] (o resultado já estava na tela, por
 * exemplo ao reabrir o painel ou ao recriar a Activity), aparece o quadro parado. Com "Remover
 * animações" ([reducedMotion]), o quadro parado, sem movimento: a reação que ia tocar ([play]) entra por
 * esmaecimento de 200 ms com a curva de entrada (fichas `.motion.json` da 05a). Se o arquivo não
 * carregar, também o quadro parado, e a tela segue sem erro.
 * [spec] só muda nos testes, para simular arquivo inválido.
 */
@Composable
fun Mascot(
    expression: MascotExpression,
    play: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = MoonglishSize.touchMin,
    reducedMotion: Boolean = rememberReducedMotion(),
    spec: LottieCompositionSpec? = expression.animation?.let { LottieCompositionSpec.RawRes(it) },
) {
    val decorative = modifier.size(size)
    // Decide na primeira composição: o mesmo resultado na tela não toca de novo.
    val animate = remember(expression) { play && !reducedMotion }
    if (!animate || spec == null) {
        MascotStill(expression, fadeIn = play && reducedMotion, modifier = decorative)
        return
    }
    val result = rememberLottieComposition(spec)
    val composition = result.value
    if (result.isFailure) {
        MascotStill(expression, fadeIn = false, modifier = decorative)
        return
    }
    if (composition == null) {
        // Carregando: o espaço fica reservado e vazio. O quadro parado é o último quadro da animação;
        // mostrá-lo agora faria o Lumi piscar do fim para o começo quando ela entrasse.
        Box(decorative.testTag(MascotTestTags.loading(expression)).clearAndSetSemantics {})
        return
    }
    // Uma vez, sem laço, e parado no último quadro. Sem depender da escala de animação do sistema: o
    // "Remover animações" já levou ao quadro parado acima.
    val progress by animateLottieCompositionAsState(composition, iterations = 1, ignoreSystemAnimatorScale = true)
    LottieAnimation(
        composition = composition,
        progress = { progress },
        modifier =
            decorative
                .testTag(MascotTestTags.animation(expression))
                .clearAndSetSemantics {},
    )
}

@Composable
private fun MascotStill(
    expression: MascotExpression,
    fadeIn: Boolean,
    modifier: Modifier,
) {
    val alpha = remember(expression) { Animatable(if (fadeIn) 0f else 1f) }
    if (fadeIn) {
        LaunchedEffect(expression) { alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    }
    Image(
        painter = painterResource(expression.still),
        contentDescription = null,
        modifier =
            modifier
                .graphicsLayer { this.alpha = alpha.value }
                .testTag(MascotTestTags.still(expression))
                .clearAndSetSemantics {},
    )
}

/** As animações da Lição que não são expressões do Lumi: a órbita da S-11 e a estrela cadente das seguidas. */
private val LESSON_ANIMATIONS = listOf(R.raw.celebration_licao_concluida_orbita, R.raw.seguidas_estrela_cadente)
