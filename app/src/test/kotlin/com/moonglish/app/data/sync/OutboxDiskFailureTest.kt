package com.moonglish.app.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/**
 * C2 da 05h: falha de disco não derruba o app nem para a fila. A gravação que falha deixa o registro
 * em memória e a lição segue; a remoção que falha deixa o registro no arquivo, e ele é reenviado com a
 * mesma chave (o servidor não duplica); o laço de reenvio sobrevive a uma falha inesperada e para
 * quando o processo acaba (o cancelamento não é engolido).
 */
class OutboxDiskFailureTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Falhas que escaparam para o escopo do "processo": ali, derrubariam o app. */
    private val uncaught = mutableListOf<Throwable>()

    /** Escopo de um "processo" do app: cancelar é fechar o app. */
    private fun TestScope.appProcess(): CoroutineScope =
        CoroutineScope(
            SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, failure -> uncaught += failure },
        )

    private fun disk(process: CoroutineScope): FlakyDisk =
        FlakyDisk(PreferenceDataStoreFactory.create(scope = process) { folder.root.resolve("outbox.preferences_pb") })

    private fun store(disk: DataStore<Preferences>): DataStoreOutboxStore<Note> =
        DataStoreOutboxStore(disk, NetworkModule.json, Note.serializer(), "notes")

    @Test
    fun aWriteThatFailsKeepsTheRecordInMemoryAndTheLessonGoesOn() =
        runTest {
            val process = appProcess()
            val disk = disk(process).apply { failWrites = true }
            val sender = GatedSender(fallback = ApiResult.Failure(ApiError.Network))
            val queue = OutboxQueue(store(disk), sender::send, process)

            val submission = queue.submit(A)

            assertEquals("sem rede e sem disco, fica na fila e a lição segue", OutboxSubmission.Kept(ApiError.Network), submission)
            assertEquals("em memória", listOf(A), queue.pending())
            assertEquals(setOf(A.idempotencyKey), queue.pendingKeys.value)

            // O disco volta e a rede também: sai com a mesma chave, uma vez.
            disk.failWrites = false
            sender.fallback = ApiResult.Success("ok")
            queue.keepSending(MutableStateFlow(true))
            runCurrent()

            assertEquals(listOf(A.idempotencyKey, A.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())
            assertTrue(uncaught.isEmpty())
            process.cancel()
        }

    @Test
    fun withNetworkTheRecordStillGoesWhenTheDiskFails() =
        runTest {
            val process = appProcess()
            val disk = disk(process).apply { failWrites = true }
            val queue = OutboxQueue(store(disk), GatedSender()::send, process)

            assertEquals(OutboxSubmission.Sent("ok"), queue.submit(A))
            assertTrue(queue.pending().isEmpty())
            assertTrue(uncaught.isEmpty())
            process.cancel()
        }

    @Test
    fun aRemovalThatFailsKeepsTheRecordAndItIsResentWithTheSameKey() =
        runTest {
            val firstRun = appProcess()
            val disk = disk(firstRun)
            val sender = GatedSender()
            val queue = OutboxQueue(store(disk), sender::send, firstRun)
            // Grava bem; o disco falha antes de tirar da fila.
            disk.failWritesAfter(1)

            assertEquals(OutboxSubmission.Sent("ok"), queue.submit(A))

            assertEquals("continua no arquivo", listOf(A), queue.pending())
            assertTrue("quem espera a confirmação já pode seguir", queue.pendingKeys.value.isEmpty())
            // No mesmo processo, a fila não manda de novo o que o servidor já confirmou.
            assertTrue(queue.flush())
            assertEquals(listOf(A.idempotencyKey), sender.sent)

            // App fechado e aberto de novo, com o disco bom: vai de novo com a mesma chave e sai.
            firstRun.cancel()
            runCurrent()
            val secondRun = appProcess()
            val again = GatedSender()
            val reopened = OutboxQueue(store(disk(secondRun)), again::send, secondRun)
            reopened.keepSending(MutableStateFlow(true))
            runCurrent()

            assertEquals(listOf(A.idempotencyKey), again.sent)
            assertTrue(reopened.pending().isEmpty())
            assertTrue(uncaught.isEmpty())
            secondRun.cancel()
        }

    @Test
    fun theStoreNeverThrowsOnADiskFailure() =
        runTest {
            val process = appProcess()
            val disk = disk(process)
            val store = store(disk)
            store.add(A)
            disk.failWrites = true

            store.add(B)
            store.remove(A.idempotencyKey)

            assertEquals("A ficou no arquivo; B, em memória", listOf(A, B), store.pending())
            store.remove(B.idempotencyKey)
            assertEquals(listOf(A), store.pending())
            process.cancel()
        }

    @Test
    fun theResendLoopSurvivesAnUnexpectedFailureAndStopsWhenTheProcessEnds() =
        runTest {
            val process = appProcess()
            val store = BrokenOnceStore(store(disk(process)))
            store.add(A)
            val sender = GatedSender()
            val queue = OutboxQueue(store, sender::send, process)
            val online = MutableStateFlow(true)

            val loop = queue.keepSending(online)
            runCurrent()

            assertTrue("a leitura falhou, nada saiu", sender.sent.isEmpty())
            assertTrue("o laço continua", loop.isActive)
            assertTrue("nada escapou para o processo", uncaught.isEmpty())
            assertTrue(process.isActive)

            // Tenta de novo depois da espera da fila.
            advanceTimeBy(OutboxRetryPolicy().initialMillis + 1)
            runCurrent()
            assertEquals(listOf(A.idempotencyKey), sender.sent)
            assertTrue(queue.pending().isEmpty())

            // O processo acaba: o laço para e nada mais sai, mesmo com a rede indo e voltando.
            loop.cancel()
            runCurrent()
            assertTrue(loop.isCancelled)
            assertTrue(loop.isCompleted)
            store.add(B)
            online.value = false
            runCurrent()
            online.value = true
            runCurrent()
            assertEquals(listOf(A.idempotencyKey), sender.sent)
            assertTrue("nada escapou para o processo", uncaught.isEmpty())
            process.cancel()
        }

    /** Disco de teste: grava pelo DataStore real até [failWrites], e aí toda gravação falha. */
    private class FlakyDisk(
        private val delegate: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        var failWrites = false
        private var writesLeft = Int.MAX_VALUE

        /** As próximas [count] gravações funcionam; as seguintes falham. */
        fun failWritesAfter(count: Int) {
            writesLeft = count
        }

        override val data: Flow<Preferences> = delegate.data

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites || writesLeft <= 0) throw IOException("disco cheio")
            writesLeft--
            return delegate.updateData(transform)
        }
    }

    /** Uma fila cuja primeira leitura falha com um erro inesperado. */
    private class BrokenOnceStore(
        private val delegate: OutboxStore<Note>,
    ) : OutboxStore<Note> {
        private var broken = true

        override suspend fun pending(): List<Note> {
            if (broken) {
                broken = false
                throw IllegalStateException("leitura quebrada")
            }
            return delegate.pending()
        }

        override suspend fun add(item: Note) = delegate.add(item)

        override suspend fun remove(idempotencyKey: String) = delegate.remove(idempotencyKey)
    }
}
