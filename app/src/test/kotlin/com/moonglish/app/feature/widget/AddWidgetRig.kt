package com.moonglish.app.feature.widget

import com.moonglish.app.analytics.WidgetPinEventSink
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.widget.HomeWidgets
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import com.moonglish.app.widget.WidgetSuggestionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/** O sistema falso dos widgets: a launcher aceita ou não o pedido e guarda cada pedido que saiu. */
class FakeHomeWidgets(
    var supported: Boolean = true,
    var onScreen: Boolean = false,
    /** O sistema abre o pedido; falso: ele recusa (o app sai da frente no meio do toque, por exemplo). */
    var opens: Boolean = true,
) : HomeWidgets {
    val requests = mutableListOf<WidgetSize>()

    override fun pinSupported(): Boolean = supported

    override fun hasWidget(): Boolean = onScreen

    override fun requestPin(size: WidgetSize): Boolean {
        requests += size
        return opens
    }
}

/** A marca da sugestão na memória; com [unreadable], a leitura falha como a do arquivo. */
class MemoryWidgetSuggestionStore(
    var stored: Boolean = false,
    var unreadable: Boolean = false,
) : WidgetSuggestionStore {
    var writes = 0

    override suspend fun shown(): Boolean? = stored.takeUnless { unreadable }

    override suspend fun markShown() {
        writes++
        stored = true
    }
}

/**
 * O [AddWidgetViewModel] com tudo falso: sistema, marca, lembrete, relógio, eventos e os avisos de widget que entrou.
 * [system] troca o sistema falso pelo de verdade (o `AppWidgetManager` do Robolectric).
 */
class AddWidgetRig(
    val widgets: FakeHomeWidgets = FakeHomeWidgets(),
    system: HomeWidgets = widgets,
    val store: MemoryWidgetSuggestionStore = MemoryWidgetSuggestionStore(),
    var preview: WidgetState = WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5),
    val reminder: MutableStateFlow<ReminderState> = MutableStateFlow(ReminderState()),
    var today: LocalDate = LocalDate.parse("2026-12-16"),
    val pinned: MutableSharedFlow<WidgetSize> = MutableSharedFlow(extraBufferCapacity = 4),
    pinnedFlow: Flow<WidgetSize> = pinned,
    events: WidgetPinEventSink? = null,
) {
    val captured = mutableListOf<Pair<String, Map<String, String>>>()
    var uptime = 10_000L

    val viewModel =
        AddWidgetViewModel(
            widgets = system,
            preview = { preview },
            suggestion = store,
            reminder = reminder,
            today = { today },
            events = events ?: WidgetPinEventSink { event, properties -> captured += event to properties },
            pinned = pinnedFlow,
            ioDispatcher = Dispatchers.Unconfined,
            uptimeMillis = { uptime },
        )
}
