package com.moonglish.app.data.support

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * `POST /v1/support-messages` (`createSupportMessage`) contra respostas no formato do contrato (api/openapi.yaml): o
 * corpo com `subject`, `body` e `reply_email` (fora do corpo quando não há e-mail), o 201, o 422 com `errors[].pointer`
 * apontando o campo, o 429, o 400 e o 500 como erro, a falta de rede sem pedido, o tempo esgotado e a renovação do token
 * num 401.
 */
class SupportMessageRequestTest {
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

    private fun sender(timeoutMillis: Long = NetworkSupportMessageSender.TIMEOUT_MILLIS) =
        NetworkSupportMessageSender(
            api = api,
            learner = learner,
            json = NetworkModule.json,
            isOnline = { online },
            timeoutMillis = timeoutMillis,
        )

    /** Em tempo real (`runBlocking`): o `runTest` pularia o prazo de 15 s enquanto o pedido espera a rede de verdade. */
    private suspend fun send(
        message: SupportMessage,
        sender: SupportMessageSender = sender(),
    ): SupportSendResult = sender.send(message)

    private fun created() =
        MockResponse
            .Builder()
            .code(201)
            .setHeader("Content-Type", "application/json")
            .body("""{"id":"0197c9e0-d000-7000-8000-000000000001"}""")
            .build()

    private fun problem(
        code: Int,
        pointers: List<String> = emptyList(),
    ): MockResponse {
        val errors = pointers.joinToString(",") { """{"pointer":"$it","detail":"inválido"}""" }
        return MockResponse
            .Builder()
            .code(code)
            .setHeader("Content-Type", "application/problem+json")
            .body("""{"type":"about:blank","title":"Erro","status":$code,"code":"validation_failed","errors":[$errors]}""")
            .build()
    }

