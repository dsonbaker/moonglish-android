package com.moonglish.app.analytics

/**
 * Eventos do Progresso diário enviados ao PostHog (spec H8, estados.md seção 16), só com o
 * consentimento (ADR-0001) e sem dado pessoal: nada de fuso, data local, hora, token ou
 * `installation_id`. Só números da meta e da sequência e um valor fixo de origem. A única hora que sai é a
 * faixa de meia hora do horário do lembrete em `reminder_enabled` ([ReminderEvents.PROP_TIME_BAND], L27):
 * é o horário do lembrete, não um horário de uso.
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

    /** A sequência subiu: junto com [DAILY_GOAL_MET] do dia de hoje, uma vez por dia. */
    const val STREAK_EXTENDED = "streak_extended"

    /** A sequência nova, em dias. */
    const val PROP_STREAK = "streak"

    /** O aviso de congelamento usado apareceu na abertura (L6), não quando o servidor o criou. */
    const val STREAK_FREEZE_USED = "streak_freeze_used"

    /** Quantos congelamentos o aviso conta (os dias protegidos, 1 a 3). */
    const val PROP_FREEZES_USED = "freezes_used"

    /** Quantos congelamentos sobraram, de 0 a 2. */
    const val PROP_FREEZES_LEFT = "freezes_left"

    /** O aviso de sequência recomeçada apareceu na abertura (L6). */
    const val STREAK_RESET = "streak_reset"

    /** A maior sequência guardada, em dias. */
    const val PROP_LONGEST_STREAK = "longest_streak"
}
