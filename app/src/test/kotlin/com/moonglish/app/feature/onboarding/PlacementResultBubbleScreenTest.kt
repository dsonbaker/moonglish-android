package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A S-04 com o Lumi e o balão (onboarding 03a; estados.md, seção 5): o Lumi feliz entre a escala e a meta, o balão
 * ao lado com o objetivo da S-44, a reação à meta como região viva educada com o `lumi-combinado`, e "Continuar".
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class PlacementResultBubbleScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int): String = context.getString(id)

    private var state by mutableStateOf(OnboardingUiState.LevelResult(PlacementLevel.B1, learningGoals = setOf(LearningGoal.WORK)))

    private fun show(reducedMotion: Boolean) {
        listOf(R.raw.lumi_feliz, R.raw.lumi_combinado).forEach { LottieCompositionFactory.fromRawResSync(context, it) }
        composeRule.setContent {
            MoonglishTheme {
                LevelResultScreen(
                    state = state,
                    onGoalSelected = { goal ->
                        if (state.reactedGoal !=
                            goal
                        ) {
                            state = state.copy(goal = goal, reactedGoal = goal, reactionCount = state.reactionCount + 1)
                        }
                    },
                    onStartLesson = {},
                    reducedMotion = reducedMotion,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun balloonText() =
        composeRule.onNode(
            hasAnyAncestor(hasTestTag(OnboardingLumiTestTags.RESULT_BALLOON)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion),
        )

    @Test
    fun theBalloonNamesTheGoalBetweenTheScaleAndTheGoalAndIsAPoliteLiveRegion() {
        show(reducedMotion = true)
        balloonText()
            .assertIsDisplayed()
            .assert(hasText(text(R.string.placement_result_bubble_work)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val scale = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_SCALE).getUnclippedBoundsInRoot()
        val lumi =
            composeRule
                .onNodeWithTag(
                    MascotTestTags.still(MascotExpression.HAPPY),
                    useUnmergedTree = true,
                ).getUnclippedBoundsInRoot()
        val goal = composeRule.onNodeWithTag(OnboardingTestTags.goalOption(1)).getUnclippedBoundsInRoot()
        assertTrue("o Lumi abaixo da escala", lumi.top >= scale.bottom)
        assertTrue("o Lumi acima da meta", lumi.bottom <= goal.top)
        val balloon = composeRule.onNodeWithTag(OnboardingLumiTestTags.RESULT_BALLOON, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("o balão ao lado do Lumi", balloon.left >= lumi.right)
        composeRule
            .onNodeWithTag(OnboardingTestTags.RESULT_START)
            .assert(hasText(text(R.string.placement_result_continue)))
    }

    @Test
    fun tappingAGoalSwapsTheBalloonForTheReaction() {
        show(reducedMotion = true)
        composeRule.onNodeWithTag(OnboardingTestTags.goalOption(1)).performClick()
        composeRule.waitForIdle()
        balloonText().assert(hasText(text(R.string.placement_goal_reaction_1)))
    }

    @Test
    fun theLumiPlaysTheNodOnEachNewReactionTheSameForEveryGoal() {
        show(reducedMotion = false)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule
                .onAllNodes(hasTestTag(MascotTestTags.animation(MascotExpression.HAPPY)), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()

        composeRule.runOnUiThread { state = state.copy(goal = 2, reactedGoal = 2, reactionCount = 1) }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        composeRule.runOnUiThread { state = state.copy(goal = 3, reactedGoal = 3, reactionCount = 2) }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        val reactions =
            composeRule
                .onNode(SemanticsMatcher.keyIsDefined(ResultLumiReactions), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[ResultLumiReactions]
        assertEquals("o lumi-combinado a cada reação nova", 2, reactions)
        balloonText().assert(hasText(text(R.string.placement_goal_reaction_3)))
    }

    @Test
    fun withRemoveAnimationsTheLumiIsStillAndDoesNotReact() {
        show(reducedMotion = true)
        composeRule.runOnUiThread { state = state.copy(goal = 2, reactedGoal = 2, reactionCount = 1) }
        composeRule.waitForIdle()
        val reactions =
            composeRule
                .onNode(SemanticsMatcher.keyIsDefined(ResultLumiReactions), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[ResultLumiReactions]
        assertEquals(0, reactions)
        assertTrue(
            composeRule
                .onAllNodes(hasTestTag(MascotTestTags.still(MascotExpression.HAPPY)), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }
}
