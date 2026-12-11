package com.moonglish.app.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Um registro que espera a confirmação do servidor, identificado pelo `Idempotency-Key` do envio. */
interface OutboxItem {
    val idempotencyKey: String
}

/** Os registros que o servidor ainda não confirmou, guardados no aparelho. */
interface OutboxStore<T : OutboxItem> {
    /** Na ordem em que foram gravados. */
    suspend fun pending(): List<T>

    /** Acrescenta no fim; a mesma chave de novo não duplica. */
    suspend fun add(item: T)

    suspend fun remove(idempotencyKey: String)
}

/**
 * A fila num arquivo do DataStore (`files/datastore/<arquivo>.preferences_pb`), que sobrevive ao app
 * fechado e fica fora do backup e da transferência entre aparelhos, como o resto de `datastore/`
 * (`backup_rules.xml`). Cada gravação troca a lista inteira, guardada em [preferenceName], numa
 * transação do DataStore (que já é atômica: não precisa de outra trava em volta).
 *
 * Falha de disco (cheio, erro de escrita) nunca sobe para quem grava: o registro que não coube no
 * arquivo fica em memória ([unsaved]) e continua na fila enquanto o processo vive, e a remoção que
 * falha deixa o registro no arquivo, para ser reenviado com a mesma chave (o servidor responde 200
 * sem duplicar).
 */
open class DataStoreOutboxStore<T : OutboxItem>(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
    itemSerializer: KSerializer<T>,
    preferenceName: String,
) : OutboxStore<T> {
    private val serializer = ListSerializer(itemSerializer)
    private val queue = stringPreferencesKey(preferenceName)

    /** Os registros que o arquivo não conseguiu gravar, na ordem; saem como os outros. */
    private val unsaved = MutableStateFlow<List<T>>(emptyList())

    override suspend fun pending(): List<T> {
        val saved =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
                .let(::decode)
        return saved + unsaved.value.filter { kept -> saved.none { it.idempotencyKey == kept.idempotencyKey } }
    }

    override suspend fun add(item: T) {
        try {
            dataStore.edit { prefs ->
                val current = decode(prefs)
                if (current.none { it.idempotencyKey == item.idempotencyKey }) {
                    prefs[queue] = json.encodeToString(serializer, current + item)
                }
            }
        } catch (failure: IOException) {
            unsaved.update { kept -> if (kept.any { it.idempotencyKey == item.idempotencyKey }) kept else kept + item }
        }
    }

    override suspend fun remove(idempotencyKey: String) {
        unsaved.update { kept -> kept.filterNot { it.idempotencyKey == idempotencyKey } }
        try {
            dataStore.edit { prefs ->
                val remaining = decode(prefs).filterNot { it.idempotencyKey == idempotencyKey }
                if (remaining.isEmpty()) prefs.remove(queue) else prefs[queue] = json.encodeToString(serializer, remaining)
            }
        } catch (failure: IOException) {
            // Fica no arquivo: na próxima abertura vai de novo com a mesma chave, e o servidor não duplica.
        }
    }

    /** Arquivo ilegível (versão antiga, gravação cortada) vira fila vazia em vez de travar o envio. */
    private fun decode(prefs: Preferences): List<T> {
        val stored = prefs[queue] ?: return emptyList()
        return try {
            json.decodeFromString(serializer, stored)
        } catch (invalid: SerializationException) {
            emptyList()
        } catch (invalid: IllegalArgumentException) {
            emptyList()
        }
    }
}

/**
 * Espera entre os reenvios quando o servidor não respondeu ou respondeu com erro passageiro: começa em
 * [initialMillis] e dobra até [maxMillis]. A chamada é idempotente (mesmo `Idempotency-Key`), então
 * repetir não duplica nada.
 */
data class OutboxRetryPolicy(
    val initialMillis: Long = 5_000,
    val maxMillis: Long = 5 * 60_000,
) {
    fun next(currentMillis: Long): Long = (currentMillis * 2).coerceAtMost(maxMillis)
}

/** O que aconteceu com o primeiro envio de um registro. */
sealed interface OutboxSubmission<out R> {
    /** O servidor confirmou (201, ou 200 num reenvio com a mesma chave). */
    data class Sent<R>(
        val result: R,
    ) : OutboxSubmission<R>

