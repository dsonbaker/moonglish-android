package com.moonglish.app.feature.lesson

import com.moonglish.app.data.lessons.Exercise
import java.text.Normalizer

/** A correção feita no aparelho: certo ou errado e a resposta certa para exibir. */
data class LocalGrade(
    val correct: Boolean,
    val expectedAnswer: String,
)

/**
 * Correção no aparelho, com as mesmas regras do servidor (`ListenGapExercise` no contrato e
 * `internal/lesson/grade.go` no repositório `api`). Quando há rede, vale a correção do servidor; esta
 * só decide quando a Tentativa ficou na fila, para a lição seguir sem rede (D4).
 */
object AnswerGrader {
    /** Tamanho mínimo, em letras, da palavra esperada para aceitar uma letra de diferença (H6). */
    private const val MIN_TOLERANT_WORD_LENGTH = 4

    /** [answer] é o id da opção na escolha e o texto digitado na lacuna, como na Tentativa. */
    fun grade(
        exercise: Exercise,
        answer: String,
    ): LocalGrade =
        when (exercise) {
            is Exercise.MeaningChoice ->
                LocalGrade(correct = answer == exercise.correctOptionId, expectedAnswer = exercise.correctOption.text)
            is Exercise.ListenGap ->
                LocalGrade(correct = gradeGap(exercise.acceptedAnswers, answer), expectedAnswer = exercise.expectedAnswer)
        }

    /**
     * "Completar ouvindo" (H6):
     * 1. resposta e respostas aceitas normalizadas: forma NFC, minúsculas, sem pontuação (categoria
     *    Unicode P, inclusive apóstrofos), espaços repetidos viram um, sem espaços nas pontas;
     * 2. certa se for igual a alguma aceita;
     * 3. certa também se, com a mesma quantidade de palavras, só uma palavra for diferente, essa palavra
     *    da aceita tiver 4 letras ou mais e a diferença for de uma letra (inserir, remover ou trocar);
     * 4. errada em qualquer outro caso.
     */
    fun gradeGap(
        accepted: List<String>,
        answer: String,
    ): Boolean {
        val got = words(answer)
        return accepted.any { item ->
            val want = words(item)
            if (want.size != got.size) return@any false
            val different = want.indices.filter { want[it] != got[it] }
            when (different.size) {
                0 -> true
                1 -> {
                    val index = different.single()
                    want[index].codePointCount() >= MIN_TOLERANT_WORD_LENGTH && oneEdit(got[index], want[index])
                }
                else -> false
            }
        }
    }

    /** Normaliza e separa em palavras, como `gapWords` do servidor (com a forma NFC que o contrato pede). */
    internal fun words(text: String): List<String> {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
        val cleaned = StringBuilder(normalized.length)
        var index = 0
        while (index < normalized.length) {
            val codePoint = normalized.codePointAt(index)
            index += Character.charCount(codePoint)
            when {
                codePoint.isPunctuation() -> Unit
                codePoint.isSpace() -> cleaned.append(' ')
                // Letra a letra, como o `unicode.ToLower` do Go: sem regra de idioma (o "I" turco não vira "ı").
                else -> cleaned.appendCodePoint(Character.toLowerCase(codePoint))
            }
        }
        return cleaned.split(' ').filter { it.isNotEmpty() }
    }

    /** Diferença de exatamente uma letra inserida, removida ou trocada (distância de edição 1). */
    private fun oneEdit(
        a: String,
        b: String,
    ): Boolean {
        var shorter = a.codePoints().toArray()
        var longer = b.codePoints().toArray()
        if (shorter.size > longer.size) shorter = longer.also { longer = shorter }
        return when (longer.size - shorter.size) {
            0 -> shorter.indices.count { shorter[it] != longer[it] } == 1
            1 -> {
                var i = 0
                while (i < shorter.size && shorter[i] == longer[i]) i++
                (i until shorter.size).all { shorter[it] == longer[it + 1] }
            }
            else -> false
        }
    }

    private fun String.codePointCount(): Int = codePointCount(0, length)

    /** Categoria Unicode P, como `unicode.IsPunct` do Go. */
    private fun Int.isPunctuation(): Boolean =
        when (Character.getType(this).toByte()) {
            Character.CONNECTOR_PUNCTUATION,
            Character.DASH_PUNCTUATION,
            Character.START_PUNCTUATION,
            Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION,
            Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION,
            -> true
            else -> false
        }

    /** Espaço como o `unicode.IsSpace` do Go (inclui o espaço sem quebra e o NEL). */
    private fun Int.isSpace(): Boolean = Character.isWhitespace(this) || Character.isSpaceChar(this) || this == NEXT_LINE

    private const val NEXT_LINE = 0x85
}
