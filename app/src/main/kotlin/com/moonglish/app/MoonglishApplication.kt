package com.moonglish.app

import android.app.Application
import com.moonglish.app.analytics.AnalyticsSettings
import com.moonglish.app.analytics.PostHogAnalyticsController
import com.moonglish.app.analytics.PostHogSetup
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
        PostHogSetup.start(
            context = this,
            settings =
                AnalyticsSettings(
                    apiKey = BuildConfig.POSTHOG_API_KEY,
                    host = BuildConfig.POSTHOG_HOST,
                ),
        )
        // Desligado até a escolha guardada dizer "granted" (S-40 ou interruptor da Conta).
        appScope.bindAnalyticsToConsent(container.consentRepository, PostHogAnalyticsController)
    }
}
