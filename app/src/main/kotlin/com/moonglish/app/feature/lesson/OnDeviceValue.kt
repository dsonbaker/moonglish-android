package com.moonglish.app.feature.lesson

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Um valor da Lição guardado só no aparelho, como as seguidas do dia ([DailyInARowCounter]): na memória do
 * processo, lido com [read] quando o app abre e gravado com [write] a cada mudança, em [scope]. [update] espera a
 * leitura terminar ([loaded]): a resposta que chega antes dela muda o valor guardado, não o inicial (05h). A
 * gravação roda fora de quem chama, uma por vez e sempre com o valor mais novo; quem chama grava o estado da
 * tela depois, fora do lambda dele. Sem [read], [write] ou [scope], só na memória.
 */
internal class OnDeviceValue<T>(
    initial: T,
    private val read: (suspend () -> T?)?,
    private val write: (suspend (T) -> Unit)?,
    private val scope: CoroutineScope?,
) {
    private val lock = Any()
    private var current: T = initial
    private val writing = Mutex()

    /** A gravação mais recente (para os testes esperarem por ela). */
    @Volatile
    var lastWrite: Job? = null
        private set

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? =
        if (read != null && scope != null) {
            scope.launch {
                val stored = read.invoke() ?: return@launch
                synchronized(lock) { current = stored }
            }
        } else {
            null
        }

    /** O valor, depois da leitura do guardado. */
    suspend fun get(): T {
        loaded?.join()
        return synchronized(lock) { current }
    }

    /** Troca o valor por [change] (o novo e o que devolver), depois da leitura do guardado, e grava se mudou. */
    suspend fun <R> update(change: (T) -> Pair<T, R>): R {
        loaded?.join()
        val (changed, result) =
            synchronized(lock) {
                val (next, result) = change(current)
                val changed = next != current
                current = next
                changed to result
            }
        val save = write
        if (changed && save != null && scope != null) {
            lastWrite =
                scope.launch {
                    writing.withLock { save(synchronized(lock) { current }) }
                }
        }
        return result
    }
}
