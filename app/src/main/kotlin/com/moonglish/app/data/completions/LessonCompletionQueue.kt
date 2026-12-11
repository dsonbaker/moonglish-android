package com.moonglish.app.data.completions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonCompletionDto
import com.moonglish.app.data.network.LessonCompletionRequestDto
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import com.moonglish.app.data.sync.DataStoreOutboxStore
import com.moonglish.app.data.sync.OutboxItem
import com.moonglish.app.data.sync.OutboxQueue
import com.moonglish.app.data.sync.OutboxRetryPolicy
import com.moonglish.app.data.sync.OutboxStore
import com.moonglish.app.data.sync.OutboxSubmission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Uma conclusão de lição (`lesson_completion`) à espera da confirmação do servidor, guardada no
 * aparelho até o `POST /v1/lessons/{id}/completions` responder (H8, D4). O corpo é fixo desde a S-11,
 * para o reenvio com o mesmo [idempotencyKey] ser idêntico ao primeiro envio (o servidor compara os
 * dois). Só números e ids de conteúdo: nada pessoal.
 */
@Serializable
data class PendingCompletion(
    val lessonId: String,
    /** `Idempotency-Key` (UUID v4) gerado quando a execução da lição começou; refazer gera outro. */
    override val idempotencyKey: String,
    /** Acertos, só da primeira tentativa de cada exercício (D5). */
    val correctCount: Int,
    val total: Int,
    /** Quando a S-11 apareceu, pelo relógio do aparelho, em ISO 8601 (`completed_at`). */
    val completedAt: String,
    /**
     * A data da conclusão no fuso do celular naquele momento (`local_date`, decisão L3), em ISO 8601: o
     * dia em que ela conta para a meta, mesmo chegando ao servidor depois. Nula só nas conclusões que
     * ficaram na fila de uma versão anterior do app.
     */
    val localDate: String? = null,
) : OutboxItem {
    fun toRequest(): LessonCompletionRequestDto =
        LessonCompletionRequestDto(correctCount = correctCount, total = total, completedAt = completedAt, localDate = localDate)
}

/**
 * Quem quer saber como terminou cada conclusão da fila: confirmada pelo servidor (com a meta e o dia que
 * ele calculou) ou recusada de vez. A meta do dia ([com.moonglish.app.data.progress.DailyProgressRepository])
 * troca os números do aparelho pelos do servidor.
 */
interface CompletionListener {
    fun onCompletionSent(
        completion: PendingCompletion,
        result: LessonCompletionDto,
    )

    fun onCompletionDropped(completion: PendingCompletion)

    companion object {
        val None: CompletionListener =
            object : CompletionListener {
                override fun onCompletionSent(
                    completion: PendingCompletion,
                    result: LessonCompletionDto,
                ) = Unit

                override fun onCompletionDropped(completion: PendingCompletion) = Unit
            }
    }
}

/** Uma chamada a `POST /v1/lessons/{id}/completions`, já convertida em [ApiResult]. */
fun interface CompletionSender {
    suspend fun send(completion: PendingCompletion): ApiResult<LessonCompletionDto>
}

/** O envio real, com o token do aluno anônimo (renovado uma vez num 401, como as outras chamadas). */
class NetworkCompletionSender(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : CompletionSender {
    override suspend fun send(completion: PendingCompletion): ApiResult<LessonCompletionDto> =
        apiCall(json) {
            learner.withAuthorization { authorization ->
                api.createLessonCompletion(authorization, completion.lessonId, completion.idempotencyKey, completion.toRequest())
            }
        }
}

/** As conclusões que o servidor ainda não confirmou, no arquivo `completion_queue` do DataStore. */
class DataStoreCompletionQueueStore(
    dataStore: DataStore<Preferences>,
    json: Json,
) : DataStoreOutboxStore<PendingCompletion>(dataStore, json, PendingCompletion.serializer(), PREFERENCE_NAME) {
    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "completion_queue"

        private const val PREFERENCE_NAME = "pending_completions"
    }
}

/** Como ficou o envio da conclusão logo depois da S-11 aparecer (estados.md seção 12). */
enum class CompletionDelivery {
    /** Registrada no servidor. */
    SENT,

