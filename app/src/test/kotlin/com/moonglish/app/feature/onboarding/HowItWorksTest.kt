package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.SwipeHintTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Onboarding 03b, critério C2 (spec H6; estados.md, seções 7, 10, 12 e 13; textos.md, S-45): a S-45 Como funciona. O
 * quadro parado de borda a borda (imagem com o rótulo da tela), o painel com a dica de deslizar e "Entendi"; deslizar
 * para cima uma vez (o limiar do feed) ou "Entendi" abrem a primeira lição; deslizar para baixo ou pouco não faz nada;
 * com Reduzir movimento, a mão da dica fica parada; com o leitor de tela, "Entendi" é o caminho.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class HowItWorksTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int): String = context.getString(id)

    private val done = mutableListOf<Boolean>()

    private fun show(
        reducedMotion: Boolean = false,
        screenReader: Boolean = false,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    HowItWorksScreen(onDone = { done += it }, reducedMotion = reducedMotion, screenReader = screenReader)
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theFrameFillsTheScreenWithThePanelTheHintAndGotIt() {
        show()

        composeRule
            .onNodeWithTag(HowItWorksTestTags.SCREEN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.onboarding_how_title)))
        val screen = composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).getUnclippedBoundsInRoot()
        composeRule
            .onNodeWithTag(HowItWorksTestTags.FRAME)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.onboarding_how_frame_a11y))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        assertEquals("o quadro de borda a borda", screen, composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot())
        composeRule
            .onNodeWithTag(HowItWorksTestTags.HINT, useUnmergedTree = true)
            .assert(hasText(text(R.string.onboarding_how_hint)))
            .assert(isHeading())
            .assert(isFocused())
        composeRule.onNodeWithText(text(R.string.onboarding_how_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).assertIsDisplayed()
        val gotIt =
            composeRule
                .onNodeWithTag(HowItWorksTestTags.GOT_IT)
                .assertIsDisplayed()
                .assert(hasText(text(R.string.onboarding_how_got_it)))
        assertEquals(
            text(R.string.onboarding_how_got_it_click_label),
            gotIt.fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )
        // O painel no pé da tela, sem cobrir o quadro todo.
        val panel = composeRule.onNodeWithTag(HowItWorksTestTags.PANEL).getUnclippedBoundsInRoot()
        assertEquals(screen.bottom, panel.bottom)
        assertTrue(panel.height < screen.height / 2)
        assertTrue(gotIt.getUnclippedBoundsInRoot().height >= 48.dp)
        assertTrue(done.isEmpty())
    }

    @Test
    fun swipingUpOnceOpensTheFirstLesson() {
        show()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(listOf(true), done)
    }

    @Test
    fun swipingUpOnceAlsoOpensItWithReducedMotion() {
        show(reducedMotion = true)

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(listOf(true), done)
    }

    @Test
    fun swipingDownDoesNothingAndTheFrameGoesBack() {
        show()
        val before = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeDown() }
        composeRule.waitForIdle()

        assertTrue(done.isEmpty())
        assertEquals(before, composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot())
    }

    @Test
    fun aShortSlowSwipeUpBelowTheFeedThresholdPutsTheFrameBack() {
        show()
        val before = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput {
            swipe(start = center, end = center.copy(y = center.y - height * 0.2f), durationMillis = 2_000)
        }
        composeRule.waitForIdle()

        assertTrue(done.isEmpty())
        assertEquals(before, composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot())
    }

    @Test
    fun gotItOpensTheFirstLessonWithAndWithoutMotion() {
        show()
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    @Test
    fun gotItFadesOutWithReducedMotion() {
        show(reducedMotion = true)
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    @Test
    fun withReducedMotionTheHintStaysStill() {
        composeRule.mainClock.autoAdvance = false
        show(reducedMotion = true)
        composeRule.mainClock.advanceTimeByFrame()
        val first = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(150)
            assertEquals(first, composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot())
        }
    }

    @Test
    fun withMotionTheHandMovesAndThenStopsInPlace() {
        composeRule.mainClock.autoAdvance = false
        show()
        composeRule.mainClock.advanceTimeByFrame()
        val positions =
            (0 until 8).map {
                composeRule.mainClock.advanceTimeBy(100)
                composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot().top
            }
        assertTrue("a mão sobe", positions.toSet().size > 1)
        composeRule.mainClock.advanceTimeBy(5_000)
        val rest = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(
            "e para no lugar",
            rest,
            composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot(),
        )
    }

    @Test
    fun withTheScreenReaderTheSwipeMovesNothingAndGotItIsTheWay() {
        show(screenReader = true)

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue(done.isEmpty())

        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    @Test
    fun atTwiceTheFontGotItStaysOnScreen() {
        show(fontScale = 2f)

        val screen = composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).getUnclippedBoundsInRoot()
        val gotIt = composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(gotIt.bottom <= screen.bottom)
        composeRule.onNodeWithTag(HowItWorksTestTags.HINT, useUnmergedTree = true).assertIsDisplayed()
    }
}
