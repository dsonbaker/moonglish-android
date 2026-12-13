package com.moonglish.app.feature.lesson

/**
 * "Seguidas" da Lição (identidade nova, ticket 05; spec, parte C, item 1): quantos acertos de primeira o
 * aluno tem em sequência nesta lição. Ligadas a acertos reais (política de engajamento): só a primeira
 * tentativa soma; o acerto na volta do fim (segunda tentativa) não soma nem zera; qualquer erro zera.
 * A barra mostra o número a partir do terceiro ([SHOWN_FROM]) e ele some no erro.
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
