package com.moonglish.app.testing

import com.moonglish.app.data.config.AppConfig
import com.moonglish.app.data.config.AppConfigSource
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow

/** Configuração do app em memória: [config] é a última recebida; `null`, nunca recebida. Conta as buscas pedidas. */
class FakeAppConfigSource(
    initial: AppConfig? = null,
) : AppConfigSource {
    override val config = MutableStateFlow(initial)
    var refreshRequests = 0

    override fun refreshInBackground() {
        refreshRequests++
    }

    override suspend fun refresh(): ApiResult<AppConfig> {
        refreshRequests++
        return config.value?.let { ApiResult.Success(it) } ?: ApiResult.Failure(ApiError.Network)
    }
}

/** A configuração do exemplo `configuracao` de `getAppConfig` (api/openapi.yaml), com todos os endereços. */
fun contractAppConfig(): AppConfig =
    AppConfig(
        minAndroidVersionCode = 1,
        privacyPolicyUrl = "https://moonglish.example/privacidade",
        termsUrl = "https://moonglish.example/termos",
        faqUrl = "https://moonglish.example/perguntas-frequentes",
        contentRemovalUrl = "https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo",
        accountDeletionUrl = "https://moonglish.example/exclusao-e-remocao#exclusao-de-conta",
        supportEmail = "suporte@moonglish.example",
    )