    private fun takeRequest(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))

    private fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(requireNotNull(body).utf8()).jsonObject

    @Test
    fun sendsSubjectBodyAndEmailWithTheTokenAndTheCreatedResponseIsSent() =
        runBlocking<Unit> {
            server.enqueue(created())

            val result = send(SupportMessage(SupportSubject.MY_DATA, "Quero uma cópia dos meus dados.", "aluno@example.com"))

            assertEquals(SupportSendResult.Sent, result)
            val request = takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/support-messages", request.url.encodedPath)
            assertEquals("Bearer $OLD_TOKEN", request.headers["Authorization"])
            assertTrue(request.headers["Content-Type"].orEmpty().startsWith("application/json"))
            val body = request.json()
            assertEquals(setOf("subject", "body", "reply_email"), body.keys)
            assertEquals("my_data", body.getValue("subject").jsonPrimitive.content)
            assertEquals("Quero uma cópia dos meus dados.", body.getValue("body").jsonPrimitive.content)
            assertEquals("aluno@example.com", body.getValue("reply_email").jsonPrimitive.content)
        }

    @Test
    fun withoutEmailTheFieldIsLeftOutNeverNullOrEmpty() =
        runBlocking<Unit> {
            server.enqueue(created())

            assertEquals(SupportSendResult.Sent, send(SupportMessage(SupportSubject.OTHER, "Seria bom ter lições sobre viagens.", null)))

            val body = takeRequest().json()
            assertEquals(setOf("subject", "body"), body.keys)
            assertEquals("other", body.getValue("subject").jsonPrimitive.content)
        }

    @Test
    fun the3SubjectsGoWithTheContractValues() =
        runBlocking<Unit> {
            SupportSubject.entries.forEach { server.enqueue(created()) }

            SupportSubject.entries.forEach { send(SupportMessage(it, "texto", "aluno@example.com")) }

            val sent =
                SupportSubject.entries.map {
                    takeRequest()
                        .json()
                        .getValue("subject")
                        .jsonPrimitive.content
                }
            assertEquals(listOf("help", "my_data", "other"), sent)
        }

    @Test
    fun unprocessablePointerAtTheEmailMarksTheEmailField() =
        runBlocking<Unit> {
            server.enqueue(problem(422, listOf("#/reply_email")))

            assertEquals(
                SupportSendResult.Invalid(setOf(SupportField.EMAIL)),
                send(SupportMessage(SupportSubject.MY_DATA, "texto", "aluno@example")),
            )
        }

    @Test
    fun unprocessablePointerAtTheBodyMarksTheMessageField() =
        runBlocking<Unit> {
            server.enqueue(problem(422, listOf("#/body", "#/reply_email")))

            assertEquals(
                SupportSendResult.Invalid(setOf(SupportField.MESSAGE, SupportField.EMAIL)),
                send(SupportMessage(SupportSubject.HELP, "texto", "aluno@example.com")),
            )
        }

    @Test
    fun unprocessableWithoutAFieldOfTheScreenIsAnError() =
        runBlocking<Unit> {
            server.enqueue(problem(422, listOf("#/subject")))
            server.enqueue(problem(422))

            assertEquals(SupportSendResult.Failed, send(SupportMessage(SupportSubject.HELP, "texto", null)))
            assertEquals(SupportSendResult.Failed, send(SupportMessage(SupportSubject.HELP, "texto", null)))
        }

    @Test
    fun tooManyRequestsIsTheRateLimit() =
        runBlocking<Unit> {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(429)
                    .setHeader("Retry-After", "1800")
                    .setHeader("Content-Type", "application/problem+json")
                    .body("""{"type":"about:blank","title":"Too Many Requests","status":429,"code":"rate_limited"}""")
                    .build(),
            )

            assertEquals(SupportSendResult.RateLimited, send(SupportMessage(SupportSubject.HELP, "texto", null)))
        }

    @Test
    fun badRequestAndServerErrorAreErrors() =
        runBlocking<Unit> {
            server.enqueue(problem(400))
            server.enqueue(problem(500))

            assertEquals(SupportSendResult.Failed, send(SupportMessage(SupportSubject.HELP, "texto", null)))
            assertEquals(SupportSendResult.Failed, send(SupportMessage(SupportSubject.HELP, "texto", null)))
        }

    @Test
    fun withoutNetworkNothingIsSent() =
        runBlocking<Unit> {
            online = false

            assertEquals(SupportSendResult.Offline, send(SupportMessage(SupportSubject.HELP, "texto", null)))
            assertEquals(0, server.requestCount)
        }

    @Test
    fun networkGoneDuringTheRequestIsOffline() =
        runBlocking<Unit> {
            val unreachable = MockWebServer().apply { start() }
            val deadApi = NetworkModule.api(unreachable.url("/").toString(), NetworkModule.okHttpClient())
            unreachable.close()
            var checks = 0
            val dropping =
                NetworkSupportMessageSender(
                    api = deadApi,
                    learner = LearnerRepository(deadApi, store),
                    json = NetworkModule.json,
                    // A rede cai durante o pedido: a primeira leitura vê a rede, a de depois do erro não.
                    isOnline = { checks++ == 0 },
                )

            assertEquals(SupportSendResult.Offline, send(SupportMessage(SupportSubject.HELP, "texto", null), dropping))
        }

    @Test
    fun noAnswerWithinTheTimeoutIsAnError() =
        runBlocking<Unit> {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(201)
                    .body("""{"id":"0197c9e0-d000-7000-8000-000000000001"}""")
                    .headersDelay(2, TimeUnit.SECONDS)
                    .build(),
            )

            assertEquals(SupportSendResult.Failed, send(SupportMessage(SupportSubject.HELP, "texto", null), sender(timeoutMillis = 200)))
        }

    @Test
    fun unauthorizedRenewsTheTokenAndSendsAgain() =
        runBlocking<Unit> {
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
            server.enqueue(created())

            assertEquals(SupportSendResult.Sent, send(SupportMessage(SupportSubject.HELP, "texto", null)))

            assertEquals("Bearer $OLD_TOKEN", takeRequest().headers["Authorization"])
            val renewal = takeRequest()
            assertEquals("/v1/learners/anonymous", renewal.url.encodedPath)
            assertEquals(
                INSTALLATION_ID,
                renewal
                    .json()
                    .getValue("installation_id")
                    .jsonPrimitive.content,
            )
            val second = takeRequest()
            assertEquals("/v1/support-messages", second.url.encodedPath)
            assertEquals("Bearer $NEW_TOKEN", second.headers["Authorization"])
        }

    @Test
    fun theLocalRulesFollowTheContract() {
        // Mensagem: 1 a 2000 pontos de código, com pelo menos um que não seja espaço.
        assertEquals(SupportFieldError.MESSAGE_EMPTY, SupportMessageRules.messageError(""))
        assertEquals(SupportFieldError.MESSAGE_EMPTY, SupportMessageRules.messageError(" \n\t "))
        assertEquals(null, SupportMessageRules.messageError("a".repeat(2_000)))
        assertEquals(SupportFieldError.MESSAGE_TOO_LONG, SupportMessageRules.messageError("a".repeat(2_001)))
        assertEquals(null, SupportMessageRules.messageError("🌙".repeat(2_000)))
        // E-mail: obrigatório só em Meus dados (P3), com formato de e-mail e até 254.
        assertEquals(SupportFieldError.EMAIL_REQUIRED, SupportMessageRules.emailError(SupportSubject.MY_DATA, " "))
        assertEquals(null, SupportMessageRules.emailError(SupportSubject.HELP, ""))
        assertEquals(null, SupportMessageRules.emailError(SupportSubject.OTHER, ""))
        assertEquals(null, SupportMessageRules.emailError(SupportSubject.HELP, " aluno@example.com "))
        assertEquals(SupportFieldError.EMAIL_INVALID, SupportMessageRules.emailError(SupportSubject.HELP, "aluno@example"))
        assertFalse(SupportMessageRules.isValidEmail("a".repeat(250) + "@b.co"))
        assertTrue(SupportMessageRules.isValidEmail("a".repeat(249) + "@b.co"))
    }

    private companion object {
        const val INSTALLATION_ID = "5f0c6a8e-2b1d-4c3e-9f7a-1d2e3f4a5b6c"
        const val OLD_TOKEN = "token-antigo"
        const val NEW_TOKEN = "token-novo"
    }
}
