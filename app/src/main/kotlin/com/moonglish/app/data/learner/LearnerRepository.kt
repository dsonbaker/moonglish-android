package com.moonglish.app.data.learner

import com.moonglish.app.data.network.AnonymousLearnerRequest
import com.moonglish.app.data.network.MoonglishApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Aluno anônimo (H1): sem login nem permissão. Na primeira chamada gera o `installation_id`
 * (UUID v4), guarda cifrado e pede o aluno em `POST /v1/learners/anonymous`. Depois, reusa o token
 * guardado até perto de vencer; vencido ou recusado (401), pede outro com o mesmo
 * `installation_id` e continua o mesmo aluno.
 *
 * As falhas de rede e HTTP sobem como exceção para quem chama converter com `apiCall`.
 */
class LearnerRepository(
    private val api: MoonglishApi,
    private val store: LearnerSessionStore,
    private val clock: Clock = Clock.systemUTC(),
    private val newInstallationId: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()

    /** Token válido para `Authorization: Bearer`. Com [forceRefresh], pede um novo à API. */
    suspend fun accessToken(forceRefresh: Boolean = false): String =
        mutex.withLock {
            val stored = store.read()
            val session = stored.session
            if (!forceRefresh && session != null && session.isUsableAt(clock.instant())) {
                return@withLock session.accessToken
            }
            val installationId =
                stored.installationId ?: newInstallationId().also { store.saveInstallationId(it) }
            val response = api.createAnonymousLearner(AnonymousLearnerRequest(installationId))
            val fresh =
                LearnerSession(
                    learnerId = response.learnerId,
                    accessToken = response.accessToken,
                    expiresAt = OffsetDateTime.parse(response.expiresAt).toInstant(),
                )
            store.saveSession(fresh)
            fresh.accessToken
        }

    /**
     * Roda [block] com o cabeçalho `Authorization`. Se a API responder 401, renova o token uma vez
     * (mesmo `installation_id`) e repete, como pede o contrato.
     */
    suspend fun <T> withAuthorization(block: suspend (authorization: String) -> T): T {
        val token = accessToken()
        return try {
            block(bearer(token))
        } catch (http: HttpException) {
            if (http.code() != HTTP_UNAUTHORIZED) throw http
            block(bearer(accessToken(forceRefresh = true)))
        }
    }

    private fun LearnerSession.isUsableAt(now: Instant): Boolean = expiresAt.minus(EXPIRY_MARGIN).isAfter(now)

    private fun bearer(token: String) = "Bearer $token"

    private companion object {
        const val HTTP_UNAUTHORIZED = 401

        /** Renova um pouco antes de vencer, para a chamada não sair com um token no limite. */
        val EXPIRY_MARGIN: Duration = Duration.ofMinutes(1)
    }
}
