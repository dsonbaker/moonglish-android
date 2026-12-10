package com.moonglish.app.analytics

/**
 * Eventos da lição enviados ao PostHog (spec R2.8 e F1, estados.md seção 15), só com o
 * consentimento (H11) e sem dado pessoal (ADR-0001): ids de conteúdo, números de etapa e valores
 * fixos. Nada de token, `installation_id`, URL assinada ou texto digitado.
 */
object LessonEvents {
    /** O trecho da página encaixada começou a etapa 1. */
    const val LESSON_STARTED = "lesson_started"

    /** Toda troca de etapa de legenda. */
    const val SUBTITLE_STAGE_CHANGED = "subtitle_stage_changed"

    /** Saída sem concluir, deslizando ou trocando de aba (F1); segundo plano não conta (Q5). */
    const val LESSON_EXITED = "lesson_exited"

    /**
     * O aluno ligou ou desligou o laço (P38d): toque duplo em Repetir ou a ação do leitor de tela. O
     * laço que desliga sozinho (troca de etapa, resposta, saída, pedaço escolhido) não gera o evento
     * (P38-q3).
     */
    const val LESSON_LOOP_TOGGLED = "lesson_loop_toggled"

    /**
     * "Conferir resposta" corrigido (estados.md seção 15): o exercício, a tentativa, a etapa e as ajudas
     * da Tentativa e se acertou. Nunca a resposta: nem a opção escolhida nem o texto digitado.
     */
    const val EXERCISE_ANSWERED = "exercise_answered"

    /**
     * A S-11 apareceu (estados.md seção 15): a lição, os acertos (só a primeira tentativa, D5) e o total
     * de exercícios. Sai uma vez por execução, com ou sem rede; nada pessoal.
     */
    const val LESSON_COMPLETED = "lesson_completed"

    /**
     * O Reporte da S-12 foi registrado (201 ou 200, estados.md seção 15): a categoria, a lição, o trecho e
     * o exercício da tela (sem a propriedade quando não há exercício). Nunca o texto livre.
     */
    const val CONTENT_REPORT_SENT = "content_report_sent"

    const val PROP_LESSON_ID = "lesson_id"
    const val PROP_CLIP_ID = "clip_id"
    const val PROP_CATEGORY = "category"
    const val PROP_ARRIVAL = "arrival"
    const val PROP_FROM_STAGE = "from_stage"
    const val PROP_TO_STAGE = "to_stage"
    const val PROP_TRIGGER = "trigger"
    const val PROP_STEP = "step"
    const val PROP_STAGE = "stage"
    const val PROP_REASON = "reason"
    const val PROP_EXERCISE_ID = "exercise_id"
    const val PROP_ATTEMPT_NUMBER = "attempt_number"
    const val PROP_SUBTITLE_STAGE = "subtitle_stage"
    const val PROP_SUBTITLE_MANUALLY_ENABLED = "subtitle_manually_enabled"
    const val PROP_SLOW_PLAYBACK_USED = "slow_playback_used"
    const val PROP_REPLAY_COUNT = "replay_count"
    const val PROP_LOOP_RANGE_USED = "loop_range_used"
    const val PROP_CORRECT = "correct"
    const val PROP_CORRECT_COUNT = "correct_count"
    const val PROP_TOTAL = "total"

    /** Estado do laço depois do toque: [LOOP_ON] ou [LOOP_OFF]. */
    const val PROP_LOOP_STATE = "state"
    const val LOOP_ON = "on"
    const val LOOP_OFF = "off"
}
