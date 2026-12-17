package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LoopRange
import com.moonglish.app.feature.today.LessonTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Onboarding 03e, critério C2 (spec H6; estados.md, seções 7.4, 7.5, 10 e 13; textos.md, leitura do TalkBack da S-45
 * em 4 passos): com o leitor de tela, o foco vai ao "Passo X de 4" a cada passo; a ordem é contador, título,
 * explicação, o quadro com o destaque do passo, "Próximo" (ou "Entendi") e "Pular" por último; os controles parados e
 * a mão ficam fora da árvore. Com Reduzir movimento ou o leitor de tela, a mão aparece parada no quadro final, e com
 * Reduzir movimento a troca de passo é direta.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class HowItWorksA11yTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int): String = context.getString(id)

    private fun counter(step: Int): String = context.getString(R.string.onboarding_how_step_counter, step, 4)

    private fun frameWith(highlight: Int): String =
        context.getString(R.string.onboarding_how_frame_highlight_a11y, text(R.string.onboarding_how_frame_a11y), text(highlight))

    private val done = mutableListOf<Boolean>()
    private val skips = mutableListOf<Int>()

    private fun show(
        reducedMotion: Boolean = false,
        screenReader: Boolean = false,
    ) {
        composeRule.setContent {
            MoonglishTheme {
                HowItWorksScreen(
                    onDone = { done += it },
                    onSkip = { skips += it },
                    reducedMotion = reducedMotion,
                    screenReader = screenReader,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun next() {
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.waitForIdle()
    }

    private fun controls(): HowControlsFrame =
        composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).fetchSemanticsNode().config[HowItWorksSemantics.Controls]

    private fun SemanticsNodeInteraction.traversalIndex(): Float = fetchSemanticsNode().config[SemanticsProperties.TraversalIndex]

    private fun SemanticsNodeInteraction.clickLabel(): String? = fetchSemanticsNode().config[SemanticsActions.OnClick].label

    @Test
    fun eachStepMovesTheFocusToTheCounter() {
        show(screenReader = true)
        composeRule
            .onNodeWithTag(HowItWorksTestTags.SCREEN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.onboarding_how_title)))

        (1..4).forEach { step ->
            composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assert(hasText(counter(step))).assert(isFocused())
            if (step < 4) next()
        }
    }

    @Test
    fun stepsOneToThreeReadCounterTitleBodyFrameNextAndSkipLast() {
        show(screenReader = true)
        val highlights =
            listOf(
                R.string.onboarding_how_step1_highlight_a11y,
                R.string.onboarding_how_step2_highlight_a11y,
                R.string.onboarding_how_step3_highlight_a11y,
            )

        highlights.forEachIndexed { index, highlight ->
            val counter = composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER)
            val title = composeRule.onNodeWithTag(HowItWorksTestTags.STEP_TITLE, useUnmergedTree = true).assert(isHeading())
            val body = composeRule.onNodeWithTag(HowItWorksTestTags.STEP_BODY, useUnmergedTree = true)
            val frame = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME)
            val nextButton = composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP)
            val skip = composeRule.onNodeWithTag(HowItWorksTestTags.SKIP)
            val order = listOf(counter, title, body, frame, nextButton, skip).map { it.traversalIndex() }
            assertEquals("passo ${index + 1}: passo, controle, explicação, quadro, ações", order.sorted(), order)
            assertEquals(order.size, order.toSet().size)

            // O quadro é uma imagem só, com o destaque do passo, unidos por ponto.
            frame
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(frameWith(highlight))))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
            assertEquals(text(R.string.onboarding_how_step_next_click_label), nextButton.clickLabel())
            assertEquals(text(R.string.onboarding_how_step_skip_click_label), skip.clickLabel())
            if (index < highlights.lastIndex) next()
        }
    }

    @Test
    fun stepFourReadsCounterHintBodyFrameAndGotItWithoutSkip() {
        show(screenReader = true)
        repeat(3) { next() }

        val counter = composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER)
        val hint = composeRule.onNodeWithTag(HowItWorksTestTags.HINT, useUnmergedTree = true).assert(isHeading())
        val frame = composeRule.onNodeWithTag(HowItWorksTestTags.FRAME)
        val gotIt = composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT)
        val order = listOf(counter, hint, frame, gotIt).map { it.traversalIndex() }
        assertEquals(order.sorted(), order)
        // Sem destaque no passo 4: só o quadro.
        frame.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.onboarding_how_frame_a11y))))
        assertEquals(text(R.string.onboarding_how_got_it_click_label), gotIt.clickLabel())
        // "Pular" escondido não entra na árvore (o lugar reservado também não).
        composeRule.onAllNodesWithTag(HowItWorksTestTags.SKIP).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.onboarding_how_step_skip)).assertCountEquals(0)
    }

    @Test
    fun theStillControlsAndTheHandStayOutOfTheTree() {
        show(screenReader = true)

        (1..3).forEach { step ->
            // Na árvore que o leitor de tela usa, a camada inteira é um nó sem filhos: nenhum controle é focável nem
            // lido um a um.
            composeRule.onNodeWithTag(HowItWorksTestTags.CONTROLS).onChildren().assertCountEquals(0)
            listOf(
                LessonTestTags.PLAY,
                LessonTestTags.REPEAT,
                LessonTestTags.SLOW,
                LessonTestTags.CAPTION_TOGGLE,
                LessonTestTags.FOLLOW,
                LessonTestTags.STAGE_SELECTOR,
                LessonTestTags.STAGE_MENU,
                LessonTestTags.TIMELINE,
                LessonTestTags.LOOP_START,
                LessonTestTags.LOOP_END,
            ).forEach { tag -> composeRule.onAllNodesWithTag(tag).assertCountEquals(0) }
            listOf(R.string.lesson_repeat_a11y, R.string.lesson_slow_a11y, R.string.lesson_stage_selector_a11y).forEach {
                composeRule.onAllNodesWithContentDescription(text(it)).assertCountEquals(0)
            }
            listOf(R.string.lesson_repeat, R.string.lesson_slow, R.string.lesson_caption).forEach {
                composeRule.onAllNodesWithText(text(it)).assertCountEquals(0)
            }
            if (step > 1) {
                val hand = composeRule.onNodeWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).fetchSemanticsNode()
                assertFalse(hand.config.contains(SemanticsProperties.ContentDescription))
                assertFalse(hand.config.contains(SemanticsProperties.Text))
                assertTrue(hand.children.isEmpty())
            }
            if (step < 3) next()
        }
    }

    @Test
    fun withReducedMotionTheHandIsStillOnTheFinalFrameOfStepsTwoAndThree() {
        show(reducedMotion = true)
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertStillOnFinalFrame { it.loopOn && it.loopRange == null }

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertStillOnFinalFrame { !it.loopOn && it.loopRange == LoopRange(3_000, 7_000) }
    }

    @Test
    fun withTheScreenReaderTheHandIsStillAndTheButtonsAreTheWay() {
        show(screenReader = true)
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertStillOnFinalFrame { it.loopOn }

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertStillOnFinalFrame { it.loopRange == LoopRange(3_000, 7_000) }

        // No passo 4, deslizar com um dedo não troca de tela: "Entendi" é o caminho.
        composeRule.mainClock.autoAdvance = true
        next()
        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue(done.isEmpty())
        composeRule.onNodeWithTag(HowItWorksTestTags.GOT_IT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false), done)
    }

    /** A mão já inteira no quadro final, e nada se move nos 3 s seguintes. */
    private fun assertStillOnFinalFrame(isFinal: (HowControlsFrame) -> Boolean) {
        val first = controls()
        assertEquals(1f, first.handAlpha)
        assertTrue("quadro final: $first", isFinal(first))
        val hand = composeRule.onNodeWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).getUnclippedBoundsInRoot()
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(500)
            assertEquals(first, controls())
            assertEquals(hand, composeRule.onNodeWithTag(HowItWorksTestTags.HAND, useUnmergedTree = true).getUnclippedBoundsInRoot())
        }
    }

    @Test
    fun withReducedMotionTheStepChangesDirectly() {
        show(reducedMotion = true)
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()

        // Sem esmaecer: o texto do passo 1 já saiu e o do passo 2 já está inteiro.
        composeRule.onAllNodesWithText(text(R.string.onboarding_how_step1_title)).assertCountEquals(0)
        composeRule
            .onNodeWithTag(
                HowItWorksTestTags.STEP_TITLE,
                useUnmergedTree = true,
            ).assert(hasText(text(R.string.onboarding_how_step2_title)))
    }

    @Test
    fun withMotionTheStepTextFades() {
        show()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()

        // No meio da troca, o texto que sai e o que entra estão os dois na tela.
        composeRule.onAllNodesWithText(text(R.string.onboarding_how_step1_title)).assertCountEquals(1)
        composeRule.onAllNodesWithText(text(R.string.onboarding_how_step2_title)).assertCountEquals(1)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onAllNodesWithText(text(R.string.onboarding_how_step1_title)).assertCountEquals(0)
    }
}
