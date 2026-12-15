package com.moonglish.app.data.config

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.AppConfigDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.contractAppConfig
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Leitura de `GET /v1/app-config` (telas da loja, ticket 02): o contrato, a última configuração guardada no aparelho
 * e o `null` que esconde só o item dele (P-D2).
 *
 * No Robolectric: o e-mail do suporte é validado com o `Patterns.EMAIL_ADDRESS` do Android, que na JVM pura é `null`.
 */
@RunWith(AndroidJUnit4::class)
class AppConfigRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun remote() =
        NetworkAppConfigRemote(NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient()), NetworkModule.json)

    private fun TestScope.dataStore() =
        PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("app_config.preferences_pb") }

    private fun json(
        code: Int,
        body: String,
    ) = MockResponse
        .Builder()
        .code(code)
        .setHeader("Content-Type", if (code < 400) "application/json" else "application/problem+json")
        .body(body)
        .build()

    @Test
    fun readsTheContractExampleWithoutTokenAndExposesIt() =
        runTest(testDispatcher) {
            server.enqueue(json(200, CONTRACT_EXAMPLE))
            val repository = AppConfigRepository(remote(), InMemoryAppConfigStore(), backgroundScope)

            val result = repository.refresh()

            val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
            assertEquals("GET", request.method)
            assertEquals("/v1/app-config", request.url.encodedPath)
            // `security: []`: vale antes de o aluno existir, sem token.
            assertNull(request.headers["Authorization"])
            assertEquals(ApiResult.Success(contractAppConfig()), result)
            assertEquals(contractAppConfig(), repository.config.value)
            assertEquals(1, repository.config.value?.minAndroidVersionCode)
        }

    @Test
    fun nullAddressHidesOnlyItsOwnItem() =
        runTest(testDispatcher) {
            server.enqueue(json(200, CONTRACT_EXAMPLE.replace("\"https://moonglish.example/termos\"", "null")))
            val repository = AppConfigRepository(remote(), InMemoryAppConfigStore(), backgroundScope)

            repository.refresh()

            val config = requireNotNull(repository.config.value)
            assertNull(config.termsUrl)
            assertEquals(contractAppConfig().copy(termsUrl = null), config)
        }

    @Test
    fun everyAddressAndTheEmailCanBeNullWhileTheMinimumVersionIsKept() =
        runTest(testDispatcher) {
            server.enqueue(json(200, ALL_NULL))
            val repository = AppConfigRepository(remote(), InMemoryAppConfigStore(), backgroundScope)

            repository.refresh()

            assertEquals(AppConfig(minAndroidVersionCode = 7), repository.config.value)
        }

    @Test
    fun addressThatIsNotHttpsIsTreatedAsNull() {
        val config =
            AppConfig.from(
                NetworkModule.json.decodeFromString(
                    CONTRACT_EXAMPLE
                        .replace("https://moonglish.example/termos", "javascript:alert(1)")
                        .replace("https://moonglish.example/privacidade", "http://moonglish.example/privacidade"),
                ),
            )

        assertNull(config.termsUrl)
        assertNull(config.privacyPolicyUrl)
        assertEquals("https://moonglish.example/perguntas-frequentes", config.faqUrl)
    }

    @Test
    fun emailThatIsNotAWholeAddressIsTreatedAsNull() {
        fun withEmail(email: String) =
            AppConfig.from(NetworkModule.json.decodeFromString(CONTRACT_EXAMPLE.replace("suporte@moonglish.example", email)))

        // Com `?` ou `&`, o resto viraria parâmetro do `mailto:` (assunto, cópia); sem domínio, não é e-mail.
        assertNull(withEmail("suporte@moonglish.example?cc=outro@exemplo.com").supportEmail)
        assertNull(withEmail("suporte@moonglish.example&body=oi").supportEmail)
        assertNull(withEmail("suporte@").supportEmail)
        assertNull(withEmail("suporte moonglish@exemplo.com").supportEmail)
        assertEquals("suporte@moonglish.example", withEmail("  suporte@moonglish.example ").supportEmail)
    }

    @Test
    fun firstFetchWithoutNetworkLeavesNothingLoadedAndDoesNotThrow() =
        runTest(testDispatcher) {
            val repository = AppConfigRepository(remote(), InMemoryAppConfigStore(), backgroundScope)
            server.close()

            val result = repository.refresh()

            assertEquals(ApiResult.Failure(ApiError.Network), result)
            assertNull(repository.config.value)
        }

    @Test
    fun errorAfterASuccessKeepsTheLastConfig() =
        runTest(testDispatcher) {
            server.enqueue(json(200, CONTRACT_EXAMPLE))
            server.enqueue(json(500, """{"type":"about:blank","title":"Erro","status":500}"""))
            val repository = AppConfigRepository(remote(), InMemoryAppConfigStore(), backgroundScope)

            repository.refresh()
            val second = repository.refresh()

            assertTrue(second is ApiResult.Failure)
            assertEquals(contractAppConfig(), repository.config.value)
        }

    @Test
    fun lastConfigIsStoredOnTheDeviceAndReadOnTheNextOpening() =
        runTest(testDispatcher) {
            val dataStore = dataStore()
            val remote = remote()
            server.enqueue(json(200, CONTRACT_EXAMPLE))
            AppConfigRepository(remote, DataStoreAppConfigStore(dataStore, NetworkModule.json), backgroundScope).refresh()

            // Próxima abertura, sem rede: a configuração guardada vale.
            server.close()
            val reopened = AppConfigRepository(remote, DataStoreAppConfigStore(dataStore, NetworkModule.json), backgroundScope)
            runCurrent()

            assertEquals(contractAppConfig(), reopened.config.value)
            assertTrue(reopened.refresh() is ApiResult.Failure)
            assertEquals(contractAppConfig(), reopened.config.value)
        }

    @Test
    fun storedConfigNeverReplacesAResponseThatArrivedFirst() =
        runTest(testDispatcher) {
            val store = InMemoryAppConfigStore(contractAppConfig().copy(termsUrl = null))
            val repository = AppConfigRepository({ ApiResult.Success(contractDto()) }, store, backgroundScope)

            // A resposta chega antes de a leitura do arquivo rodar.
            repository.refresh()
            runCurrent()

            assertEquals(contractAppConfig(), repository.config.value)
        }

    @Test
    fun unreadableStoredConfigCountsAsNeverReceived() =
        runTest(testDispatcher) {
            val dataStore = dataStore()
            dataStore.edit { it[stringPreferencesKey("app_config")] = "{quebrado" }

            assertNull(DataStoreAppConfigStore(dataStore, NetworkModule.json).read())
        }

    @Test
    fun failedWriteKeepsTheResponseForThisOpening() =
        runTest(testDispatcher) {
            val store = InMemoryAppConfigStore(failWrites = true)
            val repository = AppConfigRepository({ ApiResult.Success(contractDto()) }, store, backgroundScope)

            val result = repository.refresh()

            assertTrue(result is ApiResult.Success)
            assertEquals(contractAppConfig(), repository.config.value)
        }

    @Test
    fun backgroundRefreshRunsOneFetchAtATime() =
        runTest(testDispatcher) {
            var calls = 0
            val repository =
                AppConfigRepository(
                    {
                        calls++
                        ApiResult.Success(contractDto())
                    },
                    InMemoryAppConfigStore(),
                    backgroundScope,
                )

            repository.refreshInBackground()
            repository.refreshInBackground()
            runCurrent()
            repository.refreshInBackground()
            runCurrent()

            assertEquals(2, calls)
            assertEquals(contractAppConfig(), repository.config.value)
        }

    @Test
    fun logsAndToStringNeverCarryTheAddressesOrTheEmail() {
        val printed = contractAppConfig().toString() + contractDto().toString()

        assertFalse(printed.contains("moonglish.example"))
        assertFalse(printed.contains("suporte@"))
    }

    private fun contractDto() = NetworkModule.json.decodeFromString<AppConfigDto>(CONTRACT_EXAMPLE)

    private class InMemoryAppConfigStore(
        private var stored: AppConfig? = null,
        private val failWrites: Boolean = false,
    ) : AppConfigStore {
        override suspend fun read(): AppConfig? = stored

        override suspend fun write(config: AppConfig) {
            if (failWrites) throw IOException("disco cheio")
            stored = config
        }
    }

    private companion object {
        // Exemplo `configuracao` de getAppConfig em api/openapi.yaml.
        const val CONTRACT_EXAMPLE = """
            {
              "min_app_version": {"android": 1, "ios": "1.0"},
              "privacy_policy_url": "https://moonglish.example/privacidade",
              "terms_url": "https://moonglish.example/termos",
              "faq_url": "https://moonglish.example/perguntas-frequentes",
              "content_removal_url": "https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo",
              "account_deletion_url": "https://moonglish.example/exclusao-e-remocao#exclusao-de-conta",
              "support_email": "suporte@moonglish.example"
            }
        """

        const val ALL_NULL = """
            {
              "min_app_version": {"android": 7, "ios": "1.2.3"},
              "privacy_policy_url": null,
              "terms_url": null,
              "faq_url": null,
              "content_removal_url": null,
              "account_deletion_url": null,
              "support_email": null
            }
        """
    }
}
