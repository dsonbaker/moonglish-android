package com.moonglish.app.data.onboarding

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * O que o aparelho sabe da primeira abertura, da última resposta do servidor: se foi concluída e o nível do
 * aluno. Serve para abrir sem rede: concluída vai para Hoje (que mostra o próprio "Sem internet"); com nível e
 * por concluir, a S-04 com esse nível (L2).
 */
data class StoredOnboarding(
    val completed: Boolean = false,
    val level: PlacementLevel? = null,
)

interface OnboardingStore {
    suspend fun read(): StoredOnboarding

    suspend fun write(onboarding: StoredOnboarding)
}

/**
 * Arquivo do DataStore (`files/datastore/onboarding.preferences_pb`), fora do backup como o resto de
 * `datastore/`. Arquivo ilegível ou falha de disco não travam a abertura: vale "não sei" e o app pergunta ao
 * servidor.
 */
class DataStoreOnboardingStore(
    private val dataStore: DataStore<Preferences>,
) : OnboardingStore {
    override suspend fun read(): StoredOnboarding {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        return StoredOnboarding(
            completed = prefs[COMPLETED] ?: false,
            level = PlacementLevel.fromApi(prefs[LEVEL]),
        )
    }

    override suspend fun write(onboarding: StoredOnboarding) {
        try {
            dataStore.edit { prefs ->
                prefs[COMPLETED] = onboarding.completed
                val level = onboarding.level
                if (level == null) prefs.remove(LEVEL) else prefs[LEVEL] = level.name
            }
        } catch (failure: IOException) {
            // Fica sem guardar: a próxima abertura pergunta ao servidor.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "onboarding"

        private val COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val LEVEL = stringPreferencesKey("cefr_level")
    }
}
