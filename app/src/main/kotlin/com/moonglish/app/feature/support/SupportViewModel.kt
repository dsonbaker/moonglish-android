package com.moonglish.app.feature.support

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.support.SupportDraft
import com.moonglish.app.data.support.SupportDraftKeeper
import com.moonglish.app.data.support.SupportField
import com.moonglish.app.data.support.SupportFieldError
import com.moonglish.app.data.support.SupportMessage
import com.moonglish.app.data.support.SupportMessageRules
import com.moonglish.app.data.support.SupportMessageSender
import com.moonglish.app.data.support.SupportSendResult
import com.moonglish.app.data.support.SupportSubject
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** De onde a S-24 abriu: o assunto que vem escolhido e o botão de volta da confirmação (estados.md, seção 7). */
@Serializable
enum class SupportOrigin {
    /** "Falar com o suporte" na S-23: assunto Ajuda, "Voltar para Ajuda". */
    HELP,

    /** "Pedir cópia ou correção dos meus dados" na S-22 (Conta): assunto Meus dados, "Voltar para Conta". */
    MY_DATA,
    ;

    val subject: SupportSubject
        get() =
            when (this) {
                HELP -> SupportSubject.HELP
                MY_DATA -> SupportSubject.MY_DATA
            }
}

/** Por que o envio não deu certo, com a faixa de erro de cada caso (estados.md, seção 7). */
enum class SupportFailure {
    /** 5xx, 400, 422 sem campo da tela ou tempo esgotado: `support_error`. */
    ERROR,

    /** Sem rede: `support_offline`. */
    OFFLINE,

    /** 429: `support_rate_limited`. */
    RATE_LIMITED,
}

/** Em que ponto a S-24 está. */
sealed interface SupportStatus {
    /** O formulário, sem envio em andamento. */
    data object Editing : SupportStatus

    /** O pedido saiu: botão travado com "Enviando", campos só leitura, voltar travado (até 15 s). */
    data object Sending : SupportStatus

    /** O envio falhou: a faixa de erro acima do botão, o texto como estava e "Tentar de novo". */
    data class Failed(
        val failure: SupportFailure,
    ) : SupportStatus

    /** 201: a confirmação com o prazo do [subject] e o [replyEmail] digitado (ou o aviso de que não há como responder). */
    data class Sent(
        val subject: SupportSubject,
        val replyEmail: String?,
    ) : SupportStatus {
        override fun toString(): String = "Sent(subject=$subject, replyEmail=${if (replyEmail == null) "null" else "<oculto>"})"
    }
}

/**
 * O estado da S-24. [message] e [email] são o texto do aluno (dado pessoal): nunca vão para log nem para o `toString`.
 * [focusRequest] pede à tela o foco no primeiro campo com erro; a tela devolve com [SupportViewModel.onFocusRequestHandled].
 */
@Immutable
data class SupportUiState(
    val subject: SupportSubject = SupportSubject.HELP,
    val message: String = "",
    val email: String = "",
    val messageError: SupportFieldError? = null,
    val emailError: SupportFieldError? = null,
    val status: SupportStatus = SupportStatus.Editing,
    val focusRequest: SupportField? = null,
) {
    val sending: Boolean get() = status == SupportStatus.Sending

    /** Quantos caracteres ainda cabem na mensagem. */
    val remaining: Int get() = SupportMessageRules.remaining(message)

    override fun toString(): String =
        "SupportUiState(subject=$subject, message=<oculto>, email=<oculto>, messageError=$messageError, " +
            "emailError=$emailError, status=$status, focusRequest=$focusRequest)"
}

/**
 * S-24 Fale com o suporte (spec H2 e H3; estados.md seção 7; P3 B, P4 A e P7 A):
 * - [open] escolhe o assunto da origem (Ajuda pela S-23, Meus dados pela S-22); a mensagem e o e-mail voltam do
 *   rascunho. Depois de uma confirmação, a tela abre vazia.
 * - O botão nunca fica desativado antes do envio: [onSend] confere os campos no toque (mensagem vazia, e-mail inválido e,
 *   em Meus dados, e-mail vazio), aponta o primeiro com erro e não envia. O erro de um campo some quando o aluno o muda.
 * - O limite da mensagem (2000) e o do e-mail (254) contam pontos de código, como o servidor: o campo não aceita mais.
 * - Cada mudança vai para o rascunho na hora, sem diálogo ([drafts]); ele volta depois de sair da tela, de fechar o app
 *   ou de o sistema encerrar o processo, e só é apagado depois do 201.
 * - Erro, sem rede e 429 mantêm o assunto, o texto e o e-mail. O 422 marca o campo que o servidor apontou.
 *
 * O estado é estado do Compose, não um Flow: os campos de texto leem e escrevem nele sem atraso de um quadro, como pede a
 * orientação do Android para `TextField` ("Effective state management for TextField in Compose", Android Developers).
 */
