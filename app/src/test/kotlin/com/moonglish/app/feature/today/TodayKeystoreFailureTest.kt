package com.moonglish.app.feature.today

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.moonglish.app.data.learner.DataStoreLearnerSessionStore
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.NetworkLessonsRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.LessonSummaryDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ReductionSummaryDto
import com.moonglish.app.data.security.SecretCipher
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.GeneralSecurityException
import java.security.KeyStoreException
import java.security.ProviderException

/**
 * A2: o Keystore ou a cifra lançando na primeira abertura (alguns aparelhos falham ao criar a chave
 * ou ao cifrar) vira o estado de erro de Hoje, com "Tentar de novo", em vez de fechar o app. Usa a
 * cadeia real (ViewModel, repositório de lições, aluno anônimo e DataStore) com uma cifra falsa.
 */
class TodayKeystoreFailureTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeMoonglishApi()
    private val connectivity = FakeConnectivityMonitor(online = true)

    /** Cifra falsa: a partir da chamada [failFromEncryptCall] de `encrypt`, lança [failure]. */
    private class FailingCipher(
        var failure: Exception?,
        private val failFromEncryptCall: Int = 1,
    ) : SecretCipher {
        var encryptCalls = 0

        override fun encrypt(plain: String): String {
            encryptCalls++
            failure?.takeIf { encryptCalls >= failFromEncryptCall }?.let { throw it }
            return "cifrado:" + plain.reversed()
        }

        override fun decrypt(encoded: String): String? {
            failure?.let { throw it }
            return encoded.removePrefix("cifrado:").takeIf { it != encoded }?.reversed()
        }
    }

    private fun TestScope.viewModel(cipher: SecretCipher): TodayViewModel {
        val dataStore =
            PreferenceDataStoreFactory.create(scope = backgroundScope) {
                folder.root.resolve("learner_session.preferences_pb")
            }
        val store = DataStoreLearnerSessionStore(dataStore, cipher, mainDispatcherRule.testDispatcher)
        val learner = LearnerRepository(api, store, newInstallationId = { INSTALLATION_ID })
        val lessons = NetworkLessonsRepository(api, learner, NetworkModule.json)
        return TodayViewModel(lessons, connectivity)
    }

    /** O DataStore grava o arquivo fora do tempo virtual: espera o carregamento terminar. */
    private suspend fun TestScope.settledState(vm: TodayViewModel): TodayUiState {
        runCurrent()
        return vm.uiState.first { it != TodayUiState.Loading }
    }

    private fun assertFirstOpenShowsErrorAndRetryRecovers(failure: Exception) =
        runTest {
            api.lessonResponses[0] = { LessonListDto(listOf(LESSON)) }
            val cipher = FailingCipher(failure)
            val vm = viewModel(cipher)

            assertEquals(TodayUiState.Error, settledState(vm))
            // Falhou ao guardar o installation_id: a API nem foi chamada.
            assertTrue(api.anonymousRequests.isEmpty())

            // "Tentar de novo" com o Keystore de volta: o feed abre.
            cipher.failure = null
            vm.retry()

            assertTrue(settledState(vm) is TodayUiState.Feed)
            assertEquals(listOf(INSTALLATION_ID), api.anonymousRequests.map { it.installationId })
        }

    @Test
    fun keyStoreExceptionOnFirstOpenShowsErrorInsteadOfCrashing() =
        assertFirstOpenShowsErrorAndRetryRecovers(KeyStoreException("sem chave"))

    @Test
    fun generalSecurityExceptionOnFirstOpenShowsErrorInsteadOfCrashing() =
        assertFirstOpenShowsErrorAndRetryRecovers(GeneralSecurityException("cifra indisponível"))

    @Test
    fun providerExceptionOnFirstOpenShowsErrorInsteadOfCrashing() =
        assertFirstOpenShowsErrorAndRetryRecovers(ProviderException("falha ao gerar a chave"))

    @Test
    fun failureWhileSavingTheSessionAfterTheApiAnsweredShowsError() =
        runTest {
            // 1ª chamada cifra o installation_id; a 2ª (learner_id da sessão) lança.
            val cipher = FailingCipher(ProviderException("falha ao cifrar"), failFromEncryptCall = 2)
            val vm = viewModel(cipher)

            assertEquals(TodayUiState.Error, settledState(vm))
            assertEquals(1, api.anonymousRequests.size)
        }

    @Test
    fun keystoreFailureBecomesSecureStorageFailure() =
        runTest {
            val dataStore =
                PreferenceDataStoreFactory.create(scope = backgroundScope) {
                    folder.root.resolve("learner_session.preferences_pb")
                }
            val store =
                DataStoreLearnerSessionStore(dataStore, FailingCipher(KeyStoreException("sem chave")), mainDispatcherRule.testDispatcher)
            val lessons = NetworkLessonsRepository(api, LearnerRepository(api, store), NetworkModule.json)

            assertEquals(ApiResult.Failure(ApiError.SecureStorage), lessons.lessons())
        }

    private companion object {
        const val INSTALLATION_ID = "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a61"

        val LESSON =
            LessonSummaryDto(
                id = "0197c9e0-1a00-7000-8000-000000000001",
                position = 1,
                title = "Lição 1",
                workTitle = "Curta de exemplo 1",
                cefrLevel = "A2",
                focusReduction = ReductionSummaryDto(id = "r1", form = "wanna", fullForm = "want to"),
                status = "next",
            )
    }
}
