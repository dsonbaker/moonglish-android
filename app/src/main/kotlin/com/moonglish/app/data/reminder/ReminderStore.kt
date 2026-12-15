package com.moonglish.app.data.reminder

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

/** Onde o lembrete fica guardado entre aberturas do app. */
interface ReminderStore {
    suspend fun read(): ReminderState

    suspend fun write(state: ReminderState)
}

/**
 * O lembrete num arquivo do DataStore (`files/datastore/daily_reminder.preferences_pb`), fora do backup e
 * da transferência entre aparelhos como o resto de `datastore/`: o horário fica só neste celular (spec,
 * seção 8). Arquivo ilegível ou falha de disco não travam o app: vale o lembrete desligado e a próxima
 * gravação tenta de novo.
 */
class DataStoreReminderStore(
    private val dataStore: DataStore<Preferences>,
) : ReminderStore {
    private val json = FORMAT

    private val key = stringPreferencesKey(PREFERENCE_NAME)

    override suspend fun read(): ReminderState {
        val stored =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()[key] ?: return ReminderState()
        return try {
            json.decodeFromString(ReminderState.serializer(), stored)
        } catch (invalid: SerializationException) {
            ReminderState()
        } catch (invalid: IllegalArgumentException) {
            ReminderState()
        }
    }

    override suspend fun write(state: ReminderState) {
        try {
            dataStore.edit { it[key] = json.encodeToString(ReminderState.serializer(), state) }
        } catch (failure: IOException) {
            // Fica em memória; a próxima mudança grava o estado inteiro de novo.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "daily_reminder"

        /**
         * O formato do arquivo, só do lembrete: não é o `Json` da rede, que segue o contrato da API e pode mudar
         * por outro motivo.
         *
         * - `ignoreUnknownKeys`: o arquivo de quem atualizou guarda campos que saíram do [ReminderState] (o
         *   `nextVariation` de antes da 03a). Sem isso, a leitura falha e vale o lembrete desligado, sem aviso
         *   nenhum ao aluno, que perde o horário escolhido.
         * - `explicitNulls = false`: os nulos ficam fora do arquivo, como já eram gravados.
         */
        internal val FORMAT: Json =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        private const val PREFERENCE_NAME = "daily_reminder"
    }
}
