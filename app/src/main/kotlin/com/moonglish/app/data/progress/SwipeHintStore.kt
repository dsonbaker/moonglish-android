package com.moonglish.app.data.progress

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Onde fica quantas vezes a dica de deslizar já apareceu na S-11 (identidade nova, 08b e 08e, R4.4): só no aparelho,
 * para a dica não voltar depois de fechar e abrir o app. Nada vai para a API, evento ou log.
 */
interface SwipeHintStore {
    /** Quantas vezes a dica apareceu (até o limite dela), ou nulo se nada foi guardado ainda. */
    suspend fun read(): Int?

    suspend fun write(shown: Int)
}

/**
 * A contagem da dica num arquivo do DataStore (`files/datastore/swipe_hint.preferences_pb`).
 *
 * Até a 08e a chave era outra e contava cada Lição concluída, mostrada a dica ou não ([LegacyCountMigration]). Aquele
 * número não diz quantas vezes a dica apareceu (com meta de 1 lição por dia, nenhuma), então não vira a contagem nova:
 * a migração apaga a chave antiga e a contagem das dicas mostradas começa do zero.
 */
class DataStoreSwipeHintStore(
    private val dataStore: DataStore<Preferences>,
) : SwipeHintStore {
    override suspend fun read(): Int? {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        return prefs[SHOWN]?.coerceAtLeast(0)
    }

    override suspend fun write(shown: Int) {
        try {
            dataStore.edit { it[SHOWN] = shown }
        } catch (failure: IOException) {
            // Fica na memória; a próxima dica mostrada grava de novo.
        }
    }

    /**
     * Apaga a contagem de antes da 08e (lições concluídas, não dicas mostradas) na primeira leitura do arquivo.
     * Quem tinha a chave antiga começa a contagem nova do zero.
     */
    object LegacyCountMigration : DataMigration<Preferences> {
        override suspend fun shouldMigrate(currentData: Preferences): Boolean = LEGACY_COMPLETED in currentData

        override suspend fun migrate(currentData: Preferences): Preferences =
            currentData.toMutablePreferences().apply { remove(LEGACY_COMPLETED) }.toPreferences()

        override suspend fun cleanUp() = Unit
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "swipe_hint"

        /** As migrações do arquivo, para quem cria o DataStore. */
        val migrations: List<DataMigration<Preferences>> = listOf(LegacyCountMigration)

        private val SHOWN = intPreferencesKey("swipe_hint_shown")

        /** A chave de antes da 08e: quantas lições tinham sido concluídas no app. */
        internal val LEGACY_COMPLETED = intPreferencesKey("swipe_hint_lessons_completed")
    }
}
