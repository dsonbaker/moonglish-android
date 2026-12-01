package com.moonglish.app.feature.lesson

import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.TranscriptCue

/**
 * Etapa de legenda (`subtitle_stage`, CONTEXT.md): cada uma das 3 exibições do trecho. [number] é
 * o número que a interface mostra ("Etapa 1 de 3") e que vai nos eventos.
 */
enum class SubtitleStage(
    val number: Int,
) {
    NONE(1),
    ENGLISH(2),
    PORTUGUESE(3),
}

/** O que trocou a etapa (`subtitle_stage_changed`, estados.md seção 15). */
enum class StageTrigger(
    val analyticsValue: String,
) {
    AUTOMATIC("automatic"),
    SELECTOR("selector"),
    SKIP("skip"),
}

/** Como o aluno chegou à página (`lesson_started`, estados.md seção 15). */
enum class LessonArrival(
    val analyticsValue: String,
) {
    /** Abertura do app ou volta para a aba Hoje. */
    OPEN("open"),
    SWIPE_UP("swipe_up"),
    SWIPE_DOWN("swipe_down"),

    /** Botão na tela: "Ir para a próxima lição", "Refazer a última lição" ou a aba Hoje. */
    BUTTON("button"),
    ACCESSIBILITY_ACTION("accessibility_action"),
}

/** Por que a lição foi deixada sem concluir. Ir para segundo plano não conta (Q5). */
enum class LessonExitReason(
    val analyticsValue: String,
) {
    SWIPE("swipe"),
    TAB("tab"),
}

/** Passo em que o aluno estava, para o `lesson_exited` (F1). */
enum class LessonStep(
    val analyticsValue: String,
) {
    STAGE_1("stage_1"),
    STAGE_2("stage_2"),
    STAGE_3("stage_3"),

    /** Aviso de contagem entre as etapas ou antes do exercício. */
    COUNTDOWN("countdown"),
    EXERCISE("exercise"),
}

/** Para onde a contagem leva quando chega a zero (D1). */
enum class CountdownTarget {
    ENGLISH_STAGE,
    EXERCISE,
}

