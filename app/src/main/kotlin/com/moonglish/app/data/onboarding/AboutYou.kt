package com.moonglish.app.data.onboarding

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalTime

/** Objetivo de aprendizagem (`LearningGoal`), uma opção da pergunta 1 da S-44, na ordem da tela e do contrato. */
enum class LearningGoal(
    val apiValue: String,
) {
    SERIES_MOVIES("series_movies"),
    WORK("work"),
    TRAVEL("travel"),
    CONVERSATION("conversation"),
    OTHER("other"),
    ;

    companion object {
        fun fromApi(value: String?): LearningGoal? = entries.firstOrNull { it.apiValue == value }

        /** Os objetivos que o app conhece, na ordem do contrato; lista nula ou sem nenhum conhecido vale "sem resposta". */
        fun fromApi(values: List<String>?): Set<LearningGoal>? = values?.mapNotNull(::fromApi)?.toSortedSet()?.takeIf { it.isNotEmpty() }
    }
}

/** Período de treino (`PracticePeriod`), a pergunta 2 da S-44, escolha única. */
enum class PracticePeriod(
    val apiValue: String,
    /** O horário que a S-21 sugere para o lembrete (spec H5); `null` em "varia": o horário padrão de hoje. */
    val suggestedReminderTime: LocalTime?,
) {
    MORNING("morning", LocalTime.of(8, 0)),
    AFTERNOON("afternoon", LocalTime.of(13, 0)),
    EVENING("evening", LocalTime.of(20, 0)),
    VARIES("varies", null),
    ;

    companion object {
        fun fromApi(value: String?): PracticePeriod? = entries.firstOrNull { it.apiValue == value }
    }
}

/** As respostas da S-44. `null` é a pergunta pulada; [goals] nunca é vazio (sem marca, o "Continuar" não anda). */
data class AboutYouAnswers(
    val goals: Set<LearningGoal>? = null,
    val period: PracticePeriod? = null,
) {
    init {
        require(goals == null || goals.isNotEmpty()) { "objetivos sem marca são a pergunta pulada (null)" }
    }

    /** As duas perguntas puladas: nada para gravar no servidor. */
    val isEmpty: Boolean get() = goals == null && period == null

    /** O corpo do `PATCH /v1/progress/settings`: só o que foi respondido, na ordem do contrato. */
    fun toRequest(): ProgressSettingsRequestDto =
        ProgressSettingsRequestDto.aboutYou(
            learningGoals = goals?.sorted()?.map { it.apiValue },
            practicePeriod = period?.apiValue,
        )

    override fun toString(): String = "AboutYouAnswers(goals=${goals?.size}, period=${if (period == null) "null" else "<oculto>"})"
}

/** O que o aparelho guarda da S-44: as respostas e se o servidor ainda não as confirmou ([pending]). */
data class StoredAboutYou(
    val answers: AboutYouAnswers,
    val pending: Boolean,
)

interface AboutYouStore {
    /** `null` quando a S-44 ainda não terminou neste aparelho. */
    suspend fun read(): StoredAboutYou?

    suspend fun write(aboutYou: StoredAboutYou)
}

/**
 * No mesmo arquivo da primeira abertura (`onboarding.preferences_pb`), em chaves próprias: sai com ele na exclusão
 * da conta (spec H5) e fica fora do backup. As respostas são categorias fixas, sem texto livre. O período fica
 * guardado também para a S-21 sugerir o horário do lembrete sem rede. Falha de disco não trava nada: a tela segue
 * para o teste.
 */
