package com.moonglish.app.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.AppRestarter
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.ProcessAppRestarter
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.account.LocalDataWiper
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Em que ponto a S-27 está (telas-da-loja/estados.md, seção 9). */
enum class DeleteAccountStep {
    /** A explicação, com o botão "Excluir conta e dados". */
    EXPLANATION,

    /** O pedido saiu: botão travado com "Excluindo", voltar travado. */
    DELETING,

    /** Erro do servidor ou tempo esgotado: nada apagado, "Tentar de novo". */
    ERROR,

    /** Sem rede: nada apagado, "Tentar de novo". */
    OFFLINE,

    /** O servidor respondeu 204: o celular está sendo limpo e o app recomeça na S-02. Tudo travado. */
    DELETED,
}

/** O estado da S-27. [confirming] é o diálogo "Excluir conta e dados agora?" aberto (P1). */
data class DeleteAccountUiState(
    val step: DeleteAccountStep = DeleteAccountStep.EXPLANATION,
    val confirming: Boolean = false,
) {
    /** O botão e o voltar ficam travados: o pedido saiu ou a exclusão já aconteceu. */
    val busy: Boolean get() = step == DeleteAccountStep.DELETING || step == DeleteAccountStep.DELETED

    /** A faixa de erro aparece e o botão vira "Tentar de novo". */
    val failed: Boolean get() = step == DeleteAccountStep.ERROR || step == DeleteAccountStep.OFFLINE
}

/**
 * S-27 Excluir conta e dados (spec H1; estados.md seção 9):
 * - O botão só abre a confirmação ([onDeleteClick]); a exclusão sai pelo "Excluir" do diálogo ([onConfirm]), nunca com
 *   um toque só. "Cancelar", voltar ou tocar fora fecham o diálogo sem excluir ([onCancel]).
 * - Com erro ou sem rede, nada foi apagado, nem no celular; o "Tentar de novo" exclui direto, sem outro diálogo: a
 *   confirmação já foi dada nesta visita. Sair da tela ([onLeave]) esquece isso, e a próxima visita confirma de novo.
 * - Só com o 204 o celular é limpo ([wipe]) e o app recomeça como instalação nova ([restarter]). As duas coisas rodam
 *   até o fim mesmo que a tela saia, e o app recomeça mesmo que a limpeza falhe no meio: a próxima subida do processo
 *   termina a limpeza.
 */
class DeleteAccountViewModel(
    private val deletion: AccountDeletion,
    private val wipe: LocalDataWiper,
    private val restarter: AppRestarter,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DeleteAccountUiState())
    val uiState: StateFlow<DeleteAccountUiState> = _uiState.asStateFlow()

    /** O botão da tela: "Excluir conta e dados" abre a confirmação; "Tentar de novo" exclui direto. */
    fun onDeleteClick() {
        val state = _uiState.value
        when {
            state.busy -> Unit
            state.failed -> delete()
            else -> _uiState.update { it.copy(confirming = true) }
        }
    }

    /** "Excluir" no diálogo. */
    fun onConfirm() {
        if (!_uiState.value.confirming) return
        _uiState.update { it.copy(confirming = false) }
        delete()
    }

    /** "Cancelar", o voltar ou o toque fora do diálogo: nada acontece. */
    fun onCancel() {
        _uiState.update { it.copy(confirming = false) }
    }

    /**
     * O aluno quer sair da S-27 (voltar da barra ou do sistema). Devolve `false` enquanto o voltar está travado
     * ([DeleteAccountUiState.busy]); senão, a tela volta à explicação para a próxima visita e devolve `true`.
     */
    fun onLeave(): Boolean {
        if (_uiState.value.busy) return false
        _uiState.value = DeleteAccountUiState()
        return true
    }

    private fun delete() {
        if (_uiState.value.busy) return
        _uiState.value = DeleteAccountUiState(step = DeleteAccountStep.DELETING)
        viewModelScope.launch {
            when (val result = deletion.delete()) {
                AccountDeletionResult.Deleted -> {
                    _uiState.value = DeleteAccountUiState(step = DeleteAccountStep.DELETED)
                    withContext(NonCancellable) {
                        try {
                            wipe.wipe()
                        } catch (failure: Exception) {
                            // A marca da exclusão foi gravada antes de tudo: a próxima subida termina a limpeza.
                        }
                        restarter.restartAsNewInstall()
                    }
                }
                is AccountDeletionResult.Failed ->
                    _uiState.value =
                        DeleteAccountUiState(step = if (result.offline) DeleteAccountStep.OFFLINE else DeleteAccountStep.ERROR)
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    DeleteAccountViewModel(
                        deletion = app.accountDeletion,
                        wipe = app.localDataWipe,
                        restarter = ProcessAppRestarter(app),
                    )
                }
            }
    }
}
