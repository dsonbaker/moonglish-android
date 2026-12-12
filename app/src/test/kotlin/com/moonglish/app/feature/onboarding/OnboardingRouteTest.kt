package com.moonglish.app.feature.onboarding

import com.moonglish.app.data.network.AnonymousLearnerRequest
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.onboarding.OpeningRoute
import com.moonglish.app.data.onboarding.OpeningRules
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.httpError
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Ticket 02 do Teste de nível, subtarefa d, critério C1: a rota da abertura (decisão L7, spec 13b; contrato da
 * 02c, `GET /v1/progress` com `cefr_level` e `onboarding_completed`; plano de teste TN-02-17).
 *
 * A abertura é montada como no app ([OnboardingRig]): aluno anônimo, chamadas reais e a API falsa no lugar da
 * rede. Cada `rig.viewModel()` é um processo novo no mesmo aparelho.
 */
class OnboardingRouteTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /**
     * Aluno desta versão: sessão e estado de primeira abertura guardados por um processo anterior. A rota sai
     * do servidor.
     */
    private fun learnerRig(progress: () -> ProgressDto): OnboardingRig =
        OnboardingRig().apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = progress
        }

    /** Aparelho de antes do teste de nível: sessão guardada e nenhum estado de primeira abertura (02d2, C4). */
    private fun oldLearnerRig(progress: () -> ProgressDto): OnboardingRig =
        OnboardingRig().apply {
            sessions.stored = OLD_LEARNER
            api.progressResponse = progress
        }

    @Test
    fun learnerWithoutLevelOpensOnWelcome() =
        runTest {
            val rig = learnerRig { progressDto(cefrLevel = null, completed = false) }

            val vm = rig.viewModel()
            assertEquals(OnboardingUiState.Opening, vm.uiState.value)
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)
            assertEquals(1, rig.api.progressCalls)
        }

    @Test
    fun levelWithoutCompletedOpeningOpensTheResultWithGoalThreeMarked() =
        runTest {
            // L2: o app fechou na S-04 antes de gravar a meta; o nível continua gravado no servidor.
            val rig = learnerRig { progressDto(cefrLevel = "A1", completed = false) }

            val vm = rig.viewModel()
            advanceUntilIdle()

            val state = vm.uiState.value as OnboardingUiState.LevelResult
            assertEquals(PlacementLevel.A1, state.level)
            assertEquals(3, state.goal)
            assertEquals(StoredOnboarding(completed = false, level = PlacementLevel.A1), rig.store.stored)
        }

    @Test
    fun completedOpeningGoesToToday() =
        runTest {
            val rig = learnerRig { progressDto(cefrLevel = "B1", completed = true) }

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
        }

    @Test
    fun newLearnerCreatedWith201GoesStraightToWelcomeWithoutAskingTheProgress() =
        runTest {
            val rig = OnboardingRig()
            rig.api.progressResponse = { error("a abertura do aluno novo não pede o progresso") }

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)
            assertEquals(1, rig.api.anonymousRequests.size)
            assertTrue(rig.learner.createdInThisProcess)
            assertEquals(0, rig.api.progressCalls)
        }

    @Test
    fun learnerThatAlreadyExisted200WithoutLevelIsAskedToTheServer() =
        runTest {
            // Mesmo installation_id, sem sessão guardada: o servidor responde 200, e a rota sai do progresso.
            val rig = OnboardingRig()
            rig.sessions.stored = OLD_LEARNER.copy(session = null)
            rig.api.createAnonymousLearner(AnonymousLearnerRequest(OLD_LEARNER.installationId!!))
            rig.api.progressResponse = { progressDto(cefrLevel = "A1", completed = false) }

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A1), vm.uiState.value)
            assertEquals(1, rig.api.progressCalls)
        }

    @Test
    fun oldLearnerWithA2AndCompletedGoesToTodayAsBeforeAndLaterOpensOfflineStillGoToToday() =
        runTest {
            // Aluno de antes do teste (migração: A2 e primeira abertura concluída): sem S-02, S-03 nem S-04.
            val rig = oldLearnerRig { progressDto(cefrLevel = "A2", completed = true) }

            val first = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, first.uiState.value)
            assertEquals(true, rig.store.stored?.completed)

            // Próxima abertura sem rede: Hoje, que mostra o próprio "Sem internet". Nada é pedido ao servidor.
            rig.connectivity.setOnline(false)
            val calls = rig.api.progressCalls
            val offline = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, offline.uiState.value)
            assertEquals(calls, rig.api.progressCalls)
        }

    @Test
    fun serverWithoutTheNewFieldsKeepsOpeningToday() {
        // Servidor de antes da 02c: sem `cefr_level` nem `onboarding_completed`. A abertura segue como antes.
        assertEquals(OpeningRoute.Today, OpeningRules.routeOf(progressDto(cefrLevel = null, completed = null)))
        assertNull(OpeningRules.routeOf(progressDto(cefrLevel = "C1", completed = false)))
    }

    @Test
    fun firstOpenWithoutNetworkShowsTheWelcomeOfflineStateWithRetry() =
        runTest {
            val rig = OnboardingRig()
            rig.connectivity.setOnline(false)

            val vm = rig.viewModel()
            advanceUntilIdle()

            val state = vm.uiState.value as OnboardingUiState.Welcome
            assertEquals(FailureNotice.OFFLINE, state.notice)
            assertEquals(0, rig.api.anonymousRequests.size)

            // "Tentar de novo" ainda sem rede: a faixa fica (anunciada de novo) e nada avança.
            vm.onStart()
            advanceUntilIdle()
            val again = vm.uiState.value as OnboardingUiState.Welcome
            assertEquals(FailureNotice.OFFLINE, again.notice)
            assertEquals(state.noticeCount + 1, again.noticeCount)
            assertEquals(0, rig.api.anonymousRequests.size)

            // A rede volta: a faixa some sozinha e a rota sai (aluno novo, S-02); nada avança sem toque.
            rig.connectivity.setOnline(true)
            advanceUntilIdle()
            val back = vm.uiState.value as OnboardingUiState.Welcome
            assertNull(back.notice)
            assertEquals(false, back.consentSheet)
            assertEquals(1, rig.api.anonymousRequests.size)

            // Com a rede, "Começar" segue: a S-40 primeiro (consentimento ainda não respondido).
            vm.onStart()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Welcome(consentSheet = true), vm.uiState.value)
        }

    @Test
    fun openingWithoutNetworkAfterTheLevelWasSavedShowsTheResultAgain() =
        runTest {
            // L2: o nível foi gravado e a meta não; o app abre sem rede na S-04 com o nível guardado.
            val rig = learnerRig { progressDto(cefrLevel = "A1", completed = false) }
            rig.store.stored = StoredOnboarding(completed = false, level = PlacementLevel.A1)
            rig.connectivity.setOnline(false)

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A1), vm.uiState.value)
            assertEquals(0, rig.api.progressCalls)
        }

    @Test
    fun oldLearnerOpeningWithoutNetworkForTheFirstTimeGoesStraightToToday() =
        runTest {
            // Decisão do dono (02d2, C4): aparelho com aluno de antes desta versão conta como primeira abertura
            // concluída. Sem rede na primeira abertura depois da atualização: Hoje, sem S-02 nem S-40. Antes
            // (02d) este teste fixava a S-02 com "Sem internet" até a rede voltar.
            val rig = oldLearnerRig { progressDto(cefrLevel = "A2", completed = true) }
            rig.connectivity.setOnline(false)

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(StoredOnboarding(completed = true), rig.store.stored)
            assertEquals(0, rig.api.progressCalls)
        }

    @Test
    fun serverErrorAtOpeningShowsTheWelcomeAndStartAsksAgain() =
        runTest {
            val rig = learnerRig { throw httpError(500) }

            val vm = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)

            // "Começar" pergunta de novo; o servidor continua falhando: o teste não começa e a faixa diz o que fazer.
            vm.onStart()
            advanceUntilIdle()
            val failed = vm.uiState.value as OnboardingUiState.Welcome
            assertEquals(FailureNotice.ERROR, failed.notice)

            // Agora o servidor responde que a primeira abertura já foi concluída: Hoje.
            rig.api.progressResponse = { progressDto(cefrLevel = "A2", completed = true) }
            vm.onStart()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, vm.uiState.value)
        }
}
