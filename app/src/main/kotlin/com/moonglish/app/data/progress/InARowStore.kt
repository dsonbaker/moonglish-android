package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/** As seguidas do dia como ficam guardadas: a data local em ISO 8601 ([date]) e a contagem ([count]). */
data class StoredInARow(
    val date: String,
    val count: Int,
)

/**
 * Onde as seguidas do dia ficam guardadas (identidade nova, 05f): só no aparelho, para durar entre fechar
 * e abrir o app no mesmo dia. Nada vai para a API, evento ou log.
 */
interface InARowStore {
    suspend fun read(): StoredInARow?

    suspend fun write(value: StoredInARow)
}

/** As seguidas do dia num arquivo do DataStore (`files/datastore/daily_in_a_row.preferences_pb`). */
class DataStoreInARowStore(
    private val dataStore: DataStore<Preferences>,
) : InARowStore {
    override suspend fun read(): StoredInARow? {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        val date = prefs[DATE] ?: return null
        return StoredInARow(date = date, count = (prefs[COUNT] ?: 0).coerceAtLeast(0))
    }

    override suspend fun write(value: StoredInARow) {
        try {
            dataStore.edit {
                it[DATE] = value.date
                it[COUNT] = value.count
            }
        } catch (failure: IOException) {
            // Fica na memória; a próxima resposta grava de novo.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "daily_in_a_row"

        private val DATE = stringPreferencesKey("in_a_row_date")
        private val COUNT = intPreferencesKey("in_a_row_count")
    }
}
