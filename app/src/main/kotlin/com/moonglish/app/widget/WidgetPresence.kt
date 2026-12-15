package com.moonglish.app.widget

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.analytics.WidgetEvents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Os ids dos widgets do Moonglish que o app já viu na tela inicial. Fica só no aparelho, para saber qual widget é
 * novo (`widget_added`); nunca vai em evento, log ou rede.
 */
interface WidgetIdsStore {
    /** Os ids guardados: vazio quando nada foi guardado, nulo quando o arquivo não pôde ser lido. */
    suspend fun read(): Set<Int>?

    suspend fun write(ids: Set<Int>)
}

/** [WidgetIdsStore] no DataStore (`files/datastore/widget.preferences_pb`). */
class DataStoreWidgetIdsStore(
    private val dataStore: DataStore<Preferences>,
) : WidgetIdsStore {
    private val key = stringSetPreferencesKey(KEY_IDS)

    override suspend fun read(): Set<Int>? =
        try {
            dataStore.data
                .first()[key]
                .orEmpty()
                .mapNotNullTo(HashSet()) { it.toIntOrNull() }
        } catch (failure: IOException) {
            null
        }

    override suspend fun write(ids: Set<Int>) {
        try {
            dataStore.edit { it[key] = ids.mapTo(HashSet()) { id -> id.toString() } }
        } catch (failure: IOException) {
            // Fica como estava: no pior caso, um widget já visto conta de novo como adicionado.
        }
    }

    companion object {
        const val FILE_NAME = "widget"
        private const val KEY_IDS = "ids"
    }
}

/**
 * Os eventos do widget (S-41, R1.8), sem propriedades e só com o consentimento (quem decide é o [events]):
 * - `widget_added`: um id na tela que o app ainda não tinha visto ([onShown], a cada redesenho; o sistema pede o
 *   primeiro redesenho logo que o widget entra). O celular reiniciado ou o app atualizado redesenham os mesmos
 *   ids, que não contam de novo;
 * - `widget_removed`: um widget que o app conhecia saiu da tela ([onDeleted]);
 * - `widget_opened`: o toque no widget ou no botão abriu o app ([onOpened]).
 *
 * Sem a lista guardada (falha de leitura do [store]), nada sai e nada é gravado: contar tudo como novo
 * repetiria `widget_added` de widgets já vistos. Um de cada vez ([lock]): o redesenho e a remoção podem chegar
 * juntos.
 */
class WidgetPresence(
    private val store: WidgetIdsStore,
    private val events: WidgetEventSink,
) {
    private val lock = Mutex()

    /** Os widgets na tela agora ([ids]): os que o app ainda não tinha visto contam como adicionados. */
    suspend fun onShown(ids: IntArray) {
        val added =
            lock.withLock {
                val known = store.read() ?: return
                val shown = ids.toSet()
                if (shown != known) store.write(shown)
                shown - known
            }
        added.forEach { capture(WidgetEvents.WIDGET_ADDED) }
    }

    /**
     * O aviso de que os widgets [ids] saíram da tela inicial, com os que o sistema ainda mostra ([onScreen]).
     * Conta só os que o app conhecia e já não estão na tela: o provedor é exportado, e um aviso forjado com ids
     * quaisquer (ou com um widget que segue na tela) não vira `widget_removed`.
     */
    suspend fun onDeleted(
        ids: IntArray,
        onScreen: IntArray,
    ) {
        val removed =
            lock.withLock {
                val known = store.read() ?: return
                val gone = known.intersect(ids.toSet()) - onScreen.toSet()
                if (gone.isNotEmpty()) store.write(known - gone)
                gone
            }
        removed.forEach { capture(WidgetEvents.WIDGET_REMOVED) }
    }

    /**
     * O sistema restaurou os widgets de um backup com ids novos ([newIds] no lugar de [oldIds]): são os mesmos
     * widgets, sem evento.
     */
    suspend fun onRestored(
        oldIds: IntArray,
        newIds: IntArray,
    ) {
        lock.withLock {
            val known = store.read() ?: return
            val restored = known - oldIds.toSet() + newIds.toSet()
            if (restored != known) store.write(restored)
        }
    }

    suspend fun onOpened() {
        capture(WidgetEvents.WIDGET_OPENED)
    }

    /** Um evento que não sai (análise desligada no meio, falha do SDK) não para o widget. */
    private suspend fun capture(event: String) {
        try {
            events.capture(event)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // O evento se perde; o widget segue.
        }
    }
}
