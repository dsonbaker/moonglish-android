package com.moonglish.app.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.flow.update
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
    /** A fase escolhida, ou [AvatarPhase.DEFAULT] enquanto nada foi escolhido. Não termina num erro de leitura. */
    val phase: Flow<AvatarPhase>

    /** Guarda a escolha. Lança [IOException] se não gravar. */
    suspend fun select(phase: AvatarPhase)
}

/**
 * O avatar num arquivo do DataStore próprio (`files/datastore/avatar.preferences_pb`), uma chave com a fase. O
 * DataStore é criado com [CORRUPTION_HANDLER]: um arquivo corrompido vira um arquivo vazio (Lua cheia) e a troca
 * seguinte grava.
 *
 * Uma falha de leitura tenta de novo [READ_RETRIES] vezes; se continuar, o topo mostra o padrão e a leitura volta
 * na próxima troca ([select]), sem encerrar o fluxo de quem lê (o `combine` da Conta).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreAvatarStore(
    private val dataStore: DataStore<Preferences>,
) : AvatarStore {
    /** Conta as trocas: cada uma lê o arquivo de novo, mesmo depois de uma leitura que falhou. */
    private val choices = MutableStateFlow(0)

    override val phase: Flow<AvatarPhase> =
        choices
            .flatMapLatest {
                dataStore.data
                    .map { prefs -> AvatarPhase.fromStored(prefs[PHASE]) }
                    .retry(READ_RETRIES) { error -> error is IOException }
                    .catch { error -> if (error is IOException) emit(AvatarPhase.DEFAULT) else throw error }
            }.distinctUntilChanged()

    override suspend fun select(phase: AvatarPhase) {
        try {
            dataStore.edit { it[PHASE] = phase.stored }
        } finally {
            choices.update { it + 1 }
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "avatar"

        /** Arquivo corrompido: começa vazio (Lua cheia) em vez de falhar toda leitura e toda troca. */
        val CORRUPTION_HANDLER: ReplaceFileCorruptionHandler<Preferences> = ReplaceFileCorruptionHandler { emptyPreferences() }

        /** Novas tentativas depois de uma falha de leitura, antes de mostrar o padrão. */
        const val READ_RETRIES = 2L

        private val PHASE = stringPreferencesKey("avatar_phase")
    }
}
