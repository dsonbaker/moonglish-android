package com.moonglish.app.testing

import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.DailyProgressSource
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.progress.StreakSummary
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * O repositório de progresso falso das telas: os números que o teste mandar, mudáveis a qualquer hora, e
 * quantas vezes a tela pediu o progresso de novo ([refreshes]). [onRefresh] simula a resposta.
 */
class FakeDailyProgressSource(
    streak: StreakSummary = StreakSummary.NEW_LEARNER,
    totals: ProgressTotals? = null,
    sync: ProgressSyncState = ProgressSyncState.FRESH,
) : DailyProgressSource {
    override val today = MutableStateFlow(DailyGoalProgress.NEW_LEARNER)
    override val goalStop = MutableStateFlow<GoalStopPage?>(null)
    override val streak = MutableStateFlow(streak)
    override val notice = MutableStateFlow<StreakNotice?>(null)
    override val syncState = MutableStateFlow(sync)
    override val totals = MutableStateFlow(totals)

    var refreshes = 0
        private set

    var onRefresh: () -> Unit = {}

    override fun refreshFromServer() {
        refreshes++
        onRefresh()
    }

    override fun start() = Unit

    override fun refresh() = Unit

    override fun setDailyGoal(goal: Int): Int? = null

    override fun releaseGoalStop() = Unit

    override fun reopen() = Unit

    override fun onNoticeShown(notice: StreakNotice) = Unit

    override fun dismissNotice() = Unit
}
