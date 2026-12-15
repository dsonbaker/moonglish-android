package com.moonglish.app.data.learner

import com.moonglish.app.data.network.AnonymousLearnerRequest
import com.moonglish.app.data.network.MoonglishApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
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
 *
 * Teste de nível (L7): o 201 diz que o aluno acabou de nascer, sem nível. [createdInThisProcess] guarda isso
 * para a abertura ir direto à S-02, sem pedir o progresso. [hasSessionFromBeforeThisProcess] reconhece o aparelho
 * que já tinha aluno antes desta versão (02d2, C4): a resposta sai da primeira leitura do aparelho neste processo,
 * feita dentro da trava antes de qualquer pedido à API, e não muda depois (02g, M1). Assim não importa quem lê
 * primeiro: a meta diária pode renovar um token vencido antes de a abertura perguntar, e o aparelho antigo
 * continua antigo.
 */
class LearnerRepository(
    private val api: MoonglishApi,
    private val store: LearnerSessionStore,
    private val clock: Clock = Clock.systemUTC(),
    private val newInstallationId: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()

    /** O aluno foi criado (201) neste processo: ainda não tem nível. */
    @Volatile
    var createdInThisProcess: Boolean = false
        private set

    /**
     * O aparelho tinha sessão (vencida ou não) na primeira leitura deste processo. Decidido uma vez, sob [mutex],
     * antes de qualquer pedido à API; `null` até essa leitura.
     */
    private var sessionAtProcessStart: Boolean? = null

    /**
     * Havia token guardado de antes deste processo, sem pedir nada à API. Vale a primeira leitura do aparelho
     * neste processo, mesmo que outra chamada já tenha renovado o token depois dela.
     */
    suspend fun hasSessionFromBeforeThisProcess(): Boolean = mutex.withLock { sessionAtProcessStart ?: (readStore().session != null) }

    /**
     * O aluno foi excluído no servidor neste processo (204 do `DELETE /v1/learners/me`, S-27). Daqui em diante nenhum
     * pedido renova o token: renovar com o mesmo `installation_id` criaria outro aluno antes de o celular ser limpo.
     */
    @Volatile
    var isDeleted: Boolean = false
        private set

    /**
     * Marca o aluno como excluído ([isDeleted]). Quem chama é a exclusão, logo depois do 204; as filas que ainda tentarem
     * enviar recebem [LearnerDeletedException] (uma falha de rede para elas) e o que estava nelas é apagado com o resto.
     */
    fun markDeleted() {
        isDeleted = true
    }

    /**
     * Token válido para `Authorization: Bearer`. Com [forceRefresh], pede um novo à API. Depois da exclusão
     * ([isDeleted]), lança [LearnerDeletedException] sem pedir nada.
     */
    suspend fun accessToken(forceRefresh: Boolean = false): String =
        mutex.withLock {
            if (isDeleted) throw LearnerDeletedException()
            val stored = readStore()
            val session = stored.session
            if (!forceRefresh && session != null && session.isUsableAt(clock.instant())) {
                return@withLock session.accessToken
            }
            val installationId =
                stored.installationId ?: newInstallationId().also { store.saveInstallationId(it) }
            val raw = api.createAnonymousLearner(AnonymousLearnerRequest(installationId))
            if (!raw.isSuccessful) throw HttpException(raw)
            // Corpo vazio num 2xx é resposta fora do contrato (vira InvalidResponse no apiCall).
            val response = requireNotNull(raw.body()) { "aluno anônimo sem corpo" }
            if (raw.code() == HTTP_CREATED) createdInThisProcess = true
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

    /**
     * Lê o aparelho e, na primeira leitura deste processo, guarda se havia sessão ([sessionAtProcessStart]). Só
     * chamada com [mutex] na mão: a primeira leitura vem antes de qualquer sessão que este processo grave.
     */
    private suspend fun readStore(): StoredLearner {
        val stored = store.read()
        if (sessionAtProcessStart == null) sessionAtProcessStart = stored.session != null
        return stored
    }

    private fun LearnerSession.isUsableAt(now: Instant): Boolean = expiresAt.minus(EXPIRY_MARGIN).isAfter(now)

    private fun bearer(token: String) = "Bearer $token"

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_CREATED = 201

        /** Renova um pouco antes de vencer, para a chamada não sair com um token no limite. */
        val EXPIRY_MARGIN: Duration = Duration.ofMinutes(1)
    }
}

/** O aluno deste aparelho já foi excluído no servidor: nenhum pedido sai mais com ele, nem a renovação do token. */
class LearnerDeletedException : IOException("aluno excluído")
