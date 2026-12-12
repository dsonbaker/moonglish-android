package com.moonglish.app.feature.reminder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.reminder.NotificationAccess
import com.moonglish.app.data.reminder.ReminderRepository
import com.moonglish.app.data.reminder.ReminderRules
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.data.reminder.ReminderState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalTime

/** A S-21 aberta: de onde veio, a hora proposta e se a permissão terminou negada (aviso de bloqueado). */
data class ReminderSheetState(
    val source: ReminderSource,
    val time: LocalTime,
    val denied: Boolean = false,
)

/** O valor da linha "Notificações" da Conta (estados.md seção 10). */
sealed interface NotificationsValue {
    data object Off : NotificationsValue

    data class On(
        val time: LocalTime,
    ) : NotificationsValue

    data object Blocked : NotificationsValue
}

/**
 * O que as telas do lembrete mostram: a S-20, a linha da Conta, o card da S-11, a oferta única da página
 * da meta e a S-21. [permissionRequest] pede à tela o diálogo do sistema (S-30); [confirmation] e
 * [scheduleError] são as mensagens curtas, consumidas pela tela.
 */
data class ReminderUiState(
    val enabled: Boolean = false,
    val time: LocalTime? = null,
    val blocked: Boolean = false,
    /** O card da S-11 está aberto (2ª conclusão), com a hora sugerida. */
    val cardTime: LocalTime? = null,
    /** A oferta única aparece hoje na página "Meta do dia cumprida", com a hora sugerida. */
    val reofferTime: LocalTime? = null,
    val sheet: ReminderSheetState? = null,
    val permissionRequest: Boolean = false,
    val confirmation: LocalTime? = null,
    val scheduleError: Boolean = false,
) {
    val notificationsValue: NotificationsValue
        get() =
            when {
                blocked -> NotificationsValue.Blocked
                enabled && time != null -> NotificationsValue.On(time)
                else -> NotificationsValue.Off
            }
}

/**
 * Lembrete diário nas telas (estados.md seções 7, 10, 11 e 12): liga, desliga e muda o horário pelo
 * [repository]; [access] diz se o celular deixa o aviso sair e se falta o pedido do Android 13+.
 *
 * - "Ativar lembrete" (S-21): guarda a hora; com a permissão, liga; no Android 13+ sem ela, pede a
 *   POST_NOTIFICATIONS ([ReminderUiState.permissionRequest]), nunca antes desse toque; bloqueado ou negado,
 *   o sheet troca pelo aviso com "Abrir ajustes" e `reminder_permission_denied` sai (L5).
 * - Fechar a S-21 sem ativar e "Agora não" no card contam como recusa (Q7).
 * - S-20: o interruptor liga na hora com a permissão dada; sem o pedido feito, abre a S-21; bloqueado, fica
 *   indisponível. Desligar é na hora, sem confirmação. Permissão revogada nos ajustes desliga o lembrete na
 *   volta ao app ([refresh]): o alarme é cancelado, sem `reminder_disabled` (L11), e a tela mostra o estado
 *   bloqueado; com a permissão dada de novo, o interruptor aparece desligado (estados.md seção 11).
 */
