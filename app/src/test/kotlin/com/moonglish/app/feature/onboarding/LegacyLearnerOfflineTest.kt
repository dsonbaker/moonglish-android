package com.moonglish.app.feature.onboarding

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.onboarding.DataStoreOnboardingStore
import com.moonglish.app.data.onboarding.NetworkOnboardingRemote
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.OpeningRoute
import com.moonglish.app.data.onboarding.RouteResolution
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.ZoneOffset

/**
 * Teste de nível, correção 02d2, critério C4 (decisão do dono): o aparelho que já tinha aluno salvo antes desta
 * versão (token do aluno anônimo guardado e nenhum estado de primeira abertura) conta como primeira abertura
 * concluída e abre em Hoje, também sem rede ou com o servidor lento, sem S-02 nem S-40. A instalação nova grava
 * o estado antes de o token nascer e continua indo para a S-02.
 */
class LegacyLearnerOfflineTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    /** Aparelho atualizado: sessão de antes desta versão e o arquivo de primeira abertura ainda inexistente. */
    private fun legacyDevice(): OnboardingRig = OnboardingRig().apply { sessions.stored = OLD_LEARNER }

    @Test
    fun deviceWithTokenAndNoStateOpensOfflineOnTodayWithoutWelcomeOrConsent() =
        runTest {
            val rig = legacyDevice()
            rig.connectivity.setOnline(false)

            val vm = rig.viewModel()
            // Todos os estados que a abertura mostrou, para provar que nem a S-02 nem a S-40 passaram pela tela.
            val seen = mutableListOf<OnboardingUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { seen += it } }
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertTrue(seen.none { it is OnboardingUiState.Welcome || it is OnboardingUiState.Placement })
            assertEquals(OnboardingUiState.Today, seen.last())
            assertEquals(StoredOnboarding(completed = true), rig.store.stored)
            // Sem S-40: a aparição não foi gasta nem a escolha mudou.
            assertEquals(0, rig.consent.current.dismissals)
            assertEquals(0, rig.api.progressCalls)
            assertEquals(0, rig.api.anonymousRequests.size)

            // Próximas aberturas, com ou sem rede: Hoje, sem perguntar ao servidor.
            rig.connectivity.setOnline(true)
            val next = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, next.uiState.value)
            assertEquals(0, rig.api.progressCalls)
        }

    @Test
    fun deviceWithTokenAndNoStateOpensOnTodayWithASlowServer() =
        runTest {
            val rig = legacyDevice()
            // O servidor não responde: nem o progresso nem o aluno anônimo.
            rig.api.progressResponse = { error("a abertura do aparelho antigo não pede o progresso") }

            val vm = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(0, rig.api.progressCalls)
        }

    @Test
    fun newInstallationStillOpensOnWelcomeAndLaterOpeningsKeepAskingTheServer() =
        runTest {
            val rig = OnboardingRig()
            rig.api.progressResponse = { progressDto(cefrLevel = null, completed = false) }

            val first = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Welcome(), first.uiState.value)
            assertTrue(rig.learner.createdInThisProcess)
            assertEquals(StoredOnboarding(), rig.store.stored)

            // Processo novo: o token já existe, mas nasceu nesta versão, depois do estado. Continua sem nível.
            val reopened = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Welcome(), reopened.uiState.value)
            assertEquals(StoredOnboarding(), rig.store.stored)
            assertEquals(1, rig.api.progressCalls)
        }

    @Test
    fun newInstallationOfflineStillOpensOnWelcomeAndThenTheTokenDoesNotCountAsOld() =
        runTest {
            val rig = OnboardingRig()
            rig.connectivity.setOnline(false)

            val offline = rig.viewModel()
            advanceUntilIdle()
            assertEquals(FailureNotice.OFFLINE, (offline.uiState.value as OnboardingUiState.Welcome).notice)
            assertEquals(StoredOnboarding(), rig.store.stored)

            // A rede volta e o aluno nasce (201). Na próxima abertura sem rede, a S-02 de novo, não Hoje.
            rig.connectivity.setOnline(true)
            advanceUntilIdle()
            assertEquals(1, rig.api.anonymousRequests.size)
            rig.connectivity.setOnline(false)
            val next = rig.viewModel()
            advanceUntilIdle()
            assertTrue(next.uiState.value is OnboardingUiState.Welcome)
        }

    @Test
    fun tokenCreatedInThisProcessBeforeTheFirstReadIsNotAnOldDevice() =
        runTest {
            // Outra parte do app (o progresso diário) cria o aluno antes de a abertura ler o estado.
            val rig = OnboardingRig()
            val vm = rig.viewModel()
            rig.learner.accessToken()

            advanceUntilIdle()

            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)
            assertEquals(StoredOnboarding(), rig.store.stored)
        }

    @Test
    fun dataStoreWithoutStateIsRecognizedAndTheFirstReadIsSaved() =
        runTest {
            val store =
                DataStoreOnboardingStore(
                    PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("onboarding.preferences_pb") },
                )
            assertNull(store.read())

            val api = FakeMoonglishApi()
            val learner =
                LearnerRepository(
                    api = api,
                    store = InMemoryLearnerSessionStore(OLD_LEARNER),
                    clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
                )
            val repository =
                OnboardingRepository(
                    remote = NetworkOnboardingRemote(api = api, learner = learner, json = NetworkModule.json),
                    store = store,
                    isOnline = { false },
                )

            assertEquals(RouteResolution.Resolved(OpeningRoute.Today), repository.resolveRoute())
            assertEquals(StoredOnboarding(completed = true), store.read())
        }
}
