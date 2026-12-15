package com.moonglish.app.data.config

import com.moonglish.app.data.network.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A regra da versão mínima da Atualização obrigatória (S-28, telas da loja 05; spec H5, R1.6 e seção 13, "Técnica").
 *
 * Cada [check] pede a configuração ao servidor naquele momento ([fetchFresh], o `GET /v1/app-config` sem cache) e só
 * essa resposta decide:
 * - `min_app_version.android` acima de [installedVersionCode]: [mustUpdate] fica `true` e a S-28 cobre o app;
 * - igual ou abaixo: `false` (e um bloqueio anterior sai);
 * - sem rede, tempo esgotado, 5xx, corpo ilegível ou qualquer falha da busca: `false`. A configuração guardada no
 *   aparelho nunca entra na conta, nem um bloqueio de uma consulta anterior: sem resposta agora, o app não bloqueia.
 *
 * A consulta corre no [scope] sem segurar nada: o app abre normal e a S-28 só aparece quando a resposta chega.
 * Enquanto uma consulta corre, o estado anterior fica (a S-28 não pisca na volta da tela da Play) e um novo pedido
 * não abre outra. Nada vai para log: nem as versões, nem a resposta.
 */
class MinAppVersionGate(
    private val installedVersionCode: Int,
    private val scope: CoroutineScope,
    private val fetchFresh: suspend () -> ApiResult<AppConfig>,
) {
    private val blocked = MutableStateFlow(false)

    /** `true` só quando a última consulta ao servidor disse que esta versão está abaixo da mínima. */
    val mustUpdate: StateFlow<Boolean> = blocked.asStateFlow()

    private var checking: Job? = null

    /** Consulta o servidor de novo, sem esperar. Chamado na abertura do app e a cada volta do segundo plano. */
    fun check() {
        if (checking?.isActive == true) return
        checking = scope.launch { blocked.value = mustUpdate(installedVersionCode, fetchOrNull()) }
    }

    private suspend fun fetchOrNull(): ApiResult<AppConfig>? =
        try {
            fetchFresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unexpected: RuntimeException) {
            // Uma resposta que o cliente não esperava (corpo vazio num 2xx, por exemplo) também não bloqueia.
            null
        }

    companion object {
        /** A regra pura: só uma resposta do servidor com a mínima acima da instalada bloqueia. */
        fun mustUpdate(
            installedVersionCode: Int,
            fresh: ApiResult<AppConfig>?,
        ): Boolean = fresh is ApiResult.Success && fresh.value.minAndroidVersionCode > installedVersionCode
    }
}
