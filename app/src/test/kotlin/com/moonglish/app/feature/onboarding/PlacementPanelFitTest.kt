package com.moonglish.app.feature.onboarding

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.placement.PlacementClip
import com.moonglish.app.data.placement.PlacementItem
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * Ticket 05 do Teste de nível, subtarefa b, critério C2 (correção do dono na 05a, V7; estados.md, seção 9, "Medida do
 * painel com a fonte padrão"): no Galaxy A26 do dono, 384 x 832 dp com a barra de status de 34 dp e a navegação de
 * 3 botões de 48 dp, o pior caso (item 1, com a dica, e as 3 alternativas com o texto mais longo do protótipo, em 2
 * linhas) cabe sem rolar: a 3ª alternativa termina acima de "Responder". Com fonte 2x, o painel rola por dentro e
 * "Responder" e "Sou iniciante" continuam à vista, acima da navegação. Texto medido com a fonte de verdade (NATIVE).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlacementPanelFitTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var composeView: View
    private var statusInsetPx = 0
    private var navigationInsetPx = 0

    /** A S-03 com a pergunta à vista no pior caso, na [fontScale] pedida, com as barras do sistema do A26. */
    private fun show(fontScale: Float) {
        composeRule.setContent {
            composeView = LocalView.current
            val density = LocalDensity.current
            statusInsetPx = WindowInsets.statusBars.getTop(density)
            navigationInsetPx = WindowInsets.navigationBars.getBottom(density)
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    PlacementScreen(
                        state = OnboardingUiState.Placement(),
                        test = WORST_CASE,
                        actions = NoActions,
                        reducedMotion = true,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val status = with(composeRule.density) { STATUS_BAR.roundToPx() }
        val navigation = with(composeRule.density) { THREE_BUTTON_NAVIGATION.roundToPx() }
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

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun bounds(tag: String) = node(tag).getUnclippedBoundsInRoot()

    /** Quanto o painel ainda rola (0: tudo cabe). */
    private fun panelScrollMax(): Float =
        node(OnboardingTestTags.PLACEMENT_PANEL_SCROLL)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .maxValue()

    @Test
    fun withTheDefaultFontTheThreeLongestOptionsFitAboveAnswerWithoutScrolling() {
        show(fontScale = 1f)

        val screen = bounds(OnboardingTestTags.PLACEMENT)
        assertEquals(SCREEN_HEIGHT.value, screen.height.value, TOLERANCE)

        // O pior caso de verdade: cada alternativa em 2 linhas (68 dp: a face de 64, com 8 dp acima e abaixo do texto,
        // e a base de 4 dp da alternativa da identidade nova, componentes.md, seção 2).
        repeat(3) { index ->
            assertEquals(TWO_LINE_OPTION.value, bounds(OnboardingTestTags.placementOption(index)).height.value, TOLERANCE)
        }

        // A 3ª alternativa termina acima de "Responder", sem rolar o painel.
        val third = bounds(OnboardingTestTags.placementOption(2))
        val answer = bounds(OnboardingTestTags.PLACEMENT_ANSWER)
        assertTrue("3ª alternativa até ${third.bottom}, Responder em ${answer.top}", third.bottom <= answer.top)
        assertEquals(0f, panelScrollMax())
        node(OnboardingTestTags.placementOption(2)).assertIsDisplayed()

        // A divisão 40/60: o painel começa depois da parte de cima (40%) e da faixa da obra.
        val panel = bounds(OnboardingTestTags.PLACEMENT_PANEL)
        val source = bounds(OnboardingTestTags.PLACEMENT_SOURCE)
        assertEquals((SCREEN_HEIGHT * TOP_FRACTION).value, source.top.value, TOLERANCE)
        assertEquals(source.bottom.value, panel.top.value, TOLERANCE)

        // "Sou iniciante" fica acima da navegação de 3 botões.
        val beginner = bounds(OnboardingTestTags.PLACEMENT_BEGINNER)
        assertTrue(beginner.bottom <= screen.bottom - THREE_BUTTON_NAVIGATION + TOLERANCE.dp)
    }

    @Test
    fun withTwiceTheFontThePanelScrollsAndKeepsAnswerAndBeginnerInView() {
        show(fontScale = LARGE_FONT)

        val screen = bounds(OnboardingTestTags.PLACEMENT)
        val panel = bounds(OnboardingTestTags.PLACEMENT_PANEL)
        // O painel rola por dentro; o trecho não some atrás dele (a parte de cima fica com pelo menos 30%).
        assertTrue("o painel rola", panelScrollMax() > 0f)
        assertTrue(panel.top >= screen.top + screen.height * MIN_TOP_FRACTION)

        // "Responder" e "Sou iniciante" fixos no rodapé do painel, à vista e acima da navegação.
        listOf(OnboardingTestTags.PLACEMENT_ANSWER, OnboardingTestTags.PLACEMENT_BEGINNER).forEach { tag ->
            node(tag).assertIsDisplayed()
            val button = bounds(tag)
            assertTrue("$tag com ${button.height}", button.height >= MIN_TARGET)
            assertTrue("$tag dentro do painel", button.top >= panel.top)
            assertTrue("$tag acima da navegação", button.bottom <= screen.bottom - THREE_BUTTON_NAVIGATION + TOLERANCE.dp)
        }
        val answer = bounds(OnboardingTestTags.PLACEMENT_ANSWER)
        val beginner = bounds(OnboardingTestTags.PLACEMENT_BEGINNER)
        assertTrue(beginner.top >= answer.bottom)
    }

    /** Ações vazias: o teste só mede a tela. */
    private object NoActions : OnboardingActions {
        override fun onStart() = Unit

        override fun onConsentAccept() = Unit

        override fun onConsentDecline() = Unit

        override fun onConsentDismiss() = Unit

        override fun onPlacementBack() = Unit

        override fun onPlacementSelect(optionId: String) = Unit

        override fun onPlacementAnswer() = Unit

        override fun onPlacementRetry() = Unit

        override fun onPlacementTogglePlay() = Unit

        override fun onPlacementReplay() = Unit

        override fun onPlacementOptionsVisible(visible: Boolean) = Unit

        override fun onPlacementForeground(foreground: Boolean) = Unit

        override fun onPlacementScreenReader(enabled: Boolean) = Unit

        override fun onPlacementItemSettled(itemId: String) = Unit

        override fun onBeginner() = Unit

        override fun onBeginnerCancel() = Unit

        override fun onBeginnerConfirm() = Unit

        override fun onBeginnerRetry() = Unit

        override fun onGoalSelected(goal: Int) = Unit

        override fun onStartLesson() = Unit
    }

    private companion object {
        val SCREEN_HEIGHT = 832.dp
        val STATUS_BAR = 34.dp
        val THREE_BUTTON_NAVIGATION = 48.dp
        val TWO_LINE_OPTION = 68.dp
        val MIN_TARGET = 48.dp
        const val TOP_FRACTION = 0.4f
        const val MIN_TOP_FRACTION = 0.3f
        const val LARGE_FONT = 2f
        const val TOLERANCE = 1f

        /** A alternativa mais longa do protótipo (59 caracteres), nas 3 posições. */
        const val LONGEST_OPTION = "Ela confia, mas já se decepcionou antes e está com cautela."

        val WORST_CASE =
            PlacementTestUiState.Item(
                item =
                    PlacementItem(
                        id = "0197c9e0-ca00-7000-8000-000000000001",
                        position = 1,
                        maxItems = 8,
                        clip =
                            PlacementClip(
                                id = "0197c9e0-2a00-7000-8000-000000000001",
                                durationMs = 4_200,
                                credit = Credit(workTitle = "Curta de exemplo 1", origin = "cena 1, 0:08", attribution = "CC BY 4.0"),
                                playback =
                                    Playback(
                                        clipId = "0197c9e0-2a00-7000-8000-000000000001",
                                        hlsUrl = "https://stream.example.com/teste/manifest/video.m3u8",
                                        expiresAt = Instant.EPOCH,
                                    ),
                            ),
                        prompt = "O que ele disse?",
                        options = (1..3).map { ChoiceOption("0197c9e0-cb00-7000-8000-00000000001$it", LONGEST_OPTION) },
                    ),
                clip = PlacementClipStatus.Ready,
                shown = true,
                questionShown = true,
                selectedOptionId = "0197c9e0-cb00-7000-8000-000000000013",
            )
    }
}
