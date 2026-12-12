package com.moonglish.app.data.attempts

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import com.moonglish.app.data.sync.OutboxQueue
import com.moonglish.app.data.sync.OutboxRetryPolicy
import com.moonglish.app.data.sync.OutboxSubmission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.Json

/** Uma chamada a `POST /v1/lessons/{id}/attempts`, já convertida em [ApiResult]. */
fun interface AttemptSender {
    suspend fun send(attempt: PendingAttempt): ApiResult<AttemptResult>
}

/** O envio real, com o token do aluno anônimo (renovado uma vez num 401, como as outras chamadas). */
class NetworkAttemptSender(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : AttemptSender {
    override suspend fun send(attempt: PendingAttempt): ApiResult<AttemptResult> =
        apiCall(json) {
            learner
                .withAuthorization { authorization ->
                    api.createExerciseAttempt(authorization, attempt.lessonId, attempt.idempotencyKey, attempt.toRequest())
                }.toAttemptResult()
        }
}

/** Espera entre os reenvios das Tentativas: a mesma da fila comum ([OutboxRetryPolicy]). */
typealias AttemptRetryPolicy = OutboxRetryPolicy

/**
 * Fila das Tentativas sem rede (D4, Q6), sobre a fila comum [OutboxQueue]: toda Tentativa é gravada no
 * aparelho antes do envio e só sai da fila quando o servidor responde (201 ou 200 com a mesma chave) ou
 * recusa de vez (4xx definitivo). Sem rede, 408, 429, 5xx ou falha da cifra do token: fica e é
 * reenviada com a mesma chave e o mesmo corpo, ao abrir o app, quando a rede volta e, com rede, depois
 * de uma falha passageira.
 *
 * Cada correção do servidor, a tempo ou depois (reenvio da fila), vai para [correct] e sai em [graded]:
 * a lição na tela troca o XP do aparelho pelo `xp_earned` dela (Progresso diário H2), menos o "+N XP" da
 * S-11 que já está na tela, que fica como apareceu (estados.md do Progresso diário, seção 7).
 */
class AttemptQueue(
    store: AttemptQueueStore,
    sender: AttemptSender,
    scope: CoroutineScope,
    retry: AttemptRetryPolicy = AttemptRetryPolicy(),
    private val correct: CorrectExercises = CorrectExercises(),
) : OutboxQueue<PendingAttempt, AttemptResult>(store, sender::send, scope, retry),
    AttemptRecorder {
    private val _graded =
        MutableSharedFlow<GradedAttempt>(extraBufferCapacity = GRADED_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** As Tentativas que o servidor corrigiu neste processo, na ordem em que saíram da fila. */
    val graded: SharedFlow<GradedAttempt> = _graded.asSharedFlow()

    override fun onSettled(
        item: PendingAttempt,
        outcome: OutboxSubmission<AttemptResult>,
    ) {
        if (outcome !is OutboxSubmission.Sent) return
        val graded = GradedAttempt(item.idempotencyKey, item.exerciseId, outcome.result)
        correct.onGraded(graded)
        _graded.tryEmit(graded)
    }

    /**
     * Grava [attempt] e tenta enviá-la na hora. Devolve a correção do servidor, ou `null` se ficou na
     * fila ou foi recusada. Quem espera pode desistir (cancelar) sem perder a Tentativa.
     */
    override suspend fun record(attempt: PendingAttempt): AttemptResult? = (submit(attempt) as? OutboxSubmission.Sent)?.result
}

/** Quantas correções esperam quem ainda não leu; uma lição tem no máximo 4 Tentativas. */
private const val GRADED_BUFFER = 16
