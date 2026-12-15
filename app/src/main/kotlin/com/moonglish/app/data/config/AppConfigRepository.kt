package com.moonglish.app.data.config

import android.util.Patterns
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.AppConfigDto
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * A configuração do app vinda de `GET /v1/app-config` (telas da loja). Endereço ou e-mail `null` esconde só o item
 * que depende dele (P-D2). Endereço que não é `https` também vira `null`: o contrato só admite `https`, e o app não
 * abre outro esquema vindo do servidor. E-mail que não é um endereço válido ([Patterns.EMAIL_ADDRESS]) também.
 *
 * [minAndroidVersionCode] é o `min_app_version.android`: o app guarda e expõe, e a Atualização obrigatória (S-28,
 * ticket 05) compara com o `versionCode`.
 */
@Serializable
data class AppConfig(
    @SerialName("min_android_version_code") val minAndroidVersionCode: Int,
    @SerialName("privacy_policy_url") val privacyPolicyUrl: String? = null,
    @SerialName("terms_url") val termsUrl: String? = null,
    @SerialName("faq_url") val faqUrl: String? = null,
    @SerialName("content_removal_url") val contentRemovalUrl: String? = null,
    @SerialName("account_deletion_url") val accountDeletionUrl: String? = null,
    @SerialName("support_email") val supportEmail: String? = null,
) {
    // Os endereços e o e-mail não vão para log, nem por acidente num toString.
    override fun toString(): String = "AppConfig(minAndroidVersionCode=$minAndroidVersionCode, <endereços e e-mail ocultos>)"

    companion object {
        fun from(dto: AppConfigDto): AppConfig =
            AppConfig(
                minAndroidVersionCode = dto.minAppVersion.android,
                privacyPolicyUrl = dto.privacyPolicyUrl.httpsOrNull(),
                termsUrl = dto.termsUrl.httpsOrNull(),
                faqUrl = dto.faqUrl.httpsOrNull(),
                contentRemovalUrl = dto.contentRemovalUrl.httpsOrNull(),
                accountDeletionUrl = dto.accountDeletionUrl.httpsOrNull(),
                supportEmail = dto.supportEmail.emailOrNull(),
            )

        /**
         * Só um endereço de e-mail inteiro: um valor com `?`, `&` ou espaço viraria parâmetro ou lixo no `mailto:` e
         * esconde o item, como um `null`.
         */
        private fun String?.emailOrNull(): String? = this?.trim()?.takeIf { Patterns.EMAIL_ADDRESS.matcher(it).matches() }

        private fun String?.httpsOrNull(): String? = this?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
    }
}

/**
 * Fonte da configuração para as telas: [config] é a última recebida (guardada no aparelho), ou `null` enquanto o app
 * nunca recebeu nenhuma. A configuração guardada nunca bloqueia nada por si: sem rede ou com erro, fica a última.
 */
interface AppConfigSource {
    val config: StateFlow<AppConfig?>

    /** Busca de novo, sem esperar; uma busca por vez. Chamado no toque numa página que ainda não chegou. */
    fun refreshInBackground()

    /**
     * Busca e espera a resposta. Em falha, [config] continua com a última recebida. É o que a regra da versão mínima
     * ([MinAppVersionGate]) usa na abertura e na volta do segundo plano: o resultado é só a resposta desta busca.
     */
    suspend fun refresh(): ApiResult<AppConfig>
}

/** O pedido à API, separado para o teste trocar. */
fun interface AppConfigRemote {
    suspend fun fetch(): ApiResult<AppConfigDto>
}

class NetworkAppConfigRemote(
    private val api: MoonglishApi,
    private val json: Json,
) : AppConfigRemote {
    override suspend fun fetch(): ApiResult<AppConfigDto> = apiCall(json) { api.getAppConfig() }
}

/** Onde a última configuração fica guardada. */
interface AppConfigStore {
    suspend fun read(): AppConfig?

    /** Lança [IOException] se não gravar. */
    suspend fun write(config: AppConfig)
}

/** A última configuração num arquivo DataStore próprio, em JSON. Arquivo ilegível vale como "nunca recebida". */
class DataStoreAppConfigStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) : AppConfigStore {
    override suspend fun read(): AppConfig? =
        try {
            dataStore.data
                .first()[CONFIG]
                ?.let { json.decodeFromString<AppConfig>(it) }
        } catch (unreadable: IOException) {
            null
        } catch (invalid: SerializationException) {
            null
        } catch (invalid: IllegalArgumentException) {
            null
        }

    override suspend fun write(config: AppConfig) {
        dataStore.edit { it[CONFIG] = json.encodeToString(AppConfig.serializer(), config) }
    }

    companion object {
        const val FILE_NAME = "app_config"
        private val CONFIG = stringPreferencesKey("app_config")
    }
}

/**
 * Lê o guardado ao nascer e troca pela resposta do servidor quando ela chega. O guardado nunca sobrescreve uma
 * resposta que chegou antes dele. Falha ao gravar não desfaz a resposta: ela vale nesta abertura.
 */
class AppConfigRepository(
    private val remote: AppConfigRemote,
    private val store: AppConfigStore,
    private val scope: CoroutineScope,
) : AppConfigSource {
    private val current = MutableStateFlow<AppConfig?>(null)
    override val config: StateFlow<AppConfig?> = current.asStateFlow()

    private var refreshing: Job? = null

    init {
        scope.launch {
            val stored = store.read() ?: return@launch
            current.compareAndSet(null, stored)
        }
    }

    override fun refreshInBackground() {
        if (refreshing?.isActive == true) return
        refreshing = scope.launch { refresh() }
    }

    override suspend fun refresh(): ApiResult<AppConfig> =
        when (val result = remote.fetch()) {
            is ApiResult.Failure -> result
            is ApiResult.Success -> {
                val config = AppConfig.from(result.value)
                current.value = config
                try {
                    store.write(config)
                } catch (notSaved: IOException) {
                    // Vale nesta abertura; a próxima resposta tenta gravar de novo.
                }
                ApiResult.Success(config)
            }
        }
}
