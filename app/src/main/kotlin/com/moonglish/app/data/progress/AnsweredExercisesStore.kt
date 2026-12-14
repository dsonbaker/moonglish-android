package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Onde ficam os exercícios já respondidos no aparelho (identidade nova, 08b, R4.5): os ids que a API manda
 * (`Exercise.id`), do mais antigo ao mais novo. Só no aparelho, para durar entre fechar e abrir o app. Nada vai
 * para a API, evento ou log.
 */
interface AnsweredExercisesStore {
    /** Os ids guardados, do mais antigo ao mais novo, ou nulo se nada foi guardado ainda. */
    suspend fun read(): List<String>?

    suspend fun write(ids: List<String>)
}

/** Os exercícios respondidos num arquivo do DataStore (`files/datastore/answered_exercises.preferences_pb`). */
class DataStoreAnsweredExercisesStore(
    private val dataStore: DataStore<Preferences>,
) : AnsweredExercisesStore {
    override suspend fun read(): List<String>? {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        val joined = prefs[IDS] ?: return null
        return joined.split(SEPARATOR).filter { it.isNotEmpty() }
    }

    override suspend fun write(ids: List<String>) {
        try {
            // Uma chave só, na ordem: a lista guarda quem é o mais antigo quando passa do limite.
            dataStore.edit { it[IDS] = ids.joinToString(SEPARATOR) }
        } catch (failure: IOException) {
            // Fica na memória; a próxima resposta grava de novo.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "answered_exercises"

        /** Separa os ids na chave; um id com ele não é guardado ([isStorable]). */
        const val SEPARATOR = "\n"

        private val IDS = stringPreferencesKey("answered_exercise_ids")

        /** O id cabe na lista guardada: não é vazio nem traz o [SEPARATOR]. */
        fun isStorable(id: String): Boolean = id.isNotEmpty() && SEPARATOR !in id
    }
}
