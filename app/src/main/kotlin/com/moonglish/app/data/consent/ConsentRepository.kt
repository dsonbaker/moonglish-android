package com.moonglish.app.data.consent

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** `analytics_consent` (estados.md, seção 18.2). */
enum class AnalyticsConsent(
    val stored: String,
) {
    UNSET("unset"),
    GRANTED("granted"),
    DENIED("denied"),
    ;

    companion object {
        fun fromStored(value: String?): AnalyticsConsent = entries.firstOrNull { it.stored == value } ?: UNSET
    }
}

/** Escolha de análise de uso guardada no aparelho, sem chamada à API. */
data class ConsentPreferences(
    val consent: AnalyticsConsent = AnalyticsConsent.UNSET,
    /** `analytics_consent_dismissals`: vezes que a S-40 fechou sem escolha (0, 1 ou 2). */
    val dismissals: Int = 0,
) {
    /** O envio ao PostHog liga só com "Aceitar" ou com o interruptor ligado. */
    val analyticsEnabled: Boolean get() = consent == AnalyticsConsent.GRANTED

    /** A S-40 aparece sem resposta e com menos de 2 fechamentos sem escolha (Q2). */
    val shouldAsk: Boolean get() = consent == AnalyticsConsent.UNSET && dismissals < MAX_DISMISSALS

    companion object {
        const val MAX_DISMISSALS = 2
    }
}

interface ConsentRepository {
    val preferences: Flow<ConsentPreferences>

    /** "Aceitar", "Agora não" ou o interruptor da Conta. Lança [IOException] se não gravar. */
    suspend fun setConsent(consent: AnalyticsConsent)

    /** Fechar a S-40 sem escolher (arrastar, tocar fora, voltar). Lança [IOException] se não gravar. */
    suspend fun recordDismissal()
}

class DataStoreConsentRepository(
    private val dataStore: DataStore<Preferences>,
) : ConsentRepository {
    override val preferences: Flow<ConsentPreferences> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs ->
                ConsentPreferences(
                    consent = AnalyticsConsent.fromStored(prefs[CONSENT]),
                    dismissals = prefs[DISMISSALS] ?: 0,
                )
            }.distinctUntilChanged()

    override suspend fun setConsent(consent: AnalyticsConsent) {
        dataStore.edit { it[CONSENT] = consent.stored }
    }

    override suspend fun recordDismissal() {
        dataStore.edit { prefs ->
            val current = prefs[DISMISSALS] ?: 0
            prefs[DISMISSALS] = (current + 1).coerceAtMost(ConsentPreferences.MAX_DISMISSALS)
        }
    }

    companion object {
        /** Nome do arquivo do DataStore (`files/datastore/analytics_consent.preferences_pb`). */
        const val FILE_NAME = "analytics_consent"

        private val CONSENT = stringPreferencesKey("analytics_consent")
        private val DISMISSALS = intPreferencesKey("analytics_consent_dismissals")
    }
}
