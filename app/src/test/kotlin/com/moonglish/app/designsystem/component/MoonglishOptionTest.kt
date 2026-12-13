package com.moonglish.app.designsystem.component

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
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
 * Alternativa da identidade nova (componentes.md do hub, seção 2; DD-0003, item 7; ticket 04 da identidade-nova,
 * 04b2): face de 52 dp com contorno de 2 dp e base de 4 dp, 56 dp no total; escolhida com fundo neutro e contorno,
 * base e marcador cheio em `primary`; pulinho de 4 dp (150 + 150 ms) só no desenho; depois de conferir, fundo,
 * ícone e o resultado no nome; com "Remover animações", sem pulinho.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class MoonglishOptionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val texts = listOf("She wants a coffee.", "She is going to get a coffee.", "She made the coffee.")
    private var selected by mutableStateOf<Int?>(null)
    private var enabled by mutableStateOf(true)
    private var results by mutableStateOf<List<MoonglishOptionResult?>>(listOf(null, null, null))
    private val selections = mutableListOf<Int>()

    @After
    fun tearDown() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** Três alternativas num grupo, como nas telas; [reducedMotion] nulo lê a configuração do sistema. */
    private fun show(
        reducedMotion: Boolean? = false,
        fontScale: Float? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                MoonglishTheme(darkTheme = false) {
                    Column(
                        modifier = Modifier.padding(MoonglishSpacing.md).selectableGroup().testTag(GROUP),
                        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                    ) {
                        texts.forEachIndexed { index, text ->
                            val onSelect = {
                                selections += index
                                selected = index
                            }
                            if (reducedMotion == null) {
                                MoonglishOption(
                                    text = text,
                                    selected = selected == index,
                                    onSelect = onSelect,
                                    enabled = enabled,
                                    result = results[index],
                                    modifier = Modifier.testTag(option(index)),
                                )
                            } else {
                                MoonglishOption(
                                    text = text,
                                    selected = selected == index,
                                    onSelect = onSelect,
                                    enabled = enabled,
                                    result = results[index],
                                    reducedMotion = reducedMotion,
                                    modifier = Modifier.testTag(option(index)),
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    // --- medidas e cores -----------------------------------------------------------------------

    @Test
    fun normalOptionHasA52DpFaceOverA4DpEdgeInOutlineWithAnEmptyCircle() {
        show()

        composeRule.onNodeWithTag(option(0)).assertHeightIsAtLeast(56.dp)
        val row = bounds(option(0))
        val face = inner(option(0), MoonglishComponentTestTags.OPTION_FACE)
        val edge = inner(option(0), MoonglishComponentTestTags.OPTION_EDGE)
        assertDp(52.dp, face.height)
        assertPx(row.width, face.width)
        assertPx(face.bottom + px(4.dp), edge.bottom)
        assertPx(row.bottom, edge.bottom)
        // 8 dp do fim da base até a próxima face.
        assertPx(row.bottom + px(MoonglishSpacing.sm), bounds(option(1)).top)
        // Marcador numa caixa de 24 dp, a 16 dp da borda e 8 dp antes do texto.
        val marker = inner(option(0), MoonglishComponentTestTags.OPTION_MARKER)
        assertDp(24.dp, marker.width)
        assertPx(face.left + px(MoonglishSpacing.md), marker.left)

        val image = composeRule.onRoot().captureToImage().toPixelMap()
        // Fundo `surface`, contorno de 2 dp e base em `outline`; círculo vazio: o meio do marcador é `surface`.
        assertClose(MoonglishLightColorScheme.surface, image[(face.right - px(MoonglishSpacing.md)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.outline, image[(face.right - px(1.dp)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.outline, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])
        assertClose(MoonglishLightColorScheme.surface, image[marker.center.x.toInt(), marker.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.outline, image[(marker.left + px(3.dp)).toInt(), marker.center.y.toInt()])
    }

    @Test
    fun chosenOptionKeepsTheNeutralFaceWithPrimaryBorderEdgeAndAFilledMarker() {
        selected = 1
        show()

        val face = inner(option(1), MoonglishComponentTestTags.OPTION_FACE)
        val marker = inner(option(1), MoonglishComponentTestTags.OPTION_MARKER)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val background = image[(face.right - px(MoonglishSpacing.md)).toInt(), face.center.y.toInt()]
        // DD-0003, item 7: nunca o fundo rosado (`primary-container`), que se confunde com o de erro.
        assertClose(MoonglishLightColorScheme.surface, background)
        assertClose(MoonglishLightColorScheme.primary, image[(face.right - px(1.dp)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.primary, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])
        assertClose(MoonglishLightColorScheme.primary, image[marker.center.x.toInt(), marker.center.y.toInt()])
        composeRule.onNodeWithTag(option(1)).assertIsSelected()
        composeRule.onNodeWithTag(option(0)).assertIsNotSelected()
    }

    @Test
    fun withTwiceTheFontTheFaceGrowsAndTheMarkerStaysOnTheFirstLine() {
        show(fontScale = 2f)

        val face = inner(option(1), MoonglishComponentTestTags.OPTION_FACE)
        val marker = inner(option(1), MoonglishComponentTestTags.OPTION_MARKER)
        val textNode = composeRule.onNode(hasText(texts[1]), useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        textNode.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        assertTrue("o texto quebra", layout.lineCount >= 2)
        assertTrue("a face cresce com o texto", face.height > px(52.dp) * 1.5f)
        // No meio da primeira linha, longe do meio da face.
        val firstLine = textNode.boundsInRoot.top + (layout.getLineTop(0) + layout.getLineBottom(0)) / 2
        assertEquals(firstLine, marker.center.y, px(2.dp))
        assertTrue(marker.center.y < face.center.y - px(MoonglishSpacing.sm))
    }

    // --- acessibilidade ------------------------------------------------------------------------

    @Test
    fun eachOptionIsARadioNamedByItsTextWithSelectedStateInsideASelectableGroup() {
        show()

        composeRule.onNodeWithTag(GROUP).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
        texts.indices.forEach { index ->
            composeRule
                .onNodeWithTag(option(index))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertTextEquals(texts[index])
                .assertIsNotSelected()
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        }
        composeRule.onNodeWithTag(option(2)).performClick().assertIsSelected()
        assertEquals(listOf(2), selections)
    }

    @Test
    fun afterCheckingTheResultGoesInTheNameWithIconAndColorsAndUnmarkedLooksNormal() {
        selected = 0
        enabled = false
        results = listOf(MoonglishOptionResult.WRONG, MoonglishOptionResult.CORRECT, MoonglishOptionResult.UNMARKED)
        show()

        composeRule
            .onNodeWithTag(option(0))
            .assert(hasContentDescription(context.getString(R.string.option_wrong_a11y, texts[0])))
            .assertIsNotEnabled()
        composeRule
            .onNodeWithTag(option(1))
            .assert(hasContentDescription(context.getString(R.string.option_correct_a11y, texts[1])))
        composeRule.onNodeWithTag(option(2)).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        // O ícone fica no lugar do marcador; a respondida sem marca mantém o círculo.
        inner(option(0), MoonglishComponentTestTags.OPTION_WRONG_ICON)
        inner(option(1), MoonglishComponentTestTags.OPTION_CORRECT_ICON)
        node(option(0), MoonglishComponentTestTags.OPTION_MARKER).assertDoesNotExist()
        node(option(1), MoonglishComponentTestTags.OPTION_MARKER).assertDoesNotExist()
        inner(option(2), MoonglishComponentTestTags.OPTION_MARKER)

        val image = composeRule.onRoot().captureToImage().toPixelMap()

        fun backgroundOf(index: Int): Color {
            val face = inner(option(index), MoonglishComponentTestTags.OPTION_FACE)
            return image[(face.right - px(MoonglishSpacing.md)).toInt(), face.center.y.toInt()]
        }

        fun edgeOf(index: Int): Color {
            val face = inner(option(index), MoonglishComponentTestTags.OPTION_FACE)
            return image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()]
        }
        assertClose(MoonglishLightColorScheme.errorContainer, backgroundOf(0))
        assertClose(MoonglishLightColorScheme.error, edgeOf(0))
        assertClose(MoonglishLightExtendedColors.successContainer, backgroundOf(1))
        assertClose(MoonglishLightExtendedColors.success, edgeOf(1))
        assertClose(MoonglishLightColorScheme.surface, backgroundOf(2))
        assertClose(MoonglishLightColorScheme.outline, edgeOf(2))
    }

    @Test
    fun disabledOptionDoesNotRespond() {
        enabled = false
        show()

        composeRule.onNodeWithTag(option(0)).assertIsNotEnabled().performClick()
        assertTrue(selections.isEmpty())
    }

    // --- movimento -----------------------------------------------------------------------------

    @Test
    fun choosingHopsTheWholeOptionUp4DpAndBackIn300MsWithoutMovingTheOthers() {
        show()
        val rest = inner(option(1), MoonglishComponentTestTags.OPTION_LAYER).top
        val neighbour = bounds(option(2))
        val target = bounds(option(1))
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(option(1)).performClick()
        var highest = 0f
        var peakAt = 0L
        var elapsed = 0L
        while (elapsed < HOP_MILLIS + FRAME * 4) {
            composeRule.mainClock.advanceTimeByFrame()
            elapsed += FRAME
            val lift = (rest - inner(option(1), MoonglishComponentTestTags.OPTION_LAYER).top) / composeRule.density.density
            if (lift > highest) {
                highest = lift
                peakAt = elapsed
            }
            // Só desenho: o alvo de toque e a vizinha ficam onde estão.
            assertEquals(neighbour, bounds(option(2)))
            assertEquals(target, bounds(option(1)))
        }
        assertEquals(4f, highest, DP_TOLERANCE)
        assertTrue(
            "o topo do pulinho em $peakAt ms",
            peakAt in MoonglishMotion.XSHORT_MILLIS - FRAME * 2..MoonglishMotion.XSHORT_MILLIS + FRAME * 3,
        )
        assertEquals(rest, inner(option(1), MoonglishComponentTestTags.OPTION_LAYER).top, px(DP_TOLERANCE.dp))
        assertEquals(listOf(1), selections)
    }

    @Test
    fun tappingTheChosenOptionAgainDoesNotHop() {
        selected = 1
        show()
        val rest = inner(option(1), MoonglishComponentTestTags.OPTION_LAYER).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(option(1)).performClick()
        repeat((HOP_MILLIS / FRAME).toInt()) {
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(rest, inner(option(1), MoonglishComponentTestTags.OPTION_LAYER).top, 0.01f)
        }
    }

    @Test
    fun colorsMoveToPrimaryIn150MsWithTheHop() {
        show()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(option(0)).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(FRAME * 2)
        assertTrue("a cor ainda muda", distance(MoonglishLightColorScheme.primary, edgePixel(0)) > COLOR_TOLERANCE)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.XSHORT_MILLIS.toLong())
        assertClose(MoonglishLightColorScheme.primary, edgePixel(0))
    }

    @Test
    fun withReducedMotionThereIsNoHopAndOnlyTheColorFadesIn200Ms() {
        show(reducedMotion = true)
        assertNoHopButColorFade()
    }

    @Test
    fun removeAnimationsInTheSystemIsReadByDefault() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show(reducedMotion = null)
        assertNoHopButColorFade()
    }

    private fun assertNoHopButColorFade() {
        val rest = inner(option(0), MoonglishComponentTestTags.OPTION_LAYER).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(option(0)).performClick()
        repeat((HOP_MILLIS / FRAME).toInt()) {
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(rest, inner(option(0), MoonglishComponentTestTags.OPTION_LAYER).top, 0.01f)
        }
        // 300 ms depois do toque, os 200 ms do esmaecimento já passaram.
        assertClose(MoonglishLightColorScheme.primary, edgePixel(0))
        composeRule.onNodeWithTag(option(0)).assertIsSelected()
    }

    // --- ajudantes -----------------------------------------------------------------------------

    private fun option(index: Int) = "option_$index"

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun node(
        parent: String,
        tag: String,
    ) = composeRule.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag(parent)), useUnmergedTree = true)

    private fun inner(
        parent: String,
        tag: String,
    ): Rect = node(parent, tag).fetchSemanticsNode().boundsInRoot

    private fun edgePixel(index: Int): Color {
        val face = inner(option(index), MoonglishComponentTestTags.OPTION_FACE)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        return image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()]
    }

    private fun hasContentDescription(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(value))

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun assertDp(
        want: Dp,
        gotPx: Float,
    ) = assertEquals(px(want), gotPx, px(DP_TOLERANCE.dp))

    private fun assertPx(
        wantPx: Float,
        gotPx: Float,
    ) = assertEquals(wantPx, gotPx, px(DP_TOLERANCE.dp))

    private fun distance(
        a: Color,
        b: Color,
    ): Float = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

    private fun assertClose(
        want: Color,
        got: Color,
    ) = assertTrue("pixel $got, quer $want", distance(want, got) <= COLOR_TOLERANCE)

    private companion object {
        const val GROUP = "group"
        const val FRAME = 16L
        const val HOP_MILLIS = MoonglishMotion.XSHORT_MILLIS * 2L
        const val DP_TOLERANCE = 0.5f
        const val COLOR_TOLERANCE = 0.03f
    }
}