class SupportViewModel(
    private val sender: SupportMessageSender,
    private val drafts: SupportDraftKeeper,
) : ViewModel() {
    var uiState: SupportUiState by mutableStateOf(SupportUiState())
        private set

    /** O aluno mudou o texto antes de o rascunho ser lido: o rascunho não passa por cima. */
    private var textEdited = false

    /** O assunto veio da origem ([open]) ou do aluno: o do rascunho não passa por cima. */
    private var subjectChosen = false

    init {
        viewModelScope.launch {
            val draft = drafts.read() ?: return@launch
            val state = uiState
            uiState =
                state.copy(
                    subject = if (subjectChosen) state.subject else draft.subject,
                    message = if (textEdited) state.message else draft.body,
                    email = if (textEdited) state.email else draft.replyEmail,
                )
        }
    }

    /** O aluno abriu a S-24 por [origin]. */
    fun open(origin: SupportOrigin) {
        val state = uiState
        if (state.sending) return
        subjectChosen = true
        uiState =
            if (state.status is SupportStatus.Sent) {
                SupportUiState(subject = origin.subject)
            } else {
                state.copy(
                    subject = origin.subject,
                    messageError = null,
                    emailError = null,
                    status = SupportStatus.Editing,
                    focusRequest = null,
                )
            }
        keepDraft()
    }

    fun onSubjectChange(subject: SupportSubject) {
        val state = uiState
        if (!state.editable) return
        subjectChosen = true
        // Sair de Meus dados tira o pedido de e-mail; um e-mail inválido continua apontado.
        val emailError = state.emailError.takeUnless { it == SupportFieldError.EMAIL_REQUIRED && !subject.emailRequired }
        uiState = state.copy(subject = subject, emailError = emailError)
        keepDraft()
    }

    fun onMessageChange(text: String) {
        val state = uiState
        if (!state.editable) return
        textEdited = true
        uiState = state.copy(message = SupportMessageRules.limit(text, SupportMessageRules.BODY_MAX_CODE_POINTS), messageError = null)
        keepDraft()
    }

    fun onEmailChange(text: String) {
        val state = uiState
        if (!state.editable) return
        textEdited = true
        uiState = state.copy(email = SupportMessageRules.limit(text, SupportMessageRules.EMAIL_MAX_CODE_POINTS), emailError = null)
        keepDraft()
    }

    /** "Enviar mensagem" ou "Tentar de novo". */
    fun onSend() {
        val state = uiState
        if (!state.editable) return
        val messageError = SupportMessageRules.messageError(state.message)
        val emailError = SupportMessageRules.emailError(state.subject, state.email)
        if (messageError != null || emailError != null) {
            uiState =
                state.copy(
                    messageError = messageError,
                    emailError = emailError,
                    focusRequest = if (messageError != null) SupportField.MESSAGE else SupportField.EMAIL,
                )
            return
        }
        val message =
            SupportMessage(
                subject = state.subject,
                body = state.message.trim(),
                replyEmail = state.email.trim().ifEmpty { null },
            )
        uiState = state.copy(status = SupportStatus.Sending, messageError = null, emailError = null, focusRequest = null)
        viewModelScope.launch {
            val result = sender.send(message)
            uiState = uiState.after(result, message)
        }
    }

    private fun SupportUiState.after(
        result: SupportSendResult,
        sent: SupportMessage,
    ): SupportUiState =
        when (result) {
            SupportSendResult.Sent -> {
                drafts.clear()
                SupportUiState(subject = sent.subject, status = SupportStatus.Sent(sent.subject, sent.replyEmail))
            }
            SupportSendResult.Offline -> copy(status = SupportStatus.Failed(SupportFailure.OFFLINE))
            SupportSendResult.Failed -> copy(status = SupportStatus.Failed(SupportFailure.ERROR))
            SupportSendResult.RateLimited -> copy(status = SupportStatus.Failed(SupportFailure.RATE_LIMITED))
            is SupportSendResult.Invalid -> {
                fun errorOf(field: SupportField) =
                    if (field in result.fields) SupportMessageRules.serverError(field, subject, message, email) else null
                val messageError = errorOf(SupportField.MESSAGE)
                copy(
                    status = SupportStatus.Editing,
                    messageError = messageError,
                    emailError = errorOf(SupportField.EMAIL),
                    focusRequest = if (messageError != null) SupportField.MESSAGE else SupportField.EMAIL,
                )
            }
        }

    /** A tela pôs o foco no campo pedido. */
    fun onFocusRequestHandled() {
        if (uiState.focusRequest != null) uiState = uiState.copy(focusRequest = null)
    }

    /**
     * O aluno quer sair da S-24 (voltar da barra, do sistema ou da confirmação). Devolve `false` enquanto a mensagem está
     * saindo (voltar travado). Depois da confirmação, a próxima visita começa vazia; antes, o rascunho fica.
     */
    fun onLeave(): Boolean {
        val state = uiState
        if (state.sending) return false
        if (state.status is SupportStatus.Sent) uiState = SupportUiState()
        return true
    }

    private val SupportUiState.editable: Boolean get() = status != SupportStatus.Sending && status !is SupportStatus.Sent

    private fun keepDraft() {
        val state = uiState
        drafts.keep(SupportDraft(subject = state.subject, body = state.message, replyEmail = state.email))
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    SupportViewModel(sender = app.container.supportMessageSender, drafts = app.container.supportDrafts)
                }
            }
    }
}
