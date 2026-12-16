package com.moonglish.app.designsystem.component

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * O traço da barra de abas sozinho (componentes-cartao-e-abas/componentes.md, seções 2.1 e 2.3), sobre uma
 * barra curta de quatro abas: com "Reduzir movimento" ele esmaece sob a aba antiga enquanto aparece sob a nova,
 * sem passar pelo meio, em 200 ms mesmo com a escala de animação do sistema em 0; ao abrir e ao mudar de largura,
 * aparece sob a aba atual sem deslizar.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class MoonglishTabBarTest {
    /**
     * A escala de animação do sistema que as animações da composição recebem. O Robolectric não aplica a escala do
     * aparelho; com "Remover animações", o Android a zera, e o teste faz o mesmo aqui.
     */
    private val systemScale = SystemMotionDurationScale()

    @get:Rule
    val composeRule = createComposeRule(effectContext = systemScale)

    private var selected by mutableIntStateOf(0)
    private var barWidth by mutableStateOf(360.dp)

    private fun show(
        reducedMotion: Boolean,
        initial: Int = 0,
    ) {
        selected = initial
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                val extended = MoonglishTheme.extendedColors
                val state = remember { MoonglishTabIndicatorState() }
                MoonglishTabIndicatorHost(
                    state = state,
                    selectedIndex = selected,
                    modifier = Modifier.width(barWidth),
                    reducedMotion = reducedMotion,
                ) {
                    ShortNavigationBar(modifier = Modifier.height(MoonglishSize.touchMin), containerColor = extended.mediaBackground) {
                        repeat(TABS) { index ->
                            ShortNavigationBarItem(
                                selected = index == selected,
                                onClick = { selected = index },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_tab_today_outlined),
                                        contentDescription = null,
                                        modifier =
                                            Modifier
                                                .testTag(icon(index))
                                                .moonglishTabIcon(state, index, pressed = { false }, pressedColor = extended.tabPressed),
                                    )
                                },
                                label = null,
                                colors = ShortNavigationBarItemDefaults.colors(selectedIndicatorColor = Color.Transparent),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun withReducedMotionTheIndicatorFadesOutUnderTheOldTabWhileItFadesInUnderTheNew() {
        show(reducedMotion = true)
        val from = iconRect(0).center.x
        val to = iconRect(TABS - 1).center.x
        val y = indicator().center.y
        composeRule.mainClock.autoAdvance = false

        selected = TABS - 1
        var sawBoth = false
        repeat(SLIDE_FRAMES) {
            frame()
            // Os dois traços ficam sob a aba antiga ou sob a nova. Nunca no meio do caminho.
            listOf(indicator(), leaving()).forEach { indicator ->
                val x = indicator.center.x
                assertTrue("traço em $x", abs(x - from) < px(DP_TOLERANCE) || abs(x - to) < px(DP_TOLERANCE))
            }
            // Um esmaece enquanto o outro aparece: a soma fica inteira, sem quadro vazio nem dois traços inteiros.
            val pixels = composeRule.onRoot().captureToImage().toPixelMap()
            val old = opacity(pixels[from.roundToInt(), y.roundToInt()])
            val new = opacity(pixels[to.roundToInt(), y.roundToInt()])
            assertEquals("antigo $old + novo $new", 1f, old + new, OPACITY_SUM_TOLERANCE)
            if (old in PARTIAL_OPACITY && new in PARTIAL_OPACITY) sawBoth = true
        }
        assertTrue("os dois traços pela metade em algum quadro", sawBoth)
        // Ao fim de 200 ms, só o novo, inteiro.
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels[to.roundToInt(), y.roundToInt()])
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels[from.roundToInt(), y.roundToInt()])
    }

    @Test
    fun withTheSystemAnimationScaleAtZeroTheFadeStillTakes200Ms() {
        systemScale.scaleFactor = 0f
        show(reducedMotion = true)
        val from = iconRect(0).center.x
        val to = iconRect(TABS - 1).center.x
        val y = indicator().center.y
        composeRule.mainClock.autoAdvance = false

        selected = TABS - 1
        val start = composeRule.mainClock.currentTime
        var sawBoth = false
        var done: Long? = null
        repeat(SLIDE_FRAMES) {
            frame()
            val pixels = composeRule.onRoot().captureToImage().toPixelMap()
            val old = opacity(pixels[from.roundToInt(), y.roundToInt()])
            val new = opacity(pixels[to.roundToInt(), y.roundToInt()])
            assertEquals("antigo $old + novo $new", 1f, old + new, OPACITY_SUM_TOLERANCE)
            if (old in PARTIAL_OPACITY && new in PARTIAL_OPACITY) sawBoth = true
            if (done == null && new >= FULL_OPACITY) done = composeRule.mainClock.currentTime - start
        }
        assertTrue("os dois traços pela metade em algum quadro", sawBoth)
        // O esmaecer dura os 200 ms (mais os quadros até a troca começar), não um quadro.
        val took = done ?: error("o traço novo não chegou inteiro")
        assertTrue(
            "esmaeceu em $took ms",
            took >= MoonglishMotion.SHORT_MILLIS && took <= MoonglishMotion.SHORT_MILLIS + START_SLACK_MILLIS,
        )
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels[to.roundToInt(), y.roundToInt()])
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels[from.roundToInt(), y.roundToInt()])
    }

    @Test
    fun theIndicatorAppearsUnderTheCurrentTabWithoutSlidingWhenTheBarOpens() {
        composeRule.mainClock.autoAdvance = false
        show(reducedMotion = false, initial = 2)

        repeat(SLIDE_FRAMES) {
            frame()
            val present = composeRule.onAllNodes(hasTestTag(MoonglishComponentTestTags.TAB_INDICATOR), useUnmergedTree = true)
            present.fetchSemanticsNodes().forEach { node ->
                assertEquals(iconRect(2).center.x, node.boundsInRoot.center.x, px(DP_TOLERANCE))
            }
        }
        assertUnder(2)
    }

    @Test
    fun whenTheWidthChangesTheIndicatorFollowsTheCurrentTabWithoutSliding() {
        show(reducedMotion = false, initial = 1)
        assertUnder(1)
        composeRule.mainClock.autoAdvance = false

        barWidth = 300.dp
        repeat(SLIDE_FRAMES) {
            frame()
            // Sempre sob o ícone da aba atual, onde quer que ele esteja agora.
            val now = indicator().center.x
            val icon = iconRect(1).center.x
            assertTrue("traço em $now, ícone em $icon", abs(now - icon) < px(DP_TOLERANCE) || it < SETTLE_FRAMES)
        }
        assertUnder(1)
    }

    private fun assertUnder(index: Int) {
        val icon = iconRect(index)
        val indicator = indicator()
        assertEquals(icon.center.x, indicator.center.x, px(DP_TOLERANCE))
        assertEquals(icon.bottom + px(MoonglishSpacing.xs), indicator.top, px(DP_TOLERANCE))
        assertEquals(px(MoonglishSize.tabIndicatorWidth), indicator.width, px(DP_TOLERANCE))
        assertEquals(px(MoonglishSize.tabIndicatorHeight), indicator.height, px(DP_TOLERANCE))
    }

    private fun iconRect(index: Int): Rect =
        composeRule.onNodeWithTag(icon(index), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun indicator(): Rect =
        composeRule
            .onNodeWithTag(MoonglishComponentTestTags.TAB_INDICATOR, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    private fun leaving(): Rect =
        composeRule
            .onNodeWithTag(MoonglishComponentTestTags.TAB_INDICATOR_LEAVING, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** Quanto do traço aparece no [pixel]: 0 é a barra, 1 é o traço inteiro (pelo canal vermelho). */
    private fun opacity(pixel: Color): Float {
        val bar = MoonglishDarkExtendedColors.mediaBackground.red
        return (pixel.red - bar) / (MoonglishDarkExtendedColors.tabIndicator.red - bar)
    }

    /** Um quadro, e espera os efeitos e as medidas assentarem, sem andar o relógio. */
    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun px(value: Float): Float = px(value.dp)

    private fun assertClose(
        want: Color,
        got: Color,
    ) {
        val distance = maxOf(abs(want.red - got.red), abs(want.green - got.green), abs(want.blue - got.blue))
        assertTrue("pixel $got, quer $want", distance <= COLOR_TOLERANCE)
    }

    private companion object {
        const val TABS = 4

        /** Quadros para cobrir os 200 ms com folga (mais os quadros até a troca começar). */
        val SLIDE_FRAMES = (MoonglishMotion.SHORT_MILLIS / 16) + 6

        /** Quadros até a barra se medir de novo depois de mudar de largura. */
        const val SETTLE_FRAMES = 3
        const val OPACITY_SUM_TOLERANCE = 0.12f
        val PARTIAL_OPACITY = 0.2f..0.8f

        /** O traço novo inteiro, com a folga da leitura do pixel. */
        const val FULL_OPACITY = 0.97f

        /** Os quadros entre a troca de aba e o começo do esmaecer, com folga. */
        const val START_SLACK_MILLIS = 4 * 16L
        const val DP_TOLERANCE = 0.5f
        const val COLOR_TOLERANCE = 0.03f

        fun icon(index: Int) = "icon_$index"
    }
}

/** A escala de animação do sistema, mudável pelo teste (1 é a normal; 0 é "Remover animações"). */
private class SystemMotionDurationScale : MotionDurationScale {
    override var scaleFactor: Float = 1f
}
