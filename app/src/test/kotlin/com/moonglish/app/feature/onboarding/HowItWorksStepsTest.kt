package com.moonglish.app.feature.onboarding

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LoopRange
import com.moonglish.app.feature.today.WatchControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Onboarding 03e, critério C1 (spec H6, R4.1 a R4.4 e 01k; estados.md, seções 7.1 a 7.7, 11, 12 e 16b): a S-45 em 4
 * passos sobre o quadro. "Passo X de 4", "Próximo" que avança, "Pular" nos passos 1 a 3 que abre a primeira lição com
 * o passo, e no passo 4 some com o lugar guardado; os controles da S-09 parados nos passos 1 a 3, um destaque por
 * passo, sem responder ao toque, e o deslizar que ainda não abre a lição; a mão do toque duplo e do arrasto, em menos
 * de 5 s; o passo 4 com "Entendi" no lugar do "Próximo"; o voltar do sistema que volta um passo; e a fonte a 200%.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class HowItWorksStepsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int): String = context.getString(id)

    private fun counter(step: Int): String = context.getString(R.string.onboarding_how_step_counter, step, 4)

    private val done = mutableListOf<Boolean>()
    private val skips = mutableListOf<Int>()

    private fun show(
        reducedMotion: Boolean = false,
        screenReader: Boolean = false,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    HowItWorksScreen(
                        onDone = { done += it },
                        onSkip = { skips += it },
                        reducedMotion = reducedMotion,
                        screenReader = screenReader,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun next() {
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.waitForIdle()
    }

    /** A tecla voltar do sistema na Activity. */
    private fun systemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()
    }

    private fun controls(): HowControlsFrame =
        composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).fetchSemanticsNode().config[HowItWorksSemantics.Controls]

    private fun assertStep(
        step: Int,
        title: Int,
        body: Int,
        highlighted: Set<WatchControl>,
    ) {
        composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(step)))
        composeRule.onNodeWithTag(HowItWorksTestTags.STEP_TITLE, useUnmergedTree = true).assert(hasText(text(title))).assertIsDisplayed()
        composeRule.onNodeWithTag(HowItWorksTestTags.STEP_BODY, useUnmergedTree = true).assert(hasText(text(body))).assertIsDisplayed()
        composeRule
            .onNodeWithTag(HowItWorksTestTags.NEXT_STEP)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.onboarding_how_step_next)))
        composeRule
            .onNodeWithTag(HowItWorksTestTags.SKIP)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.onboarding_how_step_skip)))
        composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).assertIsDisplayed()
        assertEquals("o controle em destaque no passo $step", highlighted, controls().highlighted)
        composeRule.onAllNodesWithTag(HowItWorksTestTags.GOT_IT).assertCountEquals(0)
    }

    @Test
    fun stepOneShowsTheStillControlsOverTheFrameWithCounterTitleBodyNextAndSkip() {
        show()

        assertStep(
            1,
            R.string.onboarding_how_step1_title,
            R.string.onboarding_how_step1_body,
            setOf(WatchControl.STAGE, WatchControl.FOLLOW),
        )
        // Os controles sobre o quadro, acima do painel, sem a mão no passo 1.
        val screen = composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).getUnclippedBoundsInRoot()
        val frame = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot()
        val controls = composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).getUnclippedBoundsInRoot()
        val panel = composeRule.onNodeWithTag(HowItWorksTestTags.PANEL).getUnclippedBoundsInRoot()
        assertEquals(screen, frame)
        assertEquals(panel.top, controls.bottom)
        assertEquals(screen.bottom, panel.bottom)
        assertEquals(0f, controls().handAlpha)
        assertFalse(controls().loopOn)
        assertNull(controls().loopRange)
        // "Pular" e "Próximo" com alvo de 48 dp.
        assertTrue(composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).getUnclippedBoundsInRoot().height >= 48.dp)
        assertTrue(composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).getUnclippedBoundsInRoot().height >= 48.dp)
        assertTrue(done.isEmpty() && skips.isEmpty())
    }

    @Test
    fun nextGoesThroughTheFourStepsHighlightingOneControlEach() {
        show()

        next()
        assertStep(
            2,
            R.string.onboarding_how_step2_title,
            R.string.onboarding_how_step2_body,
            setOf(WatchControl.REPEAT, WatchControl.SLOW),
        )
        next()
        assertStep(3, R.string.onboarding_how_step3_title, R.string.onboarding_how_step3_body, setOf(WatchControl.TIMELINE))
        next()

        // O passo 4 é a S-45 de hoje: sem os controles, a dica de deslizar e "Entendi".
        composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(4)))
        composeRule.onAllNodesWithTag(HowItWorksTestTags.CONTROLS).assertCountEquals(0)
        composeRule.onAllNodesWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag(HowItWorksTestTags.HINT, useUnmergedTree = true).assert(hasText(text(R.string.onboarding_how_hint)))
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).assertIsDisplayed().assert(hasText(text(R.string.onboarding_how_got_it)))
        composeRule.onAllNodesWithTag(HowItWorksTestTags.NEXT_STEP).assertCountEquals(0)
        assertTrue(done.isEmpty() && skips.isEmpty())
    }

    @Test
    fun skipOnStepOneOpensTheFirstLesson() {
        show()

        composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(1), skips)
        assertTrue(done.isEmpty())
    }

    @Test
    fun skipOnStepTwoOpensTheFirstLessonWithReducedMotion() {
        show(reducedMotion = true)
        next()

        composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(2), skips)
        assertTrue(done.isEmpty())
    }

    @Test
    fun skipOnStepThreeOpensTheFirstLessonOnce() {
        show()
        next()
        next()

        composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).performClick()
        composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(3), skips)
        assertTrue(done.isEmpty())
    }

    @Test
    fun onStepFourSkipIsGoneWithItsPlaceKeptAndGotItTakesTheNextButtonPlace() {
        show(reducedMotion = true)
        next()
        next()
        val counterOnThree = composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).getUnclippedBoundsInRoot()
        val nextButton = composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).getUnclippedBoundsInRoot()

        next()

        composeRule.onAllNodesWithTag(HowItWorksTestTags.SKIP).assertCountEquals(0)
        // O lugar do "Pular" fica: o contador não cresce para o lado.
        val counterOnFour = composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).getUnclippedBoundsInRoot()
        assertEquals(counterOnThree.width, counterOnFour.width)
        assertEquals(counterOnThree.left, counterOnFour.left)
        // "Entendi" no mesmo lugar e com a mesma largura do "Próximo".
        assertEquals(nextButton, composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).getUnclippedBoundsInRoot())
    }

    @Test
    fun swipingOnStepsOneToThreeDoesNotOpenTheLesson() {
        show()
        val frame = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot()

        (1..3).forEach { step ->
            composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeDown() }
            composeRule.waitForIdle()

            assertTrue("passo $step", done.isEmpty() && skips.isEmpty())
            assertEquals(frame, composeRule.onNodeWithTag(HowItWorksTestTags.FRAME).getUnclippedBoundsInRoot())
            composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(step)))
            if (step < 3) next()
        }
    }

    @Test
    fun theStillControlsDoNotRespondToTouch() {
        show()
        next()
        next()
        val before = controls()
        val node = composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS)

        // Toques e toques longos em toda a camada (coluna, seletor, barra de tempo) e arrastos na barra.
        node.performTouchInput {
            listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f).forEach { y ->
                listOf(0.05f, 0.5f, 0.92f).forEach { x ->
                    click(percentOffset(x, y))
                    click(percentOffset(x, y))
                }
            }
            longClick(percentOffset(0.92f, 0.3f))
            swipeRight(startX = width * 0.06f, endX = width * 0.4f, durationMillis = 500)
            swipeLeft(startX = width * 0.94f, endX = width * 0.6f, durationMillis = 500)
        }
        composeRule.waitForIdle()

        assertEquals(before, controls())
        composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(3)))
        assertTrue(done.isEmpty() && skips.isEmpty())
    }

    @Test
    fun systemBackGoesBackOneStepFromStepsTwoToFour() {
        show(reducedMotion = true)
        val dispatcher = composeRule.activity.onBackPressedDispatcher
        // No passo 1, a S-45 não segura o voltar: vale a regra de hoje.
        assertFalse(dispatcher.hasEnabledCallbacks())
        next()
        next()
        next()
        composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(4)))

        listOf(3, 2, 1).forEach { step ->
            systemBack()
            composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(step)))
        }
        assertFalse(dispatcher.hasEnabledCallbacks())
        assertTrue(done.isEmpty() && skips.isEmpty())
    }

    @Test
    fun onStepTwoTheHandDoubleTapsRepeatTurnsTheLoopOnAndStopsInUnderFiveSeconds() {
        show()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        val frames = sample()

        // Parada nos primeiros 400 ms: o olho lê o título antes.
        assertEquals(0f, frames.first().handAlpha)
        assertFalse(frames.first().loopOn)
        // Duas vezes: o laço liga, desliga e liga de novo, e a mão aparece.
        val loopChanges = frames.zipWithNext().count { (a, b) -> a.loopOn != b.loopOn }
        assertEquals(3, loopChanges)
        assertTrue(frames.any { it.handAlpha == 1f })
        assertFinalFrameStays { it.loopOn && it.handAlpha == 1f && it.loopRange == null }
    }

    @Test
    fun onStepThreeTheHandDragsTheDotsTo30And70PercentAndStopsInUnderFiveSeconds() {
        show()
        next()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()

        val frames = sample()

        assertNull(frames.first().loopRange)
        // Primeiro a bolinha do início anda; depois a do fim.
        assertTrue(frames.any { it.loopRange.let { r -> r != null && r.startMs in 1 until 3_000 && r.endMs == 10_000L } })
        assertTrue(frames.any { it.loopRange.let { r -> r != null && r.startMs == 3_000L && r.endMs in 7_001 until 10_000 } })
        // Entre as duas vezes, as bolinhas voltam às pontas.
        val firstPiece = frames.indexOfFirst { it.loopRange == LoopRange(3_000, 7_000) }
        assertTrue(frames.drop(firstPiece).any { it.loopRange == null })
        assertFinalFrameStays { it.loopRange == LoopRange(3_000, 7_000) && it.handAlpha == 1f && !it.loopOn }
    }

    /** O estado dos controles a cada 50 ms, do começo do passo até 4,9 s. */
    private fun sample(): List<HowControlsFrame> {
        val frames = mutableListOf(controls())
        repeat(DEMO_SAMPLES) {
            composeRule.mainClock.advanceTimeBy(SAMPLE_MILLIS)
            frames += controls()
        }
        return frames
    }

    /** Em 4,9 s a mão já parou no quadro final, e nada mais se move depois. */
    private fun assertFinalFrameStays(isFinal: (HowControlsFrame) -> Boolean) {
        val final = controls()
        assertTrue("quadro final em menos de 5 s: $final", isFinal(final))
        val hand = composeRule.onNodeWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(3_000)
        assertEquals(final, controls())
        assertEquals(hand, composeRule.onNodeWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).getUnclippedBoundsInRoot())
    }

    /** Num celular pequeno, para o texto do passo 1 passar da altura que sobra (no Robolectric, a letra é estreita). */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun atTwiceTheFontTheTextScrollsInsideThePanelWithCounterSkipAndNextFixed() {
        show(fontScale = 2f)

        val screen = composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).getUnclippedBoundsInRoot()
        val controls = composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).getUnclippedBoundsInRoot()
        val counter = composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag(HowItWorksTestTags.SKIP).assertIsDisplayed()
        val nextButton = composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).assertIsDisplayed().getUnclippedBoundsInRoot()
        // O painel cresce para cima até a camada de controles, sem cobri-la, e "Próximo" fica na tela.
        assertTrue(controls.top >= screen.top)
        assertTrue(counter.top >= controls.bottom)
        assertTrue(nextButton.bottom <= screen.bottom)
        // O passo 1 não cabe a 200%: o texto rola por dentro e chega ao fim sem cortar.
        val range =
            composeRule
                .onNodeWithTag(HowItWorksTestTags.STEP_TEXT, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("o texto rola", range.maxValue() > 0f)
        composeRule.onNodeWithTag(HowItWorksTestTags.STEP_BODY, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assertIsDisplayed()
        assertEquals(nextButton, composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).getUnclippedBoundsInRoot())
    }

    private companion object {
        const val SAMPLE_MILLIS = 50L
        const val DEMO_SAMPLES = 98
    }
}
