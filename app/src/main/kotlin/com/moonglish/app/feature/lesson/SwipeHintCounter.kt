package com.moonglish.app.feature.lesson

import com.moonglish.app.data.progress.SwipeHintStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * A dica de deslizar (identidade nova, 08b, R4.4, com o ajuste do dono): na Lição concluída (S-11) da 1ª e da 2ª lição
 * concluída no app, o símbolo de deslizar e "Deslize para cima para a próxima lição". Da 3ª em diante, nunca mais.
 * Conta cada S-11 que aparece (a lição foi concluída, também a refeita). Depois do resultado de um exercício, nunca:
 * deslizar ali sai da lição. Com o leitor de tela ligado, a dica não aparece: ela ensina um gesto que o leitor não
 * usa, e o botão "Próxima lição" continua sendo o caminho. A conclusão conta mesmo assim.
 */
object SwipeHintRules {
    /** Até qual lição concluída no app a dica aparece. */
    const val SHOWN_UP_TO: Int = 2

    /** A dica aparece na S-11 da lição concluída de número [completedInApp] (1 é a primeira do app). */
    fun shows(
        completedInApp: Int,
        screenReader: Boolean,
    ): Boolean = !screenReader && completedInApp in 1..SHOWN_UP_TO
}

/** Quem conta as lições concluídas no app para a dica de deslizar. Só no aparelho. */
interface SwipeHintCounter {
    /** Uma lição concluída (a S-11 apareceu): devolve o número dela no app, 1 na primeira. Espera a leitura. */
    suspend fun lessonCompleted(): Int

    companion object {
        /** Só na memória (testes e telas sem o aparelho guardando): começa em zero. */
        fun inMemory(): SwipeHintCounter = DeviceSwipeHintCounter(store = null, scope = null)
    }
}

/**
 * [SwipeHintCounter] na memória do processo, lido do [store] quando o app abre e gravado nele a cada conclusão, em
 * [scope] ([OnDeviceValue]). Para de contar depois de [SwipeHintRules.SHOWN_UP_TO]: dali em diante nada muda e nada é
 * gravado. Nada vai para a API, evento ou log.
 */
class DeviceSwipeHintCounter(
    store: SwipeHintStore?,
    scope: CoroutineScope?,
) : SwipeHintCounter {
    private val completed =
        OnDeviceValue(
            initial = 0,
            read = store?.let { it::read },
            write = store?.let { it::write },
            scope = scope,
        )

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? get() = completed.loaded

    /** A gravação mais recente (para os testes esperarem por ela). */
    internal val lastWrite: Job? get() = completed.lastWrite

    override suspend fun lessonCompleted(): Int =
        completed.update { count ->
            val next = (count + 1).coerceAtMost(SwipeHintRules.SHOWN_UP_TO + 1)
            next to next
        }
}
