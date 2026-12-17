package com.moonglish.app.analytics

import com.moonglish.app.data.onboarding.AboutYouAnswers

/**
 * Eventos do onboarding (spec do onboarding, seção 8), só com o consentimento dado na S-40 (ADR-0001) e sem dado
 * pessoal. O carrossel da S-02 e o cartão da amostra vêm antes da S-40 e não geram evento nenhum. As respostas da
 * S-44 saem como categorias fixas do contrato, nunca como texto livre; a S-43 e a S-45 só com valores fixos (o que
 * ficou feito, como a S-45 terminou e em que passo o aluno pulou).
 */
object OnboardingEvents {
    /**
     * A S-44 terminou (a segunda pergunta respondida ou pulada), com [PROP_LEARNING_GOALS] e [PROP_PRACTICE_PERIOD].
     * Uma vez por aparelho.
     */
    const val ABOUT_YOU_COMPLETED = "onboarding_about_you_completed"

    /** Os objetivos marcados, em ordem e separados por vírgula (`series_movies,travel`), ou [SKIPPED]. */
    const val PROP_LEARNING_GOALS = "learning_goals"

    /** O período escolhido (`morning`, `afternoon`, `evening`, `varies`) ou [SKIPPED]. */
    const val PROP_PRACTICE_PERIOD = "practice_period"

    /** A pergunta foi pulada. */
    const val SKIPPED = "skipped"

    /** A S-43 Seu treino à vista apareceu (depois da meta gravada na S-04), sem propriedades. */
    const val HABIT_SHOWN = "onboarding_habit_shown"

    /** O toque em "Adicionar widget" na S-43 (a S-42 abre), sem propriedades. */
    const val HABIT_ADD_WIDGET_TAPPED = "onboarding_habit_add_widget_tapped"

    /** O toque em "Ativar lembrete" na S-43 (a S-21 abre), sem propriedades. */
    const val HABIT_ENABLE_REMINDER_TAPPED = "onboarding_habit_enable_reminder_tapped"

    /** "Agora não" ou "Continuar" na S-43, com [PROP_WIDGET_ADDED] e [PROP_REMINDER_ENABLED]: o que ficou feito. */
    const val HABIT_CONTINUED = "onboarding_habit_continued"

    /** O widget ficou marcado na S-43 (confirmado pelo sistema): `true` ou `false`. */
    const val PROP_WIDGET_ADDED = "widget_added"

    /** O lembrete ficou marcado na S-43 (ativado pela S-21): `true` ou `false`. */
    const val PROP_REMINDER_ENABLED = "reminder_enabled"

    /**
     * A S-45 Como funciona terminou e a primeira lição abriu, com [PROP_HOW_METHOD]; por [METHOD_SKIP], também com
     * [PROP_HOW_SKIPPED_STEP].
     */
    const val HOW_COMPLETED = "onboarding_how_completed"

    /**
     * Como a S-45 terminou: [METHOD_GESTURE] (deslizar para cima, no passo 4), [METHOD_BUTTON] ("Entendi", no passo 4)
     * ou [METHOD_SKIP] ("Pular", nos passos 1 a 3).
     */
    const val PROP_HOW_METHOD = "method"
    const val METHOD_GESTURE = "gesture"
    const val METHOD_BUTTON = "button"
    const val METHOD_SKIP = "skip"

    /** O passo da S-45 em que o aluno tocou em "Pular": 1, 2 ou 3. */
    const val PROP_HOW_SKIPPED_STEP = "skipped_at_step"

    /** As propriedades do [ABOUT_YOU_COMPLETED]: só valores fixos do contrato. */
    fun aboutYouProperties(answers: AboutYouAnswers): Map<String, Any> =
        mapOf(
            PROP_LEARNING_GOALS to (answers.goals?.sorted()?.joinToString(",") { it.apiValue } ?: SKIPPED),
            PROP_PRACTICE_PERIOD to (answers.period?.apiValue ?: SKIPPED),
        )
}
