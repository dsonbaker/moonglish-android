package com.moonglish.app.data.account

import com.moonglish.app.analytics.AnalyticsDistinctIdSource
import com.moonglish.app.data.learner.LearnerDeletedException
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * `DELETE /v1/learners/me` (`deleteCurrentLearner`) contra respostas no formato do contrato (api/openapi.yaml, P9):
 * o cabeçalho `Analytics-Distinct-Id` com e sem id (E4), só o 204 conta, o 500 e a falta de rede não apagam nada, e o
 * 401 renova o token com o mesmo `installation_id` e repete a exclusão com o mesmo id.
 */
class DeleteAccountRequestTest {
    private val server = MockWebServer()
    private val store =
        InMemoryLearnerSessionStore(
            StoredLearner(
                installationId = INSTALLATION_ID,
                session =
                    LearnerSession(
                        learnerId = "0197c9e0-7a00-7000-8000-000000000001",
                        accessToken = OLD_TOKEN,
                        expiresAt = Instant.now().plus(1, ChronoUnit.HOURS),
                    ),
            ),
        )
    private lateinit var learner: LearnerRepository
    private var online = true
    private var distinctId: String? = POSTHOG_ID
    private val api by lazy { NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient()) }

    @Before
    fun setUp() {
        server.start()
        learner = LearnerRepository(api, store)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun deletion(timeoutMillis: Long = NetworkAccountDeletion.TIMEOUT_MILLIS) =
        NetworkAccountDeletion(
            api = api,
            learner = learner,
            json = NetworkModule.json,
            distinctId = AnalyticsDistinctIdSource { distinctId },
            isOnline = { online },
            ioDispatcher = Dispatchers.Unconfined,
            timeoutMillis = timeoutMillis,
        )

    /**
     * Em tempo real: o `runTest` pula o tempo virtual enquanto o pedido espera a rede de verdade, e o prazo de 15 s
     * venceria na hora.
     */
    private suspend fun delete(deletion: AccountDeletion): AccountDeletionResult = withContext(Dispatchers.IO) { deletion.delete() }

    private fun status(code: Int) = MockResponse.Builder().code(code).build()

    private fun problem(code: Int) =
        MockResponse
            .Builder()
            .code(code)
            .setHeader("Content-Type", "application/problem+json")
            .body("""{"type":"about:blank","title":"Erro","status":$code}""")
            .build()

    private fun takeRequest(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))

    @Test
    fun deletesWithTheTokenAndThePostHogIdHeader() =
        runTest {
            server.enqueue(status(204))

            val result = delete(deletion())

            assertEquals(AccountDeletionResult.Deleted, result)
            val request = takeRequest()
            assertEquals("DELETE", request.method)
            assertEquals("/v1/learners/me", request.url.encodedPath)
            assertEquals("Bearer $OLD_TOKEN", request.headers["Authorization"])
            assertEquals(POSTHOG_ID, request.headers["Analytics-Distinct-Id"])
            assertEquals(0L, request.bodySize)
            assertTrue(learner.isDeleted)
        }

    @Test
    fun withoutAPostHogIdTheHeaderIsNotSent() =
        runTest {
            distinctId = null
            server.enqueue(status(204))

            assertEquals(AccountDeletionResult.Deleted, delete(deletion()))

            val request = takeRequest()
            assertNull(request.headers["Analytics-Distinct-Id"])
            assertFalse("Analytics-Distinct-Id" in request.headers.names())
        }

    @Test
    fun serverErrorDeletesNothingAndOffersToTryAgain() =
        runTest {
            server.enqueue(problem(500))

            assertEquals(AccountDeletionResult.Failed(offline = false), delete(deletion()))
            assertFalse(learner.isDeleted)
            // A sessão continua: o "Tentar de novo" sai com o mesmo aluno.
            assertEquals(OLD_TOKEN, store.stored.session?.accessToken)
            assertEquals(INSTALLATION_ID, store.stored.installationId)
        }

    @Test
    fun withoutNetworkNothingIsSentAndNothingIsDeleted() =
        runTest {
            online = false

            assertEquals(AccountDeletionResult.Failed(offline = true), delete(deletion()))
            assertEquals(0, server.requestCount)
            assertFalse(learner.isDeleted)
        }

    @Test
    fun networkGoneDuringTheRequestIsOfflineAndDeletesNothing() =
        runTest {
            // Nada responde no endereço: a conexão falha como sem rede.
            val unreachable = MockWebServer().apply { start() }
            val deadApi = NetworkModule.api(unreachable.url("/").toString(), NetworkModule.okHttpClient())
            unreachable.close()
            var checks = 0
            val dropping =
                NetworkAccountDeletion(
                    api = deadApi,
                    learner = LearnerRepository(deadApi, store),
                    json = NetworkModule.json,
                    distinctId = { POSTHOG_ID },
                    // A rede cai durante o pedido: a primeira leitura vê a rede, a de depois do erro não.
                    isOnline = { checks++ == 0 },
                    ioDispatcher = Dispatchers.Unconfined,
                )

            assertEquals(AccountDeletionResult.Failed(offline = true), delete(dropping))
            assertEquals(OLD_TOKEN, store.stored.session?.accessToken)
        }

    @Test
    fun networkErrorWithTheNetworkStillUpIsAServerError() =
        runTest {
            val unreachable = MockWebServer().apply { start() }
            val deadApi = NetworkModule.api(unreachable.url("/").toString(), NetworkModule.okHttpClient())
            unreachable.close()
            val failing =
                NetworkAccountDeletion(
                    api = deadApi,
                    learner = LearnerRepository(deadApi, store),
                    json = NetworkModule.json,
                    distinctId = { POSTHOG_ID },
                    isOnline = { true },
                    ioDispatcher = Dispatchers.Unconfined,
                )

            assertEquals(AccountDeletionResult.Failed(offline = false), delete(failing))
        }

    @Test
    fun expiredTokenIsRenewedWithTheSameInstallationAndTheDeletionRepeated() =
        runTest {
            server.enqueue(problem(401))
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .setHeader("Content-Type", "application/json")
                    .body(
                        """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"$NEW_TOKEN",""" +
                            """"token_type":"Bearer","expires_at":"2099-01-01T00:00:00Z"}""",
                    ).build(),
            )
            server.enqueue(status(204))

            val result = delete(deletion())

            assertEquals(AccountDeletionResult.Deleted, result)
            val first = takeRequest()
            assertEquals("DELETE", first.method)
            assertEquals("Bearer $OLD_TOKEN", first.headers["Authorization"])
            val renewal = takeRequest()
            assertEquals("POST", renewal.method)
            assertEquals("/v1/learners/anonymous", renewal.url.encodedPath)
            val body = Json.parseToJsonElement(requireNotNull(renewal.body).utf8()).jsonObject
            assertEquals(INSTALLATION_ID, body.getValue("installation_id").jsonPrimitive.content)
            val second = takeRequest()
            assertEquals("DELETE", second.method)
            assertEquals("/v1/learners/me", second.url.encodedPath)
            assertEquals("Bearer $NEW_TOKEN", second.headers["Authorization"])
            assertEquals(POSTHOG_ID, second.headers["Analytics-Distinct-Id"])
        }

    @Test
    fun lostResponseRetriedRenewsIntoANewEmptyLearnerAndCountsAsDone() =
        runTest {
            // P9: a primeira exclusão deu certo e a resposta se perdeu. O token antigo responde 401, a renovação cria
            // um aluno vazio (201) e a exclusão repetida o apaga com 204: o resultado é o mesmo da exclusão feita.
            server.enqueue(problem(401))
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(201)
                    .setHeader("Content-Type", "application/json")
                    .body(
                        """{"learner_id":"0197c9e0-7a00-7000-8000-000000000002","access_token":"$NEW_TOKEN",""" +
                            """"token_type":"Bearer","expires_at":"2099-01-01T00:00:00Z"}""",
                    ).build(),
            )
            server.enqueue(status(204))

            assertEquals(AccountDeletionResult.Deleted, delete(deletion()))
            assertEquals(3, server.requestCount)
        }

    @Test
    fun aSecond401IsNotADeletion() =
        runTest {
            server.enqueue(problem(401))
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .setHeader("Content-Type", "application/json")
                    .body(
                        """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"$NEW_TOKEN",""" +
                            """"token_type":"Bearer","expires_at":"2099-01-01T00:00:00Z"}""",
                    ).build(),
            )
            server.enqueue(problem(401))

            assertEquals(AccountDeletionResult.Failed(offline = false), delete(deletion()))
            assertFalse(learner.isDeleted)
        }

    @Test
    fun onlyA204CountsAsDeleted() =
        runTest {
            server.enqueue(status(200))

            assertEquals(AccountDeletionResult.Failed(offline = false), delete(deletion()))
            assertFalse(learner.isDeleted)
        }

    @Test
    fun noResponseWithin15SecondsIsAnErrorThatDeletesNothing() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(204)
                    .headersDelay(2, TimeUnit.SECONDS)
                    .build(),
            )

            assertEquals(AccountDeletionResult.Failed(offline = false), delete(deletion(timeoutMillis = 200)))
            assertFalse(learner.isDeleted)
        }

    @Test
    fun afterThe204NoRequestRenewsTheTokenOrCreatesAnotherLearner() =
        runTest {
            server.enqueue(status(204))
            delete(deletion())

            val renewal = runCatching { learner.accessToken(forceRefresh = true) }

            assertTrue(renewal.exceptionOrNull() is LearnerDeletedException)
            assertEquals(1, server.requestCount)
            // Repetir depois do 204 (tempo esgotado depois dele) não pede nada: a exclusão está feita.
            assertEquals(AccountDeletionResult.Deleted, delete(deletion()))
            assertEquals(1, server.requestCount)
        }

    private companion object {
        const val INSTALLATION_ID = "5f0c6a8e-2b1d-4c3e-9f7a-1d2e3f4a5b6c"
        const val OLD_TOKEN = "token-antigo"
        const val NEW_TOKEN = "token-novo"

        /** Um UUID como o SDK do PostHog gera (v7, em minúsculas no Android). */
        const val POSTHOG_ID = "0197c9e0-7a00-7000-8000-0000000000aa"
    }
}