    /** Ficou na fila: sem rede, 408, 429, 5xx ou falha da cifra do token. Vai de novo com a mesma chave. */
    data class Kept(
        val error: ApiError,
    ) : OutboxSubmission<Nothing>

    /** Recusa que se repetiria igual (4xx definitivo, resposta fora do contrato): saiu da fila. */
    data class Dropped(
        val error: ApiError,
    ) : OutboxSubmission<Nothing>
}

/**
 * Fila de envio sem rede (D4, Q6), comum às Tentativas e às conclusões. Todo registro é gravado no
 * aparelho antes do envio e só sai da fila quando o servidor responde: 201 ou 200 (reenvio com a mesma
 * chave, nada duplicado), ou um erro 4xx definitivo, como 422 `idempotency_key_reused` ou 404, que
 * nunca vai mudar e não é repetido para sempre. Sem rede, 408, 429, 5xx ou falha da cifra do token:
 * fica e é reenviado com a mesma chave e o mesmo corpo.
 *
 * A gravação nunca espera a rede: só o envio passa pela trava [sending] (um por vez, na ordem). Cada
 * chave tem no máximo uma entrega em andamento ([inFlight]): [flush] e [submit] da mesma chave esperam
 * a mesma chamada, em vez de mandarem a chave duas vezes ao mesmo tempo.
 *
 * Quando reenvia: ao chamar [keepSending] (abertura do app, com a fila que sobrou do app fechado), toda
 * vez que a rede volta e, enquanto houver rede, depois de uma falha passageira, com a espera de
 * [OutboxRetryPolicy]. Tudo roda em [scope], o escopo do processo: sair da lição não cancela a
 * gravação nem o envio já começado.
 */
