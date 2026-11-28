package com.moonglish.app.analytics

import android.content.Context
import com.posthog.PersonProfiles
import com.posthog.PostHog
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig

/** Configuração do PostHog vinda do build (local.properties ou CI), nunca do código. */
data class AnalyticsSettings(
    val apiKey: String,
    val host: String,
)

/**
 * Início do PostHog conforme o ADR-0001 (hub `docs/adr/0001-telemetria.md`).
 *
 * - Sem chave configurada, o SDK não inicia.
 * - Só é iniciado com o consentimento do aluno (S-40, H11): quem chama [start] é o
 *   [ConsentGatedAnalyticsController], e só com a escolha guardada `granted`. O `optOut = true`
 *   da configuração é só uma rede de segurança: o `setup` do SDK busca a configuração remota
 *   mesmo com opt-out, por isso ele não pode rodar antes do consentimento.
 * - Nada de captura automática de ciclo de vida do app (Q4), telas, toques, deep links, gravação
 *   de sessão, pesquisas ou erros (crash é do Crashlytics), para não levar texto do aluno nem
 *   dado pessoal. Só vão os eventos da lição que o app envia de propósito.
 * - GeoIP desligado: a localização não é inferida pelo IP.
 */
object PostHogSetup {
    fun configFor(settings: AnalyticsSettings): PostHogAndroidConfig? {
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) return null
        return PostHogAndroidConfig(
            projectToken = apiKey,
            host = settings.host,
            captureApplicationLifecycleEvents = false,
            captureDeepLinks = false,
            captureScreenViews = false,
            capturePushNotificationSubscriptions = false,
            capturePushNotificationOpened = false,
        ).apply {
            optOut = true
            sessionReplay = false
            captureElementInteractions = false
            captureRageClicks = false
            captureDeadClicks = false
            surveys = false
            disableGeoIp = true
            personProfiles = PersonProfiles.IDENTIFIED_ONLY
            errorTrackingConfig.autoCapture = false
            debug = false
        }
    }

    /**
     * Inicia o SDK se houver chave. Devolve `true` quando iniciou. Uma falha do SDK não derruba o
     * app: a escolha fica guardada e a próxima abertura tenta de novo (estados.md 18.5).
     */
    fun start(
        context: Context,
        settings: AnalyticsSettings,
    ): Boolean {
        val config = configFor(settings) ?: return false
        return try {
            PostHogAndroid.setup(context, config)
            true
        } catch (error: RuntimeException) {
            false
        }
    }
}

/** O PostHog atrás de [AnalyticsSdk]. Nada aqui roda antes de a escolha ser `granted`. */
class PostHogSdk(
    private val context: Context,
    private val settings: AnalyticsSettings,
) : AnalyticsSdk {
    override fun start(): Boolean = PostHogSetup.start(context, settings)

    override fun optIn() = PostHog.optIn()

    override fun optOut() = PostHog.optOut()
}
