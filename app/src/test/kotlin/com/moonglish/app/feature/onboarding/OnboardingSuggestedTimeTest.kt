package com.moonglish.app.feature.onboarding

import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.data.onboarding.StoredAboutYou
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.testing.InMemoryAboutYouStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

/**
 * Onboarding 03b, critério C3 (spec H5, último critério; estados.md, seções 4 e 15): o "Ativar lembrete" da S-43 abre a
 * S-21 com o horário sugerido pela resposta da S-44 (manhã 08:00, tarde 13:00, noite 20:00); com "varia" ou sem
 * resposta, o horário padrão de hoje. A S-21 não muda o resto: liga com o horário escolhido nela, pelas regras dela.
 */
class OnboardingSuggestedTimeTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun eachPeriodHasItsSuggestedTimeAndVariesOrNoAnswerHaveNone() {
        assertEquals(LocalTime.of(8, 0), SuggestedReminderTime.forPeriod(PracticePeriod.MORNING))
        assertEquals(LocalTime.of(13, 0), SuggestedReminderTime.forPeriod(PracticePeriod.AFTERNOON))
        assertEquals(LocalTime.of(20, 0), SuggestedReminderTime.forPeriod(PracticePeriod.EVENING))
        assertNull(SuggestedReminderTime.forPeriod(PracticePeriod.VARIES))
        assertNull(SuggestedReminderTime.forPeriod(null))
    }

    /** A S-04 com as respostas da S-44 guardadas no aparelho ([answers]; `null`: a S-44 não terminou aqui). */
    private fun rig(
        answers: AboutYouAnswers?,
        serverPeriod: String? = null,
    ): OnboardingRig =
        OnboardingRig(aboutYouStore = InMemoryAboutYouStore(answers?.let { StoredAboutYou(it, pending = false) })).apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = "A2", completed = false).copy(practicePeriod = serverPeriod) }
            api.settingsResponse = { progressDto(cefrLevel = "A2", completed = true) }
        }

    private fun TestScope.habitOf(rig: OnboardingRig): OnboardingUiState.Habit {
        val vm = rig.viewModel()
        advanceUntilIdle()
        vm.onStartLesson()
        advanceUntilIdle()
        return vm.uiState.value as OnboardingUiState.Habit
    }

    @Test
    fun theHabitScreenCarriesTheTimeOfTheAnsweredPeriod() =
        runTest {
            val expected =
                mapOf(
                    PracticePeriod.MORNING to LocalTime.of(8, 0),
                    PracticePeriod.AFTERNOON to LocalTime.of(13, 0),
                    PracticePeriod.EVENING to LocalTime.of(20, 0),
                    PracticePeriod.VARIES to null,
                )
            expected.forEach { (period, time) ->
                val habit = habitOf(rig(AboutYouAnswers(period = period)))
                assertEquals(period.name, time, habit.suggestedReminderTime)
            }
        }

    @Test
    fun aSkippedTimeQuestionLeavesTheDefaultTime() =
        runTest {
            assertNull(habitOf(rig(AboutYouAnswers())).suggestedReminderTime)
        }

    @Test
    fun theAnswerOnThisPhoneWinsAndWithoutItTheServerAnswerIsUsed() =
        runTest {
            // A S-44 terminou neste aparelho, pulando o horário: vale a resposta daqui, mesmo com outra no servidor.
            assertNull(habitOf(rig(AboutYouAnswers(), serverPeriod = "evening")).suggestedReminderTime)
            // A S-44 não terminou aqui: a resposta do progresso.
            assertEquals(LocalTime.of(8, 0), habitOf(rig(answers = null, serverPeriod = "morning")).suggestedReminderTime)
            assertNull(habitOf(rig(answers = null, serverPeriod = null)).suggestedReminderTime)
        }

    @Test
    fun theReminderSheetOpensWithTheSuggestedTimeAndTurnsOnWithIt() =
        runTest {
            val reminderRig = ReminderHarness.rig()
            val reminder = ReminderViewModel(reminderRig.repository, reminderRig.access)

            reminder.openSheet(ReminderSource.ONBOARDING, LocalTime.of(20, 0))
            advanceUntilIdle()

            val sheet = reminder.uiState.value.sheet
            assertEquals(LocalTime.of(20, 0), sheet?.time)
            assertEquals(ReminderSource.ONBOARDING, sheet?.source)

            reminder.onSheetEnable(LocalTime.of(20, 0))
            advanceUntilIdle()

            assertEquals(true, reminder.uiState.value.enabled)
            assertEquals(LocalTime.of(20, 0), reminder.uiState.value.time)
            assertEquals(LocalTime.of(20, 0), reminder.uiState.value.confirmation)
            assertEquals(
                ReminderSource.ONBOARDING.event,
                reminderRig.events.events
                    .last { it.first == ReminderEvents.REMINDER_ENABLED }
                    .second[ReminderEvents.PROP_SOURCE],
            )
        }

    @Test
    fun withoutSuggestionTheReminderSheetOpensWithTodaysDefaultTime() =
        runTest {
            val reminderRig = ReminderHarness.rig()
            val reminder = ReminderViewModel(reminderRig.repository, reminderRig.access)
            val default = reminderRig.repository.proposedTime()

            reminder.openSheet(ReminderSource.ONBOARDING, null)
            advanceUntilIdle()

            assertEquals(
                default,
                reminder.uiState.value.sheet
                    ?.time,
            )
        }

    @Test
    fun aStoredReminderTimeIsStillTheDefaultWhenThereIsNoSuggestion() =
        runTest {
            val reminderRig = ReminderHarness.rig(stored = ReminderState(time = "07:45"))
            val reminder = ReminderViewModel(reminderRig.repository, reminderRig.access)

            reminder.openSheet(ReminderSource.ONBOARDING, null)
            advanceUntilIdle()

            assertEquals(
                LocalTime.of(7, 45),
                reminder.uiState.value.sheet
                    ?.time,
            )
        }
}
