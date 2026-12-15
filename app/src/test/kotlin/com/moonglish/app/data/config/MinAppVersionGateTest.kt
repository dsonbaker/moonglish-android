package com.moonglish.app.data.config

import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.AppConfigDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.testing.contractAppConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Regra da versão mínima da S-28 (telas da loja 05, critério C1; spec H5, R1.6 e seção 13, "Técnica"): bloqueia só
 * quando o servidor, naquela consulta, diz que o `versionCode` instalado está abaixo de `min_app_version.android`.
 * Igual ou acima, sem rede, tempo esgotado, 5xx, corpo ilegível ou só a configuração guardada: não bloqueia.
 */
class MinAppVersionGateTest {
    private val testDispatcher = StandardTestDispatcher()
    private val server = MockWebServer()

    @After
    fun tearDown() {
        server.close()
    }

    /** A busca ao servidor com respostas na fila, e quantas buscas saíram. */
    private class QueuedRemote(
        vararg responses: ApiResult<AppConfigDto>,
    ) : AppConfigRemote {
        val queue = ArrayDeque(responses.toList())
        var fetches = 0
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun fetch(): ApiResult<AppConfigDto> {
            fetches++
            gate?.await()
            return queue.removeFirstOrNull() ?: ApiResult.Failure(ApiError.Network)
        }
    }

    private class InMemoryStore(
        var stored: AppConfig? = null,
    ) : AppConfigStore {
        override suspend fun read(): AppConfig? = stored

        override suspend fun write(config: AppConfig) {
            stored = config
        }
    }

    private fun minimum(android: Int): ApiResult<AppConfigDto> = ApiResult.Success(dto(android))

    private fun dto(android: Int): AppConfigDto =
        NetworkModule.json.decodeFromString(AppConfigDto.serializer(), """{"min_app_version": {"android": $android, "ios": "1.0"}}""")

    /** A regra como o app a liga: a busca é o `refresh()` do repositório, com o guardado do aparelho ao lado. */
    private fun TestScope.gate(
        remote: AppConfigRemote,
        store: AppConfigStore = InMemoryStore(),
        installed: Int = INSTALLED,
    ): Pair<MinAppVersionGate, AppConfigRepository> {
        val repository = AppConfigRepository(remote, store, backgroundScope)
        return MinAppVersionGate(installed, backgroundScope) { repository.refresh() } to repository
    }

    @Test
    fun belowTheMinimumFromTheServerBlocks() =
        runTest(testDispatcher) {
            val (gate, _) = gate(QueuedRemote(minimum(INSTALLED + 1)))

            gate.check()
            runCurrent()

            assertTrue(gate.mustUpdate.value)
        }

