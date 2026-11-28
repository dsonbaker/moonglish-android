package com.moonglish.app.feature.consent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.consent.ConsentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Estado da S-40 e do interruptor "Análise de uso" da Conta (estados.md, seções 9 e 18). */
data class ConsentUiState(
    /** A S-40 está na tela. */
    val sheetVisible: Boolean = false,
    /** O interruptor da Conta: ligado só com a escolha "granted" guardada. */
    val analyticsEnabled: Boolean = false,
    /** Gravar a mudança do interruptor falhou: a Conta mostra a snackbar e consome. */
    val saveFailed: Boolean = false,
    /**
     * O trecho da lição pode tocar sozinho (Q1): falso enquanto a S-40 existe e até 300 ms depois
     * de ela sair. O ticket 04 liga a reprodução a este valor.
     */
    val playbackAllowed: Boolean = false,
)

class ConsentViewModel(
    private val repository: ConsentRepository,
    private val promptGate: ConsentPromptGate,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ConsentUiState())
    val uiState: StateFlow<ConsentUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val show = promptGate.shouldShow()
            _uiState.update { it.copy(sheetVisible = show, playbackAllowed = !show) }
        }
        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                _uiState.update { it.copy(analyticsEnabled = prefs.analyticsEnabled) }
            }
        }
    }

    /** "Aceitar": guarda "granted"; o PostHog liga pela escolha guardada. */
    fun onAccept() = resolveSheet { repository.setConsent(AnalyticsConsent.GRANTED) }

    /** "Agora não": guarda "denied"; o sheet não aparece mais. */
    fun onDecline() = resolveSheet { repository.setConsent(AnalyticsConsent.DENIED) }

    /** Fechar sem escolher: conta como "Agora não" e gasta uma das 2 aparições (Q2). */
    fun onDismiss() = resolveSheet { repository.recordDismissal() }

    /** Interruptor da Conta: vale na hora e conta como resposta à S-40 (seção 9). */
    fun onAnalyticsToggle(enabled: Boolean) {
        viewModelScope.launch {
            try {
                repository.setConsent(if (enabled) AnalyticsConsent.GRANTED else AnalyticsConsent.DENIED)
                promptGate.markResolved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: IOException) {
                // O interruptor segue a escolha guardada, então volta sozinho à posição anterior.
                _uiState.update { it.copy(saveFailed = true) }
            }
        }
    }

    fun onSaveErrorShown() {
        _uiState.update { it.copy(saveFailed = false) }
    }

    private fun resolveSheet(save: suspend () -> Unit) {
        if (!_uiState.value.sheetVisible) return
        _uiState.update { it.copy(sheetVisible = false) }
        viewModelScope.launch {
            promptGate.markResolved()
            try {
                save()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: IOException) {
                // Seção 18.5: sem mensagem; nesta sessão vale "Agora não" (nada é enviado) e a
                // próxima abertura pergunta de novo, sem gastar a reaparição da Q2.
            }
            delay(PLAYBACK_DELAY_AFTER_SHEET_MILLIS)
            _uiState.update { it.copy(playbackAllowed = true) }
        }
    }

    companion object {
        /** O trecho toca 300 ms depois de o sheet sair (seções 5 e 18.7). */
        const val PLAYBACK_DELAY_AFTER_SHEET_MILLIS = 300L

        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    ConsentViewModel(app.container.consentRepository, app.container.consentPromptGate)
                }
            }
    }
}
