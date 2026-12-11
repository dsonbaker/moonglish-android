package com.moonglish.app.data.attempts

import com.moonglish.app.data.network.ExerciseAttemptRequestDto
import com.moonglish.app.data.network.ExerciseAttemptResultDto
import com.moonglish.app.data.sync.OutboxItem
import kotlinx.serialization.Serializable

/**
 * Uma Tentativa (`exercise_attempt`) à espera da confirmação do servidor, guardada no aparelho até o
 * `POST /v1/lessons/{id}/attempts` responder (D4, Q6). O corpo é fixo desde a resposta, para o
 * reenvio com o mesmo [idempotencyKey] ser idêntico ao primeiro envio (o servidor compara os dois).
 *
 * [answer] é o id da opção escolhida ou o texto digitado: só vai no corpo da chamada, nunca em log nem
 * em evento ([toString] o esconde).
 */
@Serializable
data class PendingAttempt(
    val lessonId: String,
    /** `Idempotency-Key` (UUID v4) gerado uma vez por Tentativa. */
    override val idempotencyKey: String,
    val exerciseId: String,
    val answer: String,
    /** 1 na primeira resposta; 2 na repetição do fim da lição. */
    val attemptNumber: Int,
    /** Etapa de legenda (`subtitle_stage`): 1, 2 ou 3. */
    val subtitleStage: Int,
    val subtitleManuallyEnabled: Boolean,
    val slowPlaybackUsed: Boolean,
    val loopRangeUsed: Boolean,
    val replayCount: Int,
    /** Instante da resposta pelo relógio do aparelho, em ISO 8601 (`answered_at`). */
    val answeredAt: String,
) : OutboxItem {
    fun toRequest(): ExerciseAttemptRequestDto =
        ExerciseAttemptRequestDto(
            exerciseId = exerciseId,
            answer = answer,
            attemptNumber = attemptNumber,
            subtitleStage = subtitleStage,
            subtitleManuallyEnabled = subtitleManuallyEnabled,
            slowPlaybackUsed = slowPlaybackUsed,
            loopRangeUsed = loopRangeUsed,
            replayCount = replayCount,
            answeredAt = answeredAt,
        )

    override fun toString(): String =
        "PendingAttempt(lessonId=$lessonId, exerciseId=$exerciseId, answer=<oculto>, attemptNumber=$attemptNumber, " +
            "subtitleStage=$subtitleStage, answeredAt=$answeredAt)"
}

/** A correção do servidor (`ExerciseAttemptResult`). */
data class AttemptResult(
    val exerciseId: String,
    val attemptNumber: Int,
    val correct: Boolean,
    /** A resposta certa para exibir; na escolha, o texto da opção certa. */
    val expectedAnswer: String,
    /** XP da tentativa pela regra do servidor (`xp_earned`); nulo quando o servidor não mandou. */
    val xpEarned: Int? = null,
)

fun ExerciseAttemptResultDto.toAttemptResult(): AttemptResult =
    AttemptResult(
        exerciseId = exerciseId,
        attemptNumber = attemptNumber,
        correct = correct,
        expectedAnswer = expectedAnswer,
        xpEarned = xpEarned,
    )

/**
 * Onde a lição entrega cada Tentativa: guarda no aparelho e tenta enviar. Devolve a correção do
 * servidor, ou `null` quando ela ficou na fila (sem rede) ou foi recusada; nos dois casos a lição
 * segue com a correção do aparelho.
 */
fun interface AttemptRecorder {
    suspend fun record(attempt: PendingAttempt): AttemptResult?

    companion object {
        /** Não guarda nem envia nada: prévias e testes de tela. */
        val None: AttemptRecorder = AttemptRecorder { null }
    }
}
