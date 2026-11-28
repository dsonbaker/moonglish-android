package com.moonglish.app.analytics

import android.content.Context
import com.posthog.PersonProfiles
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
 * - Começa desligado (opt-out) até existir o consentimento do aluno (S-40, H11); quem liga e
 *   desliga é o [AnalyticsController], a partir da escolha guardada.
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

    /** Inicia o SDK se houver chave. Devolve `true` quando iniciou. */
    fun start(
        context: Context,
        settings: AnalyticsSettings,
    ): Boolean {
        val config = configFor(settings) ?: return false
        PostHogAndroid.setup(context, config)
        return true
    }
}
