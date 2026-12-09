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

    const val PROP_LESSON_ID = "lesson_id"
    const val PROP_ARRIVAL = "arrival"
    const val PROP_FROM_STAGE = "from_stage"
    const val PROP_TO_STAGE = "to_stage"
    const val PROP_TRIGGER = "trigger"
    const val PROP_STEP = "step"
    const val PROP_STAGE = "stage"
    const val PROP_REASON = "reason"

    /** Estado do laço depois do toque: [LOOP_ON] ou [LOOP_OFF]. */
    const val PROP_LOOP_STATE = "state"
    const val LOOP_ON = "on"
    const val LOOP_OFF = "off"
}
