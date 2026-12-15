package com.moonglish.app.designsystem.component

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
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
 * Cartão do Moonglish (componentes-cartao-e-abas/componentes.md do hub, seção 1; ticket 02, subtarefa a): o
 * informativo liso em `surface-container` (em `surface` dentro da sheet; com contorno de 1 dp sobre o feed no
 * tema escuro), o destaque em `reward` com `on-reward`, o tocável com contorno e base de 4 dp em `card-edge` que
 * afunda como o botão principal, o esqueleto, cantos de 16 dp, leitura do TalkBack, alvo de 48 dp, foco visível,
 * "Remover animações" e fonte a 200%.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class MoonglishCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val title by lazy { context.getString(R.string.progress_intro_title) }
    private val action by lazy { context.getString(R.string.progress_streak_open) }
    private var clicks = 0

    @After
    fun tearDown() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun show(
        darkTheme: Boolean = false,
        fontScale: Float? = null,
        backdrop: @Composable () -> Color = { MaterialTheme.colorScheme.surface },
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                MoonglishTheme(darkTheme = darkTheme) {
                    Box(Modifier.background(backdrop()).padding(MoonglishSpacing.md)) { content() }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun showTappable(
        reducedMotion: Boolean? = false,
        text: String = action,
        fontScale: Float? = null,
    ) = show(fontScale = fontScale) {
        val modifier = Modifier.fillMaxWidth().testTag(CARD)
        val body: @Composable () -> Unit = { Text(text = text) }
        if (reducedMotion == null) {
            MoonglishTappableCard(onClick = { clicks++ }, modifier = modifier) { body() }
        } else {
            MoonglishTappableCard(onClick = { clicks++ }, modifier = modifier, reducedMotion = reducedMotion) { body() }
        }
    }

    // --- informativo ---------------------------------------------------------------------------

    @Test
    fun informativeCardIsPlainSurfaceContainerWithSixteenDpCornersAndNoEdge() {
        show { MoonglishCard(modifier = Modifier.fillMaxWidth().testTag(CARD)) { Text(text = title) } }

        val card = bounds(CARD)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightColorScheme.surfaceContainer, image[(card.left + px(MoonglishSpacing.sm)).toInt(), card.center.y.toInt()])
        // Sem contorno: a borda de dentro tem o mesmo fundo.
        assertClose(MoonglishLightColorScheme.surfaceContainer, image[(card.left + px(1.dp)).toInt(), card.center.y.toInt()])
        // Cantos de 16 dp: o canto não é pintado.
        assertClose(MoonglishLightColorScheme.surface, image[(card.left + px(1.dp)).toInt(), (card.top + px(1.dp)).toInt()])
        // Sem base: logo abaixo do cartão é o fundo da tela.
        assertClose(MoonglishLightColorScheme.surface, image[card.center.x.toInt(), (card.bottom + px(2.dp)).toInt()])
        // Recuo de 16 dp.
        val text = composeRule.onNode(hasText(title), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertDp(MoonglishSpacing.md, text.left - card.left)
        assertDp(MoonglishSpacing.md, text.top - card.top)
    }

    @Test
    fun informativeCardIsNotTappableNorFocusableAndTalkBackReadsItsContent() {
        show { MoonglishCard(modifier = Modifier.fillMaxWidth().testTag(CARD)) { Text(text = title) } }

        composeRule
            .onNodeWithTag(CARD)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
            .assert(hasClickAction().not())
            .assert(isFocusable().not())
        // O texto continua lido como antes; o cartão não acrescenta nada à leitura.
        composeRule.onNode(hasText(title)).assertExists()
    }

    @Test
    fun informativeCardInsideASheetIsSurface() {
        show(backdrop = { MaterialTheme.colorScheme.surfaceContainer }) {
            MoonglishCard(modifier = Modifier.fillMaxWidth().testTag(CARD), variant = MoonglishCardVariant.IN_SHEET) { Text(text = title) }
        }

        val card = bounds(CARD)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightColorScheme.surface, image[(card.left + px(MoonglishSpacing.sm)).toInt(), card.center.y.toInt()])
    }

    @Test
    fun informativeCardOverTheFeedInTheDarkThemeHasAOneDpOutline() {
        showOverMedia(darkTheme = true)

        val card = bounds(CARD)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishDarkColorScheme.outline, image[(card.left + px(HALF_DP)).toInt(), card.center.y.toInt()])
        // 1 dp: logo depois, já é o fundo do cartão.
        assertClose(MoonglishDarkColorScheme.surfaceContainer, image[(card.left + px(2.dp)).toInt(), card.center.y.toInt()])
    }

    @Test
    fun informativeCardOverTheFeedInTheLightThemeHasNoOutline() {
        showOverMedia(darkTheme = false)

        val card = bounds(CARD)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightColorScheme.surfaceContainer, image[(card.left + px(HALF_DP)).toInt(), card.center.y.toInt()])
    }

    private fun showOverMedia(darkTheme: Boolean) =
        show(darkTheme = darkTheme, backdrop = { MoonglishTheme.extendedColors.mediaBackground }) {
            MoonglishCard(
                modifier = Modifier.fillMaxWidth().testTag(CARD),
                variant = MoonglishCardVariant.OVER_MEDIA,
            ) { Text(text = title) }
        }

    // --- destaque ------------------------------------------------------------------------------

    @Test
    fun highlightCardIsRewardWithOnRewardContentAndNotTappable() {
        var contentColor = Color.Unspecified
        show {
            MoonglishCard(
                modifier = Modifier.testTag(CARD),
                variant = MoonglishCardVariant.HIGHLIGHT,
                contentPadding = PaddingValues(MoonglishSpacing.sm),
            ) {
                contentColor = LocalContentColor.current
                Text(text = context.getString(R.string.done_stat_xp))
            }
        }

        val card = bounds(CARD)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightExtendedColors.reward, image[(card.left + px(2.dp)).toInt(), card.center.y.toInt()])
        assertEquals(MoonglishLightExtendedColors.onReward, contentColor)
        // Sem base e com os cantos do cartão.
        assertClose(MoonglishLightColorScheme.surface, image[card.center.x.toInt(), (card.bottom + px(2.dp)).toInt()])
        assertClose(MoonglishLightColorScheme.surface, image[(card.left + px(1.dp)).toInt(), (card.top + px(1.dp)).toInt()])
        composeRule
            .onNodeWithTag(CARD)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
            .assert(hasClickAction().not())
            .assert(isFocusable().not())
    }

    // --- tocável: medidas, cores e leitura -----------------------------------------------------

    @Test
    fun tappableCardHasASurfaceFaceWithACardEdgeOutlineOverAFourDpBase() {
        showTappable()

        val card = bounds(CARD)
        val face = inner(MoonglishComponentTestTags.CARD_FACE)
        val edge = inner(MoonglishComponentTestTags.CARD_EDGE)
        // A face em cima; a base com a mesma largura, 4 dp abaixo, que aparece só embaixo.
        assertDp(0.dp, face.top - card.top)
        assertDp(4.dp, edge.top - face.top)
        assertDp(4.dp, edge.bottom - face.bottom)
        assertDp(card.width, face.width)
        assertDp(face.width, edge.width)
        assertDp(card.bottom, edge.bottom)

        val image = composeRule.onRoot().captureToImage().toPixelMap()
        // Contorno de 2 dp em `card-edge` por dentro da face, fundo `surface`, base em `card-edge`.
        assertClose(MoonglishLightExtendedColors.cardEdge, image[(face.left + px(1.dp)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightColorScheme.surface, image[(face.left + px(MoonglishSpacing.sm)).toInt(), face.center.y.toInt()])
        assertClose(MoonglishLightExtendedColors.cardEdge, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])
        // Cantos de 16 dp.
        assertClose(MoonglishLightColorScheme.surface, image[(face.left + px(1.dp)).toInt(), (face.top + px(1.dp)).toInt()])
        assertEquals(MoonglishLightColorScheme.outline, MoonglishLightExtendedColors.cardEdge)
        assertEquals(MoonglishDarkColorScheme.outline, MoonglishDarkExtendedColors.cardEdge)
    }

    @Test
    fun tappableCardIsOneButtonForTalkBackNamedByItsContentAndClicks() {
        showTappable()

        composeRule
            .onNodeWithTag(CARD)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasClickAction())
            .assert(hasText(action))
            .performClick()
        assertEquals(1, clicks)
        // Um item só: o texto é do cartão, não um nó à parte; base e face não são lidas nem focadas.
        composeRule.onNode(hasText(action)).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertEquals(1, composeRule.onAllNodes(isFocusable()).fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun tappableCardTargetIsAtLeastFortyEightDpEvenWithShortContent() {
        showTappable(text = "1")

        composeRule.onNodeWithTag(CARD).assertHeightIsAtLeast(48.dp)
        val face = inner(MoonglishComponentTestTags.CARD_FACE)
        assertTrue(face.height >= px(48.dp) - px(DP_TOLERANCE.dp))
        // O alvo cobre a face e a base.
        val touch = composeRule.onNodeWithTag(CARD).fetchSemanticsNode().touchBoundsInRoot
        assertDp(face.top, touch.top)
        assertDp(inner(MoonglishComponentTestTags.CARD_EDGE).bottom, touch.bottom)
    }

    @Test
    fun focusedTappableCardShowsAThreeDpOnSurfaceRingTwoDpAway() {
        show {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            MoonglishTappableCard(onClick = { clicks++ }, modifier = Modifier.fillMaxWidth().testTag(CARD), reducedMotion = false) {
                Text(text = action)
            }
        }
        val card = bounds(CARD)
        var image = composeRule.onRoot().captureToImage().toPixelMap()
        val ringX = (card.left - px(2.dp) - px(1.5f.dp)).toInt()
        assertClose(MoonglishLightColorScheme.surface, image[ringX, card.center.y.toInt()])

        composeRule.onNodeWithTag(CARD).requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(CARD).assertIsFocused()
        image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightColorScheme.onSurface, image[ringX, card.center.y.toInt()])
        // A 2 dp da face: entre o anel e a face fica o fundo.
        assertClose(MoonglishLightColorScheme.surface, image[(card.left - px(1.dp)).toInt(), card.center.y.toInt()])
    }

    // --- tocável: movimento --------------------------------------------------------------------

    @Test
    fun pressSinksTheFaceFourDpIn150MsOverTheBaseAndReleaseClicksAndRaisesItIn200Ms() {
        showTappable()
        val restTop = inner(MoonglishComponentTestTags.CARD_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(CARD).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        advance(FRAME * 2)
        val early = sunk(restTop)
        assertTrue("desceu $early dp cedo", early > 1f && early < 4f)
        advance(MoonglishMotion.XSHORT_MILLIS.toLong())
        assertEquals(4f, sunk(restTop), DP_TOLERANCE)
        // Afundada, a face cobre a base: as duas terminam juntas. Contorno e fundo não mudam.
        assertDp(inner(MoonglishComponentTestTags.CARD_EDGE).bottom, inner(MoonglishComponentTestTags.CARD_FACE).bottom)
        assertClose(MoonglishLightColorScheme.surface, facePixel())
        assertEquals(0, clicks)

        composeRule.onNodeWithTag(CARD).performTouchInput { up() }
        composeRule.mainClock.advanceTimeByFrame()
        // A ação dispara ao soltar, sem esperar a volta.
        assertEquals(1, clicks)
        assertTrue(sunk(restTop) > 0.5f)
        advance(MoonglishMotion.SHORT_MILLIS.toLong() + FRAME * 2)
        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
    }

    @Test
    fun aQuickTapStillShowsTheWholeDescentBeforeTheFaceComesBack() {
        showTappable()
        val restTop = inner(MoonglishComponentTestTags.CARD_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(CARD).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(CARD).performTouchInput { up() }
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
    fun slidingTheFingerOffTheCardRaisesTheFaceWithoutClicking() {
        showTappable()
        val restTop = inner(MoonglishComponentTestTags.CARD_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(CARD).performTouchInput {
            down(center)
            moveTo(center.copy(y = bottom + height * 2))
        }
        advance(MoonglishMotion.XSHORT_MILLIS + MoonglishMotion.SHORT_MILLIS + FRAME * 4)
        composeRule.onNodeWithTag(CARD).performTouchInput { up() }
        advance(FRAME * 2)

        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
        assertEquals(0, clicks)
    }

    @Test
    fun withReducedMotionTheFaceStaysAndTurnsSurfaceContainerWhilePressed() {
        showTappable(reducedMotion = true)
        val restTop = inner(MoonglishComponentTestTags.CARD_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(CARD).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)
        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
        assertClose(MoonglishLightColorScheme.surfaceContainer, facePixel())
        // A base continua à vista.
        val face = inner(MoonglishComponentTestTags.CARD_FACE)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightExtendedColors.cardEdge, image[face.center.x.toInt(), (face.bottom + px(2.dp)).toInt()])

        composeRule.onNodeWithTag(CARD).performTouchInput { up() }
        advance(FRAME * 2)
        assertEquals(1, clicks)
        assertClose(MoonglishLightColorScheme.surface, facePixel())
        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
    }

    @Test
    fun removeAnimationsInTheSystemIsReadByDefaultAndKeepsTheFaceStill() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        showTappable(reducedMotion = null)
        val restTop = inner(MoonglishComponentTestTags.CARD_FACE).top
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(CARD).performTouchInput { down(center) }
        advance(MoonglishMotion.XSHORT_MILLIS + FRAME * 2)

        assertEquals(0f, sunk(restTop), DP_TOLERANCE)
        assertClose(MoonglishLightColorScheme.surfaceContainer, facePixel())
        composeRule.onNodeWithTag(CARD).performTouchInput { up() }
    }

    // --- fonte a 200% e esqueleto --------------------------------------------------------------

    @Test
    fun withTwiceTheFontTheCardsGrowWithTheTextWithoutCuttingAndTheBaseStaysFourDp() {
        val long = context.getString(R.string.progress_intro_body)
        show(fontScale = 2f) {
            // A tela rola: os dois cartões com o texto longo a 200% passam da altura da janela.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MoonglishCard(modifier = Modifier.fillMaxWidth().testTag(CARD)) { Text(text = long) }
                MoonglishTappableCard(onClick = {}, modifier = Modifier.fillMaxWidth().testTag(TAPPABLE)) { Text(text = long) }
            }
        }

        composeRule.onAllNodes(hasText(long), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            assertTrue(layouts.single().lineCount > 2)
            assertTrue(!layouts.single().hasVisualOverflow)
        }
        // O cartão cresce: o texto cabe inteiro dentro dele, com o recuo embaixo.
        val card = bounds(CARD)
        val info = composeRule.onAllNodes(hasText(long), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
        assertTrue(card.height > px(MoonglishSize.touchMin * 2))
        assertTrue(info.bottom <= card.bottom - px(MoonglishSpacing.md) + px(DP_TOLERANCE.dp))

        composeRule.onNodeWithTag(TAPPABLE).performScrollTo()
        val face = inner(MoonglishComponentTestTags.CARD_FACE)
        val edge = inner(MoonglishComponentTestTags.CARD_EDGE)
        val tappableText = composeRule.onAllNodes(hasText(long), useUnmergedTree = true)[1].fetchSemanticsNode().boundsInRoot
        assertTrue(tappableText.bottom <= face.bottom - px(MoonglishSpacing.md) + px(DP_TOLERANCE.dp))
        assertDp(4.dp, edge.bottom - face.bottom)
    }

    @Test
    fun skeletonKeepsTheShapeInSkeletonColorWithoutTextOrTouchAndReservesTheBaseOfTheTappable() {
        show {
            Column {
                MoonglishCardSkeleton(modifier = Modifier.fillMaxWidth().testTag(CARD), tappable = true) { Text(text = action) }
                MoonglishTappableCard(onClick = {}, modifier = Modifier.fillMaxWidth().testTag(TAPPABLE), reducedMotion = false) {
                    Text(text = action)
                }
            }
        }

        val skeleton = bounds(CARD)
        val real = bounds(TAPPABLE)
        // Mesmo tamanho do tocável real, base incluída: a tela não pula quando os números chegam.
        assertDp(real.height, skeleton.height)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        assertClose(MoonglishLightExtendedColors.skeleton, image[(skeleton.left + px(1.dp)).toInt(), skeleton.center.y.toInt()])
        // Os 4 dp de baixo ficam vazios (fundo da tela), sem base.
        assertClose(MoonglishLightColorScheme.surface, image[skeleton.center.x.toInt(), (skeleton.bottom - px(2.dp)).toInt()])
        composeRule
            .onNodeWithTag(CARD)
            .assert(hasClickAction().not())
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        assertEquals(1, composeRule.onAllNodes(hasText(action)).fetchSemanticsNodes().size)
    }

    // --- ajudantes -----------------------------------------------------------------------------

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun inner(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Quanto a face desceu, em dp, desde [restTop]. */
    private fun sunk(restTop: Float): Float = (inner(MoonglishComponentTestTags.CARD_FACE).top - restTop) / composeRule.density.density

    private fun facePixel(): Color {
        val face = inner(MoonglishComponentTestTags.CARD_FACE)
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
        const val CARD = "card"
        const val TAPPABLE = "tappable"
        const val FRAME = 16L
        const val DP_TOLERANCE = 0.5f
        const val COLOR_TOLERANCE = 0.03f
        val HALF_DP = 0.5f.dp
    }
}
