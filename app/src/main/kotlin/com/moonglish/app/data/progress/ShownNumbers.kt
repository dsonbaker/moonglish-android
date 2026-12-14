package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * O último número que cada tela mostrou (identidade nova, 06b, decisão do PM): a Sequência (S-16) e o
 * Progresso (S-07) só animam quando o número subiu desde a última vez que a pessoa o viu ali. Fica só no
 * aparelho; nada vai para a API, evento ou log.
 */
interface ShownNumbers {
    /** O último número mostrado em [key], ou nulo se a tela nunca mostrou um. */
    fun last(key: String): Int?

    /** [value] acabou de aparecer em [key]. */
    fun markShown(
        key: String,
        value: Int,
    )

    companion object {
        /** Só na memória (prévias e testes): começa sem nada mostrado. */
        fun inMemory(): ShownNumbers = StoredShownNumbers(dataStore = null, scope = null)

        /** A Sequência (S-16): os dias da sequência. */
        const val STREAK_SHEET = "streak_sheet"

        /** O bloco da sequência no Progresso (S-07). */
        const val PROGRESS_STREAK = "progress_streak"
    }
}

/**
 * [ShownNumbers] na memória do processo, lido do [dataStore] (`files/datastore/shown_numbers.preferences_pb`)
 * quando o app abre e gravado a cada número novo, em [scope]. Sem [dataStore], só na memória.
 */
class StoredShownNumbers(
    private val dataStore: DataStore<Preferences>?,
    private val scope: CoroutineScope?,
) : ShownNumbers {
    private val lock = Any()
    private val values = HashMap<String, Int>()
    private val touched = HashSet<String>()
    private val writing = Mutex()

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? =
        if (dataStore != null && scope != null) {
            scope.launch {
                val prefs =
                    dataStore.data
                        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                        .first()
                synchronized(lock) {
                    prefs.asMap().forEach { (key, value) ->
                        if (key.name !in touched && value is Int) values[key.name] = value
                    }
                }
            }
        } else {
            null
        }

    /** A gravação mais recente (para os testes esperarem por ela). */
    @Volatile
    internal var lastWrite: Job? = null
        private set

    override fun last(key: String): Int? = synchronized(lock) { values[key] }

    override fun markShown(
        key: String,
        value: Int,
    ) {
        synchronized(lock) {
            if (values[key] == value) return
            values[key] = value
            touched += key
        }
        if (dataStore == null || scope == null) return
        lastWrite =
            scope.launch {
                writing.withLock {
                    val latest = synchronized(lock) { values[key] } ?: return@withLock
                    try {
                        dataStore.edit { it[intPreferencesKey(key)] = latest }
                    } catch (failure: IOException) {
                        // Fica na memória; a próxima vez grava de novo.
                    }
                }
            }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "shown_numbers"
    }
}