class ReminderViewModel(
    private val repository: ReminderRepository,
    private val access: NotificationAccess,
) : ViewModel() {
    private data class Local(
        val sheet: ReminderSheetState? = null,
        val permissionRequest: Boolean = false,
        val confirmation: LocalTime? = null,
        val scheduleError: Boolean = false,
        /** O sistema ainda mostra o pedido de permissão depois de 1 recusa (`shouldShowRequestPermissionRationale`). */
        val canAskAgain: Boolean = false,
        /** Sobe a cada volta para o app: a permissão e "hoje" são lidos de novo. */
        val refreshes: Int = 0,
    )

    private val local = MutableStateFlow(Local())

    val uiState: StateFlow<ReminderUiState> =
        combine(repository.state, local) { state, ui -> uiStateOf(state, ui) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, uiStateOf(repository.state.value, Local()))

    private fun uiStateOf(
        state: ReminderState,
        ui: Local,
    ): ReminderUiState {
        val today = repository.today()
        val suggested = state.suggestedOrNull ?: state.timeOrNull
        return ReminderUiState(
            enabled = state.enabled,
            time = state.timeOrNull,
            blocked = ReminderRules.blocked(state, access.allowed(), access.needsRequest(), ui.canAskAgain),
            cardTime = suggested?.takeIf { ReminderRules.cardVisible(state) },
            reofferTime = (suggested ?: repository.proposedTime()).takeIf { ReminderRules.reofferVisible(state, today) },
            sheet = ui.sheet,
            permissionRequest = ui.permissionRequest,
            confirmation = ui.confirmation,
            scheduleError = ui.scheduleError,
        )
    }

    /**
     * "Ativar lembrete" no card ou na oferta única (com a hora que o card mostra, [time]), ou o interruptor da
     * S-20 sem o pedido feito: abre a S-21 com a hora proposta.
     */
    fun openSheet(
        source: ReminderSource,
        time: LocalTime? = null,
    ) {
        local.update { it.copy(sheet = ReminderSheetState(source = source, time = time ?: repository.proposedTime())) }
    }

    /** "Ativar lembrete" na S-21 com a hora [time]. */
    fun onSheetEnable(time: LocalTime) {
        val sheet = local.value.sheet ?: return
        local.update { it.copy(sheet = sheet.copy(time = time)) }
        repository.saveTime(time)
        when {
            access.allowed() -> finishEnable(time, sheet.source)
            // Primeira vez ou depois de 1 recusa: o pedido do sistema sai de novo (estados.md seção 12).
            ReminderRules.asksSystem(repository.state.value, access.needsRequest(), local.value.canAskAgain) -> {
                repository.onPermissionAsked()
                local.update { it.copy(permissionRequest = true) }
            }
            // Bloqueado no celular (2 recusas, ou Android 12 com as notificações desligadas): o sistema não
            // mostra pedido nenhum, o app vai direto ao aviso e a permissão termina negada (L5).
            else -> denied(sheet.source)
        }
    }

    /** A tela lançou o pedido do sistema: ele não sai de novo na recomposição. */
    fun onPermissionRequestLaunched() {
        local.update { it.copy(permissionRequest = false) }
    }

    /**
     * Resposta do pedido do sistema (S-30); sem o diálogo na tela (2 recusas), chega negada na hora.
     * [canAskAgain] diz se o sistema ainda mostra o pedido num novo toque (depois de 1 recusa).
     */
    fun onPermissionResult(
        granted: Boolean,
        canAskAgain: Boolean = false,
    ) {
        local.update { it.copy(permissionRequest = false, canAskAgain = canAskAgain) }
        val sheet = local.value.sheet ?: return
        if (granted && access.allowed()) finishEnable(sheet.time, sheet.source) else denied(sheet.source)
    }

    /** "Agora não", arrastar, tocar fora ou voltar na S-21. Antes da recusa do sistema, conta como recusa (Q7). */
    fun onSheetDismiss() {
        val sheet = local.value.sheet ?: return
        if (!sheet.denied) repository.decline(sheet.source)
        local.update { it.copy(sheet = null, permissionRequest = false) }
    }

    /** "Agora não" no card da S-11 ([ReminderSource.LESSON_CARD]) ou na oferta única ([ReminderSource.GOAL_PAGE]). */
    fun onCardLater(source: ReminderSource) {
        repository.decline(source)
    }

    /** O aluno saiu da S-11 com o card na tela, sem responder: conta como "Agora não" (L28). */
    fun onCardLeft() {
        repository.onCardLeft()
    }

    /** A página "Meta do dia cumprida" apareceu com a oferta única: ela não volta em outro dia. */
    fun onReofferShown() {
        repository.onReofferShown()
    }

    /** Interruptor "Lembrete diário" da S-20. */
    fun onToggle(enabled: Boolean) {
        if (!enabled) {
            repository.disable()
            return
        }
        val state = uiState.value
        when {
            state.blocked -> Unit
            access.allowed() -> {
                if (!repository.enable(repository.proposedTime(), ReminderSource.SETTINGS)) local.update { it.copy(scheduleError = true) }
            }
            else -> openSheet(ReminderSource.SETTINGS)
        }
    }

    /** Novo horário na S-20: reagenda na hora. */
    fun onTimeChange(time: LocalTime) {
        if (!repository.changeTime(time)) local.update { it.copy(scheduleError = true) }
    }

    /**
     * O app voltou para a frente (inclusive dos ajustes do sistema, S-38): a permissão é lida de novo, com
     * [canAskAgain] quando a tela sabe dizer se o sistema ainda mostra o pedido. Bloqueado com o lembrete
     * ligado, ele desliga sem `reminder_disabled` (L11); permitido de novo, o aviso some e o interruptor fica
     * desligado, para o aluno ligar (estados.md seção 11). Se ficou permitida com a S-21 no aviso de
     * bloqueado, ela volta para a escolha da hora.
     */
    fun refresh(canAskAgain: Boolean? = null) {
        val allowed = access.allowed()
        if (allowed) repository.onAllowed() else repository.onBlocked()
        local.update { ui ->
            val sheet = ui.sheet?.takeIf { it.denied && allowed }?.copy(denied = false) ?: ui.sheet
            ui.copy(sheet = sheet, canAskAgain = canAskAgain ?: ui.canAskAgain, refreshes = ui.refreshes + 1)
        }
    }

    fun onConfirmationShown() {
        local.update { it.copy(confirmation = null) }
    }

    fun onScheduleErrorShown() {
        local.update { it.copy(scheduleError = false) }
    }

    private fun finishEnable(
        time: LocalTime,
        source: ReminderSource,
    ) {
        if (repository.enable(time, source)) {
            local.update { it.copy(sheet = null, permissionRequest = false, confirmation = time) }
        } else {
            local.update { it.copy(sheet = null, permissionRequest = false, scheduleError = true) }
        }
    }

    private fun denied(source: ReminderSource) {
        repository.onPermissionDenied(source)
        local.update { ui -> ui.copy(sheet = ui.sheet?.copy(denied = true), permissionRequest = false) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    ReminderViewModel(repository = app.reminder, access = app.container.notificationAccess)
                }
            }
    }
}
