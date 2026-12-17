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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Onboarding 03b, critério C1 (spec H3; estados.md, seção 6): o estado da S-43 Seu treino à vista no
 * [OnboardingViewModel]. A S-43 abre depois do "Continuar" da S-04 com a meta gravada, nada marcado; o widget só marca
 * com a confirmação do sistema (ou visto na tela depois da S-42 aberta daqui, sem widget antes); o lembrete só com ele
 * ativo na volta da S-21; a recusa não marca; "Agora não" e "Continuar" levam à S-45. A meta já gravada faz o app
 * fechado na S-43 reabrir em Hoje, e quem já concluiu o onboarding não vê a S-43.
 */
class OnboardingHabitTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val events = RecordingAnalyticsEvents()

    /** Aluno com o nível gravado e a meta por escolher (a S-04); o servidor grava a meta com a primeira abertura. */
    private fun resultRig(): OnboardingRig =
        OnboardingRig(events = events).apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = "A2", completed = false) }
            api.settingsResponse = { request -> progressDto(cefrLevel = "A2", completed = true, dailyGoal = request.dailyGoal ?: 3) }
        }

    /** Da S-04 à S-43 com a meta [goal]. */
    private suspend fun TestScope.openHabit(
        rig: OnboardingRig = resultRig(),
        goal: Int = 2,
    ): OnboardingViewModel {
        val vm = rig.viewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is OnboardingUiState.LevelResult)
        vm.onGoalSelected(goal)
        vm.onStartLesson()
        advanceUntilIdle()
        return vm
    }

    private val OnboardingViewModel.habit: OnboardingUiState.Habit
        get() = uiState.value as OnboardingUiState.Habit

    @Test
    fun continueOnTheResultSavesTheGoalAndOpensTheHabitScreenWithNothingMarked() =
        runTest {
            val rig = resultRig()
            val vm = openHabit(rig, goal = 2)

            assertEquals(OnboardingUiState.Habit(goal = 2), vm.uiState.value)
            assertFalse(vm.habit.anyDone)
            // A meta já foi gravada com a primeira abertura concluída (o app fechado aqui reabre em Hoje).
            assertEquals(true, rig.store.stored?.completed)
            assertEquals(listOf(OnboardingEvents.HABIT_SHOWN), events.names.filter { it.startsWith("onboarding_habit") })
        }

    @Test
    fun theWidgetIsMarkedOnlyWhenTheSystemConfirmsIt() =
        runTest {
            val vm = openHabit()

            // Uma confirmação sem a S-42 aberta daqui não marca nada.
            vm.onHabitWidgetPinned()
            assertFalse(vm.habit.widgetDone)

            vm.onHabitAddWidget(hadWidget = false)
            // A S-42 aberta, sem confirmação (pedido cancelado, folha fechada): nada marcado, nenhum erro.
            assertEquals(OnboardingUiState.Habit(goal = 2), vm.uiState.value)

            vm.onHabitWidgetPinned()
            assertEquals(OnboardingUiState.Habit(goal = 2, widgetDone = true), vm.uiState.value)
            assertTrue("'Agora não' vira 'Continuar'", vm.habit.anyDone)
            assertFalse("o lembrete continua disponível", vm.habit.reminderDone)
            assertEquals(1, events.names.count { it == OnboardingEvents.HABIT_ADD_WIDGET_TAPPED })
        }

    @Test
    fun aWidgetAddedThroughTheStepsMarksOnlyWhenTheAppSeesItAndThereWasNoneBefore() =
        runTest {
            val vm = openHabit()
            vm.onHabitWidgetsOnScreen(hasWidget = true)
            assertFalse("sem a S-42 aberta daqui, ver um widget não marca", vm.habit.widgetDone)

            vm.onHabitAddWidget(hadWidget = false)
            vm.onHabitWidgetsOnScreen(hasWidget = false)
            assertFalse(vm.habit.widgetDone)
            // O aluno pôs o widget pela launcher, voltou ao app e a leitura viu o widget.
            vm.onHabitWidgetsOnScreen(hasWidget = true)
            assertTrue(vm.habit.widgetDone)
        }

    @Test
    fun aWidgetThatWasAlreadyOnTheScreenIsNotMarkedWithoutTheSystemConfirmation() =
        runTest {
            val vm = openHabit()
            vm.onHabitAddWidget(hadWidget = true)
            vm.onHabitWidgetsOnScreen(hasWidget = true)
            assertFalse("o widget de antes não é o desta S-42", vm.habit.widgetDone)

            vm.onHabitWidgetPinned()
            assertTrue("o pedido confirmado pelo sistema marca", vm.habit.widgetDone)
        }

    @Test
    fun theReminderIsMarkedOnlyWhenTheSheetOpenedHereTurnsItOn() =
        runTest {
            val vm = openHabit()
            vm.onHabitReminderEnabled()
            assertFalse("sem a S-21 aberta daqui, nada marca", vm.habit.reminderDone)

            vm.onHabitEnableReminder()
            // Recusa ou permissão negada: a S-21 fecha sem ligar e nada chega; a S-43 fica como estava.
            assertEquals(OnboardingUiState.Habit(goal = 2), vm.uiState.value)

            vm.onHabitReminderEnabled()
            assertEquals(OnboardingUiState.Habit(goal = 2, reminderDone = true), vm.uiState.value)
            assertTrue(vm.habit.anyDone)
            assertEquals(1, events.names.count { it == OnboardingEvents.HABIT_ENABLE_REMINDER_TAPPED })
        }

    @Test
    fun bothCanBeDoneAndNotNowOrContinueGoesToHowItWorksWithWhatWasDone() =
        runTest {
            val vm = openHabit()
            vm.onHabitAddWidget(hadWidget = false)
            vm.onHabitWidgetPinned()
            vm.onHabitEnableReminder()
            vm.onHabitReminderEnabled()
            assertEquals(OnboardingUiState.Habit(goal = 2, widgetDone = true, reminderDone = true), vm.uiState.value)

            vm.onHabitNext()

            assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
            assertEquals(
                mapOf(OnboardingEvents.PROP_WIDGET_ADDED to true, OnboardingEvents.PROP_REMINDER_ENABLED to true),
                events.last(OnboardingEvents.HABIT_CONTINUED),
            )
        }

    @Test
    fun notNowWithNothingDoneAlsoGoesToHowItWorks() =
        runTest {
            val vm = openHabit()

            vm.onHabitNext()

            assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
            assertEquals(
                mapOf(OnboardingEvents.PROP_WIDGET_ADDED to false, OnboardingEvents.PROP_REMINDER_ENABLED to false),
                events.last(OnboardingEvents.HABIT_CONTINUED),
            )
            // Só valores fixos: nada do aluno no evento.
            events.events.filter { it.first.startsWith("onboarding_habit") }.forEach { (_, properties) ->
                properties.values.forEach { assertTrue(it is Boolean) }
            }
        }

    @Test
    fun closingTheAppOnTheHabitScreenReopensOnToday() =
        runTest {
            val rig = resultRig()
            openHabit(rig)
            // O servidor guardou a meta com a primeira abertura concluída.
            rig.api.progressResponse = { progressDto(cefrLevel = "A2", completed = true) }

            val reopened = rig.viewModel()
            advanceUntilIdle()

            assertEquals(OnboardingUiState.Today, reopened.uiState.value)
        }

    @Test
    fun aLearnerWhoAlreadyFinishedTheOnboardingNeverSeesTheHabitScreen() =
        runTest {
            val rig = resultRig()
            rig.api.progressResponse = { progressDto(cefrLevel = "B1", completed = true) }
            val vm = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, vm.uiState.value)

            // Nada da S-43 nem da S-45 age fora delas.
            vm.onHabitAddWidget(hadWidget = false)
            vm.onHabitWidgetPinned()
            vm.onHabitEnableReminder()
            vm.onHabitReminderEnabled()
            vm.onHabitNext()
            vm.onHowItWorksDone(byGesture = true)
            assertEquals(OnboardingUiState.Today, vm.uiState.value)
            assertTrue(events.names.none { it.startsWith("onboarding_habit") || it.startsWith("onboarding_how") })
        }
}
