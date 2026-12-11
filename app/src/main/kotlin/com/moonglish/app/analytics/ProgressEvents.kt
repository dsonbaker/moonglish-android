package com.moonglish.app.analytics

/**
 * Eventos do Progresso diário enviados ao PostHog (spec H8, estados.md seção 16), só com o
 * consentimento (ADR-0001) e sem dado pessoal: nada de fuso, data local, hora, token ou
 * `installation_id`. Só números da meta e um valor fixo de origem.
 */
object ProgressEvents {
    /**
     * A meta do dia foi cumprida: na S-11 da lição que cumpre a meta ou ao mudar a meta em Conta para um
     * valor já alcançado. Sai uma vez por dia.
     */
    const val DAILY_GOAL_MET = "daily_goal_met"

    /** A meta do dia (1 a 3). */
    const val PROP_DAILY_GOAL = "daily_goal"

    /** Lições diferentes concluídas no dia, no momento do evento. */
    const val PROP_LESSONS_TODAY = "lessons_today"

    /** O que cumpriu a meta: [SOURCE_LESSON] ou [SOURCE_GOAL_CHANGE]. */
    const val PROP_SOURCE = "source"
    const val SOURCE_LESSON = "lesson"
    const val SOURCE_GOAL_CHANGE = "goal_change"
}
