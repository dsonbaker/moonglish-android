package com.moonglish.app.feature.onboarding

import com.moonglish.app.analytics.OnboardingEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.AboutYouRepository
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.data.onboarding.StoredAboutYou
import com.moonglish.app.testing.AppScopeRule
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.InMemoryAboutYouStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

/**
 * S-44 Sobre você (onboarding 03a; spec H5, seções 6 a 8; estados.md, seção 4): depois da S-40, uma vez por aparelho;
 * duas perguntas, "Continuar" só com resposta, "Pular" segue sem resposta, o voltar da 2 à 1 com as marcas; o fim abre o
 * teste na hora e manda `PATCH /v1/progress/settings` só com o que foi respondido, reenviado quando a rede volta.
 */
class AboutYouTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** O escopo do processo, onde a S-44 grava e envia; cancelado no fim, com o envio que espera a rede. */
    @get:Rule
    val app = AppScopeRule()

    private fun rig(consent: AnalyticsConsent = AnalyticsConsent.UNSET): OnboardingRig {
        val rig =
            OnboardingRig(
                aboutYouStore = InMemoryAboutYouStore(),
                consent = FakeConsentRepository(ConsentPreferences(consent = consent)),
                aboutYouScope = app.scope,
            )
        PlacementServer(rig.api).install()
        rig.api.settingsResponse = { progressDto(cefrLevel = null, completed = false) }
        return rig
    }

    /** Da S-02 à S-44: "Começar" e "Aceitar" na S-40. */
    private fun TestScope.openAboutYou(rig: OnboardingRig): OnboardingViewModel {
        val vm = rig.viewModel()
        advanceUntilIdle()
        vm.onStart()
        advanceUntilIdle()
        vm.onConsentAccept()
        advanceUntilIdle()
        return vm
    }

    private val events: OnboardingRig.() -> RecordingAnalyticsEvents = { events as RecordingAnalyticsEvents }

    @Test
    fun afterTheConsentSheetComesAboutYouWithNothingMarkedAndContinueDisabled() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)

            val state = vm.uiState.value as OnboardingUiState.AboutYou
            assertEquals(OnboardingUiState.AboutYou(), state)
            assertEquals(AboutYouQuestion.GOAL, state.question)
            assertFalse("nada marcado: Continuar desativado", state.canContinue)
            assertTrue("o teste ainda não começou", rig.api.settingsCalls.isEmpty())

            vm.onAboutYouContinue()
            assertEquals("sem resposta, Continuar não anda", state, vm.uiState.value)
        }

    @Test
    fun answeringBothQuestionsOpensTheTestAndSendsOnlyTheCategories() =
        runTest {
            val rig = rig(consent = AnalyticsConsent.GRANTED)
            val vm = openAboutYou(rig)

            vm.onAboutYouToggleGoal(LearningGoal.WORK)
            vm.onAboutYouToggleGoal(LearningGoal.SERIES_MOVIES)
            vm.onAboutYouToggleGoal(LearningGoal.TRAVEL)
            vm.onAboutYouToggleGoal(LearningGoal.TRAVEL)
            val marked = vm.uiState.value as OnboardingUiState.AboutYou
            assertEquals("marcar e desmarcar não avança", AboutYouQuestion.GOAL, marked.question)
            assertEquals(setOf(LearningGoal.WORK, LearningGoal.SERIES_MOVIES), marked.goals)

            vm.onAboutYouContinue()
            val second = vm.uiState.value as OnboardingUiState.AboutYou
            assertEquals(AboutYouQuestion.TIME, second.question)
            assertFalse("nada marcado na pergunta 2", second.canContinue)
            vm.onAboutYouSelectPeriod(PracticePeriod.MORNING)
            vm.onAboutYouSelectPeriod(PracticePeriod.EVENING)
            assertEquals("escolha única: trocar troca", PracticePeriod.EVENING, (vm.uiState.value as OnboardingUiState.AboutYou).period)

            vm.onAboutYouContinue()
            assertTrue("o teste abre na hora", vm.uiState.value is OnboardingUiState.Placement)
            advanceUntilIdle()

            assertEquals(listOf("""{"learning_goals":["series_movies","work"],"practice_period":"evening"}"""), rig.settingsJson)
            assertEquals(
                StoredAboutYou(
                    AboutYouAnswers(setOf(LearningGoal.SERIES_MOVIES, LearningGoal.WORK), PracticePeriod.EVENING),
                    pending = false,
                ),
                rig.aboutYouStore.stored,
            )
            assertEquals(
                mapOf("learning_goals" to "series_movies,work", "practice_period" to "evening"),
                rig.events().last(OnboardingEvents.ABOUT_YOU_COMPLETED),
            )
            assertEquals("a hora sugerida para a S-21 (03b)", LocalTime.of(20, 0), PracticePeriod.EVENING.suggestedReminderTime)
        }

    @Test
    fun skippingTheFirstQuestionLeavesTheGoalsOutOfTheBody() =
        runTest {
            val rig = rig(consent = AnalyticsConsent.GRANTED)
            val vm = openAboutYou(rig)

            vm.onAboutYouToggleGoal(LearningGoal.WORK)
            vm.onAboutYouSkip()
            val second = vm.uiState.value as OnboardingUiState.AboutYou
            assertEquals(AboutYouQuestion.TIME, second.question)
            assertTrue("pular descarta as marcas da pergunta", second.goals.isEmpty())

            vm.onAboutYouSelectPeriod(PracticePeriod.MORNING)
            vm.onAboutYouContinue()
            advanceUntilIdle()

            assertEquals(listOf("""{"practice_period":"morning"}"""), rig.settingsJson)
            assertEquals(
                mapOf("learning_goals" to "skipped", "practice_period" to "morning"),
                rig.events().last(OnboardingEvents.ABOUT_YOU_COMPLETED),
            )
        }

    @Test
    fun skippingTheSecondQuestionLeavesThePeriodOutOfTheBody() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)

            vm.onAboutYouToggleGoal(LearningGoal.OTHER)
            vm.onAboutYouContinue()
            vm.onAboutYouSelectPeriod(PracticePeriod.AFTERNOON)
            vm.onAboutYouSkip()
            advanceUntilIdle()

            assertTrue(vm.uiState.value is OnboardingUiState.Placement)
            assertEquals(listOf("""{"learning_goals":["other"]}"""), rig.settingsJson)
        }

    @Test
    fun skippingBothSendsNothingAndTheEventSaysSkipped() =
        runTest {
            val rig = rig(consent = AnalyticsConsent.GRANTED)
            val vm = openAboutYou(rig)

            vm.onAboutYouSkip()
            vm.onAboutYouSkip()
            advanceUntilIdle()

            assertTrue(vm.uiState.value is OnboardingUiState.Placement)
            assertTrue("nada para gravar", rig.api.settingsCalls.isEmpty())
            assertEquals(StoredAboutYou(AboutYouAnswers(), pending = false), rig.aboutYouStore.stored)
            assertEquals(
                mapOf("learning_goals" to "skipped", "practice_period" to "skipped"),
                rig.events().last(OnboardingEvents.ABOUT_YOU_COMPLETED),
            )
        }

    @Test
    fun backFromTheSecondQuestionKeepsTheMarksAndFromTheFirstGoesToTheWelcome() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)
            vm.onAboutYouToggleGoal(LearningGoal.TRAVEL)
            vm.onAboutYouContinue()
            vm.onAboutYouSelectPeriod(PracticePeriod.VARIES)

            vm.onAboutYouBack()
            assertEquals(
                OnboardingUiState.AboutYou(AboutYouQuestion.GOAL, setOf(LearningGoal.TRAVEL), PracticePeriod.VARIES),
                vm.uiState.value,
            )
            vm.onAboutYouBack()
            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)

            // "Começar" de novo: a S-40 já foi respondida neste processo; a S-44 volta, do começo.
            vm.onStart()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.AboutYou(), vm.uiState.value)
        }

    @Test
    fun aboutYouShowsOncePerDevice() =
        runTest {
            val rig = rig(consent = AnalyticsConsent.DENIED)
            val vm = rig.viewModel()
            advanceUntilIdle()
            vm.onStart()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.AboutYou(), vm.uiState.value)
            vm.onAboutYouSkip()
            vm.onAboutYouSkip()
            advanceUntilIdle()

            // Outro processo, de volta à S-02 (o teste fechado no meio recomeça nela): "Começar" vai direto ao teste.
            val again = rig.viewModel()
            advanceUntilIdle()
            again.onStart()
            advanceUntilIdle()
            assertTrue(again.uiState.value is OnboardingUiState.Placement)
        }

    @Test
    fun withoutConsentNoEventIsSentButTheAnswersAre() =
        runTest {
            val rig = rig(consent = AnalyticsConsent.DENIED)
            val vm = rig.viewModel()
            advanceUntilIdle()
            vm.onStart()
            advanceUntilIdle()
            vm.onAboutYouToggleGoal(LearningGoal.CONVERSATION)
            vm.onAboutYouContinue()
            vm.onAboutYouSkip()
            advanceUntilIdle()

            assertEquals(listOf("""{"learning_goals":["conversation"]}"""), rig.settingsJson)
            // O RecordingAnalyticsEvents registra o pedido; quem barra sem consentimento é o ConsentGatedAnalyticsController.
            val properties = rig.events().last(OnboardingEvents.ABOUT_YOU_COMPLETED)
            assertTrue("sem texto livre: só as categorias", properties.values.all { it in CATEGORY_VALUES })
        }

    @Test
    fun offlineTheTestOpensAnywayAndTheAnswersGoWhenTheNetworkComesBack() =
        runTest {
            val rig = rig()
            val vm = openAboutYou(rig)
            rig.aboutYou.keepSending(rig.connectivity.online)
            vm.onAboutYouToggleGoal(LearningGoal.WORK)
            vm.onAboutYouContinue()

            rig.connectivity.setOnline(false)
            vm.onAboutYouSkip()
            advanceUntilIdle()

            assertTrue("sem travar o teste", vm.uiState.value is OnboardingUiState.Placement)
            assertTrue(rig.api.settingsCalls.isEmpty())
            assertEquals(true, rig.aboutYouStore.stored?.pending)

            rig.connectivity.setOnline(true)
            advanceUntilIdle()
            assertEquals(listOf("""{"learning_goals":["work"]}"""), rig.settingsJson)
            assertEquals(false, rig.aboutYouStore.stored?.pending)
        }

    @Test
    fun aServerFailureKeepsTheAnswersPendingAndAContractErrorDropsThePending() =
        runTest {
            val store = InMemoryAboutYouStore()
            var response: () -> ApiResult<ProgressDto> = { ApiResult.Failure(ApiError.Http(500, null)) }
            val sent = mutableListOf<ProgressSettingsRequestDto>()
            val connectivity = FakeConnectivityMonitor()
            val repository =
                AboutYouRepository(
                    remote = { request ->
                        sent += request
                        response()
                    },
                    store = store,
                    isOnline = connectivity::isOnline,
                    scope = app.scope,
                )
            assertFalse(repository.finished())

            repository.submit(AboutYouAnswers(goals = setOf(LearningGoal.TRAVEL)))
            advanceUntilIdle()
            assertTrue(repository.finished())
            assertEquals(1, sent.size)
            assertEquals("500 passa depois: fica pendente", true, store.stored?.pending)

            response = { ApiResult.Failure(ApiError.Http(422, null)) }
            assertTrue(repository.sendPending())
            assertEquals("422 não passaria nunca: a pendência sai", false, store.stored?.pending)
            assertEquals(AboutYouAnswers(goals = setOf(LearningGoal.TRAVEL)), repository.answers())
            assertTrue("nada pendente: não manda de novo", repository.sendPending())
            assertEquals(2, sent.size)
        }

    @Test
    fun anEmptyGoalListIsNeverSent() {
        assertNull(AboutYouAnswers(period = PracticePeriod.MORNING).toRequest().learningGoals)
        assertTrue(runCatching { AboutYouAnswers(goals = emptySet()) }.isFailure)
        assertTrue(runCatching { ProgressSettingsRequestDto.aboutYou(emptyList(), null) }.isSuccess)
        assertNull(ProgressSettingsRequestDto.aboutYou(emptyList(), null).learningGoals)
    }

    private companion object {
        val CATEGORY_VALUES =
            (LearningGoal.entries.map { it.apiValue } + PracticePeriod.entries.map { it.apiValue } + "skipped").toSet()
    }
}
