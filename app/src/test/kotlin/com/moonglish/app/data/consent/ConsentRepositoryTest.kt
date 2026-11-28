package com.moonglish.app.data.consent

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.moonglish.app.analytics.bindAnalyticsToConsent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Escolha de análise guardada no aparelho e o PostHog seguindo essa escolha (H11, Q3, Q4). */
class ConsentRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    private fun TestScope.repository() =
        DataStoreConsentRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("analytics_consent.preferences_pb") },
        )

    @Test
    fun startsUnsetWithNoDismissalsAndAsks() =
        runTest(testDispatcher) {
            val prefs = repository().preferences.first()

            assertEquals(ConsentPreferences(AnalyticsConsent.UNSET, 0), prefs)
            assertTrue(prefs.shouldAsk)
            assertFalse(prefs.analyticsEnabled)
        }

    @Test
    fun storesTheChoiceWithTheDesignKeys() =
        runTest(testDispatcher) {
            val repository = repository()

            repository.setConsent(AnalyticsConsent.GRANTED)

            val prefs = repository.preferences.first()
            assertTrue(prefs.analyticsEnabled)
            assertFalse(prefs.shouldAsk)
        }

    @Test
    fun dismissalsStopAtTwo() =
        runTest(testDispatcher) {
            val repository = repository()

            repository.recordDismissal()
            assertTrue(repository.preferences.first().shouldAsk)
            repository.recordDismissal()
            repository.recordDismissal()

            val prefs = repository.preferences.first()
            assertEquals(2, prefs.dismissals)
            assertFalse(prefs.shouldAsk)
            assertFalse(prefs.analyticsEnabled)
        }

    @Test
    fun analyticsFollowsTheStoredConsentRightAway() =
        runTest(testDispatcher) {
            val repository = repository()
            val calls = mutableListOf<Boolean>()

            backgroundScope.bindAnalyticsToConsent(repository) { enabled -> calls += enabled }
            runCurrent()
            repository.recordDismissal()
            runCurrent()
            repository.setConsent(AnalyticsConsent.GRANTED)
            runCurrent()
            repository.setConsent(AnalyticsConsent.DENIED)
            runCurrent()

            // Desligado no início, liga só com "granted", desliga na hora; fechar sem escolha não liga.
            assertEquals(listOf(false, true, false), calls)
        }

    @Test
    fun unknownStoredValueIsUnset() {
        assertEquals(AnalyticsConsent.UNSET, AnalyticsConsent.fromStored("talvez"))
        assertEquals(AnalyticsConsent.UNSET, AnalyticsConsent.fromStored(null))
        assertEquals(AnalyticsConsent.GRANTED, AnalyticsConsent.fromStored("granted"))
        assertEquals(AnalyticsConsent.DENIED, AnalyticsConsent.fromStored("denied"))
    }
}
