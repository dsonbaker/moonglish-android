package com.moonglish.app.data.reminder

import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.data.progress.DayCompletion

/**
 * A conclusão passa pela meta do dia ([goal]) e conta para o card do lembrete ([reminder]): na 2ª
 * conclusão depois da atualização, lição refeita inclusive (Q5, L8), a S-11 ganha a hora sugerida
 * ([DailyGoalOutcome.reminderOffer]).
 */
class ReminderAwareGoalRecorder(
    private val goal: DailyGoalRecorder,
    private val reminder: ReminderRepository,
) : DailyGoalRecorder {
    override fun recordCompletion(completion: DayCompletion): DailyGoalOutcome? {
        val outcome = goal.recordCompletion(completion)
        val offer = reminder.recordCompletion()
        return outcome?.copy(reminderOffer = offer)
    }
}
