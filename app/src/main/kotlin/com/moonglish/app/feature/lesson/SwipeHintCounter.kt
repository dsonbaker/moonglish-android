package com.moonglish.app.feature.lesson

import com.moonglish.app.data.progress.SwipeHintStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * A dica de deslizar (identidade nova, 08b, R4.4, com as decisões do dono de 2026-12-14 e 2026-12-15): na Lição
 * concluída (S-11), o símbolo de deslizar e "Deslize para cima para a próxima lição", nas 2 primeiras vezes em que
 * ela pode aparecer no app. Depois de mostrada 2 vezes, nunca mais.
 *
 * Ela só pode aparecer ([fits]) na S-11 que não cumpre a meta do dia (ali deslizar leva à página da meta), que tem a
 * próxima lição logo abaixo e com o leitor de tela desligado (ela ensina um gesto que o leitor não usa, e o botão
 * "Próxima lição" continua sendo o caminho; decisão S10). Só a S-11 que mostra a dica gasta uma das 2 vezes: a que
 * não pode mostrá-la não conta (I2 do code review). Depois do resultado de um exercício, nunca: deslizar ali sai da
 * lição.
 */
object SwipeHintRules {
    /** Quantas vezes a dica aparece no app. */
    const val SHOWN_UP_TO: Int = 2

    /** A S-11 pode trazer a dica: a lição não cumpriu a meta, há próxima lição e o leitor de tela está desligado. */
    fun fits(
        goalMet: Boolean,
        hasNextLesson: Boolean,
        screenReader: Boolean,
    ): Boolean = !goalMet && hasNextLesson && !screenReader

    /** Ainda há dica para mostrar depois de ela ter aparecido [shown] vezes. */
    fun remains(shown: Int): Boolean = shown < SHOWN_UP_TO
}

/** Quem conta as vezes em que a dica de deslizar apareceu no app. Só no aparelho. */
interface SwipeHintCounter {
    /**
     * Uma S-11 em que a dica pode aparecer. Espera a leitura do guardado e, se a dica ainda não apareceu
     * [SwipeHintRules.SHOWN_UP_TO] vezes e [stillFits] continua verdade (a S-11 ainda está lá e ainda pode mostrá-la),
     * conta mais uma e devolve `true`: quem chama mostra a dica. Senão, nada muda e devolve `false`.
     */
    suspend fun show(stillFits: () -> Boolean): Boolean

    companion object {
        /** Só na memória (testes e telas sem o aparelho guardando): começa em zero. */
        fun inMemory(): SwipeHintCounter = DeviceSwipeHintCounter(store = null, scope = null)
    }
}

/**
 * [SwipeHintCounter] na memória do processo, lido do [store] quando o app abre e gravado nele a cada dica mostrada, em
 * [scope] ([OnDeviceValue]). Para em [SwipeHintRules.SHOWN_UP_TO]: dali em diante nada muda e nada é gravado. Nada vai
 * para a API, evento ou log.
 */
class DeviceSwipeHintCounter(
    store: SwipeHintStore?,
    scope: CoroutineScope?,
) : SwipeHintCounter {
    private val shown =
        OnDeviceValue(
            initial = 0,
            read = store?.let { it::read },
            write = store?.let { it::write },
            scope = scope,
        )

    /** A leitura do que estava guardado (para os testes esperarem por ela). */
    val loaded: Job? get() = shown.loaded

    /** A gravação mais recente (para os testes esperarem por ela). */
    internal val lastWrite: Job? get() = shown.lastWrite

    override suspend fun show(stillFits: () -> Boolean): Boolean =
        shown.update { count ->
            if (SwipeHintRules.remains(count) && stillFits()) count + 1 to true else count to false
        }
}