class DataStoreAboutYouStore(
    private val dataStore: DataStore<Preferences>,
) : AboutYouStore {
    override suspend fun read(): StoredAboutYou? {
        val prefs =
            try {
                dataStore.data.first()
            } catch (failure: IOException) {
                return null
            }
        val pending = prefs[PENDING] ?: return null
        val goals =
            prefs[GOALS]
                ?.split(SEPARATOR)
                ?.mapNotNull(LearningGoal::fromApi)
                ?.toSortedSet()
                ?.takeIf { it.isNotEmpty() }
        return StoredAboutYou(AboutYouAnswers(goals = goals, period = PracticePeriod.fromApi(prefs[PERIOD])), pending = pending)
    }

    override suspend fun write(aboutYou: StoredAboutYou) {
        try {
            dataStore.edit { prefs ->
                prefs[PENDING] = aboutYou.pending
                val goals = aboutYou.answers.goals
                if (goals == null) prefs.remove(GOALS) else prefs[GOALS] = goals.sorted().joinToString(SEPARATOR) { it.apiValue }
                val period = aboutYou.answers.period
                if (period == null) prefs.remove(PERIOD) else prefs[PERIOD] = period.apiValue
            }
        } catch (failure: IOException) {
            // Fica sem guardar: a S-44 volta numa próxima abertura e nada é reenviado.
        }
    }

    private companion object {
        const val SEPARATOR = ","
        val PENDING = booleanPreferencesKey("about_you_pending")
        val GOALS = stringPreferencesKey("about_you_learning_goals")
        val PERIOD = stringPreferencesKey("about_you_practice_period")
    }
}

/** O envio das respostas da S-44, já convertido em [ApiResult]. */
fun interface AboutYouRemote {
    suspend fun send(request: ProgressSettingsRequestDto): ApiResult<ProgressDto>
}

/** `PATCH /v1/progress/settings` com o token do aluno anônimo (renovado uma vez num 401, como as outras). */
class NetworkAboutYouRemote(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : AboutYouRemote {
    override suspend fun send(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.updateProgressSettings(authorization, request) } }
}

/**
 * As respostas da S-44 (onboarding H5, spec seções 6 e 7): guardadas no aparelho e enviadas por
 * `PATCH /v1/progress/settings`, só com o que foi respondido (pergunta pulada sai do corpo).
 *
 * - [submit] guarda e envia no [scope] do processo, sem esperar: o teste de nível abre na hora, e fechar a tela logo
 *   depois não cancela a gravação nem o envio.
 * - Sem rede ou com falha que pode passar depois (rede, 5xx, 401, 408, 409, 429), as respostas ficam pendentes e saem de
 *   novo quando a rede volta ([keepSending]), também numa próxima abertura. O pedido é idempotente: repetir dá o
 *   mesmo resultado. Um 4xx de contrato (422) não passaria nunca: a pendência sai, e o aparelho fica com a resposta.
 * - A S-44 aparece uma vez por aparelho: depois que [submit] grava, [finished] fica verdadeiro.
 */
class AboutYouRepository(
    private val remote: AboutYouRemote,
    private val store: AboutYouStore,
    private val isOnline: () -> Boolean,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()

    /** A S-44 já terminou neste aparelho (respondida ou pulada). */
    suspend fun finished(): Boolean = store.read() != null

    /** As respostas guardadas, ou `null` se a S-44 ainda não terminou neste aparelho. */
    suspend fun answers(): AboutYouAnswers? = store.read()?.answers

    /** Guarda as respostas e as envia no [scope] do processo, sem esperar: nada disso depende da tela. */
    fun submit(answers: AboutYouAnswers) {
        scope.launch {
            mutex.withLock { store.write(StoredAboutYou(answers, pending = !answers.isEmpty)) }
            if (!answers.isEmpty) sendPending()
        }
    }

    /** Envia as respostas pendentes. `true` quando não sobra nada para enviar. */
    suspend fun sendPending(): Boolean =
        mutex.withLock {
            val stored = store.read() ?: return@withLock true
            if (!stored.pending) return@withLock true
            if (!isOnline()) return@withLock false
            when (val result = remote.send(stored.answers.toRequest())) {
                is ApiResult.Success -> {
                    store.write(stored.copy(pending = false))
                    true
                }
                is ApiResult.Failure ->
                    if (result.error.willNeverPass()) {
                        store.write(stored.copy(pending = false))
                        true
                    } else {
                        false
                    }
            }
        }

    /** A cada vez que a rede volta (e já na abertura, com rede), envia o que ficou pendente. */
    fun keepSending(online: Flow<Boolean>): Job = scope.launch { online.filter { it }.collect { sendPending() } }

    private fun ApiError.willNeverPass(): Boolean =
        this is ApiError.Http && status in CLIENT_ERRORS && status !in RETRYABLE || this == ApiError.InvalidResponse

    private companion object {
        val CLIENT_ERRORS = 400..499
        val RETRYABLE = setOf(401, 408, 409, 429)
    }
}
