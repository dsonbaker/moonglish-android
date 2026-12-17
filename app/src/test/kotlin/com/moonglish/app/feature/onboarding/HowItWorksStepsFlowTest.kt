package com.moonglish.app.feature.onboarding

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.OnboardingEvents
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Onboarding 03e, critério C1 (spec H6 e seção 8; estados.md, seção 7.5): "Pular" nos passos 1 a 3 da S-45 abre a
 * primeira lição (Hoje), uma vez, com o evento `onboarding_how_completed` dizendo que foi por "Pular" e em que passo,
 * só com valores fixos e só com o consentimento da S-40. O gesto e "Entendi" seguem no [HowItWorksFlowTest].
 */
class HowItWorksStepsFlowTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun rig(events: AnalyticsEvents = RecordingAnalyticsEvents()): OnboardingRig =
        OnboardingRig(events = events).apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = "A2", completed = false) }
            api.settingsResponse = { progressDto(cefrLevel = "A2", completed = true) }
        }

    /** Da S-04 à S-45, pela S-43 sem nada feito. */
    private fun TestScope.openHowItWorks(rig: OnboardingRig): OnboardingViewModel {
        val vm = rig.viewModel()
        advanceUntilIdle()
        vm.onStartLesson()
        advanceUntilIdle()
        vm.onHabitNext()
        assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
        return vm
    }

    @Test
    fun skipOnStepsOneToThreeOpensTheFirstLessonWithTheStepInTheEvent() =
        runTest {
            (1..3).forEach { step ->
                val events = RecordingAnalyticsEvents()
                val vm = openHowItWorks(rig(events))

                vm.onHowItWorksSkipped(step)

                assertEquals(OnboardingUiState.Today, vm.uiState.value)
                assertEquals(
                    mapOf(
                        OnboardingEvents.PROP_HOW_METHOD to OnboardingEvents.METHOD_SKIP,
                        OnboardingEvents.PROP_HOW_SKIPPED_STEP to step,
                    ),
                    events.last(OnboardingEvents.HOW_COMPLETED),
                )
            }
        }

    @Test
    fun skipEndsTheScreenOnceAndNothingElseRepeatsTheEvent() =
        runTest {
            val events = RecordingAnalyticsEvents()
            val vm = openHowItWorks(rig(events))

            vm.onHowItWorksSkipped(2)
            vm.onHowItWorksSkipped(3)
            vm.onHowItWorksDone(byGesture = true)

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(1, events.names.count { it == OnboardingEvents.HOW_COMPLETED })
            assertEquals(2, events.last(OnboardingEvents.HOW_COMPLETED)[OnboardingEvents.PROP_HOW_SKIPPED_STEP])
        }

    @Test
    fun thereIsNoSkipOutsideStepsOneToThree() =
        runTest {
            val events = RecordingAnalyticsEvents()
            val vm = openHowItWorks(rig(events))

            // No passo 4 "Pular" some: a S-45 só termina pelo gesto ou por "Entendi".
            vm.onHowItWorksSkipped(4)
            vm.onHowItWorksSkipped(0)

            assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
            assertTrue(events.names.none { it == OnboardingEvents.HOW_COMPLETED })
        }

    @Test
    fun skipIsReachedOnlyFromTheHabitScreen() =
        runTest {
            val vm = rig().viewModel()
            advanceUntilIdle()
            assertTrue(vm.uiState.value is OnboardingUiState.LevelResult)

            vm.onHowItWorksSkipped(1)

            assertTrue(vm.uiState.value is OnboardingUiState.LevelResult)
        }

    @Test
    fun theSkipEventLeavesOnlyAfterConsentAndWithFixedValues() =
        runTest {
            val sdk = RecordingSdk()
            val controller = ConsentGatedAnalyticsController(sdk)

            // Sem o aceite da S-40, nada sai.
            controller.setEnabled(false)
            val declined = openHowItWorks(rig(controller))
            declined.onHowItWorksSkipped(1)
            assertEquals(OnboardingUiState.Today, declined.uiState.value)
            assertTrue(sdk.captured.none { it.first == OnboardingEvents.HOW_COMPLETED })

            // Com o aceite, sai com o método e o passo, nada de texto livre.
            controller.setEnabled(true)
            val accepted = openHowItWorks(rig(controller))
            accepted.onHowItWorksSkipped(3)
            val properties = sdk.captured.last { it.first == OnboardingEvents.HOW_COMPLETED }.second
            assertEquals(setOf(OnboardingEvents.PROP_HOW_METHOD, OnboardingEvents.PROP_HOW_SKIPPED_STEP), properties.keys)
            assertEquals(OnboardingEvents.METHOD_SKIP, properties[OnboardingEvents.PROP_HOW_METHOD])
            assertEquals(3, properties[OnboardingEvents.PROP_HOW_SKIPPED_STEP])
        }

    /** O SDK de análise: guarda o que chega com ele ligado. */
    private class RecordingSdk : AnalyticsSdk {
        private var on = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean = true

        override fun optIn() {
            on = true
        }

        override fun optOut() {
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event to properties
        }
    }
}
