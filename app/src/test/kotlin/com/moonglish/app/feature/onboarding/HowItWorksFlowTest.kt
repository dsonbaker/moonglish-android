package com.moonglish.app.feature.onboarding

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
import org.junit.Rule
import org.junit.Test

/**
 * Onboarding 03b, critério C2 (spec H6): a S-45 no [OnboardingViewModel]. A S-43 leva a ela; o gesto ou "Entendi"
 * abrem a primeira lição (Hoje), uma vez, com o evento de como terminou; o app fechado na S-45 reabre em Hoje.
 */
class HowItWorksFlowTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val events = RecordingAnalyticsEvents()

    private val rig =
        OnboardingRig(events = events).apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = "A2", completed = false) }
            api.settingsResponse = { progressDto(cefrLevel = "A2", completed = true) }
        }

    /** Da S-04 à S-45, pela S-43 sem nada feito. */
    private fun TestScope.openHowItWorks(): OnboardingViewModel {
        val vm = rig.viewModel()
        advanceUntilIdle()
        vm.onStartLesson()
        advanceUntilIdle()
        vm.onHabitNext()
        assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
        return vm
    }

    @Test
    fun theGestureOpensTheFirstLessonOnce() =
        runTest {
            val vm = openHowItWorks()

            vm.onHowItWorksDone(byGesture = true)

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(
                mapOf(OnboardingEvents.PROP_HOW_METHOD to OnboardingEvents.METHOD_GESTURE),
                events.last(OnboardingEvents.HOW_COMPLETED),
            )
            // Um segundo aviso não muda nada nem repete o evento.
            vm.onHowItWorksDone(byGesture = false)
            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(1, events.names.count { it == OnboardingEvents.HOW_COMPLETED })
        }

    @Test
    fun gotItOpensTheFirstLesson() =
        runTest {
            val vm = openHowItWorks()

            vm.onHowItWorksDone(byGesture = false)

            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertEquals(
                mapOf(OnboardingEvents.PROP_HOW_METHOD to OnboardingEvents.METHOD_BUTTON),
                events.last(OnboardingEvents.HOW_COMPLETED),
            )
        }

    @Test
    fun howItWorksIsReachedOnlyFromTheHabitScreen() =
        runTest {
            val vm = rig.viewModel()
            advanceUntilIdle()
            assertEquals(true, vm.uiState.value is OnboardingUiState.LevelResult)

            vm.onHowItWorksDone(byGesture = true)

            assertEquals(true, vm.uiState.value is OnboardingUiState.LevelResult)
        }

    @Test
    fun closingTheAppOnHowItWorksReopensOnToday() =
        runTest {
            openHowItWorks()
            // O servidor guardou a meta com a primeira abertura concluída.
            rig.api.progressResponse = { progressDto(cefrLevel = "A2", completed = true) }

            val reopened = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, reopened.uiState.value)
        }
}
