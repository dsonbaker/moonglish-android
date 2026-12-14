package com.moonglish.app.feature.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.progress.DailyProgressSource
import com.moonglish.app.data.progress.LastShown
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakSummary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** O aviso no topo dos números (estados.md seção 9): da última vez (erro) ou do aparelho (sem internet). */
enum class ProgressStaleNotice {
    ERROR,
    OFFLINE,
}

/** O cartão "O que aparece aqui" da primeira sessão; com 0 lições, também "Ver lições de hoje". */
enum class ProgressIntro {
    EXPLAIN,
    EXPLAIN_WITH_TODAY,
}

/** Estados da S-07 Progresso (estados.md seção 9). */
sealed interface ProgressUiState {
    /** Primeira vez na aba, sem números guardados, com o pedido a caminho: esqueleto dos blocos. */
    data object Loading : ProgressUiState

    /**
     * Sem números guardados e o pedido falhou (ou não há internet): título, apoio e "Tentar de novo". Sem
     * internet, também atualiza sozinho quando a rede volta.
     */
    data object Error : ProgressUiState

    /**
     * Os números: do servidor (sucesso), os guardados enquanto busca, ou os da última vez com o [notice] de
     * erro ou sem internet. [intro] é o cartão da primeira sessão.
     */
    data class Numbers(
        val streak: StreakSummary,
        val totals: ProgressTotals,
        val notice: ProgressStaleNotice? = null,
        val intro: ProgressIntro? = null,
    ) : ProgressUiState
}

/**
 * Os números de agora para a S-07: a sequência do aparelho (a mesma de Hoje e da S-16), os totais guardados
 * da última resposta e a última conversa com o servidor.
 */
fun progressUiStateOf(
    streak: StreakSummary,
    totals: ProgressTotals?,
    sync: ProgressSyncState,
): ProgressUiState {
    if (totals == null) {
        return when (sync) {
            ProgressSyncState.LOADING -> ProgressUiState.Loading
            // FRESH sem totais: um servidor antigo, que não manda os totais da S-07.
            ProgressSyncState.FAILED, ProgressSyncState.OFFLINE, ProgressSyncState.FRESH -> ProgressUiState.Error
        }
    }
    return ProgressUiState.Numbers(
        streak = streak,
        totals = totals,
        notice =
            when (sync) {
                ProgressSyncState.FAILED -> ProgressStaleNotice.ERROR
                ProgressSyncState.OFFLINE -> ProgressStaleNotice.OFFLINE
                ProgressSyncState.LOADING, ProgressSyncState.FRESH -> null
            },
        intro =
            when {
                totals.noLessons -> ProgressIntro.EXPLAIN_WITH_TODAY
                totals.firstSession -> ProgressIntro.EXPLAIN
                else -> null
            },
    )
}

/**
 * S-07 Progresso (spec do Progresso diário, H7): lê do mesmo repositório que Hoje usa ([DailyProgressSource]),
 * sem chamada nova à API. Abrir a aba ([onShown]) e "Tentar de novo" ([retry]) buscam o progresso de novo; sem
 * internet, o repositório busca sozinho quando a rede volta.
 *
 * [streakShown] é o último número de sequência que o bloco mostrou, guardado no aparelho ([shownNumbers], 06b) e
 * lido por Flow: [LastShown.READING] até a leitura terminar, e o bloco espera por ela para decidir se anima (06e).
 */
class ProgressViewModel(
    private val progress: DailyProgressSource,
    private val shownNumbers: ShownNumbers = ShownNumbers.inMemory(),
) : ViewModel() {
    val uiState: StateFlow<ProgressUiState> =
        combine(progress.streak, progress.totals, progress.syncState, ::progressUiStateOf)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = progressUiStateOf(progress.streak.value, progress.totals.value, progress.syncState.value),
            )

    /** O último número de sequência que o bloco da S-07 mostrou. */
    val streakShown: StateFlow<LastShown> =
        shownNumbers
            .lastShown(ShownNumbers.PROGRESS_STREAK)
            .stateIn(viewModelScope, SharingStarted.Eagerly, shownNumbers.lastShownNow(ShownNumbers.PROGRESS_STREAK))

    /** O bloco mostrou a sequência [days], depois da leitura do aparelho: é o número guardado agora. */
    fun onStreakShown(days: Int) {
        shownNumbers.markShown(ShownNumbers.PROGRESS_STREAK, days)
    }

    /** A aba apareceu: os números guardados ficam na tela e o progresso é buscado de novo. */
    fun onShown() {
        progress.refreshFromServer()
    }

    /** "Tentar de novo" no erro e no aviso de números da última vez. */
    fun retry() {
        progress.refreshFromServer()
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    ProgressViewModel(progress = app.dailyProgress, shownNumbers = app.container.shownNumbers)
                }
            }
    }
}
