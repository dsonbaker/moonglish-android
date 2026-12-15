package com.moonglish.app.feature.lesson

import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.TranscriptCue
import com.moonglish.app.data.progress.DailyGoalOutcome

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

    /** A lacuna abriu e o player voltou para a etapa 1 (D2). */
    GAP("gap"),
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

    /** Contagem do círculo Seguir entre as etapas ou antes do exercício (P39b). */
    COUNTDOWN("countdown"),
    EXERCISE("exercise"),
}

/** Para onde a contagem do círculo Seguir leva quando chega a zero (P39b). */
enum class CountdownTarget {
    ENGLISH_STAGE,
    EXERCISE,
}

/**
 * Contagem do círculo Seguir (P39b, estados.md seção 10): o anel corre [totalMillis] e então começa a
 * etapa 2 ou abre o exercício. Com leitor de tela, ela só começa depois do anúncio (P39d):
 * [announcementMillis] é o que falta dele. [paused] é o estado "Contagem pausada" (menu, segundo
 * plano ou arrasto do feed): o anel para onde estava e retoma de onde parou. O aluno parar a
 * contagem (toque no vídeo ou em Pausar) não é pausa: a contagem acaba.
 */
data class Countdown(
    val target: CountdownTarget,
    val totalMillis: Long,
    val remainingMillis: Long,
    val announcementMillis: Long = 0,
    val paused: Boolean = false,
) {
    /** Segundos que faltam, o número no lugar da seta com "Remover animações" ("5 s" até "1 s"). */
    val remainingSeconds: Int get() = ((remainingMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()

    /** Segundos da contagem inteira, para o anúncio "A seguir: exercício em 10 segundos". */
    val totalSeconds: Int get() = ((totalMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()

    /** Quanto do anel já encheu, de 0 a 1. */
    val progress: Float get() = if (totalMillis <= 0) 1f else 1f - remainingMillis.toFloat() / totalMillis

    /** O anel está andando: sem pausa e depois do anúncio do leitor de tela. */
    val running: Boolean get() = !paused && announcementMillis == 0L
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
 * Ajudas que a Tentativa leva (`exercise_attempt`), contadas desde que o exercício abriu (o primeiro,
 * desde o começo da lição). Ficam na lição em andamento e são descartadas ao sair (H9).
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

/** Tempos do ritmo (D1, com a contagem do círculo Seguir do P39; estados.md seção 5). */
data class LessonTiming(
    /** Página encaixada (ou S-40 fechada) até o trecho tocar. */
    val settleMillis: Long = 300,
    /**
     * Com leitor de tela, o trecho só começa depois do anúncio da página (seção 5). O app não sabe
     * quando o leitor termina de falar; esta folga cobre "Lição 3 de 10" e o nome da obra.
     */
    val screenReaderAnnouncementMillis: Long = 1_500,
    /**
     * Fim do trecho na etapa 1, na etapa 2 ou com o exercício recolhido até seguir: o anel do círculo
     * Seguir corre este tempo (P39b). Substitui os 2,5 s e 1,5 s do aviso antigo.
     */
    val followCountdownMillis: Long = FOLLOW_COUNTDOWN_MILLIS,
    /**
     * Com leitor de tela, a contagem só começa depois do anúncio "A seguir: legenda em inglês em 10
     * segundos" (P39d). Como no trecho, o app não sabe quando o leitor termina; esta folga cobre a frase.
     */
    val followAnnouncementMillis: Long = 2_500,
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
    /** Resposta certa até a etapa 3 (ou o botão de seguir): "Você acertou." na tela (D1). */
    val correctFeedbackMillis: Long = 1_200,
    /** Resposta errada até a S-10 abrir: "Não era essa resposta." na tela (D1). */
    val wrongFeedbackMillis: Long = 900,
    /** "Continuar" na S-10 até a etapa 3 tocar sozinha, na primeira resposta da lição (estados.md seção 5). */
    val explanationContinueMillis: Long = 500,
    /**
     * Com rede, quanto a resposta espera a correção do servidor. Passou disso, vale a do aparelho e a
     * Tentativa continua na fila: a lição não trava esperando a rede (D4).
     */
    val serverGradeTimeoutMillis: Long = 3_000,
) {
    companion object {
        /** Contagem do círculo Seguir sem leitor de tela (P39b); base do "Tempo para agir" (P39d). */
        const val FOLLOW_COUNTDOWN_MILLIS = 5_000L
    }
}

/**
 * Estado da lição em andamento na página encaixada. Sair (deslizar ou trocar de aba) descarta
 * tudo; a lição recomeça da etapa 1 na volta (H9).
 */
data class LessonStageState(
    val lessonId: String,
    val durationMs: Long,
    /**
     * Identifica esta visita à página (um controlador por visita): a tela usa para saber que a reação
     * do Lumi a uma resposta já apareceu, mesmo depois de recriar a Activity, sem confundir com a
     * mesma resposta numa visita seguinte. Sem relação com nenhuma chave enviada ao servidor.
     */
    val visitId: String = "",
    val clipStatus: ClipStatus = ClipStatus.Loading,
    val stage: SubtitleStage = SubtitleStage.NONE,
    /** O exercício está aberto na metade de baixo. */
    val inExercise: Boolean = false,
    /**
     * O exercício já abriu e o aluno o recolheu (P33c): a página volta ao arranjo de assistir, com o
     * trecho pausado, e o círculo Seguir fica à vista, levando de volta ao exercício (P33d, P40a).
     */
    val exerciseCollapsed: Boolean = false,
    /** O exercício abriu de novo depois de recolhido (P33d): o foco vai para o conteúdo do painel. */
    val exerciseReopened: Boolean = false,
    /** Contagem do círculo Seguir, com o anel correndo ou pausado (P39b). */
    val countdown: Countdown? = null,
    /**
     * Quantas vezes o aluno parou a contagem tocando no vídeo ou em Pausar (P39b): a página anuncia
     * "Contagem parada" a cada vez que o número muda.
     */
    val countdownStops: Int = 0,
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
    /** A etapa 3 só fica disponível depois da primeira resposta da lição (H3). */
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
    /**
     * Laço (`loop`, P38): o trecho inteiro repete na etapa atual porque o aluno pediu (toque duplo em
     * Repetir ou a ação do leitor de tela). Segura a etapa como o pedaço escolhido; desliga ao trocar
     * de etapa, responder, sair ou escolher um pedaço (P38-q1). Não entra na Tentativa (P38d).
     */
    val loopOn: Boolean = false,
    /**
     * Os exercícios da lição (H5, H6, H8): qual está na tela, a resposta e o que falta. Nulo até o
     * primeiro exercício abrir, e sempre nula numa lição sem exercícios.
     */
    val exercise: ExerciseProgress? = null,
    /**
     * Como está o envio da conclusão depois da S-11 aparecer: nulo enquanto o primeiro envio não
     * respondeu (nada aparece, o envio roda em segundo plano), e a nota da S-11 sem rede ou com erro
     * até a fila enviar (estados.md seção 12).
     */
    val completionDelivery: CompletionDelivery? = null,
    /**
     * A Explicação do erro (S-10) aberta sobre a página depois de uma resposta errada (H7): o trecho fica
     * pausado e o feed travado até "Continuar", arrastar para fechar ou o voltar do sistema.
     */
    val explanation: ErrorExplanation? = null,
    /**
     * A meta do dia na S-11 (Progresso diário H3), calculada no aparelho quando a lição terminou e fixa
     * enquanto a S-11 está na tela: "Meta de hoje 2 de 3" ou, na lição que cumpre a meta, "Meta do dia
     * cumprida". Nula antes da S-11 e sem meta (prévias e testes de tela).
     */
    val dailyGoal: DailyGoalOutcome? = null,
) {
    /** A lição terminou ("Ver resultado"): o que a S-11 mostra. */
    val result: LessonResult? get() = exercise?.result

    /** Sem o trecho não dá para responder (H9): nada de exercício nem círculo Seguir fora do pronto. */
    val canAnswer: Boolean get() = clipStatus == ClipStatus.Ready

    /**
     * O círculo Seguir parado leva ao exercício na etapa atual (P39a, no lugar do antigo "Pular para o
     * exercício"): etapas 1 e 2, assistindo, antes do primeiro exercício.
     */
    val canFollowToExercise: Boolean
        get() = canAnswer && !inExercise && attempt.answeredAfterStage == null && stage != SubtitleStage.PORTUGUESE

    /**
     * O círculo Seguir está na página (P39, estados.md seção 10): parado nas etapas 1 e 2 antes do
     * primeiro exercício, durante a contagem e, com o exercício recolhido, sempre, em qualquer etapa
     * (P40a; também depois de o aluno parar a contagem, P40b). Nunca com o exercício aberto.
     */
    val followCircleShown: Boolean
        get() = canAnswer && !inExercise && (canFollowToExercise || canReturnToExercise || countdown != null)

    /** Para onde o toque no círculo Seguir leva: o destino da contagem ou, parado, o exercício. */
    val followTarget: CountdownTarget get() = countdown?.target ?: CountdownTarget.EXERCISE

    /**
     * O círculo Seguir leva de volta ao mesmo exercício: com o exercício recolhido, em qualquer etapa
     * (P33d, P40a). No leitor de tela, ele se chama "Voltar ao exercício" (P40c).
     */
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
 * Para onde o fim do trecho leva, depois da contagem do círculo Seguir (P39b, estados.md seção 5): da
 * etapa 1 para a etapa 2 e da etapa 2 para o exercício, só antes do primeiro exercício. Com o exercício recolhido, o mesmo exercício abre
 * de novo, em qualquer etapa, inclusive na 3 (P33d, P33-q4); não é avanço. Com um pedaço escolhido
 * o trecho não chega ao fim: o pedaço repete e nada avança nem reabre (P36c, P36-q2); com o laço
 * ligado, o mesmo com o trecho inteiro (P38b). Nos outros casos, nada.
 */
internal fun LessonStageState.countdownAfterClipEnds(): CountdownTarget? =
    when {
        !canAnswer || inExercise || countdown != null || loopRange != null || loopOn || result != null -> null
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

/**
 * Onde o exercício da tela está (estados.md seção 10): respondendo, esperando a correção do servidor,
 * mostrando o resultado durante a pausa do D1, com o resultado e o botão de seguir, no aviso da
 * repetição ou com a lição terminada.
 */
enum class ExercisePhase {
    /** Escolhendo a opção ou digitando a lacuna; "Conferir resposta". */
    ANSWERING,

    /** A resposta saiu e a correção do servidor ainda não voltou (no máximo [LessonTiming.serverGradeTimeoutMillis]). */
    CHECKING,

    /** "Você acertou." por 1,2 s ou "Não era essa resposta." por 0,9 s, sem botão (D1). */
    FEEDBACK,

    /** O resultado e "Próximo exercício" ou "Ver resultado". Nada avança sozinho (D1). */
    ANSWERED,

    /** "Este exercício volta uma vez", com "Responder de novo" (H8). */
    REPEAT_INTRO,

    /** "Ver resultado": a lição terminou e a S-11 mostra [ExerciseProgress.result]. */
    FINISHED,
}

/** Quem corrigiu a resposta mostrada: o servidor, com rede, ou o aparelho, sem rede (C3). */
enum class GradedBy {
    SERVER,
    DEVICE,
}

/** O resultado de uma resposta, como aparece no painel. */
data class AnswerOutcome(
    val correct: Boolean,
    /** A resposta certa; aparece na segunda tentativa errada ("Resposta certa: gonna"). */
    val expectedAnswer: String,
    val gradedBy: GradedBy,
)

/** O que a S-11 mostra: acertos só da primeira tentativa (D5) e o total de exercícios. */
data class LessonResult(
    val correctCount: Int,
    val total: Int,
)

/** O botão depois da resposta: "Próximo exercício" (há outro, ou uma repetição) ou "Ver resultado". */
enum class ExerciseNextAction {
    NEXT,
    FINISH,
}

/**
 * Os exercícios da lição em andamento (H5, H6, H8). Primeiro todos na ordem (escolha, depois lacuna,
 * D2); depois, uma vez cada, os errados na primeira tentativa (H8). A resposta em andamento fica aqui,
 * para o exercício recolhido voltar como estava (P33d).
 */
data class ExerciseProgress(
    /** Posição do exercício da tela na lista da lição. */
    val index: Int,
    val total: Int,
    /** 1 na primeira passada; 2 na repetição do fim. */
    val attemptNumber: Int = 1,
    val phase: ExercisePhase = ExercisePhase.ANSWERING,
    /** A opção marcada na escolha. */
    val selectedOptionId: String? = null,
    val outcome: AnswerOutcome? = null,
    /**
     * A etapa mais alta escolhida desde que o exercício abriu (o primeiro, desde o começo da lição): é a
     * etapa que a Tentativa registra (`subtitle_stage`). Ver a legenda e voltar à etapa 1 antes de
     * responder não conta como "sem legenda" (D-04).
     */
    val highestStage: SubtitleStage = SubtitleStage.NONE,
    /** Exercícios errados na primeira tentativa que ainda vão voltar, na ordem. */
    val pendingRetries: List<Int> = emptyList(),
    /** Resultado da primeira tentativa de cada exercício já respondido, pelo id: os acertos da S-11 (D5). */
    val firstAttempts: Map<String, Boolean> = emptyMap(),
    /** Muda a cada exercício aberto, para a tela recomeçar o campo e levar o foco ao enunciado. */
    val openCount: Int = 0,
    val result: LessonResult? = null,
    /**
     * XP da resposta na tela (H2): 10 no acerto de primeira, 5 no acerto na volta, 0 no erro, o do
     * servidor (`xp_earned`) quando ele respondeu a tempo. Nulo sem resposta na tela.
     */
    val outcomeXp: Int? = null,
    /**
     * XP que a lição rendeu até aqui, somando as respostas. O `xp_earned` do servidor que chega depois troca o
     * valor aqui, também com a S-11 na tela.
     */
    val xpEarned: Int = 0,
    /**
     * O "+20 XP" da S-11, fixado quando ela aparece: um número diferente do servidor depois disso não muda o
     * cartão enquanto ele está na tela (estados.md do Progresso diário, seção 7). Nulo antes da S-11.
     */
    val completedXp: Int? = null,
    /** Acertos de primeira em sequência nesta lição, as "seguidas" da barra ([CorrectInARow]). */
    val correctInARow: Int = 0,
    /**
     * O tempo da lição, do primeiro exercício à conclusão, medido no aparelho: o cartão "Tempo" da S-11.
     * Nulo antes da S-11. Não sai do aparelho.
     */
    val lessonTimeMillis: Long? = null,
    /**
     * A S-11 traz a dica de deslizar ([showsSwipeHint]): ela pode aparecer aqui e ainda não apareceu 2 vezes no app
     * ([SwipeHintRules], 08e). Sai quando o feed começa a deslizar e quando o leitor de tela liga, e não volta para
     * esta lição.
     */
    val swipeHint: Boolean = false,
) {
    /** O XP que a S-11 mostra: o fixado quando ela apareceu. */
    val cardXp: Int get() = completedXp ?: xpEarned

    /** Ainda há um exercício da primeira passada depois deste, ou uma repetição esperando. */
    val hasMore: Boolean get() = (attemptNumber == 1 && index < total - 1) || pendingRetries.isNotEmpty()

    val nextAction: ExerciseNextAction get() = if (hasMore) ExerciseNextAction.NEXT else ExerciseNextAction.FINISH

    /** A dica de deslizar está na S-11 (08b); nunca depois do resultado de um exercício. */
    val showsSwipeHint: Boolean get() = swipeHint && phase == ExercisePhase.FINISHED

    /** Mostra a resposta certa: só depois de errar na repetição (H8). */
    val showsExpectedAnswer: Boolean get() = attemptNumber == 2 && outcome?.correct == false
}
