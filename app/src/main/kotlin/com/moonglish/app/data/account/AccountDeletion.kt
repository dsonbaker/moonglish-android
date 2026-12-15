package com.moonglish.app.data.account

import com.moonglish.app.analytics.AnalyticsDistinctIdSource
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/** O resultado do pedido de exclusão (S-27). */
sealed interface AccountDeletionResult {
    /** O servidor respondeu 204: o aluno e os dados dele não existem mais lá. */
    data object Deleted : AccountDeletionResult

    /** Nada foi apagado: sem rede ([offline]) ou erro do servidor, tempo esgotado e qualquer resposta que não o 204. */
    data class Failed(
        val offline: Boolean,
    ) : AccountDeletionResult
}

/** Pede ao servidor a exclusão do aluno do aparelho. Não apaga nada no celular: isso vem depois, só com o 204. */
fun interface AccountDeletion {
    suspend fun delete(): AccountDeletionResult
}

/**
 * `DELETE /v1/learners/me` (`deleteCurrentLearner`, spec H1 e P9):
 * - Sem rede, nem tenta: nada é apagado e a S-27 mostra "Sem internet".
 * - O cabeçalho `Analytics-Distinct-Id` leva o id do PostHog que o SDK guardou ([distinctId]) sempre que houver um,
 *   mesmo com a análise de uso recusada agora (E4). Sem id, o cabeçalho não vai. O mesmo id vai também na repetição.
 * - 401 (token só vencido) não é exclusão nem falha final: o token é renovado pela regra de sempre
 *   (`POST /v1/learners/anonymous` com o mesmo `installation_id`, [LearnerRepository.withAuthorization]) e a exclusão
 *   é repetida. Com a resposta perdida de uma exclusão que deu certo, a repetição apaga o aluno vazio que a renovação
 *   criou e responde 204: o resultado é o mesmo.
 * - Só o 204 conta. Logo ao recebê-lo, o [learner] fica marcado como excluído e nenhum pedido deste processo renova o
 *   token, para nenhuma fila criar outro aluno antes de o celular ser limpo.
 * - Até [timeoutMillis] (15 s, estados.md seção 2) com o botão e o voltar travados; depois disso, erro com "Tentar de
 *   novo". Se o servidor tiver apagado mesmo assim, o "Tentar de novo" cai no caso da resposta perdida.
 *
 * O id do PostHog nunca vai para log: o cliente HTTP não tem interceptor de log ([com.moonglish.app.data.network.NetworkModule]).
 */
class NetworkAccountDeletion(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
    private val distinctId: AnalyticsDistinctIdSource,
    private val isOnline: () -> Boolean,
    private val ioDispatcher: CoroutineDispatcher,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
) : AccountDeletion {
    override suspend fun delete(): AccountDeletionResult {
        // Um 204 já recebido neste processo (o tempo esgotou depois dele): a exclusão está feita.
        if (learner.isDeleted) return AccountDeletionResult.Deleted
        if (!isOnline()) return AccountDeletionResult.Failed(offline = true)
        val id = withContext(ioDispatcher) { distinctId.read() }
        val result =
            withTimeoutOrNull(timeoutMillis) {
                apiCall(json) { learner.withAuthorization { authorization -> deleteOnce(authorization, id) } }
            }
        return when {
            result is ApiResult.Success || learner.isDeleted -> AccountDeletionResult.Deleted
            result is ApiResult.Failure && result.error == ApiError.Network -> AccountDeletionResult.Failed(offline = !isOnline())
            else -> AccountDeletionResult.Failed(offline = false)
        }
    }

    /** Um pedido. Qualquer status que não o 204 sobe como [HttpException]: o 401 volta pela renovação do token. */
    private suspend fun deleteOnce(
        authorization: String,
        analyticsDistinctId: String?,
    ) {
        val response = api.deleteCurrentLearner(authorization, analyticsDistinctId)
        if (response.code() != HTTP_NO_CONTENT) throw HttpException(response)
        learner.markDeleted()
    }

    companion object {
        /** O máximo com o botão e o voltar travados (estados.md, seção 2). */
        const val TIMEOUT_MILLIS: Long = 15_000L

        private const val HTTP_NO_CONTENT = 204
    }
}
