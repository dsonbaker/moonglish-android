package com.moonglish.app.analytics

import com.moonglish.app.data.onboarding.AboutYouAnswers

/**
 * Eventos do onboarding (spec do onboarding, seção 8), só com o consentimento dado na S-40 (ADR-0001) e sem dado
 * pessoal. O carrossel da S-02 e o cartão da amostra vêm antes da S-40 e não geram evento nenhum. As respostas da
 * S-44 saem como categorias fixas do contrato, nunca como texto livre.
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

    /** As propriedades do [ABOUT_YOU_COMPLETED]: só valores fixos do contrato. */
    fun aboutYouProperties(answers: AboutYouAnswers): Map<String, Any> =
        mapOf(
            PROP_LEARNING_GOALS to (answers.goals?.sorted()?.joinToString(",") { it.apiValue } ?: SKIPPED),
            PROP_PRACTICE_PERIOD to (answers.period?.apiValue ?: SKIPPED),
        )
}
