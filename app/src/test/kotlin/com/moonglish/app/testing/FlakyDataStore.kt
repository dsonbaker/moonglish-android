package com.moonglish.app.testing

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Um DataStore de verdade ([real]) que falha quando o teste manda: as próximas [readsToFail] leituras lançam
 * [IOException] (um disco ocupado, um arquivo que não abre), e as gravações também enquanto [failWrites]. Conta as
 * tentativas de leitura e de gravação.
 */
class FlakyDataStore<T>(
    private val real: DataStore<T>,
) : DataStore<T> {
    @Volatile
    var readsToFail = 0

    @Volatile
    var failWrites = false

    val readAttempts = AtomicInteger()
    val writeAttempts = AtomicInteger()

    override val data: Flow<T> =
        flow {
            readAttempts.incrementAndGet()
            if (readsToFail > 0) {
                readsToFail--
                throw IOException("leitura do teste falhou")
            }
            emitAll(real.data)
        }

    override suspend fun updateData(transform: suspend (t: T) -> T): T {
        writeAttempts.incrementAndGet()
        if (failWrites) throw IOException("gravação do teste falhou")
        return real.updateData(transform)
    }
}
