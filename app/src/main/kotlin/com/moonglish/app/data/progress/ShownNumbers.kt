package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * O último número que uma tela mostrou, como está no aparelho: [loaded] falso enquanto a leitura do que estava
 * guardado não terminou (a tela espera antes de decidir se anima, 06e); [value] nulo se a tela nunca mostrou um.
 */
data class LastShown(
    val loaded: Boolean,
    val value: Int?,
) {
    companion object {
        /** A leitura ainda não terminou. */
        val READING = LastShown(loaded = false, value = null)

        /** Lido, e a tela nunca mostrou um número (prévias e testes): sem animação. */
        val NONE = LastShown(loaded = true, value = null)
    }
}

/**
 * O último número que cada tela mostrou (identidade nova, 06b, decisão do PM): a Sequência (S-16) e o
 * Progresso (S-07) só animam quando o número subiu desde a última vez que a pessoa o viu ali. Fica só no
 * aparelho; nada vai para a API, evento ou log. O ViewModel lê por [lastShown] e a tela só decide se anima
 * depois da leitura (06e).
 */
interface ShownNumbers {
    /** O último número mostrado em [key] agora, na memória, ou nulo se a tela nunca mostrou um. */
    fun last(key: String): Int?

    /** O de [key] agora, com a leitura do aparelho terminada ou não (o valor inicial de [lastShown]). */
    fun lastShownNow(key: String): LastShown

    /** O de [key], de novo a cada mudança: [LastShown.READING] até a leitura do aparelho terminar. */
    fun lastShown(key: String): Flow<LastShown>

    /** [value] acabou de aparecer em [key]. */
    fun markShown(
        key: String,
        value: Int,
    )

    companion object {
        /** Só na memória (prévias e testes): começa sem nada mostrado, já lido. */
        fun inMemory(): ShownNumbers = StoredShownNumbers(dataStore = null, scope = null)

        /** A Sequência (S-16): os dias da sequência. */
        const val STREAK_SHEET = "streak_sheet"

        /** O bloco da sequência no Progresso (S-07). */
        const val PROGRESS_STREAK = "progress_streak"
    }
}

/**
 * [ShownNumbers] na memória do processo, lido do [dataStore] (`files/datastore/shown_numbers.preferences_pb`)
 * quando o app abre e gravado a cada número novo, em [scope]. Sem [dataStore], só na memória e já lido. Um número
 * marcado antes de a leitura terminar vale mais que o guardado. Se a leitura falhar, conta como lida, sem nada
 * guardado: a tela não fica esperando.
 */
class StoredShownNumbers(
    private val dataStore: DataStore<Preferences>?,
    private val scope: CoroutineScope?,
) : ShownNumbers {
    /** Os números e se a leitura do aparelho terminou. */
    private data class Numbers(
        val loaded: Boolean,
        val values: Map<String, Int>,
    )

    private val lock = Any()
    private val touched = HashSet<String>()
    private val writing = Mutex()
    private val numbers = MutableStateFlow(Numbers(loaded = dataStore == null || scope == null, values = emptyMap()))

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? =
        if (dataStore != null && scope != null) {
            scope.launch {
                var stored: Map<String, Int> = emptyMap()
                try {
                    val prefs =
                        dataStore.data
                            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                            .first()
                    stored =
                        prefs
                            .asMap()
                            .entries
                            .mapNotNull { (key, value) -> (value as? Int)?.let { key.name to it } }
                            .toMap()
                } finally {
                    // Lida mesmo com falha: o que foi marcado nesta abertura fica por cima do guardado.
                    synchronized(lock) {
                        val now = numbers.value
                        numbers.value = Numbers(loaded = true, values = stored.filterKeys { it !in touched } + now.values)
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

    override fun last(key: String): Int? = numbers.value.values[key]

    override fun lastShownNow(key: String): LastShown = numbers.value.shown(key)

    override fun lastShown(key: String): Flow<LastShown> = numbers.map { it.shown(key) }.distinctUntilChanged()

    override fun markShown(
        key: String,
        value: Int,
    ) {
        synchronized(lock) {
            val now = numbers.value
            if (now.values[key] == value) return
            touched += key
            numbers.value = now.copy(values = now.values + (key to value))
        }
        if (dataStore == null || scope == null) return
        lastWrite =
            scope.launch {
                writing.withLock {
                    val latest = numbers.value.values[key] ?: return@withLock
                    try {
                        dataStore.edit { it[intPreferencesKey(key)] = latest }
                    } catch (failure: IOException) {
                        // Fica na memória; a próxima vez grava de novo.
                    }
                }
            }
    }

    private fun Numbers.shown(key: String): LastShown = if (loaded) LastShown(loaded = true, value = values[key]) else LastShown.READING

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "shown_numbers"
    }
}
