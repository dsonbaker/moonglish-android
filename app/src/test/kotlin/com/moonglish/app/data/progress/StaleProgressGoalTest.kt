package com.moonglish.app.data.progress

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.DayProgressDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.onboarding.GoalOutcome
import com.moonglish.app.data.onboarding.NetworkOnboardingRemote
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.InMemoryOnboardingStore
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Teste de nível, correção 02g (M3 da revisão de padrões): a meta escolhida na S-04 ("Fazer a primeira lição")
 * chega à meta diária pela resposta do `PATCH /v1/progress/settings` ([DailyProgressRepository.onServerProgress]).
 * Um `GET /v1/progress` (ou o envio do fuso) que a meta diária pediu antes dessa confirmação e que chega depois
 * dela é velho: a camada de dados descarta a resposta, e a meta nova fica. O que é pedido depois vale normalmente.
 */
class StaleProgressGoalTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    /** O dia do [TEST_NOW] em São Paulo. */
    private val day = "2026-11-29"

    private class MemoryStore : DailyProgressStore {
        var stored = DailyProgressSnapshot()

        override suspend fun read(): DailyProgressSnapshot = stored

        override suspend fun write(snapshot: DailyProgressSnapshot) {
            stored = snapshot
        }
    }

    /** O progresso da meta diária; com um portão, a resposta fica "a caminho" até o teste soltar. */
    private class GatedRemote(
        var progress: ProgressDto,
    ) : ProgressRemote {
        var progressGate: CompletableDeferred<ProgressDto>? = null
        var settingsGate: CompletableDeferred<ProgressDto>? = null
        var progressCalls = 0
        val settingsCalls = mutableListOf<ProgressSettingsRequestDto>()

        override suspend fun progress(): ApiResult<ProgressDto> {
            progressCalls++
            val gate = progressGate?.also { progressGate = null }
            return ApiResult.Success(gate?.await() ?: progress)
        }

        override suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> {
            settingsCalls += request
            val gate = settingsGate?.also { settingsGate = null } ?: error("sem resposta para o envio do fuso")
            return ApiResult.Success(gate.await())
        }
    }

    private fun dto(
        goal: Int,
        timezone: String = "America/Sao_Paulo",
        lessons: Int = 0,
        completed: Boolean = false,
    ) = ProgressDto(
        dailyGoal = goal,
        timezone = timezone,
        today = DayProgressDto(date = day, lessonsCompleted = lessons, goalMet = false),
        cefrLevel = "A1",
        // Só a resposta da meta da S-04 vem com a primeira abertura concluída.
        onboardingCompleted = completed,
    )

    private class Setup(
        val dailyProgress: DailyProgressRepository,
        val store: MemoryStore,
        val remote: GatedRemote,
        val onboarding: OnboardingRepository,
    )

    /** A meta diária e a S-04 do mesmo processo, como no app: a resposta da S-04 vai para a meta diária. */
    private fun TestScope.setup(remote: GatedRemote): Setup {
        val online = MutableStateFlow(true)
        val store = MemoryStore()
        val dailyProgress =
            DailyProgressRepository(
                store = store,
                remote = remote,
                events = RecordingAnalyticsEvents(),
                scope = backgroundScope,
                isOnline = { online.value },
                queuedCompletionKeys = { emptySet() },
                online = online,
                clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
                zone = { saoPaulo },
                watchMidnight = false,
            )
        val api =
            FakeMoonglishApi().apply {
                settingsResponse = { request ->
                    dto(goal = checkNotNull(request.dailyGoal), completed = true)
                }
            }
        val learner =
            LearnerRepository(api = api, store = InMemoryLearnerSessionStore(OLD_LEARNER), clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC))
        val onboarding =
            OnboardingRepository(
                remote = NetworkOnboardingRemote(api = api, learner = learner, json = NetworkModule.json),
                store = InMemoryOnboardingStore(StoredOnboarding(level = PlacementLevel.A1)),
                isOnline = { online.value },
                onProgressSaved = dailyProgress::onServerProgress,
                zone = { saoPaulo },
            )
        return Setup(dailyProgress, store, remote, onboarding)
    }

    @Test
    fun progressRequestedBeforeTheGoalIsConfirmedDoesNotOverwriteTheNewGoal() =
        runTest {
            val gate = CompletableDeferred<ProgressDto>()
            val s = setup(GatedRemote(dto(goal = OLD_GOAL)).apply { progressGate = gate })
            s.dailyProgress.start()
            runCurrent()
            // O GET da abertura está a caminho.
            assertEquals(1, s.remote.progressCalls)

            assertEquals(GoalOutcome.Saved, s.onboarding.completeOnboarding(s.onboarding.goalRequest(NEW_GOAL)))
            assertEquals(NEW_GOAL, s.dailyProgress.today.value.goal)

            // A resposta velha chega depois da confirmação, com a meta de antes e outro número de lições.
            gate.complete(dto(goal = OLD_GOAL, lessons = 2))
            runCurrent()

            assertEquals(NEW_GOAL, s.dailyProgress.current.dailyGoal)
            assertEquals(NEW_GOAL, s.dailyProgress.today.value.goal)
            assertEquals(0, s.dailyProgress.today.value.completed)
            assertEquals(NEW_GOAL, s.store.stored.dailyGoal)
            assertEquals(ProgressSyncState.FRESH, s.dailyProgress.syncState.value)
        }

    @Test
    fun progressRequestedAfterTheConfirmationStillCounts() =
        runTest {
            val gate = CompletableDeferred<ProgressDto>()
            val s = setup(GatedRemote(dto(goal = OLD_GOAL)).apply { progressGate = gate })
            s.dailyProgress.start()
            runCurrent()
            s.onboarding.completeOnboarding(s.onboarding.goalRequest(NEW_GOAL))
            gate.complete(dto(goal = OLD_GOAL))
            runCurrent()

            // A meta mudou depois em outro lugar (outro aparelho do mesmo aluno): o GET pedido agora vale.
            s.remote.progress = dto(goal = 2, lessons = 1)
            s.dailyProgress.refreshFromServer()
            runCurrent()

            assertEquals(2, s.remote.progressCalls)
            assertEquals(2, s.dailyProgress.current.dailyGoal)
            assertEquals(1, s.dailyProgress.today.value.completed)
        }

    @Test
    fun timezoneSentBeforeTheGoalIsConfirmedDoesNotOverwriteTheNewGoal() =
        runTest {
            val settingsGate = CompletableDeferred<ProgressDto>()
            // O servidor tem outro fuso: depois do GET, a meta diária envia o do celular.
            val s = setup(GatedRemote(dto(goal = OLD_GOAL, timezone = "UTC")).apply { this.settingsGate = settingsGate })
            s.dailyProgress.start()
            runCurrent()
            assertEquals(1, s.remote.settingsCalls.size)

            s.onboarding.completeOnboarding(s.onboarding.goalRequest(NEW_GOAL))
            settingsGate.complete(dto(goal = OLD_GOAL))
            runCurrent()

            assertEquals(NEW_GOAL, s.dailyProgress.current.dailyGoal)
            assertEquals(NEW_GOAL, s.dailyProgress.today.value.goal)
        }

    private companion object {
        /** A meta que o servidor tinha antes da S-04 (o padrão). */
        const val OLD_GOAL = 3

        /** A meta escolhida na S-04. */
        const val NEW_GOAL = 1
    }
}
