package com.moonglish.app.feature.lesson

import com.moonglish.app.data.progress.InARowStore
import com.moonglish.app.data.progress.StoredInARow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * As seguidas do dia ([DailyInARow]) na memória do processo, lidas do [store] quando o app abre e gravadas
 * nele a cada resposta, em [scope]. A Lição lê e grava sem esperar o disco: se uma resposta chega antes da
 * leitura terminar, vale a resposta. Sem [store], só na memória. Nada vai para a API, evento ou log.
 */
class DailyInARowCounter(
    private val store: InARowStore?,
    private val scope: CoroutineScope?,
) : InARowCounter {
    private val lock = Any()
    private var current = DailyInARow()
    private var touched = false
    private val writing = Mutex()

    /** A gravação mais recente (para os testes esperarem por ela). */
    @Volatile
    internal var lastWrite: Job? = null
        private set

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? =
        if (store != null && scope != null) {
            scope.launch {
                val stored = store.read()?.toDaily() ?: return@launch
                synchronized(lock) { if (!touched) current = stored }
            }
        } else {
            null
        }

    override fun count(day: LocalDate): Int = synchronized(lock) { current.countOn(day) }

    override fun record(
        day: LocalDate,
        attemptNumber: Int,
        correct: Boolean,
    ): Int {
        val next =
            synchronized(lock) {
                touched = true
                current = current.after(day, attemptNumber, correct)
                current
            }
        if (store != null && scope != null) {
            lastWrite =
                scope.launch {
                    // Uma gravação por vez, sempre com o valor mais novo: a ordem das gravações não importa.
                    writing.withLock {
                        val latest = synchronized(lock) { current }
                        latest.date?.let { date -> store.write(StoredInARow(date = date.toString(), count = latest.count)) }
                    }
                }
        }
        return next.count
    }
}

/** O guardado de volta, ou nada se a data não for válida. */
private fun StoredInARow.toDaily(): DailyInARow? =
    try {
        DailyInARow(date = LocalDate.parse(date), count = count)
    } catch (invalid: DateTimeParseException) {
        null
    }
