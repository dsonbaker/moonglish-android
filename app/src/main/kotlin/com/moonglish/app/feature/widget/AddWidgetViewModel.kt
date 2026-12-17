package com.moonglish.app.feature.widget

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.ConsentAwareWidgetEvents
import com.moonglish.app.analytics.WidgetEvents
import com.moonglish.app.analytics.WidgetPinEventSink
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.widget.HomeWidgets
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import com.moonglish.app.widget.WidgetSuggestionRules
import com.moonglish.app.widget.WidgetSuggestionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** De onde a folha S-42 abriu (`origem` do `widget_pin_requested`). */
enum class WidgetOrigin(
    val event: String,
) {
    /** A linha "Widget na tela inicial" da Conta (S-08). */
    ACCOUNT(WidgetEvents.ORIGIN_ACCOUNT),

    /** A sugestão única da S-11, em Hoje. */
    TODAY(WidgetEvents.ORIGIN_TODAY),

    /** O "Adicionar widget" da S-43 Seu treino à vista, no onboarding. */
    ONBOARDING(WidgetEvents.ORIGIN_ONBOARDING),
}

/** O tamanho no `widget_pin_requested` (`tamanho`). */
val WidgetSize.event: String
    get() =
        when (this) {
            WidgetSize.SMALL -> WidgetEvents.SIZE_SMALL
            WidgetSize.MEDIUM -> WidgetEvents.SIZE_MEDIUM
        }

/** A folha S-42 aberta (estados.md, seções 2 a 4). */
data class AddWidgetSheetState(
    val origin: WidgetOrigin,
    /** O que o widget mostraria agora, com a meta e a sequência do aparelho: as duas prévias. */
    val preview: WidgetState,
    /** A launcher aceita o pedido do sistema; falso, o passo a passo no lugar dos botões (seção 3). */
    val pinSupported: Boolean,
    /** O sistema avisou que o widget deste tamanho entrou na tela inicial: a confirmação (seção 4). */
    val added: WidgetSize? = null,
)

/**
 * O que a Conta, a S-11 e a folha S-42 mostram do widget (spec adicionar-widget): se já há widget na tela
 * ([hasWidget]: o apoio da linha da Conta e o da folha), a folha aberta ([sheet]) e a visita da S-11 que mostra a
 * sugestão agora ([suggestionVisit]).
 */
data class AddWidgetUiState(
    val hasWidget: Boolean = false,
    val sheet: AddWidgetSheetState? = null,
    val suggestionVisit: String? = null,
)

/**
 * O widget pelo app (spec adicionar-widget, H1 a H3):
 * - a folha S-42 abre pela Conta ou pela sugestão ([openSheet]) com as prévias do que o widget mostraria agora
 *   ([preview]); o botão de cada tamanho ([onAdd]) abre o pedido do sistema com o provedor daquele tamanho. Dois
 *   toques seguidos abrem um pedido só. Sem o pedido na launcher, a folha mostra o passo a passo;
 * - a confirmação aparece só quando o sistema avisa que o widget entrou ([pinned]); cancelar o pedido não muda
 *   nada;
 * - a sugestão aparece uma vez só, na S-11 que cumpre a meta, pelas regras de [WidgetSuggestionRules]
 *   ([onCompletionShown]). Ela conta como mostrada quando aparece: tocar num botão ou sair da S-11 sem tocar, tanto
 *   faz, ela não volta. A marca fica no aparelho ([suggestion]);
 * - o `widget_pin_requested` sai com a origem e o tamanho, só com o consentimento (quem decide é o [events]).
 *
 * Os widgets na tela ([widgets], chamadas ao sistema em [ioDispatcher]) são lidos de novo na volta ao app
 * ([refresh]), ao abrir a folha e a cada widget que entra.
 */
