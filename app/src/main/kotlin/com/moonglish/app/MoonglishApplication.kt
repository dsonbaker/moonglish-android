package com.moonglish.app

import android.app.Application
import com.moonglish.app.analytics.AnalyticsSettings
import com.moonglish.app.analytics.PostHogSetup

class MoonglishApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PostHogSetup.start(
            context = this,
            settings =
                AnalyticsSettings(
                    apiKey = BuildConfig.POSTHOG_API_KEY,
                    host = BuildConfig.POSTHOG_HOST,
                ),
        )
    }
}
