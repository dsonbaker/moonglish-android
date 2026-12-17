package com.moonglish.app.feature.onboarding

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.InMemoryAboutYouStore
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.progressDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A tela da S-44 Sobre você (onboarding 03a; estados.md, seção 4 e 4.1; textos.md, S-44): "1 de 2" lido como "Pergunta
 * 1 de 2", a pergunta como cabeçalho e primeiro foco, caixas na pergunta 1 e círculos na 2, "Continuar" desativado com
 * a dica (visível e no botão), "Pular" com a ação dita, o voltar da 2 à 1 e o título da tela para o sistema.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class AboutYouScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private lateinit var rig: OnboardingRig
    private lateinit var vm: OnboardingViewModel

    @After
    fun closeRig() {
        if (::rig.isInitialized) rig.close()
    }

    /** Da S-02 à S-44 pelo app: "Começar" com a S-40 já respondida. */
    private fun openAboutYou() {
        rig =
            OnboardingRig(
                aboutYouStore = InMemoryAboutYouStore(),
                consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)),
            )
        PlacementServer(rig.api).install()
        rig.api.settingsResponse = { progressDto(cefrLevel = null, completed = false) }
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            MoonglishTheme {
                OnboardingFlow(
                    state = state,
                    placementTest = placementTest,
                    actions = vm,
                    privacyPolicyUrl = "https://example.com/privacidade",
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
    }

    private fun systemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()
    }

    private fun clickLabel(tag: String): String? =
        composeRule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .label

    @Test
    fun theFirstQuestionHasCheckboxesNothingMarkedAndContinueDisabledWithTheHint() {
        openAboutYou()
        composeRule
            .onNodeWithTag(AboutYouTestTags.SCREEN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.onboarding_about_title)))
        composeRule
            .onNodeWithTag(AboutYouTestTags.STEP)
            .assert(hasText(text(R.string.onboarding_about_step, 1, 2)))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(text(R.string.onboarding_about_step_a11y, 1, 2)),
                ),
            )
        composeRule
            .onNodeWithTag(AboutYouTestTags.TITLE)
            .assert(hasText(text(R.string.onboarding_about_goal_title)))
            .assert(isHeading())
            .assert(isFocused())
        LearningGoal.entries.forEach { goal ->
            val option =
                composeRule
                    .onNodeWithTag(AboutYouTestTags.goal(goal))
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
            assertTrue(option.getUnclippedBoundsInRoot().height >= 48.dp)
        }
        composeRule
            .onNodeWithTag(AboutYouTestTags.CONTINUE)
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.onboarding_about_continue_hint)))
        composeRule.onNodeWithTag(AboutYouTestTags.HINT, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(text(R.string.onboarding_about_next_click_label), clickLabel(AboutYouTestTags.SKIP))
        assertTrue(composeRule.onNodeWithTag(AboutYouTestTags.SKIP).getUnclippedBoundsInRoot().height >= 48.dp)
    }

    @Test
    fun markingEnablesContinueKeepsTheButtonInPlaceAndUnmarkingDisablesItAgain() {
        openAboutYou()
        val before = composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(AboutYouTestTags.goal(LearningGoal.WORK)).performClick()
        composeRule.onNodeWithTag(AboutYouTestTags.goal(LearningGoal.TRAVEL)).performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(AboutYouTestTags.goal(LearningGoal.WORK))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
        composeRule
            .onNodeWithTag(AboutYouTestTags.CONTINUE)
            .assertIsEnabled()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        composeRule.onNodeWithTag(AboutYouTestTags.HINT, useUnmergedTree = true).assertDoesNotExist()
        assertEquals("a dica sai e o lugar fica", before, composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).getUnclippedBoundsInRoot())
        assertEquals(text(R.string.onboarding_about_next_click_label), clickLabel(AboutYouTestTags.CONTINUE))

        composeRule.onNodeWithTag(AboutYouTestTags.goal(LearningGoal.WORK)).performClick()
        composeRule.onNodeWithTag(AboutYouTestTags.goal(LearningGoal.TRAVEL)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).assertIsNotEnabled()
        composeRule.onNodeWithTag(AboutYouTestTags.HINT, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theSecondQuestionHasRadioButtonsAndBackReturnsToTheFirstWithTheMarks() {
        openAboutYou()
        composeRule.onNodeWithTag(AboutYouTestTags.goal(LearningGoal.SERIES_MOVIES)).performClick()
        composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AboutYouTestTags.STEP).assert(hasText(text(R.string.onboarding_about_step, 2, 2)))
        composeRule
            .onNodeWithTag(AboutYouTestTags.TITLE)
            .assert(hasText(text(R.string.onboarding_about_time_title)))
            .assert(isFocused())
        PracticePeriod.entries.forEach { period ->
            composeRule
                .onNodeWithTag(AboutYouTestTags.period(period))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        }
        composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).assertIsNotEnabled()
        assertEquals(text(R.string.onboarding_about_test_click_label), clickLabel(AboutYouTestTags.SKIP))
        composeRule.onNodeWithTag(AboutYouTestTags.period(PracticePeriod.AFTERNOON)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AboutYouTestTags.period(PracticePeriod.AFTERNOON)).assertIsSelected()
        composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).assertIsEnabled()

        systemBack()
        composeRule.onNodeWithTag(AboutYouTestTags.TITLE).assert(hasText(text(R.string.onboarding_about_goal_title)))
        composeRule
            .onNodeWithTag(AboutYouTestTags.goal(LearningGoal.SERIES_MOVIES))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
    }

    @Test
    fun continueOnTheSecondQuestionOpensTheTest() {
        openAboutYou()
        composeRule.onNodeWithTag(AboutYouTestTags.SKIP).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AboutYouTestTags.period(PracticePeriod.VARIES)).performClick()
        composeRule.onNodeWithTag(AboutYouTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
        assertEquals(listOf("""{"practice_period":"varies"}"""), rig.settingsJson)
    }
}