/** Aviso "A seguir" com a contagem (estados.md seção 5). */
data class Countdown(
    val target: CountdownTarget,
    val totalMillis: Long,
    val remainingMillis: Long,
    val paused: Boolean = false,
) {
    /** Segundos que faltam, como o protótipo mostra ("em 2 s"). */
    val remainingSeconds: Int get() = ((remainingMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()

    /** Fração que falta, de 1 a 0, para a barra de contagem. */
    val remainingFraction: Float get() = if (totalMillis <= 0) 0f else remainingMillis.toFloat() / totalMillis
}

/** Situação do trecho na página: carregando (inclui renovar a URL), pronto ou com falha. */
sealed interface ClipStatus {
    /** Estado Carregando: a página chegou sem pré-carga ou a reprodução assinada está sendo renovada. */
    data object Loading : ClipStatus

    /**
     * A lição chegou pré-carregada (o começo do trecho já está na memória) e o player ainda está
     * abrindo o decodificador: a página fica no quadro do trecho, sem o estado Carregando (P30b).
     */
    data object Preparing : ClipStatus

    data object Ready : ClipStatus

    /** Não deu para tocar. [offline] escolhe o texto "Sem internet". */
    data class Failed(
        val offline: Boolean,
    ) : ClipStatus
}

/**
 * Ajudas que a Tentativa vai levar no ticket 05 (`exercise_attempt`). Aqui ficam só guardadas na
 * lição em andamento e são descartadas ao sair (H9).
 */
data class AttemptHelps(
    /** Legenda ligada à mão na etapa 1 (`subtitle_manually_enabled`). */
    val subtitleManuallyEnabled: Boolean = false,
    /** 0,75x usado em algum momento (`slow_playback_used`). */
    val slowPlaybackUsed: Boolean = false,
    /** Quantas vezes o trecho voltou ao início (`replay_count`). */
    val replayCount: Int = 0,
    /** Etapa em que o exercício abriu: "respondeu depois da etapa N" (`subtitle_stage`). */
    val answeredAfterStage: SubtitleStage? = null,
    /**
     * Um pedaço escolhido tocou antes de responder (`loop_range_used`, P36h), como o 0,75x. Nunca
     * nulo: o contrato recusa `null` (422).
     */
    val loopRangeUsed: Boolean = false,
)

/** Tempos do ritmo aprovado no protótipo (D1 e estados.md seção 5). */
data class LessonTiming(
    /** Página encaixada (ou S-40 fechada) até o trecho tocar. */
    val settleMillis: Long = 300,
    /**
     * Com leitor de tela, o trecho só começa depois do anúncio da página (seção 5). O app não sabe
     * quando o leitor termina de falar; esta folga cobre "Lição 3 de 10" e o nome da obra.
     */
    val screenReaderAnnouncementMillis: Long = 1_500,
    /** Fim da etapa 1 até a etapa 2. */
    val toEnglishStageMillis: Long = 2_500,
    /** Fim da etapa 2 até o exercício. */
    val toExerciseMillis: Long = 1_500,
    /** Com leitor de tela, a contagem dobra (seção 5). */
    val screenReaderCountdownFactor: Int = 2,
    val countdownTickMillis: Long = 100,
    /**
     * Se o trecho não ficar pronto neste tempo, a página mostra o erro com "Tentar de novo" em vez
     * de ficar carregando para sempre (rede que não responde nem falha).
     */
    val loadTimeoutMillis: Long = 20_000,
    /** Frequência com que a posição do trecho é lida para a legenda e a barra de tempo. */
    val positionTickMillis: Long = 50,
)

/**
 * Estado da lição em andamento na página encaixada. Sair (deslizar ou trocar de aba) descarta
 * tudo; a lição recomeça da etapa 1 na volta (H9).
 */
data class LessonStageState(
    val lessonId: String,
    val durationMs: Long,
    val clipStatus: ClipStatus = ClipStatus.Loading,
    val stage: SubtitleStage = SubtitleStage.NONE,
    /** O exercício está aberto na metade de baixo (no ticket 04, um marcador). */
    val inExercise: Boolean = false,
    /**
     * O exercício já abriu e o aluno o recolheu (P33c): a página volta ao arranjo de assistir, com o
     * trecho pausado, e "Voltar ao exercício" fica no lugar de "Pular para o exercício" (P33d).
     */
    val exerciseCollapsed: Boolean = false,
    /** O exercício abriu de novo depois de recolhido (P33d): o foco vai para o conteúdo do painel. */
    val exerciseReopened: Boolean = false,
    val countdown: Countdown? = null,
    val playing: Boolean = false,
    val captionOn: Boolean = false,
    val slow: Boolean = false,
    /**
     * Posição do trecho nos momentos que mudam a tela: pausa, início, fim, troca de frase da legenda
     * e a cada segundo. A posição contínua (para a legenda e a barra) vem de
     * [LessonStageController.position], para a página não recompor 20 vezes por segundo.
     */
    val positionMs: Long = 0,
    /** O trecho já começou nesta visita (`lesson_started` registrado). */
    val started: Boolean = false,
    /** A etapa 3 só fica disponível depois da resposta (ticket 05). */
    val stage3Available: Boolean = false,
    val attempt: AttemptHelps = AttemptHelps(),
    /**
     * Pedaço escolhido na etapa atual (P36); `null` com as bolinhas nas pontas (o trecho inteiro).
     * Fica com o exercício aberto ou recolhido; volta às pontas ao trocar de etapa e na resposta que
     * libera a etapa 3 (P36d).
     */
    val loopRange: LoopRange? = null,
    /** A bolinha que o aluno está arrastando (P36b): o trecho fica pausado e ela cresce. */
    val loopDragging: LoopHandle? = null,
) {
    /** Sem o trecho não dá para responder (H9): nada de exercício nem "Pular" fora do pronto. */
    val canAnswer: Boolean get() = clipStatus == ClipStatus.Ready

    /** "Pular para o exercício": etapas 1 e 2, antes do primeiro exercício (seção 10). */
    val canSkip: Boolean
        get() = canAnswer && !inExercise && attempt.answeredAfterStage == null && stage != SubtitleStage.PORTUGUESE

    /** "Voltar ao exercício": com o exercício recolhido, em qualquer etapa (P33d). */
    val canReturnToExercise: Boolean
        get() = canAnswer && exerciseCollapsed && !inExercise

    /** Onde a bolinha [handle] está; sem pedaço, nas pontas. */
    fun loopHandleMs(handle: LoopHandle): Long = loopRange.handleMs(handle, durationMs)

    /** Recolhido, o aluno já chegou ao exercício e pode ter uma resposta em andamento (P33-q3). */
    val step: LessonStep
        get() =
            when {
                inExercise || exerciseCollapsed -> LessonStep.EXERCISE
                countdown != null -> LessonStep.COUNTDOWN
                stage == SubtitleStage.NONE -> LessonStep.STAGE_1
                stage == SubtitleStage.ENGLISH -> LessonStep.STAGE_2
                else -> LessonStep.STAGE_3
            }
}

/**
 * Para onde o fim do trecho leva (D1 e estados.md seção 5): da etapa 1 para a etapa 2 e da etapa 2
 * para o exercício, só antes do primeiro exercício. Com o exercício recolhido, o mesmo exercício abre
 * de novo, em qualquer etapa, inclusive na 3 (P33d, P33-q4); não é avanço. Com um pedaço escolhido
 * o trecho não chega ao fim: o pedaço repete e nada avança nem reabre (P36c, P36-q2). Nos outros
 * casos, nada.
 */
internal fun LessonStageState.countdownAfterClipEnds(): CountdownTarget? =
    when {
        !canAnswer || inExercise || countdown != null || loopRange != null -> null
        exerciseCollapsed -> CountdownTarget.EXERCISE
        stage == SubtitleStage.NONE -> CountdownTarget.ENGLISH_STAGE
        stage == SubtitleStage.ENGLISH && attempt.answeredAfterStage == null -> CountdownTarget.EXERCISE
        else -> null
    }

/**
 * A frase da legenda no tempo atual, desenhada pelo app a partir de `transcript_cues` (sem trilha
 * do Stream): inglês nas etapas 1 (ligada à mão) e 2, português na etapa 3. Entra no início da
 * fala e sai no fim, sem animação (seção 5).
 */
fun LessonStageState.captionCue(
    clip: Clip,
    atMs: Long = positionMs,
): TranscriptCue? {
    if (!captionOn) return null
    return cueAt(clip, atMs)
}

/** A frase da etapa atual no tempo [atMs], com a legenda ligada ou não. */
internal fun LessonStageState.cueAt(
    clip: Clip,
    atMs: Long,
): TranscriptCue? {
    val cues = if (stage == SubtitleStage.PORTUGUESE) clip.portugueseCues else clip.englishCues
    return cues.firstOrNull { atMs >= it.startMs && atMs < it.endMs }
}

private const val MILLIS_PER_SECOND = 1_000L
