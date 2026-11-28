package com.moonglish.app.analytics

import com.posthog.PersonProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostHogSetupTest {
    private val host = "https://us.i.posthog.com"

    @Test
    fun withoutKeyTheSdkDoesNotStart() {
        assertNull(PostHogSetup.configFor(AnalyticsSettings(apiKey = "", host = host)))
        assertNull(PostHogSetup.configFor(AnalyticsSettings(apiKey = "   ", host = host)))
    }

    @Test
    fun withKeyStartsOptedOutUntilConsent() {
        val config = requireNotNull(PostHogSetup.configFor(AnalyticsSettings(apiKey = "phc_test", host = host)))

        assertEquals("phc_test", config.projectToken)
        assertEquals(host, config.host)
        assertTrue(config.optOut)
    }

    @Test
    fun noAutomaticCaptureThatCouldCarryStudentTextOrPersonalData() {
        val config = PostHogSetup.configFor(AnalyticsSettings(apiKey = "phc_test", host = host))!!

        // Q4: sem eventos automáticos de ciclo de vida do app.
        assertFalse(config.captureApplicationLifecycleEvents)
        assertFalse(config.captureScreenViews)
        assertFalse(config.captureDeepLinks)
        assertFalse(config.sessionReplay)
        assertFalse(config.captureElementInteractions)
        assertFalse(config.captureRageClicks)
        assertFalse(config.captureDeadClicks)
        assertFalse(config.surveys)
        assertFalse(config.capturePushNotificationSubscriptions)
        assertFalse(config.capturePushNotificationOpened)
        assertFalse(config.errorTrackingConfig.autoCapture)
        assertTrue(config.disableGeoIp)
        assertEquals(PersonProfiles.IDENTIFIED_ONLY, config.personProfiles)
    }
}
