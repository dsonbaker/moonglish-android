package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.RecordingAnalyticsEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * S-02 em carrossel de 3 páginas (onboarding 03a; spec H1, H2 e H4; estados.md, seção 3): troca só por deslize ou
 * ponto, "Pular" leva à página 3 e some nela com o lugar reservado, "Começar" fixo nas três, o Lumi troca de pose com
 * a página encaixada, os pontos com alvo de 48 dp e "Página X de 3", e nenhum evento sai do carrossel.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class WelcomeCarouselTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private val settled = mutableListOf<Int>()

    private fun show(reducedMotion: Boolean = true) {
        composeRule.setContent {
            MoonglishTheme {
                WelcomeScreen(
                    state = OnboardingUiState.Welcome(),
                    onStart = {},
                    onPageSettled = { settled += it },
                    reducedMotion = reducedMotion,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun lumiPose(): LumiPose =
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(CarouselLumiPose), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[CarouselLumiPose]

    @Test
    fun theFirstPageShowsTheProblemBalloonTheBodyAndTheDots() {
        show()
        composeRule
            .onNodeWithTag(OnboardingTestTags.WELCOME_PROBLEM)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.welcome_problem)))
            .assert(isHeading())
        composeRule.onNodeWithText(text(R.string.welcome_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assertIsDisplayed().assert(hasText(text(R.string.welcome_start)))
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SKIP).assertIsDisplayed()
        assertEquals(LumiPose.NEUTRAL, lumiPose())
        assertEquals(listOf(0), settled)

        // Os pontos: alvos de 48 dp, "Página X de 3", o atual selecionado e sem toque.
        repeat(WELCOME_PAGES) { page ->
            val dot =
                composeRule
                    .onNodeWithTag(WelcomeCarouselTestTags.dot(page))
                    .assert(
                        SemanticsMatcher.expectValue(
                            SemanticsProperties.ContentDescription,
                            listOf(
                                text(
                                    R.string.welcome_page_dot_a11y,
                                    page + 1,
                                    3,
                                ),
                            ),
                        ),
                    )
            val bounds = dot.getUnclippedBoundsInRoot()
            assertTrue(bounds.width >= 48.dp && bounds.height >= 48.dp)
            if (page == 0) {
                dot.assertIsSelected().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            } else {
                dot.assertIsNotSelected()
                val label = dot.fetchSemanticsNode().config[SemanticsActions.OnClick].label
                assertEquals(text(R.string.welcome_page_dot_click_label), label)
            }
        }
        val skipLabel =
            composeRule
                .onNodeWithTag(WelcomeCarouselTestTags.SKIP)
                .fetchSemanticsNode()
                .config[SemanticsActions.OnClick]
                .label
        assertEquals(text(R.string.welcome_skip_click_label), skipLabel)
        assertTrue(composeRule.onNodeWithTag(WelcomeCarouselTestTags.SKIP).getUnclippedBoundsInRoot().height >= 48.dp)
    }

    @Test
    fun aDotShowsItsPageAndTheLumiListensOnPageTwo() {
        show()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(1)).performClick()
        composeRule.waitForIdle()

        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.PAGE2_TITLE)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.welcome_page2_title)))
            .assert(isHeading())
            .assert(isFocused())
        composeRule.onNodeWithText(text(R.string.welcome_page2_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(1)).assertIsSelected()
        assertEquals("o Lumi ouvindo na página 2", LumiPose.LISTENING, lumiPose())
        assertEquals(listOf(0, 1), settled)

        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(0)).performClick()
        composeRule.waitForIdle()
        assertEquals("de volta ao neutro", LumiPose.NEUTRAL, lumiPose())
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_PROBLEM).assert(isFocused())
    }

    @Test
    fun swipingChangesThePageAndNothingChangesByItself() {
        show(reducedMotion = false)
        composeRule.mainClock.advanceTimeBy(60_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(0)).assertIsSelected()

        composeRule.onNodeWithTag(WelcomeCarouselTestTags.PAGER).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(1)).assertIsSelected()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.PAGE2_TITLE).assertIsDisplayed()
    }

    @Test
    fun skipGoesToPageThreeAndDisappearsThereKeepingItsPlace() {
        show()
        val startBefore = composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).getUnclippedBoundsInRoot()
        val dotsBefore = composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(0)).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SKIP).performClick()
        composeRule.waitForIdle()

        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.PAGE3_TITLE)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.welcome_page3_title)))
        // As duas frases num parágrafo só.
        composeRule
            .onNodeWithText(text(R.string.welcome_test_hint) + " " + text(R.string.welcome_page3_goal))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(2)).assertIsSelected()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SKIP).assertDoesNotExist()
        assertEquals("nada se mexe", startBefore, composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).getUnclippedBoundsInRoot())
        assertEquals(dotsBefore, composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(0)).getUnclippedBoundsInRoot())
        assertEquals(LumiPose.NEUTRAL, lumiPose())
    }

    @Test
    fun startOnAnyPageOpensTheConsentSheetAndTheCarouselSendsNoEvent() {
        val rig = OnboardingRig()
        PlacementServer(rig.api).install()
        val vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            val sample by vm.welcomeSample.collectAsStateWithLifecycle()
            MoonglishTheme {
                OnboardingFlow(
                    state = state,
                    placementTest = placementTest,
                    actions = vm,
                    privacyPolicyUrl = "https://example.com/privacidade",
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                    welcomeSample = sample,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(1)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SKIP).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertIsDisplayed()
        assertTrue("o carrossel vem antes da S-40: nenhum evento", (rig.events as RecordingAnalyticsEvents).events.isEmpty())
    }

    @Test
    fun theLumiIsDecorative() {
        show()
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(CarouselLumiPose), useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        assertTrue(
            composeRule
                .onAllNodes(hasTestTag(OnboardingLumiTestTags.WELCOME_STILL), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }
}
