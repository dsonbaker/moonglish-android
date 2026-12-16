package com.moonglish.app.navigation

import android.content.Context
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.component.MoonglishComponentTestTags
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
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
import kotlin.math.roundToInt

/**
 * A barra de abas com o traço (componentes-cartao-e-abas/componentes.md, seção 2), no app inteiro: o traço de
 * 20 x 3 dp em `tab-indicator` 4 dp abaixo do ícone cheio da aba atual, que desliza em 200 ms com a curva de
 * entrada (e só esmaece com "Remover animações"); o círculo de toque de 40 dp em `tab-pressed` sem a onda do
 * Material; o anel de foco em `on-media` por dentro da aba; o mesmo no trilho. A leitura, as tags e os alvos de
 * 48 dp continuam (TabBarTest cobre o resto da barra). Desenho real (gráficos nativos) para ler os pixels.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class TabBarIndicatorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Largura expandida simulada: NavigationRail. */
    private var expandedWidth by mutableStateOf(false)

    /** Navegação por teclado, para o foco ficar visível. */
    private var keyboard = false

    /** View do Compose, para procurar a view da onda do Material, que o Android desenha fora do Compose. */
    private lateinit var composeView: View

    @After
    fun tearDown() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun setApp() {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            if (keyboard) LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            composeView = LocalView.current
            val density = LocalDensity.current
            val windowInfo = LocalWindowInfo.current
            val expandedInfo =
                object : WindowInfo by windowInfo {
                    override val containerSize: IntSize
                        get() =
                            with(density) {
                                IntSize(EXPANDED_SIZE.width.roundToPx(), EXPANDED_SIZE.height.roundToPx())
                            }
                }
            CompositionLocalProvider(LocalWindowInfo provides if (expandedWidth) expandedInfo else windowInfo) {
                MoonglishTheme {
                    MoonglishApp(
                        privacyPolicyUrl = "https://example.com/privacidade",
                        linkOpener = LinkOpener { LinkOpenResult.CUSTOM_TAB },
                        todayViewModel = todayViewModel,
                        consentViewModel = consentViewModel,
                        lessonViewModel = lessonViewModel,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    // --- traço ---------------------------------------------------------------------------------

    @Test
    fun currentTabHasTheFilledIconAndTheIndicatorFourDpBelowIt() {
        setApp()

        tab(TopLevelDestination.TODAY).assertIsSelected()
        assertIndicatorUnder(TopLevelDestination.TODAY)
        val indicator = indicator()
        assertDp(MoonglishSize.tabIndicatorWidth, indicator.width)
        assertDp(MoonglishSize.tabIndicatorHeight, indicator.height)
        // Na barra: de 40 a 43 dp a partir do topo da aba.
        assertDp(40.dp, indicator.top - bounds(tab(TopLevelDestination.TODAY)).top)

        // Em tab-indicator, e só sob a aba atual: nenhuma marca embaixo das outras.
        val pixels = capture()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels.at(indicator.center.x, indicator.center.y))
        TopLevelDestination.entries.drop(1).forEach { other ->
            val x = iconRect(other).center.x
            assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(x, indicator.center.y))
        }

        // Em outra aba, o traço está sob ela, também na barra do tema do sistema.
        select(TopLevelDestination.PROGRESS)
        tab(TopLevelDestination.PROGRESS).assertIsSelected()
        tab(TopLevelDestination.TODAY).assertIsNotSelected()
        assertIndicatorUnder(TopLevelDestination.PROGRESS)
        val after = capture()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, after.at(indicator().center.x, indicator().center.y))
        assertClose(
            MoonglishDarkExtendedColors.mediaBackground,
            after.at(iconRect(TopLevelDestination.TODAY).center.x, indicator().center.y),
        )
    }

    @Test
    fun switchingTabsSlidesTheIndicatorIn200MsWithTheEnterCurveWithoutStretching() {
        setApp()
        val from = iconRect(TopLevelDestination.TODAY).center.x
        val to = iconRect(TopLevelDestination.PROGRESS).center.x
        composeRule.mainClock.autoAdvance = false

        tab(TopLevelDestination.PROGRESS).performSemanticsAction(SemanticsActions.OnClick)
        val samples = mutableListOf<Float>()
        repeat(SLIDE_FRAMES) {
            frame()
            val now = indicator()
            // Sem esticar: 20 x 3 dp o tempo todo.
            assertDp(MoonglishSize.tabIndicatorWidth, now.width)
            assertDp(MoonglishSize.tabIndicatorHeight, now.height)
            // O ícone troca na hora: quando o traço está a caminho, a aba nova já é a selecionada.
            if (now.center.x > from + 1f && now.center.x < to - 1f) tab(TopLevelDestination.PROGRESS).assertIsSelected()
            samples += now.center.x
        }
        // Desliza sempre para o mesmo lado e passa pelo meio, sem pular.
        samples.zipWithNext().forEach { (a, b) -> assertTrue("recuou de $a para $b", b >= a - 1f) }
        assertTrue("passou entre as abas: $samples", samples.any { it > from + (to - from) * 0.3f && it < to - (to - from) * 0.3f })
        // Quadro em que o deslize começa (o último ainda parado) e quadro em que chega: 200 ms.
        val start = samples.indexOfLast { abs(it - from) < 1f }
        val arrival = samples.indexOfFirst { abs(it - to) < px(DP_TOLERANCE) }
        assertTrue("começou: $samples", start >= 0 && arrival > start)
        val millis = (arrival - start) * FRAME
        assertTrue(
            "chegou em $millis ms: $samples",
            millis in (MoonglishMotion.SHORT_MILLIS - FRAME)..(MoonglishMotion.SHORT_MILLIS + FRAME),
        )
        // Curva de entrada: começa rápido; na metade do tempo já passou bem da metade do caminho.
        val half = samples[start + (MoonglishMotion.SHORT_MILLIS / 2 / FRAME).toInt()]
        val halfProgress = (half - from) / (to - from)
        assertTrue("na metade do tempo: $halfProgress", halfProgress > ENTER_HALF_TIME_MIN_PROGRESS && halfProgress < 1f)
        assertEquals(to, samples.last(), px(DP_TOLERANCE))
        // Um traço só: nada ficou sob a aba antiga.
        assertClose(MoonglishDarkExtendedColors.mediaBackground, capture().at(from, indicator().center.y))
    }

    @Test
    fun aNewSwitchBeforeTheEndTurnsFromWhereTheIndicatorIs() {
        setApp()
        composeRule.mainClock.autoAdvance = false

        val today = iconRect(TopLevelDestination.TODAY).center.x
        val friends = iconRect(TopLevelDestination.FRIENDS).center.x
        val account = iconRect(TopLevelDestination.ACCOUNT).center.x
        tab(TopLevelDestination.ACCOUNT).performSemanticsAction(SemanticsActions.OnClick)
        repeat(MID_SLIDE_FRAMES) { frame() }
        val midway = indicator().center.x
        assertTrue("no meio: $midway", midway > friends && midway < account - 1f)

        tab(TopLevelDestination.FRIENDS).performSemanticsAction(SemanticsActions.OnClick)
        val samples = mutableListOf(midway)
        repeat(SLIDE_FRAMES + 2) {
            frame()
            samples += indicator().center.x
        }
        // Sem pular: de quadro em quadro, passos curtos; nunca volta a Hoje nem passa de Amigos.
        samples.zipWithNext().forEach { (a, b) ->
            assertTrue("pulou de $a para $b: $samples", abs(b - a) < (account - today) * MAX_STEP_PER_FRAME)
        }
        assertTrue("passou de Amigos: $samples", samples.all { it >= friends - px(DP_TOLERANCE) })
        assertIndicatorUnder(TopLevelDestination.FRIENDS)
    }

    @Test
    fun tappingTheCurrentTabKeepsTheIndicatorStill() {
        setApp()
        select(TopLevelDestination.PROGRESS)
        val before = indicator()
        composeRule.mainClock.autoAdvance = false

        tab(TopLevelDestination.PROGRESS).performSemanticsAction(SemanticsActions.OnClick)
        repeat(SLIDE_FRAMES) {
            frame()
            assertEquals(before.center.x, indicator().center.x, px(DP_TOLERANCE))
        }
        tab(TopLevelDestination.PROGRESS).assertIsSelected()
    }

    @Test
    fun withRemoveAnimationsTheIndicatorFadesWithoutSliding() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        setApp()
        val from = iconRect(TopLevelDestination.TODAY).center.x
        val to = iconRect(TopLevelDestination.ACCOUNT).center.x
        composeRule.mainClock.autoAdvance = false

        val y = indicator().center.y
        tab(TopLevelDestination.ACCOUNT).performSemanticsAction(SemanticsActions.OnClick)
        var sawBoth = false
        repeat(SLIDE_FRAMES + SETTLE_FRAMES) {
            frame()
            // Os dois traços ficam sob a aba antiga ou sob a nova. Nunca no meio do caminho.
            listOf(indicator(), leavingIndicator()).forEach { indicator ->
                val x = indicator.center.x
                assertTrue("traço em $x", abs(x - from) < px(DP_TOLERANCE) || abs(x - to) < px(DP_TOLERANCE))
            }
            // Um esmaece enquanto o outro aparece, sem quadro vazio nem dois traços inteiros.
            val pixels = capture()
            val old = indicatorOpacity(pixels.at(from, y))
            val new = indicatorOpacity(pixels.at(to, y))
            assertEquals("antigo $old + novo $new", 1f, old + new, OPACITY_SUM_TOLERANCE)
            if (old in PARTIAL_OPACITY && new in PARTIAL_OPACITY) sawBoth = true
        }
        assertTrue("os dois traços pela metade em algum quadro", sawBoth)
        tab(TopLevelDestination.ACCOUNT).assertIsSelected()
        assertEquals(to, indicator().center.x, px(DP_TOLERANCE))
        val pixels = capture()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels.at(to, indicator().center.y))
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(from, indicator().center.y))
    }

    // --- toque e foco --------------------------------------------------------------------------

    @Test
    fun pressShowsAFortyDpCircleInTabPressedBehindTheIconWithoutTheMaterialRipple() {
        setApp()
        val pressed = MoonglishDarkExtendedColors.tabPressed.compositeOver(MoonglishDarkExtendedColors.mediaBackground)
        val icon = iconRect(TopLevelDestination.FRIENDS)
        val radius = px(MoonglishSize.tabPress) / 2
        composeRule.mainClock.autoAdvance = false

        tab(TopLevelDestination.FRIENDS).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(RIPPLE_SETTLE_MILLIS)
        // A onda do Material é desenhada numa view à parte (RippleContainer/RippleHostView): ela nem existe.
        assertEquals(emptyList<String>(), rippleViews())
        var pixels = capture()
        // Dentro do círculo, acima e dos lados do ícone: tab-pressed sobre a barra, sem a camada da onda por cima.
        assertClose(pressed, pixels.at(icon.center.x, icon.center.y - radius + px(2.dp)))
        assertClose(pressed, pixels.at(icon.center.x - radius + px(2.dp), icon.center.y))
        assertClose(pressed, pixels.at(icon.center.x + radius - px(2.dp), icon.center.y))
        // Fora dos 40 dp, ainda dentro da aba (onde a pílula e a onda do Material apareceriam): a barra.
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(icon.center.x - radius - px(3.dp), icon.center.y))
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(icon.center.x + radius + px(3.dp), icon.center.y))
        val tabBounds = bounds(tab(TopLevelDestination.FRIENDS))
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(tabBounds.left + px(4.dp), tabBounds.top + px(4.dp)))

        // Ao soltar, o círculo some na hora e a aba abre.
        tab(TopLevelDestination.FRIENDS).performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(FRAME * 2)
        pixels = capture()
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(icon.center.x, icon.center.y - radius + px(2.dp)))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        tab(TopLevelDestination.FRIENDS).assertIsSelected()
    }

    @Test
    fun pressingTheCurrentTabKeepsTheIndicatorInFrontOfTheCircle() {
        setApp()
        select(TopLevelDestination.PROGRESS)
        val indicator = indicator()
        composeRule.mainClock.autoAdvance = false

        tab(TopLevelDestination.PROGRESS).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(RIPPLE_SETTLE_MILLIS)
        val pixels = capture()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels.at(indicator.center.x, indicator.center.y))
        tab(TopLevelDestination.PROGRESS).performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun focusedTabShowsAThreeDpOnMediaRingInsideTheTabAwayFromTheIndicator() {
        keyboard = true
        setApp()
        val tab = bounds(tab(TopLevelDestination.TODAY))
        val ringLeft = tab.left + px(MoonglishSize.focusRing) / 2
        val ringBottom = tab.bottom - px(MoonglishSize.focusRing) / 2
        assertClose(MoonglishDarkExtendedColors.mediaBackground, capture().at(ringLeft, tab.center.y))

        tab(TopLevelDestination.TODAY).requestFocus()
        composeRule.waitForIdle()
        tab(TopLevelDestination.TODAY).assertIsFocused()
        val pixels = capture()
        // Anel de 3 dp por dentro da aba, à esquerda e embaixo.
        assertClose(MoonglishDarkExtendedColors.onMedia, pixels.at(ringLeft, tab.center.y))
        assertClose(MoonglishDarkExtendedColors.onMedia, pixels.at(tab.center.x, ringBottom))
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(tab.left + px(MoonglishSize.focusRing) + px(2.dp), tab.center.y))
        // O traço continua; entre ele e o anel fica a barra (2 dp, sem encostar). Sem círculo de toque.
        val indicator = indicator()
        assertClose(MoonglishDarkExtendedColors.tabIndicator, pixels.at(indicator.center.x, indicator.center.y))
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(indicator.center.x, indicator.bottom + px(1.dp)))
        val icon = iconRect(TopLevelDestination.TODAY)
        assertClose(MoonglishDarkExtendedColors.mediaBackground, pixels.at(icon.center.x, icon.top - px(4.dp)))
    }

    // --- leitura, tags e alvos -----------------------------------------------------------------

    @Test
    fun tabsKeepTagsRoleSelectionNameAndFortyEightDpTargetsAndTheIndicatorIsNotRead() {
        setApp()

        TopLevelDestination.entries.forEach { destination ->
            tab(destination)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assert(hasContentDescription(context.getString(destination.labelRes)))
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            val bounds = bounds(tab(destination))
            assertTrue(bounds.width >= px(MoonglishSize.touchMin) - 1f)
            assertEquals(px(MoonglishSize.touchMin), bounds.height, px(DP_TOLERANCE))
        }
        // O traço é decorativo: sem nome, sem foco, sem clique, fora das abas.
        composeRule
            .onNodeWithTag(MoonglishComponentTestTags.TAB_INDICATOR, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(isFocusable().not())
            .assert(
                hasAnyAncestor(
                    TopLevelDestination.entries.map { hasTestTag(it.testTag) }.reduce { a, b -> a or b },
                ).not(),
            )
        // Nenhum selo, contador ou ponto: as abas não têm texto nem valor.
        TopLevelDestination.entries.forEach { destination ->
            tab(destination)
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        }
    }

    // --- trilho --------------------------------------------------------------------------------

    @Test
    fun railUsesTheSameIndicatorAndItSlidesVertically() {
        expandedWidth = true
        setApp()

        assertIndicatorUnder(TopLevelDestination.TODAY)
        assertClose(MoonglishDarkExtendedColors.tabIndicator, capture().at(indicator().center.x, indicator().center.y))
        val from = indicator()
        val toIcon = iconRect(TopLevelDestination.PROGRESS)
        composeRule.mainClock.autoAdvance = false

        tab(TopLevelDestination.PROGRESS).performSemanticsAction(SemanticsActions.OnClick)
        repeat(MID_SLIDE_FRAMES) { frame() }
        val midway = indicator()
        assertEquals(from.center.x, midway.center.x, px(DP_TOLERANCE))
        assertTrue("no meio do caminho: ${midway.top}", midway.top > from.top + 1f && midway.top < toIcon.bottom)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.SHORT_MILLIS + FRAME * 2)
        assertIndicatorUnder(TopLevelDestination.PROGRESS)
    }

    // --- apoio ---------------------------------------------------------------------------------

    private fun tab(destination: TopLevelDestination) = composeRule.onNodeWithTag(destination.testTag)

    private fun select(destination: TopLevelDestination) {
        tab(destination).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun iconRect(destination: TopLevelDestination): Rect =
        composeRule
            .onNode(
                hasContentDescription(context.getString(destination.labelRes)) and hasAnyAncestor(hasTestTag(destination.testTag)),
                useUnmergedTree = true,
            ).fetchSemanticsNode()
            .boundsInRoot

    private fun indicator(): Rect =
        composeRule
            .onNodeWithTag(MoonglishComponentTestTags.TAB_INDICATOR, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** O traço centrado no ícone de [destination], 4 dp (`space.xs`) abaixo dele. */
    private fun assertIndicatorUnder(destination: TopLevelDestination) {
        val icon = iconRect(destination)
        val indicator = indicator()
        assertEquals(icon.center.x, indicator.center.x, px(DP_TOLERANCE))
        assertEquals(icon.bottom + px(MoonglishSpacing.xs), indicator.top, px(DP_TOLERANCE))
        assertFalse(indicator.isEmpty)
    }

    /**
     * Um quadro, e espera a composição assentar (efeitos e medidas), sem andar o relógio: sem isso, os efeitos
     * lançados no quadro só rodam na próxima leitura da árvore.
     */
    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun leavingIndicator(): Rect =
        composeRule
            .onNodeWithTag(MoonglishComponentTestTags.TAB_INDICATOR_LEAVING, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** Quanto do traço aparece no [pixel]: 0 é a barra, 1 é o traço inteiro (pelo canal vermelho). */
    private fun indicatorOpacity(pixel: Color): Float {
        val bar = MoonglishDarkExtendedColors.mediaBackground.red
        return (pixel.red - bar) / (MoonglishDarkExtendedColors.tabIndicator.red - bar)
    }

    /** Views da onda do Material penduradas na janela (o Compose as cria no primeiro toque com onda). */
    private fun rippleViews(): List<String> {
        val found = mutableListOf<String>()

        fun visit(view: View) {
            if (view.javaClass.name.contains("Ripple")) found += view.javaClass.name
            if (view is ViewGroup) (0 until view.childCount).forEach { visit(view.getChildAt(it)) }
        }
        visit(composeView.rootView)
        return found
    }

    private fun capture(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private fun PixelMap.at(
        x: Float,
        y: Float,
    ): Color = this[x.roundToInt(), y.roundToInt()]

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun px(value: Float): Float = px(value.dp)

    private fun assertDp(
        want: Dp,
        gotPx: Float,
    ) = assertEquals(px(want), gotPx, px(DP_TOLERANCE))

    private fun assertClose(
        want: Color,
        got: Color,
    ) {
        val distance = maxOf(abs(want.red - got.red), abs(want.green - got.green), abs(want.blue - got.blue))
        assertTrue("pixel $got, quer $want", distance <= COLOR_TOLERANCE)
    }

    private companion object {
        val EXPANDED_SIZE = DpSize(1280.dp, 800.dp)
        const val FRAME = 16L

        /** Quadros para cobrir o deslize de 200 ms com folga. */
        const val SLIDE_FRAMES = 16

        /** Uns 80 ms de deslize (mais os quadros até ele começar): o traço no meio do caminho. */
        const val MID_SLIDE_FRAMES = 7

        /** Na curva de entrada, metade do tempo já leva bem mais que metade do caminho (linear daria 0,5). */
        const val ENTER_HALF_TIME_MIN_PROGRESS = 0.7f

        /** Passo máximo por quadro, em fração da barra de Hoje a Conta: um pulo passaria disso. */
        const val MAX_STEP_PER_FRAME = 0.3f

        /** Quadros a mais até o esmaecimento terminar e a composição assentar. */
        const val SETTLE_FRAMES = 4
        const val OPACITY_SUM_TOLERANCE = 0.12f
        val PARTIAL_OPACITY = 0.2f..0.8f

        /** Tempo para a onda do Material, se existisse, já estar à vista. */
        const val RIPPLE_SETTLE_MILLIS = 120L
        const val DP_TOLERANCE = 0.5f
        const val COLOR_TOLERANCE = 0.03f
    }
}
