package com.moonglish.app.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.account.AvatarStore
import com.moonglish.app.data.progress.DailyProgressSource
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.feature.progress.ProgressStaleNotice
import com.moonglish.app.feature.progress.ProgressUiState
import com.moonglish.app.feature.progress.progressUiStateOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * O cartão dos 3 números da S-08 (conta/estados.md, seção 5), com os mesmos dados da S-07 ([ProgressUiState]).
 */
sealed interface AccountNumbers {
    /** Primeira vez, sem totais guardados e com o pedido a caminho: o esqueleto do cartão tocável (5.3). */
    data object Loading : AccountNumbers

    /**
     * Sem totais guardados e o pedido falhou (5.4): o esqueleto parado e a faixa de aviso acima dele. [offline]
     * escolhe o texto: sem internet, sem botão; erro do servidor, com "Tentar de novo".
     */
    data class Unavailable(
        val offline: Boolean,
    ) : AccountNumbers

    /** Os números: do servidor, os guardados enquanto busca, ou os da última vez com o [notice] da S-07 (5.2, 5.4). */
    data class Shown(
        val totals: ProgressTotals,
        val notice: ProgressStaleNotice? = null,
    ) : AccountNumbers
}

/** O cartão dos números a partir do estado da S-07 e da última conversa com o servidor ([sync]). */
fun accountNumbersOf(
    progress: ProgressUiState,
    sync: ProgressSyncState,
): AccountNumbers =
    when (progress) {
        ProgressUiState.Loading -> AccountNumbers.Loading
        ProgressUiState.Error -> AccountNumbers.Unavailable(offline = sync == ProgressSyncState.OFFLINE)
        is ProgressUiState.Numbers -> AccountNumbers.Shown(totals = progress.totals, notice = progress.notice)
    }

/**
 * O que o topo da S-08 mostra (conta/estados.md, seção 5): o [avatar] escolhido, o recorde da maior sequência
 * ([longestStreak], do aparelho, aparece até sem internet) e o cartão dos [numbers]. Os ajustes vêm de quem chama.
 */
data class AccountUiState(
    val avatar: AvatarPhase = AvatarPhase.DEFAULT,
    val longestStreak: Int = 0,
    val numbers: AccountNumbers = AccountNumbers.Loading,
)

/** O topo da S-08 a partir do progresso guardado ([streak], [totals], [sync]) e do [avatar] escolhido. */
fun accountUiStateOf(
    streak: StreakSummary,
    totals: ProgressTotals?,
    sync: ProgressSyncState,
    avatar: AvatarPhase,
): AccountUiState =
    AccountUiState(
        avatar = avatar,
        longestStreak = streak.longest,
        numbers = accountNumbersOf(progressUiStateOf(streak, totals, sync), sync),
    )

/**
 * S-08 Conta com rosto (componentes-cartao-e-abas, H3 e P1 a P6): lê os números do mesmo repositório da S-07
 * ([progress]) e o avatar do aparelho ([avatars]). Abrir a aba ([onShown]) e "Tentar de novo" ([retry]) buscam o
 * progresso de novo, como na S-07. Trocar o avatar ([selectAvatar]) grava só no aparelho: nada vai ao servidor nem
 * à análise de uso.
 */
class AccountViewModel(
    private val progress: DailyProgressSource,
    private val avatars: AvatarStore,
) : ViewModel() {
    // Começa já: o avatar guardado é lido antes de a aba abrir, e o topo não troca de lua na frente do aluno.
    val uiState: StateFlow<AccountUiState> =
        combine(progress.streak, progress.totals, progress.syncState, avatars.phase, ::accountUiStateOf)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue =
                    accountUiStateOf(progress.streak.value, progress.totals.value, progress.syncState.value, AvatarPhase.DEFAULT),
            )

    /** A aba apareceu: os números guardados ficam na tela e o progresso é buscado de novo. */
    fun onShown() {
        progress.refreshFromServer()
    }

    /** "Tentar de novo" na faixa de aviso. */
    fun retry() {
        progress.refreshFromServer()
    }

    /** O aluno tocou numa fase da folha. Se não gravar, o topo fica com a de antes: nada a mostrar além disso. */
    fun selectAvatar(phase: AvatarPhase) {
        viewModelScope.launch {
            try {
                avatars.select(phase)
            } catch (unwritable: IOException) {
                // O arquivo do aparelho não gravou: a escolha não muda.
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    AccountViewModel(progress = app.dailyProgress, avatars = app.container.avatarStore)
                }
            }
    }
}