class AddWidgetViewModel(
    private val widgets: HomeWidgets,
    private val preview: suspend () -> WidgetState,
    private val suggestion: WidgetSuggestionStore,
    private val reminder: StateFlow<ReminderState>,
    private val today: () -> LocalDate,
    private val events: WidgetPinEventSink,
    pinned: Flow<WidgetSize>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val uptimeMillis: () -> Long = SystemClock::uptimeMillis,
) : ViewModel() {
    private val state = MutableStateFlow(AddWidgetUiState())
    val uiState: StateFlow<AddWidgetUiState> = state.asStateFlow()

    /** A marca da sugestão: nula até a leitura terminar, e quando o arquivo não pôde ser lido. */
    private var suggestionShown: Boolean? = null

    /** Quando saiu o último pedido do sistema, para o segundo toque seguido não abrir outro. */
    private var lastRequestAt: Long? = null

    init {
        viewModelScope.launch {
            val stored = suggestion.shown()
            if (suggestionShown == null) suggestionShown = stored
        }
        refresh()
        viewModelScope.launch { pinned.collect(::onPinned) }
    }

    /** Lê de novo se há widget na tela: na volta ao app (o aluno pode ter posto ou tirado um pela launcher). */
    fun refresh() {
        viewModelScope.launch {
            val has = withContext(ioDispatcher) { widgets.hasWidget() }
            state.update { it.copy(hasWidget = has) }
        }
    }

    /** A Conta ou a sugestão abrem a folha S-42, com as prévias de agora e o pedido do sistema ou o passo a passo. */
    fun openSheet(origin: WidgetOrigin) {
        viewModelScope.launch {
            val (supported, has) = withContext(ioDispatcher) { widgets.pinSupported() to widgets.hasWidget() }
            val shown = preview()
            state.update {
                it.copy(
                    hasWidget = has,
                    sheet = AddWidgetSheetState(origin = origin, preview = shown, pinSupported = supported),
                )
            }
        }
    }

    /**
     * "Adicionar o pequeno" ou "Adicionar o médio": abre o pedido do sistema com o widget de [size]. O segundo toque
     * antes de [REPEAT_GUARD_MILLIS] não abre outro. Se o sistema não abre o pedido, a folha passa ao passo a passo.
     */
    fun onAdd(size: WidgetSize) {
        val sheet = state.value.sheet ?: return
        if (!sheet.pinSupported || sheet.added != null) return
        val now = uptimeMillis()
        val last = lastRequestAt
        if (last != null && now - last < REPEAT_GUARD_MILLIS) return
        lastRequestAt = now
        if (!widgets.requestPin(size)) {
            state.update { it.copy(sheet = it.sheet?.copy(pinSupported = false)) }
            return
        }
        viewModelScope.launch { capturePinRequested(sheet.origin, size) }
    }

    /** A folha fechou (arrasto, toque fora, voltar ou "Fechar"). */
    fun onSheetDismiss() {
        state.update { it.copy(sheet = null) }
    }

    /**
     * A S-11 da visita [visitId] apareceu, com a meta e a sequência da conclusão ([goal]) e se é a primeira lição do
     * app ([firstLesson]). Se as regras deixam, esta S-11 mostra a sugestão, e ela fica marcada como mostrada.
     */
    fun onCompletionShown(
        visitId: String,
        goal: DailyGoalOutcome?,
        firstLesson: Boolean,
    ) {
        if (visitId.isEmpty() || state.value.suggestionVisit == visitId) return
        val shows =
            WidgetSuggestionRules.showsOnS11(
                goal = goal,
                firstLesson = firstLesson,
                hasWidget = state.value.hasWidget,
                shownBefore = suggestionShown,
                reminder = reminder.value,
                today = today(),
            )
        if (!shows) return
        suggestionShown = true
        state.update { it.copy(suggestionVisit = visitId) }
        viewModelScope.launch { suggestion.markShown() }
    }

    /** "Ver os tamanhos" na sugestão: o cartão sai da S-11 e a folha abre sobre ela. */
    fun onSuggestionOpen() {
        state.update { it.copy(suggestionVisit = null) }
        openSheet(WidgetOrigin.TODAY)
    }

    /** "Agora não" na sugestão: o cartão sai na hora e não volta. */
    fun onSuggestionLater() {
        state.update { it.copy(suggestionVisit = null) }
    }

    /** O sistema avisou que o widget de [size] entrou na tela: com a folha aberta, a confirmação. */
    private fun onPinned(size: WidgetSize) {
        state.update { it.copy(hasWidget = true, sheet = it.sheet?.copy(added = size)) }
        refresh()
    }

    /** Um evento que não sai (análise desligada no meio, falha do SDK) não muda a folha. */
    private suspend fun capturePinRequested(
        origin: WidgetOrigin,
        size: WidgetSize,
    ) {
        try {
            events.capture(
                WidgetEvents.WIDGET_PIN_REQUESTED,
                mapOf(WidgetEvents.PROP_ORIGIN to origin.event, WidgetEvents.PROP_SIZE to size.event),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // O evento se perde; o pedido do sistema já abriu.
        }
    }

    companion object {
        /** Dois toques dentro deste tempo abrem um pedido só (estados.md, seção 2.2). */
        const val REPEAT_GUARD_MILLIS: Long = 1_000L

        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    AddWidgetViewModel(
                        widgets = app.container.homeWidgets,
                        preview = { app.widget.currentState() },
                        suggestion = app.container.widgetSuggestionStore,
                        reminder = app.reminder.state,
                        today = app.reminder::today,
                        events = ConsentAwareWidgetEvents(app.container.consentRepository, app.analytics),
                        pinned = app.container.widgetPins.pinned,
                    )
                }
            }
    }
}