    /** Sem rede: fica no aparelho e vai quando a conexão voltar ("Sem internet. A conclusão vai..."). */
    WAITING_FOR_NETWORK,

    /** O servidor falhou (5xx, 429, tempo esgotado): o app tenta de novo sozinho. */
    RETRYING,

    /** Recusa definitiva (4xx): não há o que reenviar. A S-11 não mostra nota. */
    REFUSED,
}

/**
 * Onde a lição entrega a conclusão: guarda no aparelho e tenta enviar. [awaitDelivered] volta quando a
 * conclusão de [idempotencyKey] sai da fila (enviada, ou recusada de vez), para a nota da S-11 sumir.
 */
interface CompletionRecorder {
    suspend fun record(completion: PendingCompletion): CompletionDelivery

    suspend fun awaitDelivered(idempotencyKey: String)

    companion object {
        /** Não guarda nem envia nada: prévias e testes de tela. */
        val None: CompletionRecorder =
            object : CompletionRecorder {
                override suspend fun record(completion: PendingCompletion): CompletionDelivery = CompletionDelivery.SENT

                override suspend fun awaitDelivered(idempotencyKey: String) = awaitCancellation()
            }
    }
}

/**
 * Fila das conclusões, sobre a fila comum [OutboxQueue] das Tentativas: grava no aparelho, envia com o
 * `Idempotency-Key` da execução e, sem rede ou com erro passageiro, reenvia com a mesma chave e o mesmo
 * corpo quando a rede volta, sem contar duas vezes. Sobrevive ao app fechado.
 *
 * [completedLessonIds] são as lições concluídas neste aparelho que Hoje ainda pode não saber pela
 * lista do servidor: as gravadas nesta abertura do app e as que ficaram na fila do app fechado. Hoje
 * as marca como concluídas na hora, com ou sem rede.
 */
class LessonCompletionQueue(
    store: OutboxStore<PendingCompletion>,
    sender: CompletionSender,
    private val scope: CoroutineScope,
    private val isOnline: () -> Boolean,
    retry: OutboxRetryPolicy = OutboxRetryPolicy(),
) : OutboxQueue<PendingCompletion, LessonCompletionDto>(store, sender::send, scope, retry),
    CompletionRecorder {
    private val _completedLessonIds = MutableStateFlow<Set<String>>(emptySet())
    val completedLessonIds: StateFlow<Set<String>> = _completedLessonIds.asStateFlow()

    /** Recebe cada conclusão que saiu da fila (enviada ou recusada); a meta do dia se liga aqui. */
    @Volatile
    var listener: CompletionListener = CompletionListener.None

    override fun onSettled(
        item: PendingCompletion,
        outcome: OutboxSubmission<LessonCompletionDto>,
    ) {
        when (outcome) {
            is OutboxSubmission.Sent -> listener.onCompletionSent(item, outcome.result)
            is OutboxSubmission.Dropped -> listener.onCompletionDropped(item)
            is OutboxSubmission.Kept -> Unit
        }
    }

    override suspend fun record(completion: PendingCompletion): CompletionDelivery {
        _completedLessonIds.update { it + completion.lessonId }
        return when (val submission = submit(completion)) {
            is OutboxSubmission.Sent -> CompletionDelivery.SENT
            is OutboxSubmission.Dropped -> CompletionDelivery.REFUSED
            is OutboxSubmission.Kept ->
                if (submission.error == ApiError.Network && !isOnline()) {
                    CompletionDelivery.WAITING_FOR_NETWORK
                } else {
                    CompletionDelivery.RETRYING
                }
        }
    }

    override suspend fun awaitDelivered(idempotencyKey: String) {
        pendingKeys.first { idempotencyKey !in it }
    }

    /**
     * Como [OutboxQueue.keepSending], e antes lê a fila que sobrou do app fechado: essas lições já
     * contam como concluídas em Hoje enquanto esperam a rede.
     */
    fun keepSendingAndRemember(online: Flow<Boolean>) {
        scope.launch {
            val left = pending().map { it.lessonId }
            if (left.isNotEmpty()) _completedLessonIds.update { it + left }
        }
        keepSending(online)
    }
}
