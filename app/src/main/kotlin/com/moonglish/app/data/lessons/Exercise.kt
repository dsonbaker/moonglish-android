package com.moonglish.app.data.lessons

import com.moonglish.app.data.network.ExerciseDto

/**
 * Exercício da lição (`exercise`, CONTEXT.md). O enunciado vem da API e é o texto da tela (pergunta 1
 * do contrato); a resposta esperada também vem, para o app corrigir sem rede (D4). [alreadyCorrect] é o
 * `already_correct` do detalhe (decisão L10): o servidor já tem um acerto do aluno neste exercício, e
 * acertar de novo rende 0 XP (L26).
 */
sealed interface Exercise {
    val id: String
    val position: Int
    val prompt: String
    val alreadyCorrect: Boolean

    /** "O que ele quis dizer?": escolha do sentido entre as opções (H5). */
    data class MeaningChoice(
        override val id: String,
        override val position: Int,
        override val prompt: String,
        val options: List<ChoiceOption>,
        val correctOptionId: String,
        override val alreadyCorrect: Boolean = false,
    ) : Exercise {
        val correctOption: ChoiceOption get() = options.first { it.id == correctOptionId }
    }

    /** "Completar ouvindo": a palavra que falta, digitada (H6). */
    data class ListenGap(
        override val id: String,
        override val position: Int,
        override val prompt: String,
        val textBefore: String,
        val textAfter: String,
        /** A resposta mostrada como certa ("Resposta certa: gonna"). */
        val expectedAnswer: String,
        /** As respostas aceitas, com a esperada e as variantes ("going to"). */
        val acceptedAnswers: List<String>,
        override val alreadyCorrect: Boolean = false,
    ) : Exercise
}

data class ChoiceOption(
    val id: String,
    val text: String,
)

/**
 * Exercícios na ordem de apresentação. O contrato já manda a escolha antes da lacuna (D2); a ordem é
 * garantida aqui também, pelo tipo e depois pela posição. Tipo desconhecido, ou exercício sem o que a
 * correção precisa, fica de fora: a lição segue com os outros.
 */
fun List<ExerciseDto>.toExercises(): List<Exercise> =
    mapNotNull { it.toExercise() }
        .sortedWith(compareBy<Exercise>({ it.presentationRank }, { it.position }))

private val Exercise.presentationRank: Int
    get() =
        when (this) {
            is Exercise.MeaningChoice -> 0
            is Exercise.ListenGap -> 1
        }

private fun ExerciseDto.toExercise(): Exercise? =
    when (type) {
        TYPE_MEANING_CHOICE -> {
            val choices = options.map { ChoiceOption(it.id, it.text) }
            val correct = correctOptionId?.takeIf { id -> choices.any { it.id == id } }
            if (correct == null || choices.size < 2) {
                null
            } else {
                Exercise.MeaningChoice(id, position, prompt, choices, correct, alreadyCorrect)
            }
        }
        TYPE_LISTEN_GAP -> {
            val expected = expectedAnswer?.takeIf { it.isNotBlank() }
            if (expected == null) {
                null
            } else {
                Exercise.ListenGap(
                    id = id,
                    position = position,
                    prompt = prompt,
                    textBefore = gap?.textBefore.orEmpty(),
                    textAfter = gap?.textAfter.orEmpty(),
                    expectedAnswer = expected,
                    // O contrato inclui a esperada nas aceitas; se faltar, ela vale do mesmo jeito.
                    acceptedAnswers = (acceptedAnswers + expected).distinct(),
                    alreadyCorrect = alreadyCorrect,
                )
            }
        }
        else -> null
    }

private const val TYPE_MEANING_CHOICE = "meaning_choice"
private const val TYPE_LISTEN_GAP = "listen_gap"
