package com.moonglish.app.data.attempts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit

/**
 * C2 da 05c: cada Tentativa vai para `POST /v1/lessons/{id}/attempts` com a etapa, as ajudas, o número
 * da tentativa, `answered_at` e um `Idempotency-Key`. Sem rede, fica numa fila gravada no aparelho,
 * que sobrevive ao app fechado e é reenviada com a mesma chave quando a rede volta, sem travar a
 * lição; 422 `idempotency_key_reused` ou outro 4xx tira da fila sem repetir para sempre.
 */
class AttemptQueueTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Escopo de um "processo" do app: cancelar é fechar o app. */
    private fun TestScope.appProcess(): CoroutineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    private fun dataStore(process: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = process) { folder.root.resolve("attempt_queue.preferences_pb") }

    private fun queue(
        process: CoroutineScope,
        sender: ScriptedSender,
    ) = AttemptQueue(DataStoreAttemptQueueStore(dataStore(process), NetworkModule.json), sender, process)

    @Test
    fun withoutNetworkTheAttemptIsKeptOnTheDeviceAndResentWithTheSameKeyWhenTheAppReopensOnline() =
        runTest {
            val firstRun = appProcess()
            val offline = ScriptedSender(fallback = ApiResult.Failure(ApiError.Network))

            val result = queue(firstRun, offline).record(ATTEMPT)

            assertNull("sem rede, a lição segue com a correção do aparelho", result)
            assertEquals(listOf(ATTEMPT), offline.sent)

            // App fechado: o processo acaba e a fila fica no arquivo.
            firstRun.cancel()
            runCurrent()

            val secondRun = appProcess()
            val online = MutableStateFlow(false)
            val sender = ScriptedSender(fallback = ApiResult.Success(RESULT))
            val reopened = queue(secondRun, sender)
            reopened.keepSending(online)
            runCurrent()
            assertEquals("a fila sobreviveu ao app fechado", listOf(ATTEMPT), reopened.pending())
            assertTrue("ainda sem rede, nada sai", sender.sent.isEmpty())

            online.value = true
            runCurrent()

            assertEquals("mesma chave e mesmo corpo", listOf(ATTEMPT), sender.sent)
            assertEquals(ATTEMPT.idempotencyKey, sender.sent.single().idempotencyKey)
            assertEquals(ATTEMPT.toRequest(), sender.sent.single().toRequest())
            assertTrue(reopened.pending().isEmpty())

            // A rede cai e volta: nada é reenviado de novo.
            online.value = false
            runCurrent()
            online.value = true
            runCurrent()
            assertEquals(1, sender.sent.size)
            secondRun.cancel()
        }

    @Test
    fun withNetworkTheServerGradeComesBackAndTheAttemptLeavesTheQueue() =
        runTest {
            val process = appProcess()
            val sender = ScriptedSender(fallback = ApiResult.Success(RESULT))
            val queue = queue(process, sender)

            assertEquals(RESULT, queue.record(ATTEMPT))
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    @Test
    fun attemptsQueuedWithoutNetworkGoInOrderOnceEachWhenItReturns() =
        runTest {
            val process = appProcess()
            val sender = ScriptedSender(fallback = ApiResult.Failure(ApiError.Network))
            val queue = queue(process, sender)
            val second = ATTEMPT.copy(idempotencyKey = "c4f2a1b3-8d5e-4fab-9c32-6e7d8c9b0f12", exerciseId = "choice", attemptNumber = 2)
            queue.record(ATTEMPT)
            queue.record(second)
            queue.record(second)
            assertEquals("a mesma chave não duplica na fila", listOf(ATTEMPT, second), queue.pending())

            val online = MutableStateFlow(false)
            queue.keepSending(online)
            runCurrent()
            sender.sent.clear()
            sender.fallback = ApiResult.Success(RESULT)
            online.value = true
            runCurrent()

            assertEquals(listOf(ATTEMPT, second), sender.sent)
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    @Test
    fun idempotencyKeyReusedAndOtherClientErrorsLeaveTheQueueAndAreNotRepeated() =
        runTest {
            val process = appProcess()
            val refusals =
                listOf(
                    ApiError.Http(422, "idempotency_key_reused"),
                    ApiError.Http(422, "validation_failed"),
                    ApiError.Http(404, "not_found"),
                    ApiError.Http(401, "unauthorized"),
                    ApiError.InvalidResponse,
                )
            val store = DataStoreAttemptQueueStore(dataStore(process), NetworkModule.json)
            refusals.forEachIndexed { index, error ->
                val sender = ScriptedSender(fallback = ApiResult.Failure(error))
                val queue = AttemptQueue(store, sender, process)
                val attempt = ATTEMPT.copy(idempotencyKey = "chave-$index")

                assertNull(queue.record(attempt))
                assertTrue("$error sai da fila", queue.pending().isEmpty())
            }
            process.cancel()
            runCurrent()

            // Com a fila andando e rede, uma recusa não volta a ser enviada.
            val running = appProcess()
            val sender = ScriptedSender(fallback = ApiResult.Failure(ApiError.Http(422, "idempotency_key_reused")))
            val queue = queue(running, sender)
            queue.keepSending(MutableStateFlow(true))
            runCurrent()
            queue.record(ATTEMPT)
            advanceTimeBy(60 * 60_000)
            runCurrent()
            assertEquals(1, sender.sent.size)
            running.cancel()
        }

    @Test
    fun serverErrorsStayInTheQueueAndAreRetriedWithGrowingWaits() =
        runTest {
            val process = appProcess()
            val serverError = ApiResult.Failure(ApiError.Http(500, "internal_error"))
            val sender =
                ScriptedSender(
                    answers = mutableListOf(serverError, ApiResult.Failure(ApiError.Http(503, null)), serverError),
                    fallback = ApiResult.Success(RESULT),
                )
            val queue = queue(process, sender)
            assertNull(queue.record(ATTEMPT))
            assertEquals(listOf(ATTEMPT), queue.pending())

            queue.keepSending(MutableStateFlow(true))
            runCurrent()
            assertEquals("com rede, tenta na hora", 2, sender.sent.size)

            advanceTimeBy(4_999)
            runCurrent()
            assertEquals(2, sender.sent.size)
            advanceTimeBy(2)
            runCurrent()
            assertEquals("depois de 5 s", 3, sender.sent.size)

            advanceTimeBy(9_998)
            runCurrent()
            assertEquals(3, sender.sent.size)
            advanceTimeBy(2)
            runCurrent()
            assertEquals("depois de mais 10 s", 4, sender.sent.size)
            assertTrue(queue.pending().isEmpty())
            assertTrue("sempre a mesma chave", sender.sent.all { it.idempotencyKey == ATTEMPT.idempotencyKey })

            advanceTimeBy(60 * 60_000)
            runCurrent()
            assertEquals("fila vazia, nada mais sai", 4, sender.sent.size)
            process.cancel()
        }

    @Test
    fun aNewAttemptThatFailsWithNetworkOnIsRetriedLater() =
        runTest {
            val process = appProcess()
            val sender =
                ScriptedSender(answers = mutableListOf(ApiResult.Failure(ApiError.Network)), fallback = ApiResult.Success(RESULT))
            val queue = queue(process, sender)
            queue.keepSending(MutableStateFlow(true))
            runCurrent()

            assertNull(queue.record(ATTEMPT))
            runCurrent()
            assertEquals("não insiste na hora", 1, sender.sent.size)

            advanceTimeBy(5_001)
            runCurrent()
            assertEquals(2, sender.sent.size)
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    @Test
    fun anUnreadableQueueFileDoesNotStopNewAttempts() =
        runTest {
            val process = appProcess()
            val store = dataStore(process)
            store.edit { it[stringPreferencesKey("pending_attempts")] = "isto não é json" }
            val queue = AttemptQueue(DataStoreAttemptQueueStore(store, NetworkModule.json), ScriptedSender(), process)

            assertTrue(queue.pending().isEmpty())
            queue.record(ATTEMPT)
            assertEquals(listOf(ATTEMPT), queue.pending())
            process.cancel()
        }

    @Test
    fun theNetworkSenderPostsTheContractRequestWithTheIdempotencyKey() =
        runTest {
            MockWebServer().use { server ->
                server.start()
                val api = NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient())
                val learner = LearnerRepository(api, InMemoryLearnerSessionStore(), newInstallationId = { "instalacao" })
                val sender = NetworkAttemptSender(api, learner, NetworkModule.json)
                server.enqueue(json(201, SESSION))
                server.enqueue(json(201, RESULT_JSON))
                server.enqueue(json(200, RESULT_JSON))
                server.enqueue(json(422, KEY_REUSED, contentType = "application/problem+json"))

                assertEquals(ApiResult.Success(RESULT), sender.send(ATTEMPT))

                requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                val post = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                assertEquals("POST", post.method)
                assertEquals("/v1/lessons/${ATTEMPT.lessonId}/attempts", post.url.encodedPath)
                assertEquals(ATTEMPT.idempotencyKey, post.headers["Idempotency-Key"])
                assertEquals("Bearer token-de-exemplo", post.headers["Authorization"])
                val body = Json.parseToJsonElement(requireNotNull(post.body).utf8()).jsonObject
                assertEquals(
                    setOf(
                        "exercise_id",
                        "answer",
                        "attempt_number",
                        "subtitle_stage",
                        "subtitle_manually_enabled",
                        "slow_playback_used",
                        "loop_range_used",
                        "replay_count",
                        "answered_at",
                    ),
                    body.keys,
                )
                assertEquals(ATTEMPT.exerciseId, body.getValue("exercise_id").jsonPrimitive.content)
                assertEquals("want", body.getValue("answer").jsonPrimitive.content)
                assertEquals(1, body.getValue("attempt_number").jsonPrimitive.int)
                assertEquals(1, body.getValue("subtitle_stage").jsonPrimitive.int)
                assertEquals(true, body.getValue("subtitle_manually_enabled").jsonPrimitive.boolean)
                assertEquals(true, body.getValue("slow_playback_used").jsonPrimitive.boolean)
                assertEquals(true, body.getValue("loop_range_used").jsonPrimitive.boolean)
                assertEquals(2, body.getValue("replay_count").jsonPrimitive.int)
                assertEquals("2026-11-28T12:04:42Z", body.getValue("answered_at").jsonPrimitive.content)

                // Sem pedaço escolhido, o campo opcional vai do mesmo jeito, como false.
                val withoutLoop = ATTEMPT.copy(loopRangeUsed = false)
                assertEquals("reenvio: 200 com o mesmo corpo", ApiResult.Success(RESULT), sender.send(withoutLoop))
                val resent = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                val resentBody = Json.parseToJsonElement(requireNotNull(resent.body).utf8()).jsonObject
                assertEquals(false, resentBody.getValue("loop_range_used").jsonPrimitive.boolean)

                assertEquals(
                    ApiResult.Failure(ApiError.Http(422, "idempotency_key_reused")),
                    sender.send(ATTEMPT),
                )
                assertTrue("a resposta digitada não aparece no texto da Tentativa", "want" !in ATTEMPT.toString())
            }
        }

    private fun json(
        code: Int,
        body: String,
        contentType: String = "application/json",
    ) = MockResponse
        .Builder()
        .code(code)
        .setHeader("Content-Type", contentType)
        .body(body)
        .build()

    /** Responde na ordem de [answers] e depois sempre [fallback]; guarda o que foi enviado. */
    private class ScriptedSender(
        val answers: MutableList<ApiResult<AttemptResult>> = mutableListOf(),
        var fallback: ApiResult<AttemptResult> = ApiResult.Failure(ApiError.Network),
    ) : AttemptSender {
        val sent = mutableListOf<PendingAttempt>()

        override suspend fun send(attempt: PendingAttempt): ApiResult<AttemptResult> {
            sent += attempt
            return answers.removeFirstOrNull() ?: fallback
        }
    }

    private companion object {
        /** O exemplo `lacuna-com-ajudas` do contrato. */
        val ATTEMPT =
            PendingAttempt(
                lessonId = "0197c9e0-1a00-7000-8000-000000000003",
                idempotencyKey = "b3e1f0a2-7c4d-4e9a-8f21-5d6c7b8a9e01",
                exerciseId = "0197c9e0-4a00-7000-8000-000000000032",
                answer = "want",
                attemptNumber = 1,
                subtitleStage = 1,
                subtitleManuallyEnabled = true,
                slowPlaybackUsed = true,
                loopRangeUsed = true,
                replayCount = 2,
                answeredAt = "2026-11-28T12:04:42Z",
            )

        val RESULT =
            AttemptResult(
                exerciseId = "0197c9e0-4a00-7000-8000-000000000032",
                attemptNumber = 1,
                correct = false,
                expectedAnswer = "gonna",
            )

        const val RESULT_JSON =
            """{"exercise_id":"0197c9e0-4a00-7000-8000-000000000032","attempt_number":1,"correct":false,"expected_answer":"gonna"}"""

        const val SESSION =
            """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"token-de-exemplo",
            "token_type":"Bearer","expires_at":"2099-12-28T12:00:00Z"}"""

        const val KEY_REUSED =
            """{"type":"about:blank","title":"Unprocessable Content","status":422,"code":"idempotency_key_reused",
            "detail":"Este Idempotency-Key já foi usado com outro corpo."}"""
    }
}
