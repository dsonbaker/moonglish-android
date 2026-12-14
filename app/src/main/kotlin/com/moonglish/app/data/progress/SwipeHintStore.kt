package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Onde fica quantas lições já foram concluídas no app, para a dica de deslizar na S-11 (identidade nova, 08b,
 * R4.4): só no aparelho, para a dica não voltar depois de fechar e abrir o app. Nada vai para a API, evento ou log.
 */
interface SwipeHintStore {
    /** Quantas lições foram concluídas (até o limite da dica), ou nulo se nada foi guardado ainda. */
    suspend fun read(): Int?

    suspend fun write(completed: Int)
}

/** A contagem da dica num arquivo do DataStore (`files/datastore/swipe_hint.preferences_pb`). */
class DataStoreSwipeHintStore(
    private val dataStore: DataStore<Preferences>,
) : SwipeHintStore {
    override suspend fun read(): Int? {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        return prefs[COMPLETED]?.coerceAtLeast(0)
    }

    override suspend fun write(completed: Int) {
        try {
            dataStore.edit { it[COMPLETED] = completed }
        } catch (failure: IOException) {
            // Fica na memória; a próxima conclusão grava de novo.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "swipe_hint"

        private val COMPLETED = intPreferencesKey("swipe_hint_lessons_completed")
    }
}
