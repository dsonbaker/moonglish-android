package com.moonglish.app.feature.onboarding

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.data.onboarding.StoredAboutYou
import com.moonglish.app.testing.AppScopeRule
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.InMemoryAboutYouStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.ViewModelsRule
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * O fim da S-44 não depende da tela (onboarding 05a, M2): a gravação das respostas e o envio rodam no escopo do processo.
 * Com o `viewModelScope` cancelado logo depois do último toque (o aluno fecha o app), as respostas ficam guardadas no
 * aparelho e saem no `PATCH /v1/progress/settings`.
 */
class AboutYouPersistTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val viewModels = ViewModelsRule()

    @get:Rule
    val app = AppScopeRule()

    /** O app: a S-44 grava e envia no escopo do processo ([AppScopeRule]); o ViewModel fica num [ViewModelsRule.store]. */
    private fun rig(): OnboardingRig {
        val rig =
            OnboardingRig(
                aboutYouStore = InMemoryAboutYouStore(),
                consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)),
                aboutYouScope = app.scope,
            )
        PlacementServer(rig.api).install()
        rig.api.settingsResponse = { progressDto(cefrLevel = null, completed = false) }
        return rig
    }

    /** Da S-02 à S-44: "Começar", com a S-40 já respondida. */
    private fun TestScope.openAboutYou(rig: OnboardingRig): OnboardingViewModel {
        val vm = viewModels.add { rig.viewModel() }
        advanceUntilIdle()
        vm.onStart()
        advanceUntilIdle()
        assertEquals(OnboardingUiState.AboutYou(), vm.uiState.value)
        return vm
    }

    @Test
    fun withTheScreenClosedRightAfterTheLastAnswerTheAnswersAreSavedAndSent() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)
            vm.onAboutYouToggleGoal(LearningGoal.TRAVEL)
            vm.onAboutYouContinue()
            vm.onAboutYouSelectPeriod(PracticePeriod.MORNING)
            vm.onAboutYouContinue()

            // O aluno fecha a tela antes de qualquer coisa rodar: o viewModelScope é cancelado.
            viewModels.store.clear()
            assertNull("nada gravado ainda", rig.aboutYouStore.stored)
            advanceUntilIdle()

            val answers = AboutYouAnswers(goals = setOf(LearningGoal.TRAVEL), period = PracticePeriod.MORNING)
            assertEquals("guardadas e enviadas", StoredAboutYou(answers, pending = false), rig.aboutYouStore.stored)
            assertEquals(1, rig.api.settingsCalls.size)
            assertEquals(answers.toRequest(), rig.api.settingsCalls.single())
        }

    @Test
    fun skippingEverythingAndClosingRightAwayStillMarksAboutYouAsDoneWithNothingSent() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)
            vm.onAboutYouSkip()
            vm.onAboutYouSkip()

            viewModels.store.clear()
            advanceUntilIdle()

            assertEquals("a S-44 não volta neste aparelho", StoredAboutYou(AboutYouAnswers(), pending = false), rig.aboutYouStore.stored)
            assertTrue("pulada inteira: nada a enviar", rig.api.settingsCalls.isEmpty())
        }
}
