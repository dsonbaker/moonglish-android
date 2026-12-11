package com.moonglish.app.data.progress

import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.ProgressEvents
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.completions.CompletionRecorder
import com.moonglish.app.data.completions.PendingCompletion
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.DayProgressDto
import com.moonglish.app.data.network.ExerciseAttemptResultDto
import com.moonglish.app.data.network.LessonCompletionDto
import com.moonglish.app.data.network.LessonCompletionRequestDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * Ticket 02 do Progresso diário, rede: o contrato (`getProgress`, `updateProgressSettings`, `xp_earned`,
 * `local_date`, `daily_goal` e `day` da conclusão), a meta mudada com e sem rede (com `changed_at` só na
 * fila), o fuso enviado quando difere do servidor, os números do servidor vencendo os do aparelho e o
 * `daily_goal_met` uma vez por dia, só com consentimento e sem dado pessoal.
 */
class DailyGoalSyncTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    /** 12:00 de 10/12/2026 em São Paulo. */
    private val now = Instant.parse("2026-12-10T15:00:00Z")
    private val day = LocalDate.parse("2026-12-10")

    private class MemoryStore(
        var stored: DailyProgressSnapshot = DailyProgressSnapshot(),
    ) : DailyProgressStore {
        override suspend fun read(): DailyProgressSnapshot = stored

        override suspend fun write(snapshot: DailyProgressSnapshot) {
            stored = snapshot
        }
    }

    /** As duas chamadas, com as respostas que o teste mandar; sem resposta, falha de rede. */
    private class FakeRemote : ProgressRemote {
        var progress: ApiResult<ProgressDto> = ApiResult.Failure(ApiError.Network)
        val settingsAnswers = mutableListOf<ApiResult<ProgressDto>>()
        var settingsFallback: (ProgressSettingsRequestDto) -> ApiResult<ProgressDto> = { ApiResult.Failure(ApiError.Network) }
        var progressCalls = 0
        val settingsCalls = mutableListOf<ProgressSettingsRequestDto>()

        /** Roda enquanto o progresso está "a caminho": outra resposta pode chegar no meio. */
        var duringProgress: () -> Unit = {}

        override suspend fun progress(): ApiResult<ProgressDto> {
            progressCalls++
            duringProgress()
            return progress
        }

        override suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> {
            settingsCalls += request
            return if (settingsAnswers.isEmpty()) settingsFallback(request) else settingsAnswers.removeAt(0)
        }
    }

    private fun progressDto(
        goal: Int = 3,
        timezone: String = "America/Sao_Paulo",
        lessons: Int = 0,
        met: Boolean = false,
    ) = ProgressDto(dailyGoal = goal, timezone = timezone, today = DayProgressDto(day.toString(), lessons, met))

    private class Setup(
        val repository: DailyProgressRepository,
        val remote: FakeRemote,
        val store: MemoryStore,
        val events: RecordingAnalyticsEvents,
        val online: MutableStateFlow<Boolean>,
    )

    private fun TestScope.setup(
        online: Boolean = true,
        zone: ZoneId = saoPaulo,
        stored: DailyProgressSnapshot = DailyProgressSnapshot(),
        remote: FakeRemote = FakeRemote().apply { progress = ApiResult.Success(progressDto()) },
        events: RecordingAnalyticsEvents = RecordingAnalyticsEvents(),
    ): Setup {
        val connection = MutableStateFlow(online)
        val store = MemoryStore(stored)
        val repository =
            DailyProgressRepository(
                store = store,
                remote = remote,
                events = events,
                scope = backgroundScope,
                isOnline = { connection.value },
                online = connection,
                clock = Clock.fixed(now, ZoneOffset.UTC),
                zone = { zone },
                watchMidnight = false,
            )
        repository.start()
        runCurrent()
        return Setup(repository, remote, store, events, connection)
    }

    private fun DailyProgressRepository.complete(
        lessonId: String,
        key: String = "chave-$lessonId",
    ): DailyGoalOutcome = recordCompletion(DayCompletion(key, lessonId, day))

    private fun pending(
        lessonId: String,
        key: String = "chave-$lessonId",
    ) = PendingCompletion(
        lessonId = lessonId,
        idempotencyKey = key,
        correctCount = 2,
        total = 2,
        completedAt = "2026-12-10T15:00:00.000Z",
        localDate = day.toString(),
    )

    private fun sent(
        lessonId: String,
        lessons: Int,
        met: Boolean,
        goal: Int = 3,
    ) = LessonCompletionDto(
        id = "conclusao-$lessonId",
        lessonId = lessonId,
        correctCount = 2,
        total = 2,
        completedAt = "2026-12-10T15:00:00Z",
        dailyGoal = goal,
        day = DayProgressDto(day.toString(), lessons, met),
    )

    // Contrato

    @Test
    fun theContractExamplesDecode() {
        val json = NetworkModule.json
        val progress =
            json.decodeFromString(
                ProgressDto.serializer(),
                """{"daily_goal":1,"timezone":"America/Sao_Paulo","today":{"date":"2026-12-10","lessons_completed":0,"goal_met":false},""" +
                    """"streak":{"current":0,"longest":0,"streak_freezes_available":1},"pending_notices":[],""" +
                    """"xp":{"week":0,"week_start":"2026-12-07","total":0},"lessons_completed":0,"reductions_understood":0}""",
            )
        assertEquals(ProgressDto(dailyGoal = 1, timezone = "America/Sao_Paulo", today = DayProgressDto("2026-12-10", 0, false)), progress)
        assertFalse("o fuso não aparece em log", progress.toString().contains("Sao_Paulo"))

        val completion =
            json.decodeFromString(
                LessonCompletionDto.serializer(),
                """{"id":"0197c9e0-8a00-7000-8000-000000000004","lesson_id":"0197c9e0-1a00-7000-8000-000000000003",""" +
                    """"correct_count":2,"total":2,"completed_at":"2026-12-10T15:06:00Z","daily_goal":1,""" +
                    """"day":{"date":"2026-12-10","lessons_completed":1,"goal_met":true},"streak":{"current":1,"longest":1,"streak_freezes_available":1}}""",
            )
        assertEquals(1, completion.dailyGoal)
        assertEquals(DayProgressDto("2026-12-10", 1, true), completion.day)

        val attempt =
            json.decodeFromString(
                ExerciseAttemptResultDto.serializer(),
                """{"exercise_id":"0197c9e0-4a00-7000-8000-000000000032","attempt_number":2,"correct":true,"expected_answer":"gonna","xp_earned":5}""",
            )
        assertEquals(5, attempt.xpEarned)
    }

    @Test
    fun everyCompletionCarriesTheLocalDateInThePhonesTimeZone() {
        val body = NetworkModule.json.encodeToJsonElement(LessonCompletionRequestDto.serializer(), pending("a").toRequest()).jsonObject
        assertEquals(setOf("correct_count", "total", "completed_at", "local_date"), body.keys)
        assertEquals("2026-12-10", body.getValue("local_date").jsonPrimitive.content)
    }

    @Test
    fun theLessonShowsXpAtOnceAndTheCompletionGoesWithLocalDateAndTheGoal() =
        runTest {
            // TEST_NOW é 12:00 UTC de 29/11 e já 02:00 de 30/11 em Kiritimati (UTC+14): vale o dia do fuso do celular.
            val recorded = mutableListOf<DayCompletion>()
            val completions = mutableListOf<PendingCompletion>()
            val lesson =
                ExerciseFlowHarness(
                    this,
                    recordCompletion =
                        object : CompletionRecorder {
                            override suspend fun record(completion: PendingCompletion): CompletionDelivery {
                                completions += completion
                                return CompletionDelivery.SENT
                            }

                            override suspend fun awaitDelivered(idempotencyKey: String) = Unit
                        },
                    zone = { ZoneId.of("Pacific/Kiritimati") },
                    dailyGoal =
                        DailyGoalRecorder { completion ->
                            recorded += completion
                            DailyGoalOutcome(completedToday = 1, goal = 1, metNow = true)
                        },
                )
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            assertEquals("acerto de primeira: +10 XP na hora", 10, lesson.progress.outcomeXp)
            lesson.waitFeedback()
            lesson.next()
            assertNull(lesson.progress.outcomeXp)
            lesson.type("want")
            assertEquals("erro: 0 XP", 0, lesson.progress.outcomeXp)
            lesson.waitFeedback()
            lesson.next()
            lesson.repeatExercise()
            lesson.type("gonna")
            assertEquals("acerto na volta: +5 XP", 5, lesson.progress.outcomeXp)
            lesson.waitFeedback()
            lesson.next()

            assertEquals("a S-11 soma o XP da lição", 15, lesson.progress.xpEarned)
            val localDate = LocalDate.parse("2026-11-30")
            assertEquals(listOf(DayCompletion(completions.single().idempotencyKey, lesson.detail.id, localDate)), recorded)
            assertEquals(localDate.toString(), completions.single().localDate)
            assertEquals(DailyGoalOutcome(completedToday = 1, goal = 1, metNow = true), lesson.state.dailyGoal)
            assertEquals(LocalDate.parse("2026-11-29"), DailyGoalRules.localDate(TEST_NOW, ZoneOffset.UTC))
        }

    @Test
    fun theServersXpEarnedWinsOverTheDevicesRule() =
        runTest {
            val lesson = ExerciseFlowHarness(this)
            // Lição refeita: o servidor diz 0 XP para um exercício já acertado antes.
            val grade = lesson.server
            lesson.server = { attempt -> grade(attempt)?.copy(xpEarned = 0) }
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            assertEquals(0, lesson.progress.outcomeXp)
        }

    @Test
    fun theNetworkCallsFollowTheContract() =
        runTest {
            MockWebServer().use { server ->
                server.start()
                val api = NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient())
                val learner = LearnerRepository(api, InMemoryLearnerSessionStore(), newInstallationId = { "instalacao" })
                val remote = NetworkProgressRemote(api, learner, NetworkModule.json)
                server.enqueue(json(201, SESSION))
                server.enqueue(json(200, PROGRESS_JSON))
                server.enqueue(json(200, PROGRESS_JSON))

                assertEquals(ApiResult.Success(progressDto(goal = 1)), remote.progress())
                val patched =
                    remote.updateSettings(
                        ProgressSettingsRequestDto(dailyGoal = null, timezone = "America/Manaus", changedAt = null),
                    )
                assertTrue(patched is ApiResult.Success)

                server.takeRequest(1, TimeUnit.SECONDS) // aluno anônimo
                val get = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                assertEquals("GET", get.method)
                assertEquals("/v1/progress", get.url.encodedPath)
                assertEquals("Bearer token", get.headers["Authorization"])
                val patch = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
                assertEquals("PATCH", patch.method)
                assertEquals("/v1/progress/settings", patch.url.encodedPath)
                val body = NetworkModule.json.parseToJsonElement(requireNotNull(patch.body).utf8()).jsonObject
                assertEquals("só o fuso, sem nulos", setOf("timezone"), body.keys)
                assertEquals("America/Manaus", body.getValue("timezone").jsonPrimitive.content)
            }
        }

    // Abertura e fuso

    @Test
    fun onOpeningTheTimeZoneIsSentOnlyWhenItDiffersFromTheServers() =
        runTest {
            val remote = FakeRemote().apply { progress = ApiResult.Success(progressDto(timezone = "America/Manaus")) }
            remote.settingsFallback = { ApiResult.Success(progressDto(timezone = it.timezone ?: "America/Manaus")) }
            val app = setup(remote = remote)

            assertEquals(1, remote.progressCalls)
            assertEquals(
                listOf(ProgressSettingsRequestDto(dailyGoal = null, timezone = "America/Sao_Paulo", changedAt = null)),
                remote.settingsCalls,
            )
            assertEquals("America/Sao_Paulo", app.repository.current.serverTimezone)

            // A rede volta: o servidor já tem o fuso do celular, e nada mais vai.
            remote.progress = ApiResult.Success(progressDto())
            app.online.value = false
            runCurrent()
            app.online.value = true
            runCurrent()
            assertEquals(2, remote.progressCalls)
            assertEquals(1, remote.settingsCalls.size)
        }

    @Test
    fun aFixedOffsetZoneIsNeverSent() =
        runTest {
            val remote = FakeRemote().apply { progress = ApiResult.Success(progressDto()) }
            setup(zone = ZoneOffset.ofHours(-3), remote = remote)
            assertEquals(1, remote.progressCalls)
            assertTrue(remote.settingsCalls.isEmpty())
        }

    @Test
    fun withoutNetworkNothingIsCalledAndTheStoredNumbersShow() =
        runTest {
            val stored =
                DailyProgressSnapshot(
                    dailyGoal = 2,
                    serverDays = listOf(ServerDay(day.toString(), lessonsCompleted = 1, goalMet = false)),
                )
            val app = setup(online = false, stored = stored)
            assertEquals(0, app.remote.progressCalls)
            assertEquals(DailyGoalProgress(completed = 1, goal = 2, dayMet = false), app.repository.today.value)
        }

    // Meta mudada

    @Test
    fun aGoalChangedOnlineGoesAtOnceWithoutChangedAt() =
        runTest {
            val app = setup()
            app.remote.settingsFallback = { ApiResult.Success(progressDto(goal = it.dailyGoal ?: 3)) }

            app.repository.setDailyGoal(2)
            assertEquals("vale na hora, antes da resposta", 2, app.repository.today.value.goal)
            runCurrent()

            assertEquals(ProgressSettingsRequestDto(dailyGoal = 2, timezone = null, changedAt = null), app.remote.settingsCalls.single())
            assertNull(app.repository.current.pendingGoal)
            assertEquals(2, app.store.stored.dailyGoal)
        }

    @Test
    fun aGoalChangedOfflineWaitsForTheNetworkAndGoesWithChangedAt() =
        runTest {
            val app = setup(online = false)
            app.remote.settingsFallback = { ApiResult.Success(progressDto(goal = it.dailyGoal ?: 3)) }

            app.repository.setDailyGoal(1)
            runCurrent()
            assertEquals(1, app.repository.today.value.goal)
            assertTrue(app.remote.settingsCalls.isEmpty())
            assertEquals(
                "fica guardada para depois",
                1,
                app.store.stored.pendingGoal
                    ?.goal,
            )

            app.online.value = true
            runCurrent()
            val request = app.remote.settingsCalls.single()
            assertEquals(1, request.dailyGoal)
            assertEquals(now.toString(), request.changedAt)
            assertNull(app.repository.current.pendingGoal)
            assertEquals(0, app.remote.progressCalls)
        }

    @Test
    fun aGoalThatFailsIsRetriedWithChangedAtAndAPermanentRefusalIsDropped() =
        runTest {
            val app = setup()
            app.remote.settingsAnswers += ApiResult.Failure(ApiError.Http(503, null))
            app.repository.setDailyGoal(2)
            runCurrent()
            assertNull(
                "a primeira ida é com rede: sem changed_at",
                app.remote.settingsCalls
                    .single()
                    .changedAt,
            )
            assertEquals(
                true,
                app.repository.current.pendingGoal
                    ?.queued,
            )

            app.remote.settingsAnswers += ApiResult.Failure(ApiError.Http(422, "invalid_daily_goal"))
            app.online.value = false
            runCurrent()
            app.online.value = true
            runCurrent()
            assertEquals(now.toString(), app.remote.settingsCalls[1].changedAt)
            assertNull("422 não se repete", app.repository.current.pendingGoal)
            assertEquals("a meta do aparelho fica", 2, app.repository.today.value.goal)
        }

    @Test
    fun theServersGoalIsNotAppliedOverAChangeStillQueued() =
        runTest {
            val stored =
                DailyProgressSnapshot(dailyGoal = 1, pendingGoal = PendingGoalChange(goal = 1, changedAt = now.toString(), queued = true))
            val remote = FakeRemote().apply { settingsFallback = { ApiResult.Failure(ApiError.Network) } }
            val app = setup(stored = stored, remote = remote)
            assertEquals(1, app.repository.today.value.goal)
            assertEquals(0, remote.progressCalls)
        }

    // Números do servidor

    @Test
    fun theServerNumbersReplaceTheDevicesWhenTheCompletionIsConfirmed() =
        runTest {
            val app = setup()
            app.repository.complete("a")
            app.repository.complete("b")
            assertEquals(2, app.repository.today.value.completed)

            // O servidor contou 1 só (a lição b já tinha contado hoje noutra execução): vale o dele.
            app.repository.onCompletionSent(pending("a"), sent("a", lessons = 1, met = false))
            app.repository.onCompletionSent(pending("b"), sent("b", lessons = 1, met = false))
            runCurrent()
            assertEquals(DailyGoalProgress(completed = 1, goal = 3, dayMet = false), app.repository.today.value)
        }

    @Test
    fun aRefusedCompletionLeavesTheCount() =
        runTest {
            val app = setup()
            app.repository.complete("a")
            app.repository.onCompletionDropped(pending("a"))
            assertEquals(0, app.repository.today.value.completed)
        }

    @Test
    fun aProgressAnswerRequestedBeforeAConfirmationDoesNotOverwriteToday() =
        runTest {
            val remote = FakeRemote()
            val app = setup(online = false, remote = remote)
            app.repository.complete("a")
            // A resposta do progresso foi pedida antes da confirmação e chega depois, com 0: é velha para hoje.
            remote.progress = ApiResult.Success(progressDto(lessons = 0))
            remote.duringProgress = { app.repository.onCompletionSent(pending("a"), sent("a", lessons = 1, met = false)) }
            app.repository.sync()
            assertEquals(1, app.repository.today.value.completed)
        }

    // daily_goal_met

    @Test
    fun theGoalMetEventGoesOncePerDayWithoutPersonalData() =
        runTest {
            val app = setup(online = false, stored = DailyProgressSnapshot(dailyGoal = 2))
            assertFalse(app.repository.complete("a").metNow)
            val outcome = app.repository.complete("b")
            assertTrue(outcome.metNow)
            app.repository.complete("c")
            runCurrent()

            val goalMet = app.events.events.filter { it.first == ProgressEvents.DAILY_GOAL_MET }
            assertEquals(1, goalMet.size)
            assertEquals(
                "só a meta, as lições do dia e a origem",
                mapOf(
                    ProgressEvents.PROP_DAILY_GOAL to 2,
                    ProgressEvents.PROP_LESSONS_TODAY to 2,
                    ProgressEvents.PROP_SOURCE to ProgressEvents.SOURCE_LESSON,
                ),
                goalMet.single().second,
            )
            assertEquals("a página da meta segue a lição que cumpriu", GoalStopPage("b"), app.repository.goalStop.value)
            assertEquals(day.toString(), app.store.stored.goalMetEventDate)
        }

    @Test
    fun loweringTheGoalToAReachedValueMeetsTheDayAndSendsTheEventOnce() =
        runTest {
            val app = setup()
            // As duas conclusões ainda estão na fila: o servidor não as contou.
            app.remote.settingsFallback = { ApiResult.Success(progressDto(goal = it.dailyGoal ?: 3)) }
            app.repository.complete("a")
            app.repository.complete("b")
            app.repository.setDailyGoal(2)
            runCurrent()

            assertEquals(DailyGoalProgress(completed = 2, goal = 2, dayMet = true), app.repository.today.value)
            assertNull("sem lição, sem página da meta no feed", app.repository.goalStop.value)
            assertEquals(
                ProgressEvents.SOURCE_GOAL_CHANGE,
                app.events.last(ProgressEvents.DAILY_GOAL_MET)[ProgressEvents.PROP_SOURCE],
            )
            // Voltar a 3 e a 2 de novo no mesmo dia não manda outro evento; o dia continua cumprido.
            app.repository.setDailyGoal(3)
            app.repository.setDailyGoal(2)
            runCurrent()
            assertEquals(1, app.events.names.count { it == ProgressEvents.DAILY_GOAL_MET })
            assertTrue(app.repository.today.value.dayMet)
        }

    @Test
    fun theGoalMetEventIsNotRepeatedAfterReopeningTheAppTheSameDay() =
        runTest {
            val events = RecordingAnalyticsEvents()
            val stored = DailyProgressSnapshot(dailyGoal = 1, goalMetEventDate = day.toString(), metDates = setOf(day.toString()))
            val app = setup(online = false, stored = stored, events = events)
            app.repository.complete("a")
            assertTrue(events.names.none { it == ProgressEvents.DAILY_GOAL_MET })
        }

    @Test
    fun theGoalMetEventGoesOutOnlyWithConsent() =
        runTest {
            val sdk = RecordingSdk()
            val analytics = ConsentGatedAnalyticsController(sdk)
            val connection = MutableStateFlow(false)
            val repository =
                DailyProgressRepository(
                    store = MemoryStore(DailyProgressSnapshot(dailyGoal = 1)),
                    remote = FakeRemote(),
                    events = analytics,
                    scope = backgroundScope,
                    isOnline = { connection.value },
                    online = connection,
                    clock = Clock.fixed(now, ZoneOffset.UTC),
                    zone = { saoPaulo },
                    watchMidnight = false,
                )
            repository.start()
            runCurrent()

            assertTrue(repository.complete("a").metNow)
            assertTrue("sem consentimento, nada sai", sdk.captured.isEmpty())

            analytics.setEnabled(true)
            // Outro dia, com consentimento: sai, sem fuso, data, hora nem identificador.
            val tomorrow = DayCompletion("chave-amanha", "b", day.plusDays(1))
            repository.recordCompletion(tomorrow)
            val (event, properties) = sdk.captured.single()
            assertEquals(ProgressEvents.DAILY_GOAL_MET, event)
            assertEquals(
                setOf(ProgressEvents.PROP_DAILY_GOAL, ProgressEvents.PROP_LESSONS_TODAY, ProgressEvents.PROP_SOURCE),
                properties.keys,
            )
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
        const val SESSION =
            """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"token","token_type":"Bearer","expires_at":"2026-12-28T12:00:00Z"}"""

        /** Exemplo `meta-1-sem-licao` do contrato. */
        const val PROGRESS_JSON =
            """{"daily_goal":1,"timezone":"America/Sao_Paulo","today":{"date":"2026-12-10","lessons_completed":0,"goal_met":false},""" +
                """"streak":{"current":0,"longest":0,"streak_freezes_available":1},"pending_notices":[],""" +
                """"xp":{"week":0,"week_start":"2026-12-07","total":0},"lessons_completed":0,"reductions_understood":0}"""
    }
}
