package com.moonglish.app.feature.onboarding

import com.moonglish.app.R
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.StoredAboutYou
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.testing.InMemoryAboutYouStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * O balão do Lumi na S-04 (onboarding 03a; textos.md, S-04; estados.md, seção 5.1): ao abrir, a variação do único
 * objetivo marcado na S-44 (ou o texto geral) e, a cada meta nova tocada, a reação "Combinado", igual para 1, 2 e 3.
 */
class PlacementResultBubbleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun theOpeningNamesTheGoalOnlyWithExactlyOneGoalThatIsNotOther() {
        assertEquals(R.string.placement_result_bubble_series_movies, PlacementResultBubble.opening(setOf(LearningGoal.SERIES_MOVIES)))
        assertEquals(R.string.placement_result_bubble_work, PlacementResultBubble.opening(setOf(LearningGoal.WORK)))
        assertEquals(R.string.placement_result_bubble_travel, PlacementResultBubble.opening(setOf(LearningGoal.TRAVEL)))
        assertEquals(R.string.placement_result_bubble_conversation, PlacementResultBubble.opening(setOf(LearningGoal.CONVERSATION)))
        // Pulou, só "Outro motivo" ou mais de um: o texto geral.
        assertEquals(R.string.placement_result_bubble, PlacementResultBubble.opening(null))
        assertEquals(R.string.placement_result_bubble, PlacementResultBubble.opening(emptySet()))
        assertEquals(R.string.placement_result_bubble, PlacementResultBubble.opening(setOf(LearningGoal.OTHER)))
        assertEquals(R.string.placement_result_bubble, PlacementResultBubble.opening(setOf(LearningGoal.WORK, LearningGoal.TRAVEL)))
    }

    @Test
    fun theReactionIsTheSameSentenceForEachGoalAndTakesThePlaceOfTheOpening() {
        assertEquals(R.string.placement_goal_reaction_1, PlacementResultBubble.reaction(1))
        assertEquals(R.string.placement_goal_reaction_2, PlacementResultBubble.reaction(2))
        assertEquals(R.string.placement_goal_reaction_3, PlacementResultBubble.reaction(3))
        assertEquals(R.string.placement_result_bubble_work, PlacementResultBubble.current(setOf(LearningGoal.WORK), reactedGoal = null))
        assertEquals(R.string.placement_goal_reaction_2, PlacementResultBubble.current(setOf(LearningGoal.WORK), reactedGoal = 2))
    }

    /** Aluno que fechou o app na S-04: a rota da abertura reabre nela, com o nível do servidor. */
    private fun resultRig(
        aboutYou: StoredAboutYou?,
        serverGoals: List<String>? = null,
    ): OnboardingRig =
        OnboardingRig(aboutYouStore = InMemoryAboutYouStore(aboutYou)).apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = "B1", completed = false).copy(learningGoals = serverGoals) }
        }

    @Test
    fun theResultUsesTheGoalsAnsweredOnThisDevice() =
        runTest {
            val rig =
                resultRig(StoredAboutYou(AboutYouAnswers(goals = setOf(LearningGoal.TRAVEL)), pending = true), serverGoals = listOf("work"))
            val vm = rig.viewModel()
            advanceUntilIdle()

            val state = vm.uiState.value as OnboardingUiState.LevelResult
            assertEquals(PlacementLevel.B1, state.level)
            assertEquals("o do aparelho vale mais que a resposta do servidor", setOf(LearningGoal.TRAVEL), state.learningGoals)
            assertEquals(R.string.placement_result_bubble_travel, PlacementResultBubble.current(state.learningGoals, state.reactedGoal))
        }

    @Test
    fun withoutAnswersOnThisDeviceTheResultUsesTheGoalsFromTheProgress() =
        runTest {
            val rig = resultRig(aboutYou = null, serverGoals = listOf("conversation", "valor_novo"))
            val vm = rig.viewModel()
            advanceUntilIdle()

            val state = vm.uiState.value as OnboardingUiState.LevelResult
            assertEquals("valor que o app não conhece fica de fora", setOf(LearningGoal.CONVERSATION), state.learningGoals)
        }

    @Test
    fun eachNewGoalTappedReactsOnceAndTheSameGoalAgainDoesNothing() =
        runTest {
            val rig = resultRig(StoredAboutYou(AboutYouAnswers(), pending = false))
            val vm = rig.viewModel()
            advanceUntilIdle()
            val opening = vm.uiState.value as OnboardingUiState.LevelResult
            assertNull("a meta 3 vem marcada, sem reação", opening.reactedGoal)
            assertEquals(0, opening.reactionCount)
            assertNull("pulou a S-44: o texto geral", opening.learningGoals)

            vm.onGoalSelected(2)
            var state = vm.uiState.value as OnboardingUiState.LevelResult
            assertEquals(2, state.goal)
            assertEquals(2, state.reactedGoal)
            assertEquals(1, state.reactionCount)

            vm.onGoalSelected(2)
            assertEquals("a mesma meta de novo: nada", state, vm.uiState.value)

            vm.onGoalSelected(1)
            state = vm.uiState.value as OnboardingUiState.LevelResult
            assertEquals(R.string.placement_goal_reaction_1, PlacementResultBubble.current(state.learningGoals, state.reactedGoal))
            assertEquals(2, state.reactionCount)
            assertEquals("trocar a meta não grava nada", emptyList<Any>(), rig.api.settingsCalls)
        }
}
