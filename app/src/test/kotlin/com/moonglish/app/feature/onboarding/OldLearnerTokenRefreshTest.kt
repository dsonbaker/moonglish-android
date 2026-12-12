package com.moonglish.app.feature.onboarding

import com.moonglish.app.AppOpening
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.learner.StoredLearner
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DailyProgressStore
import com.moonglish.app.data.progress.NetworkProgressRemote
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.ONBOARDING_ZONE
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.httpError
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Teste de nível, correção 02g (M1 da revisão de padrões): na abertura, a meta diária ([AppOpening] liga o
 * [DailyProgressRepository]) conversa com o servidor antes de a primeira abertura existir, sobre o mesmo
 * [LearnerRepository]. Com o token do aluno antigo vencido (ou recusado), essa conversa renova o token antes de a
 * abertura ler o aparelho. O aluno antigo continua antigo e abre em Hoje, mesmo com o `GET /v1/progress` falhando;
 * a instalação nova continua indo à S-02.
 */
class OldLearnerTokenRefreshTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class MemoryDailyProgressStore : DailyProgressStore {
        var stored = DailyProgressSnapshot()

        override suspend fun read(): DailyProgressSnapshot = stored

        override suspend fun write(snapshot: DailyProgressSnapshot) {
            stored = snapshot
        }
    }

    /** O aluno de antes do teste de nível com o token vencido no [TEST_NOW]; o servidor já conhece a instalação. */
    private fun oldLearnerWithExpiredToken(): OnboardingRig =
        OnboardingRig().apply {
            val session = checkNotNull(OLD_LEARNER.session).copy(expiresAt = Instant.parse("2026-11-28T12:00:00Z"))
            sessions.stored = StoredLearner(installationId = OLD_LEARNER.installationId, session = session)
            api.knowInstallation(checkNotNull(OLD_LEARNER.installationId))
            api.progressResponse = { throw httpError(SERVER_ERROR) }
        }

    /** A abertura do app como em [com.moonglish.app.MainActivity]: a meta diária começa antes da primeira abertura. */
    private fun TestScope.openApp(
        rig: OnboardingRig,
        learner: LearnerRepository,
    ): DailyProgressRepository {
        val dailyProgress =
            DailyProgressRepository(
                store = MemoryDailyProgressStore(),
                remote = NetworkProgressRemote(api = rig.api, learner = learner, json = NetworkModule.json),
                events = RecordingAnalyticsEvents(),
                scope = backgroundScope,
                isOnline = rig.connectivity::isOnline,
                queuedCompletionKeys = { emptySet() },
                online = rig.connectivity.online,
                clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
                zone = { ONBOARDING_ZONE },
                watchMidnight = false,
            )
        AppOpening(dailyProgress) {}.onActivityCreated()
        return dailyProgress
    }

    @Test
    fun oldLearnerWhoseExpiredTokenIsRenewedByTheDailyGoalStillOpensOnToday() =
        runTest {
            val rig = oldLearnerWithExpiredToken()
            val learner = rig.newLearner()

            val dailyProgress = openApp(rig, learner)
            // A meta diária anda no escopo de fundo: `runCurrent`, porque `advanceUntilIdle` não espera por ele.
            runCurrent()
            // A meta diária renovou o token (mesma instalação, 200) e o progresso falhou, tudo antes da abertura.
            assertEquals(1, rig.api.anonymousRequests.size)
            assertEquals(
                OLD_LEARNER.installationId,
                rig.api.anonymousRequests
                    .single()
                    .installationId,
            )
            assertNotEquals(
                OLD_LEARNER.session?.accessToken,
                rig.sessions.stored.session
                    ?.accessToken,
            )
            assertEquals(ProgressSyncState.FAILED, dailyProgress.syncState.value)
            assertEquals(1, rig.api.progressCalls)

            val vm = rig.viewModel(learner)
            val seen = mutableListOf<OnboardingUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { seen += it } }
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertTrue(seen.none { it is OnboardingUiState.Welcome || it is OnboardingUiState.Placement })
            assertEquals(StoredOnboarding(completed = true), rig.store.stored)
            // A abertura não pediu o progresso nem outro token.
            assertEquals(1, rig.api.progressCalls)
            assertEquals(1, rig.api.anonymousRequests.size)
        }

    @Test
    fun oldLearnerWhoseTokenIsRefusedAndRenewedByTheDailyGoalStillOpensOnToday() =
        runTest {
            // Token ainda válido no aparelho, mas o servidor recusa (401): a meta diária renova e tenta de novo.
            val rig = OnboardingRig().apply { sessions.stored = OLD_LEARNER }
            rig.api.knowInstallation(checkNotNull(OLD_LEARNER.installationId))
            rig.api.progressResponse = { throw httpError(UNAUTHORIZED) }
            val learner = rig.newLearner()

            openApp(rig, learner)
            runCurrent()
            assertEquals(1, rig.api.anonymousRequests.size)

            val vm = rig.viewModel(learner)
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(StoredOnboarding(completed = true), rig.store.stored)
        }

    @Test
    fun newInstallationWhoseLearnerIsCreatedByTheDailyGoalStillOpensOnWelcome() =
        runTest {
            val rig = OnboardingRig()
            rig.api.progressResponse = { throw httpError(SERVER_ERROR) }
            val learner = rig.newLearner()

            openApp(rig, learner)
            runCurrent()
            // A meta diária criou o aluno (201) antes da abertura.
            assertEquals(1, rig.api.anonymousRequests.size)
            assertTrue(learner.createdInThisProcess)

            val vm = rig.viewModel(learner)
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)
            assertEquals(StoredOnboarding(), rig.store.stored)
            assertEquals(1, rig.api.anonymousRequests.size)
        }

    private companion object {
        const val SERVER_ERROR = 500
        const val UNAUTHORIZED = 401
    }
}
