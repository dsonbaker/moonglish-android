package com.moonglish.app.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * C1 da 05h: a fila grava a Tentativa e a conclusão no aparelho na hora, mesmo com um envio lento em
 * andamento (a trava de envio não segura a gravação, então fechar o app não perde a resposta, D4/Q6), e
 * a mesma chave nunca vai duas vezes ao mesmo tempo: o envio na hora e o reenvio da fila esperam a
 * mesma chamada, e uma leitura antiga da fila não reenvia o que já saiu.
 */
class OutboxTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Escopo de um "processo" do app: cancelar é fechar o app. */
    private fun TestScope.appProcess(): CoroutineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    private fun dataStore(process: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = process) { folder.root.resolve("outbox.preferences_pb") }

    private fun store(process: CoroutineScope): OutboxStore<Note> =
        DataStoreOutboxStore(dataStore(process), NetworkModule.json, Note.serializer(), "notes")

    @Test
    fun aNewRecordIsSavedRightAwayWhileASlowSendIsInProgress() =
        runTest {
            val firstRun = appProcess()
            val sender = GatedSender(slow = setOf(A.idempotencyKey))
            val queue = OutboxQueue(store(firstRun), sender::send, firstRun)
            backgroundScope.async { queue.submit(A) }
            runCurrent()
            assertEquals("A saiu e espera o servidor", listOf(A.idempotencyKey), sender.sent)

            backgroundScope.async { queue.submit(B) }
            runCurrent()

            assertEquals("B já está no aparelho, com A ainda no ar", listOf(A, B), queue.pending())
            assertEquals("B espera a vez de sair", listOf(A.idempotencyKey), sender.sent)
            assertEquals(setOf(A.idempotencyKey, B.idempotencyKey), queue.pendingKeys.value)

            // O app fecha com A ainda no ar: as duas continuam no arquivo.
            firstRun.cancel()
            runCurrent()
            val secondRun = appProcess()
            assertEquals(listOf(A, B), store(secondRun).pending())
            secondRun.cancel()
        }

    @Test
    fun aRecordAnsweredDuringASlowResendFromTheQueueIsAlsoSavedRightAway() =
        runTest {
            val process = appProcess()
            val store = store(process)
            store.add(A)
            val sender = GatedSender(slow = setOf(A.idempotencyKey))
            val queue = OutboxQueue(store, sender::send, process)
            // Abertura do app com rede: a fila reenvia A, e o servidor demora.
            queue.keepSending(MutableStateFlow(true))
            runCurrent()
            assertEquals(listOf(A.idempotencyKey), sender.sent)

            backgroundScope.async { queue.submit(B) }
            runCurrent()

            assertEquals(listOf(A, B), queue.pending())
            assertEquals(listOf(A.idempotencyKey), sender.sent)

            sender.release(A.idempotencyKey, ApiResult.Success("ok"))
            runCurrent()
            assertEquals("um de cada, na ordem", listOf(A.idempotencyKey, B.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    @Test
    fun theSameKeyIsNeverSentTwiceAtTheSameTime() =
        runTest {
            val process = appProcess()
            val sender = GatedSender(slow = setOf(A.idempotencyKey))
            val queue = OutboxQueue(store(process), sender::send, process)
            val submitted = backgroundScope.async { queue.submit(A) }
            runCurrent()

            // Com A no ar, a rede volta e a fila tenta de novo, e outro reenvio começa por fora.
            val online = MutableStateFlow(false)
            queue.keepSending(online)
            online.value = true
            val flushed = backgroundScope.async { queue.flush() }
            runCurrent()

            assertEquals("A saiu uma vez só", listOf(A.idempotencyKey), sender.sent)
            assertEquals(1, sender.mostAtOnce)

            sender.release(A.idempotencyKey, ApiResult.Success("ok"))
            runCurrent()

            assertEquals("todos esperaram a mesma chamada", OutboxSubmission.Sent("ok"), submitted.await())
            assertTrue(flushed.await())
            assertEquals(listOf(A.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())
            assertTrue(queue.pendingKeys.value.isEmpty())
            process.cancel()
        }

    @Test
    fun anOldReadOfTheQueueDoesNotResendWhatAlreadyLeft() =
        runTest {
            val process = appProcess()
            val store = StaleReadStore(store(process))
            val sender = GatedSender()
            val queue = OutboxQueue(store, sender::send, process)
            store.add(A)

            // O reenvio lê a fila (com A) e fica parado antes de enviar.
            val flushed = backgroundScope.async { queue.flush() }
            runCurrent()
            // Enquanto isso, A sai pela resposta na hora (mesma chave, já no arquivo).
            assertEquals(OutboxSubmission.Sent("ok"), queue.submit(A))
            assertEquals(listOf(A.idempotencyKey), sender.sent)

            store.releaseRead()
            runCurrent()

            assertTrue(flushed.await())
            assertEquals("a leitura antiga não reenvia A", listOf(A.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())
            assertTrue("A não volta a ser esperada", queue.pendingKeys.value.isEmpty())
            process.cancel()
        }

    @Test
    fun aRecordThatLeftTheQueueIsNotSentAgainInTheSameProcess() =
        runTest {
            val process = appProcess()
            val sender = GatedSender(fallback = ApiResult.Failure(ApiError.Http(422, "idempotency_key_reused")))
            val queue = OutboxQueue(store(process), sender::send, process)

            assertTrue(queue.submit(A) is OutboxSubmission.Dropped)
            assertTrue(queue.submit(A) is OutboxSubmission.Dropped)

            assertEquals(listOf(A.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())
            process.cancel()
        }

    /** A fila que devolve o que leu só depois de [releaseRead]: uma leitura que ficou para trás. */
    private class StaleReadStore(
        private val delegate: OutboxStore<Note>,
    ) : OutboxStore<Note> {
        private val gate = CompletableDeferred<Unit>()

        fun releaseRead() {
            gate.complete(Unit)
        }

        override suspend fun pending(): List<Note> {
            val read = delegate.pending()
            gate.await()
            return read
        }

        override suspend fun add(item: Note) = delegate.add(item)

        override suspend fun remove(idempotencyKey: String) = delegate.remove(idempotencyKey)
    }
}

/** Um registro de teste da fila. */
@Serializable
internal data class Note(
    override val idempotencyKey: String,
    val body: String,
) : OutboxItem

internal val A = Note("0b7f1c2a-0000-4000-8000-00000000000a", "primeira")
internal val B = Note("0b7f1c2a-0000-4000-8000-00000000000b", "segunda")

/**
 * O servidor de teste: as chaves de [slow] esperam [release]; as outras respondem [fallback] na hora.
 * Guarda a ordem dos envios e quantas chamadas da mesma chave estiveram no ar ao mesmo tempo.
 */
internal class GatedSender(
    private val slow: Set<String> = emptySet(),
    var fallback: ApiResult<String> = ApiResult.Success("ok"),
) {
    val sent = mutableListOf<String>()
    private val gates = mutableMapOf<String, CompletableDeferred<ApiResult<String>>>()
    private val active = mutableMapOf<String, Int>()

    /** O máximo de chamadas da mesma chave no ar ao mesmo tempo. */
    var mostAtOnce = 0
        private set

    fun release(
        key: String,
        result: ApiResult<String>,
    ) {
        gates.getOrPut(key) { CompletableDeferred() }.complete(result)
    }

    suspend fun send(note: Note): ApiResult<String> {
        val key = note.idempotencyKey
        sent += key
        val now = (active[key] ?: 0) + 1
        active[key] = now
        mostAtOnce = maxOf(mostAtOnce, now)
        try {
            return if (key in slow) gates.getOrPut(key) { CompletableDeferred() }.await() else fallback
        } finally {
            active[key] = (active[key] ?: 1) - 1
        }
    }
}
