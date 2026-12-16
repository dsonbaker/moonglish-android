package com.moonglish.app.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * As 6 fases da lua do avatar da Conta (componentes-cartao-e-abas, P2, P3 e P6), na ordem do ciclo, como no
 * calendário. [stored] é o que fica no aparelho; o nome de cada fase e o desenho são da tela.
 */
enum class AvatarPhase(
    val stored: String,
) {
    NOVA("nova"),
    CRESCENTE("crescente"),
    QUARTO_CRESCENTE("quarto_crescente"),
    GIBOSA("gibosa"),
    CHEIA("cheia"),
    MINGUANTE("minguante"),
    ;

    companion object {
        /** O avatar de quem nunca escolheu: Lua cheia (P6). */
        val DEFAULT: AvatarPhase = CHEIA

        /** A fase guardada; sem nada guardado, ou com um valor que o app não conhece, o padrão. */
        fun fromStored(value: String?): AvatarPhase = entries.firstOrNull { it.stored == value } ?: DEFAULT
    }
}

/**
 * Onde fica o avatar escolhido na Conta: só no aparelho (P2). Não vai para o servidor, para a análise de uso nem
 * para log, e sai na exclusão da conta com os outros DataStores (S-27).
 */
interface AvatarStore {
    /** A fase escolhida, ou [AvatarPhase.DEFAULT] enquanto nada foi escolhido. */
    val phase: Flow<AvatarPhase>

    /** Guarda a escolha. Lança [IOException] se não gravar. */
    suspend fun select(phase: AvatarPhase)

    companion object {
        /** Só na memória: prévias e testes de tela que não tratam do aparelho. */
        fun inMemory(initial: AvatarPhase = AvatarPhase.DEFAULT): AvatarStore =
            object : AvatarStore {
                private val state = MutableStateFlow(initial)
                override val phase: Flow<AvatarPhase> = state

                override suspend fun select(phase: AvatarPhase) {
                    state.value = phase
                }
            }
    }
}

/** O avatar num arquivo do DataStore próprio (`files/datastore/avatar.preferences_pb`), uma chave com a fase. */
class DataStoreAvatarStore(
    private val dataStore: DataStore<Preferences>,
) : AvatarStore {
    override val phase: Flow<AvatarPhase> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs -> AvatarPhase.fromStored(prefs[PHASE]) }
            .distinctUntilChanged()

    override suspend fun select(phase: AvatarPhase) {
        dataStore.edit { it[PHASE] = phase.stored }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "avatar"

        private val PHASE = stringPreferencesKey("avatar_phase")
    }
}
