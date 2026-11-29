package com.moonglish.app

import android.app.Application
import com.moonglish.app.analytics.AnalyticsSettings
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.PostHogSdk
import com.moonglish.app.analytics.bindAnalyticsToConsent
import com.moonglish.app.di.ApiSettings
import com.moonglish.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MoonglishApplication : Application() {
    /** Escopo do processo, para o que acompanha o app inteiro (PostHog seguindo a escolha). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var container: AppContainer
        private set

    /** Envio de eventos ao PostHog, que só sai com a escolha `granted` (H11). */
    lateinit var analytics: ConsentGatedAnalyticsController
        private set

    override fun onCreate() {
        super.onCreate()
        container =
            AppContainer(
                context = this,
                apiSettings =
                    ApiSettings(
                        baseUrl = BuildConfig.API_BASE_URL,
                        mockPrefer = if (BuildConfig.DEBUG) BuildConfig.API_MOCK_PREFER else "",
                    ),
            )
        // O PostHog não é iniciado aqui: só quando a escolha guardada for "granted" (na abertura,
        // no "Aceitar" da S-40 ou no interruptor da Conta). Antes disso, nenhum contato com ele.
        analytics =
            ConsentGatedAnalyticsController(
                PostHogSdk(
                    context = this,
                    settings =
                        AnalyticsSettings(
                            apiKey = BuildConfig.POSTHOG_API_KEY,
                            host = BuildConfig.POSTHOG_HOST,
                        ),
                ),
            )
        appScope.bindAnalyticsToConsent(container.consentRepository, analytics)
    }
}
