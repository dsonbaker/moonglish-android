package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O Lumi "pensando" na S-10 (06e, D-25, estados.md seção 11): `lumi_pensando` (Lottie, toca uma vez)
 * no espaço reservado ao lado de "Por que soa assim", decorativo (oculto do leitor de tela). Com
 * "Remover animações" ou com o arquivo falhando, o quadro parado `ill_lumi_pensando`.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ExplanationMascotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun exists(tag: String): Boolean = composeRule.onAllNodesWithTagCount(tag) > 0

    private fun openExplanation() {
        val screen = ExplanationHarness(scope, afterAdvance = { composeRule.waitForIdle() })
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.answerChoiceWrong()
    }

    /** Nada para o leitor de tela: sem texto, sem descrição e sem ação de toque. */
    private val decorative =
        SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription) and
            SemanticsMatcher.keyNotDefined(SemanticsProperties.Text) and
            SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick)

    private val thinkingAnimation = MascotTestTags.animation(MascotExpression.THINKING)
    private val thinkingStill = MascotTestTags.still(MascotExpression.THINKING)

    @Test
    fun theThinkingLumiUsesTheApprovedAnimationAndStillFrame() {
        assertEquals(R.raw.lumi_pensando, MascotExpression.THINKING.animation)
        assertEquals(R.drawable.ill_lumi_pensando, MascotExpression.THINKING.still)
        // O arquivo de res/raw é a animação Lottie do hub (06e): 60 fps, quadros 0 a 45.
        val json =
            context.resources
                .openRawResource(R.raw.lumi_pensando)
                .bufferedReader()
                .use { it.readText() }
        assertTrue(json.contains("\"fr\":60") || json.contains("\"fr\": 60"))
    }

    @Test
    fun theThinkingLumiPlaysBesideWhyItSoundsLikeThatHiddenFromTheScreenReader() {
        openExplanation()

        composeRule.waitUntil(timeoutMillis = 5_000) { exists(thinkingAnimation) }
        val mascot = composeRule.onNodeWithTag(thinkingAnimation, useUnmergedTree = true)
        mascot.assert(decorative).assert(hasAnyAncestor(hasTestTag(ExplanationTestTags.MASCOT_SLOT)))
        composeRule.onNodeWithTag(ExplanationTestTags.MASCOT_SLOT, useUnmergedTree = true).assert(decorative)

        // No espaço ao lado da explicação, sem ocupar uma linha própria (D5).
        val slot = composeRule.onNodeWithTag(ExplanationTestTags.MASCOT_SLOT, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val why = composeRule.onNodeWithTag(ExplanationTestTags.WHY, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("à direita do texto", slot.left >= why.right - 1)
        assertTrue("na mesma faixa da seção", slot.top < why.bottom && slot.bottom > why.top - why.height)
        assertFalse("nunca a expressão de culpa nem outra", exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))

        // Toca uma vez e para: depois do fim, continua na tela, sem repetir.
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertTrue(exists(thinkingAnimation))
    }

    @Test
    fun withRemoveAnimationsTheStillFrameAppears() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        openExplanation()

        composeRule.waitUntil(timeoutMillis = 5_000) { exists(thinkingStill) }
        assertFalse("sem animação", exists(thinkingAnimation))
        composeRule.onNodeWithTag(thinkingStill, useUnmergedTree = true).assert(decorative)
    }

    @Test
    fun whenTheAnimationFailsToLoadTheStillFrameStays() {
        composeRule.setContent {
            MoonglishTheme {
                Mascot(
                    expression = MascotExpression.THINKING,
                    play = true,
                    reducedMotion = false,
                    spec = LottieCompositionSpec.JsonString("{ isto não é uma animação"),
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(thinkingStill) }
        assertFalse(exists(thinkingAnimation))
        composeRule.onNodeWithTag(thinkingStill, useUnmergedTree = true).assert(decorative)
    }
}
