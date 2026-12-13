package com.moonglish.app.designsystem.component

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Barra de progresso grossa da identidade nova (componentes.md do hub, seção 3; ticket 04 da identidade-nova,
 * 04b2): 16 dp, trilho `surface-container` com contorno `outline`, preenchimento `brand` de pelo menos 16 dp, brilho
 * `on-brand` a 40% a partir de 32 dp; cresce em 350 ms e o reflexo passa uma vez; desce sem animação; com "Remover
 * animações", nada cresce nem passa: o valor novo aparece por esmaecimento. Lida com o valor da tela, sem porcentagem.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class MoonglishProgressBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var progress by mutableFloatStateOf(0.25f)
    private val brand = MoonglishLightExtendedColors.brand
    private val track = MoonglishLightColorScheme.surfaceContainer
    private val shine = MoonglishLightExtendedColors.onBrand.copy(alpha = 0.4f).compositeOver(brand)

    @After
    fun tearDown() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** A barra com 300 dp de largura; [reducedMotion] nulo lê a configuração do sistema. */
    private fun show(
        reducedMotion: Boolean? = false,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MoonglishTheme(darkTheme = false) {
                    Box(Modifier.padding(MoonglishSpacing.md).width(WIDTH)) {
                        val description = context.getString(R.string.placement_progress, 3, 8)
                        val modifier = Modifier.testTag(BAR)
                        if (reducedMotion == null) {
                            MoonglishProgressBar(progress = progress, stateDescription = description, modifier = modifier)
                        } else {
                            MoonglishProgressBar(
                                progress = progress,
                                stateDescription = description,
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

    // --- medidas, cores e acessibilidade -------------------------------------------------------

    @Test
    fun barIs16DpWithBrandFillOverTheTrackAndAShineStripe() {
        progress = 0.5f
        show()

        composeRule.onNodeWithTag(BAR).assertHeightIsEqualTo(16.dp)
        val image = image()
        assertEquals(px(WIDTH * 0.5f), fillEnd(image), px(1.dp))
        // Trilho depois do preenchimento; contorno de 1 dp em `outline` na borda de cima.
        assertClose(track, image[px(WIDTH * 0.75f).toInt(), px(8.dp).toInt()])
        assertClose(MoonglishLightColorScheme.outline, image[px(WIDTH * 0.75f).toInt(), 0])
        // Brilho: faixa de 4 dp, a 4 dp do topo e 8 dp das pontas do preenchimento.
        assertClose(shine, image[px(40.dp).toInt(), px(6.dp).toInt()])
        assertClose(brand, image[px(40.dp).toInt(), px(12.dp).toInt()])
        assertClose(brand, image[px(4.dp).toInt(), px(6.dp).toInt()])
        assertClose(brand, image[(px(WIDTH * 0.5f) - px(4.dp)).toInt(), px(6.dp).toInt()])
    }

    @Test
    fun zeroShowsOnlyTheTrackAndASmallValueKeepsA16DpPillWithoutShine() {
        progress = 0f
        show()
        assertTrue(fillEnd(image()) < 0f)

        progress = 0.01f
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(GROW_AND_GLINT_MILLIS)
        val image = image()
        assertEquals(px(16.dp), fillEnd(image), px(1.dp))
        // Abaixo de 32 dp, sem o brilho.
        assertClose(brand, image[px(8.dp).toInt(), px(6.dp).toInt()])
    }

    @Test
    fun barIsReadWithTheScreenValueNotAPercentageAndIsNotATouchTarget() {
        progress = 0.375f
        show()

        composeRule
            .onNodeWithTag(BAR)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.375f, 0f..1f)))
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.placement_progress, 3, 8)),
            ).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    fun inRightToLeftTheFillStartsOnTheRight() {
        progress = 0.25f
        show(layoutDirection = LayoutDirection.Rtl)

        val image = image()
        assertClose(brand, image[image.width - px(4.dp).toInt(), px(12.dp).toInt()])
        assertClose(track, image[px(8.dp).toInt(), px(8.dp).toInt()])
    }

    // --- movimento -----------------------------------------------------------------------------

    @Test
    fun aRiseGrowsTheFillIn350MsAndThenOneGlintPassesOnce() {
        progress = 0.25f
        show()
        composeRule.mainClock.autoAdvance = false

        change(0.75f)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.MEDIUM_MILLIS / 3L)
        val growing = fillEnd(image())
        // Curva de entrada: a esta altura já passou da metade do caminho, sem chegar ao fim.
        assertTrue("preenchimento em $growing", growing > px(WIDTH * 0.5f) && growing < px(WIDTH * 0.75f) - px(2.dp))
        assertFalse("sem reflexo enquanto cresce", hasGlint(image()))

        composeRule.mainClock.advanceTimeBy(MoonglishMotion.MEDIUM_MILLIS.toLong())
        // O reflexo passa sobre o preenchimento já cheio até o valor novo.
        var glintFrames = 0
        repeat((MoonglishMotion.MEDIUM_MILLIS / FRAME).toInt() + 4) {
            val frame = image()
            assertEquals(px(WIDTH * 0.75f), fillEnd(frame), px(1.dp))
            if (hasGlint(frame)) glintFrames++
            composeRule.mainClock.advanceTimeByFrame()
        }
        assertTrue("o reflexo apareceu em $glintFrames quadros", glintFrames > 3)
        // Uma vez só: depois de passar, nada repete.
        repeat(3) {
            composeRule.mainClock.advanceTimeBy(MoonglishMotion.MEDIUM_MILLIS.toLong())
            assertFalse(hasGlint(image()))
        }
    }

    @Test
    fun aDropShowsTheNewValueRightAwayWithoutGlint() {
        progress = 0.75f
        show()
        composeRule.mainClock.autoAdvance = false

        change(0.25f)
        composeRule.mainClock.advanceTimeByFrame()
        val image = image()
        assertEquals(px(WIDTH * 0.25f), fillEnd(image), px(1.dp))
        assertFalse(hasGlint(image))
    }

    @Test
    fun withReducedMotionTheNewFillFadesInWithoutGrowingOrGlint() {
        show(reducedMotion = true)
        assertFadeWithoutMotion()
    }

    @Test
    fun removeAnimationsInTheSystemIsReadByDefault() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show(reducedMotion = null)
        assertFadeWithoutMotion()
    }

    private fun assertFadeWithoutMotion() {
        progress = 0.25f
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        change(0.75f)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.SHORT_MILLIS / 2L)
        // No meio do esmaecimento, a parte nova inteira está a meio caminho entre o trilho e o `brand`: não cresce.
        val middle = image()
        val y = px(12.dp).toInt()
        val newPart = listOf(0.3f, 0.5f, 0.7f).map { middle[px(WIDTH * it).toInt(), y] }
        newPart.forEach { pixel ->
            assertTrue(
                "pixel $pixel entre trilho e brand",
                distance(pixel, brand) > COLOR_TOLERANCE && distance(pixel, track) > COLOR_TOLERANCE,
            )
            assertTrue(distance(pixel, newPart.first()) <= COLOR_TOLERANCE)
        }
        assertClose(brand, middle[px(WIDTH * 0.1f).toInt(), y])

        repeat((MoonglishMotion.SHORT_MILLIS * 3 / FRAME).toInt()) {
            composeRule.mainClock.advanceTimeByFrame()
            assertFalse(hasGlint(image()))
        }
        assertEquals(px(WIDTH * 0.75f), fillEnd(image()), px(1.dp))
    }

    // --- ajudantes -----------------------------------------------------------------------------

    /** Troca o valor com o relógio parado e anda um quadro, para a barra receber o valor novo. */
    private fun change(value: Float) {
        progress = value
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun image(): PixelMap = composeRule.onNodeWithTag(BAR).captureToImage().toPixelMap()

    /**
     * Onde termina o preenchimento na linha de 10 dp (abaixo do brilho, onde a ponta redonda quase não corta), com ou sem o reflexo por cima: o `brand`
     * e o reflexo são vermelhos fortes; o trilho é quase branco. -1 sem preenchimento.
     */
    private fun fillEnd(image: PixelMap): Float {
        val y = px(10.dp).toInt()
        val last = (0 until image.width).lastOrNull { image[it, y].let { pixel -> pixel.red > 0.8f && pixel.green < 0.5f } }
        return last?.plus(1)?.toFloat() ?: -1f
    }

    /** O reflexo clareia o `brand` na linha de 10 dp, onde o brilho não passa. */
    private fun hasGlint(image: PixelMap): Boolean {
        val y = px(10.dp).toInt()
        val glint = MoonglishLightExtendedColors.onBrand.copy(alpha = 0.3f).compositeOver(brand)
        return (0 until image.width).any { distance(image[it, y], glint) <= COLOR_TOLERANCE }
    }

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun distance(
        a: Color,
        b: Color,
    ): Float = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

    private fun assertClose(
        want: Color,
        got: Color,
    ) = assertTrue("pixel $got, quer $want", distance(want, got) <= COLOR_TOLERANCE)

    private companion object {
        const val BAR = "bar"
        val WIDTH = 300.dp
        const val FRAME = 16L
        const val COLOR_TOLERANCE = 0.03f
        const val GROW_AND_GLINT_MILLIS = MoonglishMotion.MEDIUM_MILLIS * 2L + 100L
    }
}
