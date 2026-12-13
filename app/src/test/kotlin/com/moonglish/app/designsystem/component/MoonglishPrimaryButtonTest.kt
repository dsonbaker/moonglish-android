package com.moonglish.app.designsystem.component

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Botão principal da identidade nova (componentes.md do hub, seção 1; ticket 04 da identidade-nova, 04b2): face
 * `primary` sobre a base `primary-edge` de 4 dp, 56 dp de altura mínima, cantos `radius.button`, texto em caixa
 * normal; afunda 4 dp em 150 ms ao toque e volta em 200 ms, com a descida sempre inteira; desativado e carregando
 * não afundam; com "Remover animações", a face não se move e troca de cor.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class MoonglishPrimaryButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val label by lazy { context.getString(R.string.exercise_check) }
    private var clicks = 0

    @After
    fun tearDown() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun show(
        text: String = label,
        enabled: Boolean = true,
        loading: Boolean = false,
        reducedMotion: Boolean? = false,
        fontScale: Float? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                MoonglishTheme(darkTheme = false) {
                    Box(Modifier.padding(MoonglishSpacing.md)) {
                        val modifier = Modifier.fillMaxWidth().testTag(BUTTON)
                        if (reducedMotion == null) {
                            MoonglishPrimaryButton(
                                text = text,
                                onClick = { clicks++ },
                                enabled = enabled,
                                loading = loading,
                                loadingText = context.getString(R.string.report_sending),
                                modifier = modifier,
                            )
                        } else {
                            MoonglishPrimaryButton(
                                text = text,
                                onClick = { clicks++ },
                                enabled = enabled,
                                loading = loading,
                                loadingText = context.getString(R.string.report_sending),
                                reducedMotion = reducedMotion,
                                modifier = modifier,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    // --- medidas, papéis e acessibilidade ------------------------------------------------------

    @Test
    fun restingButtonHasTheFaceOnTopOfAFourDpEdgeAndMeasuresFiftySixDp() {
        show()

        composeRule.onNodeWithTag(BUTTON).assertHeightIsAtLeast(56.dp)
        val button = bounds(BUTTON)
        val face = inner(MoonglishComponentTestTags.BUTTON_FACE)
        val edge = inner(MoonglishComponentTestTags.BUTTON_EDGE)
        // Face de 52 dp em cima; base da mesma largura, 4 dp abaixo, que aparece só embaixo.
        assertDp(52.dp, face.height)
        assertDp(0.dp, face.top - button.top)
        assertDp(4.dp, edge.top - face.top)
        assertDp(4.dp, edge.bottom - face.bottom)
        assertDp(button.width, face.width)
        assertDp(face.width, edge.width)
        assertDp(button.bottom, edge.bottom)

        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val x = (face.left + px(MoonglishSpacing.sm)).toInt()
        assertClose(MoonglishLightColorScheme.primary, image[x, face.center.y.toInt()])
        assertClose(MoonglishLightExtendedColors.primaryEdge, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])
        // Cantos de 16 dp: o canto de cima da face não é pintado.
        assertClose(MoonglishLightColorScheme.surface, image[(face.left + px(1.dp)).toInt(), (face.top + px(1.dp)).toInt()])
    }

    @Test
    fun buttonIsAButtonNamedByItsVisibleTextInSentenceCaseAndClicks() {
        show()

        composeRule
            .onNodeWithTag(BUTTON)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertTextEquals(label)
            .assertIsEnabled()
            .performClick()
        assertEquals(1, clicks)
        // Caixa normal: o texto é o do strings.xml, sem caixa-alta.
        assertTrue(label != label.uppercase())
        assertEquals(
            label,
            composeRule
                .onNodeWithTag(BUTTON)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .single()
                .text,
        )
    }

    @Test
    fun withTwiceTheFontTheTextWrapsInTwoLinesAndTheFaceGrowsWithoutEllipsis() {
        val long = context.getString(R.string.placement_loading_next)
        show(text = long, fontScale = 2f)

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNode(hasText(long), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!(layouts)
        assertEquals(2, layouts.single().lineCount)
        assertTrue(!layouts.single().hasVisualOverflow)
        assertTrue(inner(MoonglishComponentTestTags.BUTTON_FACE).height > px(52.dp))
    }

    // --- movimento -----------------------------------------------------------------------------

    @Test
    fun pressSinksTheFaceFourDpIn150MsOverTheEdgeAndReleaseClicksAndRaisesItIn200Ms() {
        show()
        val restTop = inner(MoonglishComponentTestTags.BUTTON_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        advance(FRAME * 2)
        // Curva de entrada: no começo já desceu mais da metade, sem chegar ao fim.
        val early = sunk(restTop)
        assertTrue("desceu $early dp cedo", early > 1f && early < 4f)
        advance(MoonglishMotion.XSHORT_MILLIS.toLong())
        assertEquals(4f, sunk(restTop), DP_TOLERANCE)
        // Afundada, a face cobre a base: as duas terminam juntas.
        assertDp(inner(MoonglishComponentTestTags.BUTTON_EDGE).bottom, inner(MoonglishComponentTestTags.BUTTON_FACE).bottom)
        assertEquals(0, clicks)

        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        composeRule.mainClock.advanceTimeByFrame()
        // A ação dispara ao soltar, sem esperar a volta.
        assertEquals(1, clicks)
        assertTrue(sunk(restTop) > 0.5f)
        advance(MoonglishMotion.SHORT_MILLIS.toLong() + FRAME * 2)
        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
    }

    @Test
    fun aQuickTapStillShowsTheWholeDescentBeforeTheFaceComesBack() {
        show()
        val restTop = inner(MoonglishComponentTestTags.BUTTON_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        var deepest = 0f
        repeat(((MoonglishMotion.XSHORT_MILLIS + MoonglishMotion.SHORT_MILLIS) / FRAME + 4).toInt()) {
            composeRule.mainClock.advanceTimeByFrame()
            deepest = maxOf(deepest, sunk(restTop))
        }
        assertEquals(4f, deepest, DP_TOLERANCE)
        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
        assertEquals(1, clicks)
    }

    @Test
    fun slidingTheFingerOffTheButtonRaisesTheFaceWithoutClicking() {
        show()
        val restTop = inner(MoonglishComponentTestTags.BUTTON_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(BUTTON).performTouchInput {
            down(center)
            moveTo(center.copy(y = bottom + height * 2))
        }
        advance(MoonglishMotion.XSHORT_MILLIS + MoonglishMotion.SHORT_MILLIS + FRAME * 4)
        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        advance(FRAME * 2)

        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
        assertEquals(0, clicks)
    }

    @Test
    fun withReducedMotionTheFaceStaysAndTurnsPrimaryEdgeWhilePressed() {
        show(reducedMotion = true)
        val face = inner(MoonglishComponentTestTags.BUTTON_FACE)
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)
        assertEquals(0f, sunk(face.top), DP_TOLERANCE)
        assertClose(MoonglishLightExtendedColors.primaryEdge, facePixel(face))

        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        advance(FRAME * 2)
        assertEquals(1, clicks)
        assertClose(MoonglishLightColorScheme.primary, facePixel(face))
        assertEquals(0f, sunk(face.top), DP_TOLERANCE)
    }

    @Test
    fun removeAnimationsInTheSystemIsReadByDefaultAndKeepsTheFaceStill() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show(reducedMotion = null)
        val face = inner(MoonglishComponentTestTags.BUTTON_FACE)
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)

        assertEquals(0f, sunk(face.top), DP_TOLERANCE)
        assertClose(MoonglishLightExtendedColors.primaryEdge, facePixel(face))
        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
    }

    // --- estados -------------------------------------------------------------------------------

    @Test
    fun disabledButtonUsesSurfaceContainerOverOutlineAndDoesNotSink() {
        show(enabled = false)
        val face = inner(MoonglishComponentTestTags.BUTTON_FACE)

        composeRule.onNodeWithTag(BUTTON).assertIsNotEnabled().assertTextEquals(label)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightColorScheme.surfaceContainer, image[(face.left + px(MoonglishSpacing.sm)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.outline, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)
        assertEquals(0f, sunk(face.top), DP_TOLERANCE)
        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        advance(FRAME * 2)
        assertEquals(0, clicks)
    }

    @Test
    fun loadingButtonShowsTheIndicatorAndTheStateTextAnnouncedAndDoesNotRespond() {
        show(loading = true)
        val face = inner(MoonglishComponentTestTags.BUTTON_FACE)
        val sending = context.getString(R.string.report_sending)

        composeRule
            .onNodeWithTag(BUTTON)
            .assertTextEquals(sending)
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val indicator = inner(MoonglishComponentTestTags.BUTTON_INDICATOR)
        assertDp(20.dp, indicator.width)
        assertDp(20.dp, indicator.height)
        // Face continua `primary` (não é o cinza do desativado).
        assertClose(MoonglishLightColorScheme.primary, facePixel(face))

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(BUTTON).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)
        assertEquals(0f, sunk(face.top), DP_TOLERANCE)
        composeRule.onNodeWithTag(BUTTON).performTouchInput { up() }
        advance(FRAME * 2)
        assertEquals(0, clicks)
    }

    @Test
    fun loadingThenDoneShowsTheLabelAgainWithoutLiveRegion() {
        var loading by mutableStateOf(true)
        composeRule.setContent {
            MoonglishTheme(darkTheme = false) {
                MoonglishPrimaryButton(
                    text = label,
                    onClick = { clicks++ },
                    loading = loading,
                    loadingText = context.getString(R.string.report_sending),
                    reducedMotion = false,
                    modifier = Modifier.fillMaxWidth().testTag(BUTTON),
                )
            }
        }
        loading = false
        composeRule.waitForIdle()

        composeRule
            .onNodeWithTag(BUTTON)
            .assertTextEquals(label)
            .assertIsEnabled()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
            .assert(hasClickAction())
        composeRule.onNodeWithTag(MoonglishComponentTestTags.BUTTON_INDICATOR, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theButtonIsTheSameRedWithWhiteTextInBothThemes() {
        // DD-0003, item 3: o mesmo vermelho e o mesmo texto branco no claro e no escuro.
        assertEquals(MoonglishLightColorScheme.primary, MoonglishDarkColorScheme.primary)
        assertEquals(MoonglishLightColorScheme.onPrimary, MoonglishDarkColorScheme.onPrimary)
    }

    // --- ajudantes -----------------------------------------------------------------------------

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun inner(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Quanto a face desceu, em dp, desde [restTop]. */
    private fun sunk(restTop: Float): Float = (inner(MoonglishComponentTestTags.BUTTON_FACE).top - restTop) / composeRule.density.density

    private fun facePixel(face: Rect): Color {
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        return image[(face.left + px(MoonglishSpacing.sm)).toInt(), face.center.y.toInt()]
    }

    private fun advance(millis: Long) {
        composeRule.mainClock.advanceTimeBy(millis)
    }

    private fun advance(millis: Int) = advance(millis.toLong())

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun assertDp(
        want: Dp,
        gotPx: Float,
    ) = assertEquals(px(want), gotPx, px(DP_TOLERANCE.dp))

    private fun assertDp(
        wantPx: Float,
        gotPx: Float,
    ) = assertEquals(wantPx, gotPx, px(DP_TOLERANCE.dp))

    private fun assertClose(
        want: Color,
        got: Color,
    ) {
        val distance = maxOf(abs(want.red - got.red), abs(want.green - got.green), abs(want.blue - got.blue))
        assertTrue("pixel $got, quer $want", distance <= COLOR_TOLERANCE)
    }

    private companion object {
        const val BUTTON = "button"
        const val FRAME = 16L
        const val DP_TOLERANCE = 0.5f
        const val COLOR_TOLERANCE = 0.03f
    }
}