open class OutboxQueue<T : OutboxItem, R>(
    private val store: OutboxStore<T>,
    private val send: suspend (T) -> ApiResult<R>,
    private val scope: CoroutineScope,
    private val retry: OutboxRetryPolicy = OutboxRetryPolicy(),
) {
    /** Um envio por vez, na ordem em que pediram a vez. Nunca segura gravação. */
    private val sending = Mutex()

    /** A entrega em andamento de cada chave. Acesso só com `synchronized(inFlight)`. */
    private val inFlight = HashMap<String, Deferred<OutboxSubmission<R>>>()

    /**
     * Como terminou cada registro que já saiu da fila neste processo (enviado ou recusado de vez). Uma
     * leitura antiga da fila que ainda o traga não o envia de novo.
     */
    private val settled = ConcurrentHashMap<String, OutboxSubmission<R>>()

    private val retryLater = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val _pendingKeys = MutableStateFlow<Set<String>>(emptySet())

    /**
     * As chaves dos registros que ainda esperam o servidor, entre os gravados ou lidos do arquivo por
     * esta fila neste processo. Quem espera um registro sair da fila observa este valor.
     */
    val pendingKeys: StateFlow<Set<String>> = _pendingKeys.asStateFlow()

    /**
     * Grava [item] na hora, mesmo com outro envio lento em andamento, e tenta enviá-lo assim que for a
     * vez dele. Quem espera pode desistir (cancelar) sem perder o registro: a gravação e o envio rodam
     * no escopo da fila.
     */
    suspend fun submit(item: T): OutboxSubmission<R> =
        scope
            .async {
                settled[item.idempotencyKey]?.let { return@async it }
                store.add(item)
                _pendingKeys.update { it + item.idempotencyKey }
                val submission = deliverOnce(item).await()
                if (submission is OutboxSubmission.Kept) retryLater.tryEmit(Unit)
                submission
            }.await()

    /**
     * Envia o que está na fila, na ordem. Para na primeira falha passageira, sem insistir na hora.
     * Devolve `true` quando a fila ficou vazia.
     */
    suspend fun flush(): Boolean {
        val items = store.pending()
        _pendingKeys.update { keys -> keys + items.map { it.idempotencyKey }.filterNot(settled::containsKey) }
        for (item in items) {
            if (deliverOnce(item).await() is OutboxSubmission.Kept) return false
        }
        return true
    }

    /** Os registros que ainda esperam o servidor. */
    suspend fun pending(): List<T> = store.pending()

    /**
     * Mantém a fila andando enquanto o processo vive: envia ao abrir com rede e sempre que [online]
     * volta a `true`; depois de uma falha passageira com rede, tenta de novo com espera crescente. Uma
     * falha inesperada (disco, arquivo) conta como falha passageira: o laço segue e o processo não cai.
     */
    fun keepSending(online: Flow<Boolean>): Job =
        scope.launch {
            var isOnline = false
            merge(online.map { if (it) Trigger.ONLINE else Trigger.OFFLINE }, retryLater.map { Trigger.RETRY })
                .collectLatest { trigger ->
                    when (trigger) {
                        Trigger.OFFLINE -> {
                            isOnline = false
                            return@collectLatest
                        }
                        Trigger.ONLINE -> isOnline = true
                        Trigger.RETRY -> if (!isOnline) return@collectLatest
                    }
                    var wait = retry.initialMillis
                    if (trigger == Trigger.RETRY) {
                        delay(wait)
                        wait = retry.next(wait)
                    }
                    while (!flushSurvivingFailures()) {
                        delay(wait)
                        wait = retry.next(wait)
                    }
                }
        }

    /** [flush] que não derruba o laço de reenvio; o cancelamento passa (sair do processo, rede caindo). */
    private suspend fun flushSurvivingFailures(): Boolean =
        try {
            flush()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            false
        }

    /**
     * A entrega de [item]: a que já está em andamento para a mesma chave, ou uma nova, no escopo da
     * fila (quem espera pode desistir sem cortar o envio).
     */
    private fun deliverOnce(item: T): Deferred<OutboxSubmission<R>> {
        val key = item.idempotencyKey
        val delivery =
            synchronized(inFlight) {
                inFlight.getOrPut(key) {
                    scope.async(start = CoroutineStart.LAZY) {
                        try {
                            deliver(item)
                        } finally {
                            synchronized(inFlight) { inFlight.remove(key) }
                        }
                    }
                }
            }
        delivery.start()
        return delivery
    }

    private suspend fun deliver(item: T): OutboxSubmission<R> {
        val key = item.idempotencyKey
        // Saiu da fila enquanto esperava a vez (outra entrega da mesma chave): não envia de novo, só
        // confirma a remoção do arquivo.
        val outcome = sending.withLock { settled[key] ?: outcomeOf(send(item)) }
        if (outcome !is OutboxSubmission.Kept) leave(item, outcome)
        return outcome
    }

    private fun outcomeOf(result: ApiResult<R>): OutboxSubmission<R> =
        when (result) {
            is ApiResult.Success -> OutboxSubmission.Sent(result.value)
            is ApiResult.Failure ->
                if (result.error.isPermanent()) OutboxSubmission.Dropped(result.error) else OutboxSubmission.Kept(result.error)
        }

    /**
     * O registro [item] saiu da fila: confirmado pelo servidor ([OutboxSubmission.Sent]) ou recusado de
     * vez ([OutboxSubmission.Dropped]). Chamado uma vez por registro, antes de ele sair do arquivo, para
     * quem precisa da resposta do servidor (a meta do dia, na fila das conclusões).
     */
    protected open fun onSettled(
        item: T,
        outcome: OutboxSubmission<R>,
    ) = Unit

    /** Fora da trava de envio: a remoção do arquivo não atrasa o próximo envio. */
    private suspend fun leave(
        item: T,
        outcome: OutboxSubmission<R>,
    ) {
        val key = item.idempotencyKey
        if (settled.putIfAbsent(key, outcome) == null) onSettled(item, outcome)
        _pendingKeys.update { it - key }
        store.remove(key)
    }

    /**
     * Erro que se repetiria igual em todo reenvio: 4xx (menos 408 e 429) e resposta fora do contrato.
     * Sem rede, 5xx e falha da cifra do token passam.
     */
    private fun ApiError.isPermanent(): Boolean =
        when (this) {
            is ApiError.Http -> status in HTTP_CLIENT_ERRORS && status != HTTP_REQUEST_TIMEOUT && status != HTTP_TOO_MANY_REQUESTS
            ApiError.InvalidResponse -> true
            ApiError.Network, ApiError.SecureStorage -> false
        }

    private enum class Trigger {
        ONLINE,
        OFFLINE,
        RETRY,
    }

    private companion object {
        val HTTP_CLIENT_ERRORS = 400..499
        const val HTTP_REQUEST_TIMEOUT = 408
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
