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
 *
 * Onboarding 03e: a S-45 ganhou os passos 1 a 3 antes; a dica, o gesto e "Entendi" são o passo 4, a que cada teste
 * chega por "Próximo" ([goToTheLastStep]). O primeiro foco do passo passou da dica ao contador (estados.md, seção 10).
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

    /** Dos passos 1 a 3 ao passo 4 (a dica de deslizar), por "Próximo". */
    private fun goToTheLastStep() {
        repeat(3) {
            composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun theFrameFillsTheScreenWithThePanelTheHintAndGotIt() {
        show()
        goToTheLastStep()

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
        // O foco do passo 4 vai ao contador, antes da dica (estados.md, seção 10).
        composeRule
            .onNodeWithTag(HowItWorksTestTags.COUNTER)
            .assert(hasText(context.getString(R.string.onboarding_how_step_counter, 4, 4)))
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
        goToTheLastStep()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(listOf(true), done)
    }

    @Test
    fun swipingUpOnceAlsoOpensItWithReducedMotion() {
        show(reducedMotion = true)
        goToTheLastStep()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(listOf(true), done)
    }

    @Test
    fun swipingDownDoesNothingAndTheFrameGoesBack() {
        show()
        goToTheLastStep()
        val before = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot()

        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeDown() }
        composeRule.waitForIdle()

        assertTrue(done.isEmpty())
        assertEquals(before, composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot())
    }

    @Test
    fun aShortSlowSwipeUpBelowTheFeedThresholdPutsTheFrameBack() {
        show()
        goToTheLastStep()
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
        goToTheLastStep()
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    @Test
    fun gotItFadesOutWithReducedMotion() {
        show(reducedMotion = true)
        goToTheLastStep()
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    @Test
    fun withReducedMotionTheHintStaysStill() {
        show(reducedMotion = true)
        goToTheLastStep()
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()
        val first = composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(150)
            assertEquals(first, composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot())
        }
    }

    @Test
    fun withMotionTheHandMovesAndThenStopsInPlace() {
        show()
        repeat(2) {
            composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
            composeRule.waitForIdle()
        }
        // O passo 4 aparece com o relógio parado, para ver a mão da dica desde o começo.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        val positions =
            (0 until 8).map {
                composeRule.mainClock.advanceTimeBy(100)
                composeRule.onNodeWithTag(SwipeHintTestTags.SYMBOL, useUnmergedTree = true).getUnclippedBoundsInRoot().top
            }
        assertTrue("a mão se mexe", positions.toSet().size > 1)
        // No Compose, o topo menor fica mais alto na tela.
        assertTrue("a mão sobe: $positions", positions.any { it < positions.first() })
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
        goToTheLastStep()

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
        goToTheLastStep()

        val screen = composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).getUnclippedBoundsInRoot()
        val gotIt = composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(gotIt.bottom <= screen.bottom)
        composeRule.onNodeWithTag(HowItWorksTestTags.HINT, useUnmergedTree = true).assertIsDisplayed()
    }
}
