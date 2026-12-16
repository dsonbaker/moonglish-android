package com.moonglish.app.feature.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.InMemoryAvatarStore
import com.moonglish.app.testing.ViewModelsRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/**
 * O estado da S-08 (componentes 04d e 05): o primeiro estado é o mesmo que o `combine` calcula, e "Tentar de novo"
 * ([AccountViewModel.retry]) busca o progresso de novo uma vez e mostra os números que chegam.
 */
@RunWith(AndroidJUnit4::class)
class AccountViewModelTest {
    @get:Rule
    val viewModels = ViewModelsRule()

    private val used = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 9)

    @Test
    fun theFirstStateIsTheSameTheCombineComputes() {
        val progress =
            FakeDailyProgressSource(
                streak = StreakSummary(current = 2, longest = 12, freezes = 1),
                totals = used,
                sync = ProgressSyncState.OFFLINE,
            )
        val viewModel = viewModels.add { AccountViewModel(progress, InMemoryAvatarStore()) }
        val first = viewModel.uiState.value

        ShadowLooper.idleMainLooper()

        assertEquals(accountUiStateOf(progress.streak.value, used, ProgressSyncState.OFFLINE, AvatarPhase.DEFAULT), first)
        assertEquals(first, viewModel.uiState.value)
    }

    @Test
    fun retryAsksForTheNumbersOnceAndShowsThemWhenTheyArrive() {
        val progress = FakeDailyProgressSource(totals = null, sync = ProgressSyncState.FAILED)
        progress.onRefresh = {
            progress.totals.value = used
            progress.syncState.value = ProgressSyncState.FRESH
        }
        val viewModel = viewModels.add { AccountViewModel(progress, InMemoryAvatarStore()) }
        ShadowLooper.idleMainLooper()
        assertEquals(AccountNumbers.Unavailable(offline = false), viewModel.uiState.value.numbers)
        val before = progress.refreshes

        viewModel.retry()
        ShadowLooper.idleMainLooper()

        assertEquals("uma busca a mais", before + 1, progress.refreshes)
        assertEquals(AccountNumbers.Shown(used), viewModel.uiState.value.numbers)
    }
}