    @Test
    fun equalToTheMinimumChangesNothing() =
        runTest(testDispatcher) {
            val (gate, _) = gate(QueuedRemote(minimum(INSTALLED)))

            gate.check()
            runCurrent()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun aboveTheMinimumChangesNothing() =
        runTest(testDispatcher) {
            val (gate, _) = gate(QueuedRemote(minimum(INSTALLED - 1)))

            gate.check()
            runCurrent()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun withoutNetworkOrWithAnErrorTheAppIsNotBlocked() =
        runTest(testDispatcher) {
            listOf(
                ApiError.Network,
                ApiError.Http(status = 500, code = null),
                ApiError.Http(status = 503, code = null),
                ApiError.InvalidResponse,
            ).forEach { error ->
                val (gate, _) = gate(QueuedRemote(ApiResult.Failure(error)))

                gate.check()
                runCurrent()

                assertFalse("$error", gate.mustUpdate.value)
            }
        }

    @Test
    fun anUnexpectedFailureOfTheRequestDoesNotBlock() =
        runTest(testDispatcher) {
            val gate = MinAppVersionGate(INSTALLED, backgroundScope) { throw IllegalStateException("corpo nulo num 204") }

            gate.check()
            runCurrent()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun aStoredConfigurationAboveTheInstalledVersionNeverBlocksWithoutNetwork() =
        runTest(testDispatcher) {
            val stored = contractAppConfig().copy(minAndroidVersionCode = INSTALLED + 50)
            val (gate, repository) = gate(QueuedRemote(ApiResult.Failure(ApiError.Network)), InMemoryStore(stored))
            runCurrent()
            // O guardado está lá e vale para as páginas da Conta...
            assertEquals(stored, repository.config.value)

            gate.check()
            runCurrent()

            // ...mas não bloqueia: sem resposta agora, o app abre normal.
            assertFalse(gate.mustUpdate.value)
            assertEquals(stored, repository.config.value)
        }

    @Test
    fun aBlockIsLiftedWhenALaterResponseSaysTheVersionIsFine() =
        runTest(testDispatcher) {
            val (gate, _) = gate(QueuedRemote(minimum(INSTALLED + 1), minimum(INSTALLED)))
            gate.check()
            runCurrent()
            assertTrue(gate.mustUpdate.value)

            gate.check()
            runCurrent()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun aBlockFromAnEarlierCheckDoesNotHoldWhenTheNextCheckGetsNoAnswer() =
        runTest(testDispatcher) {
            // Só a resposta daquele momento bloqueia (spec, seção 13): um bloqueio anterior é configuração guardada.
            val (gate, _) = gate(QueuedRemote(minimum(INSTALLED + 1), ApiResult.Failure(ApiError.Network)))
            gate.check()
            runCurrent()
            assertTrue(gate.mustUpdate.value)

            gate.check()
            runCurrent()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun theCheckDoesNotHoldTheOpeningAndKeepsTheStateUntilTheAnswerArrives() =
        runTest(testDispatcher) {
            val remote = QueuedRemote(minimum(INSTALLED + 1), minimum(INSTALLED + 1))
            val (gate, _) = gate(remote)

            // check() volta na hora; o app segue aberto enquanto a resposta não chega.
            remote.gate = CompletableDeferred()
            gate.check()
            runCurrent()
            assertEquals(1, remote.fetches)
            assertFalse(gate.mustUpdate.value)
            // Outro pedido com uma consulta correndo não abre outra.
            gate.check()
            runCurrent()
            assertEquals(1, remote.fetches)

            remote.gate?.complete(Unit)
            runCurrent()
            assertTrue(gate.mustUpdate.value)

            // Na volta da tela da Play, a S-28 não pisca enquanto a nova consulta corre.
            remote.gate = CompletableDeferred()
            gate.check()
            runCurrent()
            assertTrue(gate.mustUpdate.value)
            remote.gate?.complete(Unit)
            runCurrent()
            assertTrue(gate.mustUpdate.value)
            assertEquals(2, remote.fetches)
        }

    @Test
    fun overHttpOnlyA200WithTheMinimumAboveBlocks() =
        runTest(testDispatcher) {
            server.start()
            val (gate, done) = httpGate(server.url("/").toString())

            suspend fun checkWith(response: MockResponse): Boolean {
                server.enqueue(response)
                gate.check()
                // A chamada sai pela rede de verdade: espera a consulta terminar.
                done.receive()
                return gate.mustUpdate.value
            }

            val below = """{"min_app_version": {"android": ${INSTALLED + 1}, "ios": "1.0"}}"""
            assertTrue("200 abaixo", checkWith(json(200, below)))
            assertFalse("503", checkWith(json(503, """{"type":"about:blank","title":"x","status":503}""")))
            assertTrue("200 abaixo de novo", checkWith(json(200, below)))
            assertFalse("corpo ilegível", checkWith(json(200, "<html>manutenção</html>")))
            assertTrue("200 abaixo outra vez", checkWith(json(200, below)))
            assertFalse("sem a versão", checkWith(json(200, """{"privacy_policy_url": "https://x.example"}""")))
            assertTrue("200 abaixo mais uma vez", checkWith(json(200, below)))
            val slow = json(200, below).newBuilder().headersDelay(2, TimeUnit.SECONDS).build()
            assertFalse("tempo esgotado", checkWith(slow))
            assertFalse("200 igual", checkWith(json(200, """{"min_app_version": {"android": $INSTALLED, "ios": "1.0"}}""")))
        }

    @Test
    fun withTheServerUnreachableTheAppIsNotBlockedEvenWithAStoredMinimumAbove() =
        runTest(testDispatcher) {
            server.start()
            val url = server.url("/").toString()
            server.close()
            val stored = contractAppConfig().copy(minAndroidVersionCode = INSTALLED + 1)
            val (gate, done) = httpGate(url, InMemoryStore(stored))

            gate.check()
            done.receive()

            assertFalse(gate.mustUpdate.value)
        }

    @Test
    fun theRuleItself() {
        val config = contractAppConfig()
        assertTrue(MinAppVersionGate.mustUpdate(1, ApiResult.Success(config.copy(minAndroidVersionCode = 2))))
        assertFalse(MinAppVersionGate.mustUpdate(2, ApiResult.Success(config.copy(minAndroidVersionCode = 2))))
        assertFalse(MinAppVersionGate.mustUpdate(3, ApiResult.Success(config.copy(minAndroidVersionCode = 2))))
        assertFalse(MinAppVersionGate.mustUpdate(1, ApiResult.Failure(ApiError.Network)))
        assertFalse(MinAppVersionGate.mustUpdate(1, null))
    }

    /** A regra com a busca de verdade pelo HTTP em [url]; [Channel] avisa cada consulta terminada. */
    private fun TestScope.httpGate(
        url: String,
        store: AppConfigStore = InMemoryStore(),
    ): Pair<MinAppVersionGate, Channel<Unit>> {
        val remote = NetworkAppConfigRemote(NetworkModule.api(url, shortTimeouts()), NetworkModule.json)
        val repository = AppConfigRepository(remote, store, backgroundScope)
        val done = Channel<Unit>(Channel.UNLIMITED)
        val gate = MinAppVersionGate(INSTALLED, backgroundScope) { repository.refresh().also { done.trySend(Unit) } }
        return gate to done
    }

    private fun shortTimeouts(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.MILLISECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .build()

    private fun json(
        code: Int,
        body: String,
    ) = MockResponse
        .Builder()
        .code(code)
        .setHeader("Content-Type", if (code < 400) "application/json" else "application/problem+json")
        .body(body)
        .build()

    private companion object {
        const val INSTALLED = 7
    }
}
