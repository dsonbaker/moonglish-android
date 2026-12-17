package com.moonglish.app.feature.onboarding

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Onboarding 03f, critérios C1 e C2 (bug da 03c: hub qa/bugs/2026-12-17-s45-texto-do-passo-cortado-com-fonte-padrao.md;
 * estados.md, seções 7.1 e 12): na S-45, passos 1 a 3, com a fonte padrão o título e a explicação cabem inteiros na
 * área de texto, sem rolar, e terminam acima de "Próximo"; o contador e "Próximo" ficam no mesmo lugar nos três passos.
 * Vale no Galaxy A26 do dono (384 x 832 dp, barra de status de 34 dp e navegação de 3 botões de 48 dp) e na medida da
 * prévia (384 x 800 dp, barra de status de 32 dp e navegação por gestos de 24 dp). Com a fonte a 200%, o texto rola
 * dentro do painel até o fim e "Próximo" continua à vista. Texto medido com a fonte de verdade (NATIVE).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HowItWorksTextFitTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var composeView: View
    private var statusInsetPx = 0
    private var navigationInsetPx = 0

    /** A S-45 no passo 1, na [fontScale] pedida, com as barras do sistema dadas. */
    private fun show(
        fontScale: Float,
        statusBar: Dp,
        navigationBar: Dp,
    ) {
        composeRule.setContent {
            composeView = LocalView.current
            val density = LocalDensity.current
            statusInsetPx = WindowInsets.statusBars.getTop(density)
            navigationInsetPx = WindowInsets.navigationBars.getBottom(density)
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false)
                }
            }
        }
        composeRule.waitForIdle()
        val status = with(composeRule.density) { statusBar.roundToPx() }
        val navigation = with(composeRule.density) { navigationBar.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, status, 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                    .build(),
            )
        }
        composeRule.waitForIdle()
        assertEquals(status, statusInsetPx)
        assertEquals(navigation, navigationInsetPx)
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    /** Quanto o texto do passo ainda rola (0: tudo cabe). */
    private fun textScrollMax(): Float =
        composeRule
            .onNodeWithTag(HowItWorksTestTags.STEP_TEXT, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .maxValue()

    private fun next() {
        composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).performClick()
        composeRule.waitForIdle()
    }

    /** Com a fonte padrão, nos passos 1 a 3: nada rola, o texto termina acima de "Próximo" e nada muda de lugar. */
    private fun assertTheThreeStepsFitWithoutScrolling(
        screenHeight: Dp,
        statusBar: Dp,
        navigationBar: Dp,
    ) {
        show(fontScale = 1f, statusBar = statusBar, navigationBar = navigationBar)

        val screen = bounds(HowItWorksTestTags.SCREEN)
        assertEquals(screenHeight.value, screen.bottom.value - screen.top.value, TOLERANCE)
        val positions = mutableListOf<Pair<DpRect, DpRect>>()
        (1..3).forEach { step ->
            val controls = bounds(HowItWorksTestTags.CONTROLS)
            val panel = bounds(HowItWorksTestTags.PANEL)
            val counter = bounds(HowItWorksTestTags.COUNTER)
            val text = bounds(HowItWorksTestTags.STEP_TEXT)
            val title = bounds(HowItWorksTestTags.STEP_TITLE)
            val body = bounds(HowItWorksTestTags.STEP_BODY)
            val nextButton = bounds(HowItWorksTestTags.NEXT_STEP)

            // O texto inteiro na área, sem rolar, e a última linha acima de "Próximo".
            assertEquals("o texto do passo $step não rola", 0f, textScrollMax())
            assertTrue("título do passo $step em ${title.top}, área em ${text.top}", title.top >= text.top)
            assertTrue("explicação do passo $step até ${body.bottom}, área até ${text.bottom}", body.bottom <= text.bottom)
            assertTrue("explicação do passo $step até ${body.bottom}, Próximo em ${nextButton.top}", body.bottom <= nextButton.top)
            assertTrue(counter.bottom <= text.top)

            // O desenho: os controles logo acima do painel, o painel até o fim da tela e "Próximo" acima da navegação.
            assertEquals(panel.top.value, controls.bottom.value, TOLERANCE)
            assertEquals(screen.bottom.value, panel.bottom.value, TOLERANCE)
            assertTrue(nextButton.bottom <= screen.bottom - navigationBar)
            // A coluna de controles (abaixo do degradê de 32 dp da lição) fica a 16 dp ou mais da barra de status.
            assertTrue(
                "coluna em ${controls.top + MoonglishSpacing.xl}, status até $statusBar",
                controls.top + MoonglishSpacing.xl >= screen.top + statusBar + MoonglishSpacing.md - TOLERANCE.dp,
            )
            positions += counter to nextButton
            if (step < 3) next()
        }
        // O contador e "Próximo" no mesmo lugar nos três passos.
        assertEquals(1, positions.distinct().size)
    }

    @Test
    fun onTheGalaxyA26WithTheDefaultFontTheTextOfStepsOneToThreeFitsAboveNext() {
        assertTheThreeStepsFitWithoutScrolling(screenHeight = 832.dp, statusBar = A26_STATUS_BAR, navigationBar = A26_NAVIGATION)
    }

    @Test
    @Config(qualifiers = "w384dp-h800dp")
    fun onThePreviewSizeWithTheDefaultFontTheTextOfStepsOneToThreeFitsAboveNext() {
        assertTheThreeStepsFitWithoutScrolling(
            screenHeight = 800.dp,
            statusBar = PREVIEW_STATUS_BAR,
            navigationBar = PREVIEW_NAVIGATION,
        )
    }

    @Test
    fun atTwiceTheFontTheTextScrollsToTheEndInsideThePanelAndNextStaysInView() {
        show(fontScale = LARGE_FONT, statusBar = A26_STATUS_BAR, navigationBar = A26_NAVIGATION)

        val screen = bounds(HowItWorksTestTags.SCREEN)
        (1..3).forEach { step ->
            val text = bounds(HowItWorksTestTags.STEP_TEXT)
            val nextButton = bounds(HowItWorksTestTags.NEXT_STEP)
            val controls = bounds(HowItWorksTestTags.CONTROLS)
            // O passo 1, o mais longo, não cabe a 200%: rola por dentro.
            if (step == 1) assertTrue("o texto do passo 1 rola", textScrollMax() > 0f)
            // Rolado até o fim, a última linha fica dentro da área, acima de "Próximo".
            composeRule
                .onNodeWithTag(HowItWorksTestTags.STEP_TEXT, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, textScrollMax()) }
            composeRule.waitForIdle()
            val body = bounds(HowItWorksTestTags.STEP_BODY)
            assertTrue("passo $step: explicação até ${body.bottom}, área até ${text.bottom}", body.bottom <= text.bottom + TOLERANCE.dp)
            assertTrue(body.bottom <= nextButton.top)
            // Contador e "Próximo" à vista, o painel abaixo da camada de controles, "Próximo" acima da navegação.
            composeRule.onNodeWithTag(HowItWorksTestTags.COUNTER).assertIsDisplayed()
            composeRule.onNodeWithTag(HowItWorksTestTags.NEXT_STEP).assertIsDisplayed()
            assertTrue(bounds(HowItWorksTestTags.COUNTER).top >= controls.bottom)
            assertTrue(nextButton.bottom <= screen.bottom - A26_NAVIGATION)
            if (step < 3) next()
        }
    }

    private companion object {
        val A26_STATUS_BAR = 34.dp
        val A26_NAVIGATION = 48.dp
        val PREVIEW_STATUS_BAR = 32.dp
        val PREVIEW_NAVIGATION = 24.dp
        const val LARGE_FONT = 2f
        const val TOLERANCE = 1f
    }
}
