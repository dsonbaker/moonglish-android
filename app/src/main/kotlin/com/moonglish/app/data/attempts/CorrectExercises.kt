package com.moonglish.app.data.attempts

/** Uma Tentativa que o servidor corrigiu: a chave dela, o exercício e a correção (com o `xp_earned`). */
data class GradedAttempt(
    val idempotencyKey: String,
    val exerciseId: String,
    val result: AttemptResult,
)

/**
 * Os exercícios que o aluno acertou neste aparelho, além do `already_correct` do detalhe da lição (decisão
 * L10). O detalhe fica guardado enquanto Hoje está aberto, então o valor dele envelhece: um acerto feito
 * depois não está lá, e refazer a lição daria XP de novo no aparelho (L26).
 *
 * - Acerto no aparelho, com ou sem rede ([onAnsweredCorrect]): o exercício passa a contar como já
 *   acertado (decisão do PM na 05b), até o servidor responder aquela Tentativa.
 * - Resposta do servidor ([onGraded]): certa, o servidor agora tem o acerto e o exercício continua
 *   marcado; errada (o aparelho corrigiu diferente), a marca daquela Tentativa sai.
 *
 * Uma instância por processo; só ids de conteúdo, nada pessoal.
 */
class CorrectExercises {
    private val lock = Any()

    /** Exercício para a Tentativa que o marcou; [CONFIRMED] quando o servidor já confirmou um acerto. */
    private val marks = HashMap<String, String>()

    /** O aparelho sabe de um acerto em [exerciseId] que o detalhe da lição pode não ter. */
    fun isCorrect(exerciseId: String): Boolean = synchronized(lock) { exerciseId in marks }

    /** A Tentativa [attemptKey] acertou [exerciseId] na correção da tela (do aparelho ou do servidor). */
    fun onAnsweredCorrect(
        exerciseId: String,
        attemptKey: String,
    ) {
        synchronized(lock) { if (marks[exerciseId] != CONFIRMED) marks[exerciseId] = attemptKey }
    }

    /** O servidor corrigiu a Tentativa [graded]: a correção dele é a que vale. */
    fun onGraded(graded: GradedAttempt) {
        synchronized(lock) {
            when {
                graded.result.correct -> marks[graded.exerciseId] = CONFIRMED
                marks[graded.exerciseId] == graded.idempotencyKey -> marks.remove(graded.exerciseId)
            }
        }
    }

    private companion object {
        const val CONFIRMED = "confirmado"
    }
}
