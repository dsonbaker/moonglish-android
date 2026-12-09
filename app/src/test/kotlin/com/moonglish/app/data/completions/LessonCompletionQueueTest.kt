package com.moonglish.app.data.completions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonCompletionDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.lesson.LessonExitReason
import com.moonglish.app.feature.today.TodayUiState
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.feature.today.feedStateOf
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.contractLessons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * C2 da 05g: a conclusão vai para `POST /v1/lessons/{id}/completions` com um `Idempotency-Key` gerado
 * quando a execução da lição começa. Sem rede, fica gravada no aparelho e é reenviada com a mesma chave
 * quando a rede volta, sem contar duas vezes; refazer a lição usa outra chave. Depois da conclusão,
 * Hoje mostra a lição concluída e a próxima em destaque. O `lesson_completed` sai só com consentimento
 * e sem dado pessoal.
 */
class LessonCompletionQueueTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** Escopo de um "processo" do app: cancelar é fechar o app. */
    private fun TestScope.appProcess(): CoroutineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    private fun dataStore(process: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = process) { folder.root.resolve("completion_queue.preferences_pb") }

    private fun queue(
        process: CoroutineScope,
        sender: ScriptedSender,
        online: () -> Boolean = { true },
    ) = LessonCompletionQueue(DataStoreCompletionQueueStore(dataStore(process), NetworkModule.json), sender, process, online)

    /** A lição do contrato inteira: acerta a escolha, erra a lacuna e acerta na repetição (1 de 2, D5). */
    private fun ExerciseFlowHarness.finishWithOneOfTwo() {
        startPlaying()
        controller.follow()
        chooseCorrect()
        waitFeedback()
        next()
        type("want")
        waitFeedback()
        next()
        repeatExercise()
        type("gonna")
        waitFeedback()
        next()
    }

    @Test
    fun theKeyIsBornWhenTheLessonStartsGoesWithTheCompletionAndRedoingUsesAnotherKey() =
        runTest {
            val recorded = mutableListOf<PendingCompletion>()
            val recorder =
                object : CompletionRecorder {
                    override suspend fun record(completion: PendingCompletion): CompletionDelivery {
                        recorded += completion
                        return CompletionDelivery.SENT
                    }

                    override suspend fun awaitDelivered(idempotencyKey: String) = awaitCancellation()
                }
            var executions = 0
            val first = ExerciseFlowHarness(this, recordCompletion = recorder, newCompletionKey = { "execucao-${++executions}" })
            assertEquals("a chave nasce quando a execução começa, antes da S-11", 1, executions)

            first.finishWithOneOfTwo()

            val completion = recorded.single()
            assertEquals(first.detail.id, completion.lessonId)
            assertEquals("execucao-1", completion.idempotencyKey)
            assertEquals(1, completion.correctCount)
            assertEquals(2, completion.total)
            assertEquals(TEST_NOW.toString(), completion.completedAt)
            assertEquals(CompletionDelivery.SENT, first.state.completionDelivery)

            // Refazer a lição é outra execução (outra visita à página): outra chave.
            val redo = ExerciseFlowHarness(this, recordCompletion = recorder, newCompletionKey = { "execucao-${++executions}" })
            redo.finishWithOneOfTwo()
            assertEquals(listOf("execucao-1", "execucao-2"), recorded.map { it.idempotencyKey })

            // Com o gerador real, cada execução tem a sua chave UUID.
            val keys = mutableListOf<String>()
            val uuidRecorder =
                object : CompletionRecorder by recorder {
                    override suspend fun record(completion: PendingCompletion): CompletionDelivery {
                        keys += completion.idempotencyKey
                        return CompletionDelivery.SENT
                    }
                }
            ExerciseFlowHarness(this, recordCompletion = uuidRecorder).finishWithOneOfTwo()
            ExerciseFlowHarness(this, recordCompletion = uuidRecorder).finishWithOneOfTwo()
            assertEquals(2, keys.toSet().size)
            keys.forEach { assertEquals(it, UUID.fromString(it).toString()) }
        }

    @Test
    fun withoutNetworkTheCompletionIsKeptOnTheDeviceAndResentOnceWithTheSameKeyWhenTheNetworkReturns() =
        runTest {
            val firstRun = appProcess()
            val offline = ScriptedSender(fallback = ApiResult.Failure(ApiError.Network))
            val queue = queue(firstRun, offline, online = { false })
            val lesson = ExerciseFlowHarness(this, recordCompletion = queue, newCompletionKey = { KEY })
            lesson.online = false

            lesson.finishWithOneOfTwo()
            runCurrent()

            assertEquals(
                "a S-11 avisa que vai enviar quando a rede voltar",
                CompletionDelivery.WAITING_FOR_NETWORK,
                lesson.state.completionDelivery,
            )
            assertEquals(1, offline.sent.size)
            assertEquals(listOf(KEY), queue.pending().map { it.idempotencyKey })

            // O aluno desliza para outra lição e fecha o app: a conclusão fica no arquivo.
            lesson.controller.exit(LessonExitReason.SWIPE)
            firstRun.cancel()
            runCurrent()

            val secondRun = appProcess()
            val online = MutableStateFlow(false)
            val sender = ScriptedSender(fallback = ApiResult.Success(SERVER_COMPLETION))
            val reopened = queue(secondRun, sender)
            reopened.keepSendingAndRemember(online)
            runCurrent()
            assertEquals("a fila sobreviveu ao app fechado", listOf(KEY), reopened.pending().map { it.idempotencyKey })
            assertEquals("Hoje já a conta como concluída", setOf(lesson.detail.id), reopened.completedLessonIds.value)
            assertTrue("ainda sem rede, nada sai", sender.sent.isEmpty())

            online.value = true
            runCurrent()

            val resent = sender.sent.single()
            assertEquals("mesma chave", KEY, resent.idempotencyKey)
            assertEquals("mesmo corpo", offline.sent.single().toRequest(), resent.toRequest())
            assertTrue(reopened.pending().isEmpty())

            // A rede cai e volta: nada é reenviado de novo, a conclusão não conta duas vezes.
            online.value = false
            runCurrent()
            online.value = true
            runCurrent()
            assertEquals(1, sender.sent.size)
            secondRun.cancel()
        }

    @Test
    fun theS11NoteGoesAwayWhenTheQueueDeliversTheCompletion() =
        runTest {
            val process = appProcess()
            val sender =
                ScriptedSender(
                    answers = mutableListOf(ApiResult.Failure(ApiError.Http(503, null))),
                    fallback = ApiResult.Success(SERVER_COMPLETION),
                )
            val queue = queue(process, sender)
            val online = MutableStateFlow(true)
            queue.keepSending(online)
            val lesson = ExerciseFlowHarness(this, recordCompletion = queue, newCompletionKey = { KEY })

            lesson.finishWithOneOfTwo()
            runCurrent()
            assertEquals("erro do servidor: o app tenta de novo sozinho", CompletionDelivery.RETRYING, lesson.state.completionDelivery)

            lesson.advance(5_001)
            runCurrent()

            assertEquals(2, sender.sent.size)
            assertTrue(sender.sent.all { it.idempotencyKey == KEY })
            assertEquals("enviada: a nota some", CompletionDelivery.SENT, lesson.state.completionDelivery)
            process.cancel()
        }

    @Test
    fun aRefusedCompletionLeavesTheQueueWithoutANote() =
        runTest {
            val process = appProcess()
            val sender = ScriptedSender(fallback = ApiResult.Failure(ApiError.Http(422, "idempotency_key_reused")))
            val queue = queue(process, sender)
            val lesson = ExerciseFlowHarness(this, recordCompletion = queue, newCompletionKey = { KEY })

            lesson.finishWithOneOfTwo()
            runCurrent()

            assertEquals(CompletionDelivery.REFUSED, lesson.state.completionDelivery)
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    @Test
    fun swipingAwayRightAfterTheS11DoesNotLoseTheCompletion() =
        runTest {
            val process = appProcess()
            val sender = ScriptedSender(fallback = ApiResult.Failure(ApiError.Network))
            val queue = queue(process, sender, online = { false })
            val lesson = ExerciseFlowHarness(this, recordCompletion = queue, newCompletionKey = { KEY })
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("gonna")
            lesson.waitFeedback()

            // "Ver resultado" e, no mesmo quadro, o deslize: a página sai antes de qualquer coroutine rodar.
            lesson.controller.continueAfterAnswer()
            lesson.controller.exit(LessonExitReason.SWIPE)
            runCurrent()

            assertEquals(listOf(KEY), queue.pending().map { it.idempotencyKey })
            assertEquals(2, queue.pending().single().correctCount)
            process.cancel()
        }

    @Test
    fun theNetworkSenderPostsTheContractRequestWithTheIdempotencyKey() =
        runTest {
            MockWebServer().use { server ->
                server.start()
                val api = NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient())
                val learner = LearnerRepository(api, InMemoryLearnerSessionStore(), newInstallationId = { "instalacao" })
                val sender = NetworkCompletionSender(api, learner, NetworkModule.json)
                server.enqueue(json(201, SESSION))
                server.enqueue(json(201, COMPLETION_JSON))
                server.enqueue(json(200, COMPLETION_JSON))

                val created = sender.send(PENDING)
                val resent = sender.send(PENDING)

                assertEquals(ApiResult.Success(SERVER_COMPLETION), created)
                assertEquals("reenvio responde 200 com a mesma conclusão", created, resent)
                server.takeRequest(1, TimeUnit.SECONDS) // aluno anônimo
                repeat(2) {
                    val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                    assertEquals("POST", request.method)
                    assertEquals("/v1/lessons/${PENDING.lessonId}/completions", request.url.encodedPath)
                    assertEquals(KEY, request.headers["Idempotency-Key"])
                    val body = NetworkModule.json.parseToJsonElement(requireNotNull(request.body).utf8()).jsonObject
                    assertEquals(setOf("correct_count", "total", "completed_at"), body.keys)
                    assertEquals(1, body.getValue("correct_count").jsonPrimitive.int)
                    assertEquals(2, body.getValue("total").jsonPrimitive.int)
                    assertEquals(PENDING.completedAt, body.getValue("completed_at").jsonPrimitive.content)
                }
            }
        }

    @Test
    fun afterTheCompletionTodayShowsTheLessonCompletedAndTheNextOneHighlighted() =
        runTest {
            // Lista do contrato: 2 concluídas e a 3ª é a próxima.
            val lessons = contractLessons()
            val third = lessons[2].id
            val repository = FakeLessonsRepository(ApiResult.Success(lessons))
            val completed = MutableStateFlow<Set<String>>(emptySet())
            val loaded = TodayViewModel(repository, FakeConnectivityMonitor(online = true), completed)
            advanceUntilIdle()
            val before = loaded.uiState.value as TodayUiState.Feed
            assertEquals(2, before.initialPage)

            // A conclusão da 3ª chega (na hora, com ou sem rede): ela fica concluída e a 4ª em destaque.
            completed.value = setOf(third)
            advanceUntilIdle()
            val after = loaded.uiState.value as TodayUiState.Feed
            assertTrue(after.lessons[2].completed)
            assertEquals("a próxima fica em destaque: o feed volta para ela", 3, after.initialPage)

            // Refazer uma lição já concluída não muda a próxima.
            val redo = feedStateOf(lessons, setOf(lessons[0].id)) as TodayUiState.Feed
            assertEquals(2, redo.initialPage)

            // A lista nova do servidor, já com a conclusão, dá o mesmo resultado.
            val fromServer =
                contractLessons(listOf(LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.COMPLETED, LessonStatus.NEXT))
            assertEquals(after, feedStateOf(fromServer, setOf(third)))
        }

    @Test
    fun lessonCompletedGoesOutOnlyWithConsentAndWithoutPersonalData() =
        runTest {
            val sdk = RecordingSdk()
            val analytics = ConsentGatedAnalyticsController(sdk)
            val denied = ExerciseFlowHarness(this)
            denied.finishWithOneOfTwo()
            // A lição entrega o evento sempre ao controlador; ele só passa ao SDK com consentimento.
            val event = denied.events.last(LessonEvents.LESSON_COMPLETED)
            assertEquals(
                "só a lição, os acertos e o total",
                mapOf(LessonEvents.PROP_LESSON_ID to denied.detail.id, LessonEvents.PROP_CORRECT_COUNT to 1, LessonEvents.PROP_TOTAL to 2),
                event,
            )
            assertEquals(1, denied.events.names.count { it == LessonEvents.LESSON_COMPLETED })

            analytics.capture(LessonEvents.LESSON_COMPLETED, event)
            assertTrue("sem consentimento, nada sai", sdk.captured.isEmpty())

            analytics.setEnabled(true)
            analytics.capture(LessonEvents.LESSON_COMPLETED, event)
            assertEquals(listOf(LessonEvents.LESSON_COMPLETED to event), sdk.captured)

            analytics.setEnabled(false)
            analytics.capture(LessonEvents.LESSON_COMPLETED, event)
            assertEquals(1, sdk.captured.size)
            assertNull(sdk.captured.single().second["installation_id"])
        }

    private class ScriptedSender(
        val answers: MutableList<ApiResult<LessonCompletionDto>> = mutableListOf(),
        var fallback: ApiResult<LessonCompletionDto> = ApiResult.Success(SERVER_COMPLETION),
    ) : CompletionSender {
        val sent = mutableListOf<PendingCompletion>()

        override suspend fun send(completion: PendingCompletion): ApiResult<LessonCompletionDto> {
            sent += completion
            return if (answers.isEmpty()) fallback else answers.removeAt(0)
        }
    }

    private class RecordingSdk : AnalyticsSdk {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()
        private var on = false

        override fun start(): Boolean = true

        override fun optIn() {
            on = true
        }

        override fun optOut() {
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event to properties
        }
    }

    private fun json(
        status: Int,
        body: String,
    ): MockResponse =
        MockResponse
            .Builder()
            .code(status)
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()

    private companion object {
        const val KEY = "b3e1f0a2-7c4d-4e9a-8f21-5d6c7b8a9e01"
        const val LESSON_ID = "0197c9e0-1a00-7000-8000-000000000003"

        val PENDING =
            PendingCompletion(
                lessonId = LESSON_ID,
                idempotencyKey = KEY,
                correctCount = 1,
                total = 2,
                completedAt = "2026-11-28T12:06:00Z",
            )

        val SERVER_COMPLETION =
            LessonCompletionDto(
                id = "0197c9e0-8a00-7000-8000-000000000001",
                lessonId = LESSON_ID,
                correctCount = 1,
                total = 2,
                completedAt = "2026-11-28T12:06:00Z",
            )

        const val COMPLETION_JSON =
            """{"id":"0197c9e0-8a00-7000-8000-000000000001","lesson_id":"$LESSON_ID","correct_count":1,"total":2,"completed_at":"2026-11-28T12:06:00Z"}"""

        const val SESSION =
            """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"token","token_type":"Bearer","expires_at":"2026-12-28T12:00:00Z"}"""
    }
}
