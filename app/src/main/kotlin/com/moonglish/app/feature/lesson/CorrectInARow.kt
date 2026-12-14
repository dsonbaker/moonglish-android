package com.moonglish.app.feature.lesson

import java.time.LocalDate

/**
 * "Seguidas" da Lição (identidade nova, ticket 05; spec, parte C, item 1 e seção 13): quantos acertos de
 * primeira o aluno tem em sequência ao longo das lições do dia ([DailyInARow]; decisão do dono na 05f, porque
 * cada lição tem 2 exercícios). Ligadas a acertos reais (política de engajamento): só a primeira tentativa
 * soma; o acerto na volta do fim (segunda tentativa) não soma nem zera; qualquer erro zera. Só a primeira resposta
 * a cada exercício conta (08b, R4.5, [FirstAnswers]): na lição refeita, o exercício já respondido não soma nem zera,
 * e a volta do fim dele também não. A pílula mostra o número a partir do terceiro ([SHOWN_FROM]) e ele some no erro.
 */
object CorrectInARow {
    /** A partir de quantas seguidas o rótulo aparece: "3 seguidas". */
    const val SHOWN_FROM: Int = 3

    /** A contagem depois de uma resposta conferida, a partir da contagem de antes ([count]). */
    fun after(
        count: Int,
        attemptNumber: Int,
        correct: Boolean,
    ): Int =
        when {
            !correct -> 0
            attemptNumber == 1 -> count + 1
            else -> count
        }

    /** O número que a barra mostra, ou `null` abaixo de [SHOWN_FROM]. */
    fun shown(count: Int): Int? = count.takeIf { it >= SHOWN_FROM }
}

/** O número de seguidas que a barra mostra agora ("3 seguidas"), ou `null` quando não aparece. */
val ExerciseProgress.shownInARow: Int? get() = CorrectInARow.shown(correctInARow)

/**
 * As seguidas do dia: a contagem de [CorrectInARow] e o dia dela ([date], a data local do aparelho). Num
 * outro dia, a contagem é zero: a virada do dia zera.
 */
data class DailyInARow(
    val date: LocalDate? = null,
    val count: Int = 0,
) {
    /** A contagem em [day]: a guardada, se for desse dia; senão, zero. */
    fun countOn(day: LocalDate): Int = if (date == day) count else 0

    /** Depois de uma resposta conferida em [day]. */
    fun after(
        day: LocalDate,
        attemptNumber: Int,
        correct: Boolean,
    ): DailyInARow = DailyInARow(day, CorrectInARow.after(countOn(day), attemptNumber, correct))
}

/**
 * Quem guarda as seguidas do dia para a Lição. Fica só no aparelho: nada vai para a API, evento ou log.
 */
interface InARowCounter {
    /** As seguidas em [day], quando a lição começa; espera a leitura do que estava guardado. */
    suspend fun count(day: LocalDate): Int

    /** Uma resposta conferida em [day]: soma sobre o guardado (espera a leitura dele), guarda e devolve a contagem nova. */
    suspend fun record(
        day: LocalDate,
        attemptNumber: Int,
        correct: Boolean,
    ): Int

    companion object {
        /** Só na memória (testes e telas sem o aparelho guardando): começa em zero. */
        fun inMemory(): InARowCounter = DailyInARowCounter(store = null, scope = null)
    }
}
