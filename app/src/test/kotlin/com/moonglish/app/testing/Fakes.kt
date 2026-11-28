package com.moonglish.app.testing

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.learner.LearnerSessionStore
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.network.AnonymousLearnerRequest
import com.moonglish.app.data.network.AnonymousLearnerSessionDto
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.MoonglishApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** Resposta HTTP de erro como o Retrofit lança. */
fun httpError(status: Int): HttpException = HttpException(Response.error<Any>(status, "".toResponseBody()))

/** API falsa: registra as chamadas e responde o que o teste mandar. */
class FakeMoonglishApi : MoonglishApi {
    val anonymousRequests = mutableListOf<AnonymousLearnerRequest>()
    val authorizations = mutableListOf<String>()

    var learnerId = "0197c9e0-7a00-7000-8000-000000000001"
    var expiresAt = "2026-12-28T12:00:00Z"
    var anonymousError: Exception? = null

    /** Respostas de `listLessons`, uma por chamada; a última se repete. */
    val lessonResponses = mutableListOf<() -> LessonListDto>({ LessonListDto(emptyList()) })

    override suspend fun createAnonymousLearner(request: AnonymousLearnerRequest): AnonymousLearnerSessionDto {
        anonymousRequests += request
        anonymousError?.let { throw it }
        return AnonymousLearnerSessionDto(
            learnerId = learnerId,
            accessToken = "token-${anonymousRequests.size}",
            tokenType = "Bearer",
            expiresAt = expiresAt,
        )
    }

    override suspend fun listLessons(authorization: String): LessonListDto {
        authorizations += authorization
        val index = (authorizations.size - 1).coerceAtMost(lessonResponses.lastIndex)
        return lessonResponses[index]()
    }
}

/** Armazenamento em memória que sobrevive entre instâncias do repositório (como "reabrir o app"). */
class InMemoryLearnerSessionStore(
    var stored: StoredLearner = StoredLearner(installationId = null, session = null),
) : LearnerSessionStore {
    override suspend fun read(): StoredLearner = stored

    override suspend fun saveInstallationId(installationId: String) {
        stored = stored.copy(installationId = installationId)
    }

    override suspend fun saveSession(session: LearnerSession) {
        stored = stored.copy(session = session)
    }
}

class FakeConnectivityMonitor(
    online: Boolean = true,
) : ConnectivityMonitor {
    private val state = MutableStateFlow(online)

    override fun isOnline(): Boolean = state.value

    override val online: Flow<Boolean> = state

    fun setOnline(online: Boolean) {
        state.value = online
    }
}

/** Repositório de lições falso; com [gate], a chamada espera o teste liberar. */
class FakeLessonsRepository(
    var result: ApiResult<List<LessonSummary>> = ApiResult.Success(emptyList()),
) : LessonsRepository {
    var calls = 0
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun lessons(): ApiResult<List<LessonSummary>> {
        calls++
        gate?.await()
        return result
    }
}

class FakeConsentRepository(
    initial: ConsentPreferences = ConsentPreferences(),
) : ConsentRepository {
    private val state = MutableStateFlow(initial)
    var failWrites = false

    val current: ConsentPreferences get() = state.value

    override val preferences: Flow<ConsentPreferences> = state

    override suspend fun setConsent(consent: AnalyticsConsent) {
        if (failWrites) throw IOException("disco cheio")
        state.value = state.value.copy(consent = consent)
    }

    override suspend fun recordDismissal() {
        if (failWrites) throw IOException("disco cheio")
        state.value = state.value.copy(dismissals = (state.value.dismissals + 1).coerceAtMost(2))
    }
}

/** As 4 lições do exemplo `lista-com-proxima` do contrato: 2 concluídas, a 3ª é a próxima. */
fun contractLessons(statuses: List<LessonStatus> = CONTRACT_STATUSES): List<LessonSummary> =
    CONTRACT_WORKS.mapIndexed { index, (work, level, form) ->
        LessonSummary(
            id = "0197c9e0-1a00-7000-8000-00000000000${index + 1}",
            position = index + 1,
            title = "Lição ${index + 1}",
            workTitle = work,
            cefrLevel = level,
            focusReduction = FocusReduction(id = "r${index + 1}", form = form, fullForm = "forma completa"),
            status = statuses[index],
        )
    }

private val CONTRACT_STATUSES =
    listOf(LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.NEXT, LessonStatus.AVAILABLE)

private val CONTRACT_WORKS =
    listOf(
        Triple("Curta de exemplo 1", "A2", "wanna"),
        Triple("Curta de exemplo 2", "A2", "gotta"),
        Triple("Curta de exemplo 3", "A2", "gonna"),
        Triple("Curta de exemplo 4", "B1", "lemme"),
    )
