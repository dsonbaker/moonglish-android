package com.moonglish.app.feature.onboarding

import androidx.annotation.StringRes
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.LearningGoal

/**
 * O texto do balão do Lumi na S-04 (hub docs/design/onboarding/textos.md, S-04; estados.md, seção 5.1):
 *
 * - ao abrir, a variação do objetivo da S-44 só com exatamente um objetivo marcado e que não seja "Outro motivo";
 *   pulou, só "Outro motivo" ou mais de um objetivo: o texto geral (escolha 11 da 01d);
 * - depois de tocar numa meta, a reação, a mesma frase para 1, 2 e 3 lições (só muda o número).
 */
object PlacementResultBubble {
    /** O balão ao abrir, pelos objetivos da S-44 ([goals] `null` ou vazio: sem resposta). */
    @StringRes
    fun opening(goals: Collection<LearningGoal>?): Int {
        val only = goals?.singleOrNull() ?: return R.string.placement_result_bubble
        return when (only) {
            LearningGoal.SERIES_MOVIES -> R.string.placement_result_bubble_series_movies
            LearningGoal.WORK -> R.string.placement_result_bubble_work
            LearningGoal.TRAVEL -> R.string.placement_result_bubble_travel
            LearningGoal.CONVERSATION -> R.string.placement_result_bubble_conversation
            LearningGoal.OTHER -> R.string.placement_result_bubble
        }
    }

    /** A reação à meta [goal] (1, 2 ou 3 lições por dia). */
    @StringRes
    fun reaction(goal: Int): Int =
        when (goal) {
            1 -> R.string.placement_goal_reaction_1
            2 -> R.string.placement_goal_reaction_2
            else -> R.string.placement_goal_reaction_3
        }

    /** O texto do balão agora: a reação, se o aluno já tocou numa meta, ou o de abertura. */
    @StringRes
    fun current(
        goals: Collection<LearningGoal>?,
        reactedGoal: Int?,
    ): Int = reactedGoal?.let(::reaction) ?: opening(goals)
}
