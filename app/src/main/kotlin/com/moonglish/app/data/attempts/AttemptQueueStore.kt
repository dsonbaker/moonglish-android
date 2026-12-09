package com.moonglish.app.data.attempts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.data.sync.DataStoreOutboxStore
import com.moonglish.app.data.sync.OutboxStore
import kotlinx.serialization.json.Json

/** As Tentativas que o servidor ainda não confirmou, guardadas no aparelho (Q6), na ordem em que foram respondidas. */
interface AttemptQueueStore : OutboxStore<PendingAttempt>

/**
 * A fila num arquivo do DataStore (`files/datastore/attempt_queue.preferences_pb`), que sobrevive ao app
 * fechado e fica fora do backup e da transferência entre aparelhos, como o resto de `datastore/`
 * (`backup_rules.xml`).
 */
class DataStoreAttemptQueueStore(
    dataStore: DataStore<Preferences>,
    json: Json,
) : DataStoreOutboxStore<PendingAttempt>(dataStore, json, PendingAttempt.serializer(), PREFERENCE_NAME),
    AttemptQueueStore {
    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "attempt_queue"

        private const val PREFERENCE_NAME = "pending_attempts"
    }
}
