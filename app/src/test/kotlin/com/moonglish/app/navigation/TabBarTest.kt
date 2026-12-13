package com.moonglish.app.navigation

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishSize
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
 * Barra de abas só com ícones no Android (estados.md 2.5, seção 9, "Barra de abas (P35)"): sem nome
 * visível, nome no leitor de tela e na dica do toque longo, aba selecionada pelo ícone preenchido
 * em `brand` (`primary` até a DD-0003) sem pílula, barra de 48 dp acima do inset de navegação
 * (P35f) com alvos de pelo menos 48 x 48 dp; e, desde a versão 2.7, a barra sempre na cor de Hoje
 * (P37a). Desenho real
 * (gráficos nativos) para conferir as cores nos pixels.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class TabBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Largura expandida simulada (P35a: o `NavigationRail` também fica só com ícones). */
    private var expandedWidth by mutableStateOf(false)

    /** Inset de navegação do sistema embaixo da barra, em px, lido na própria composição. */
    private var navigationInsetBottomPx = 0

    /** View do Compose, para simular o inset da navegação por 3 botões. */
    private lateinit var composeView: View

    /** Tema do sistema simulado (P37a: a barra fica igual nos dois). */
    private var systemDark by mutableStateOf(false)

    /** Janela da atividade, para ler a aparência dos ícones das barras do sistema. */
    private var window: Window? = null

    private fun setApp() {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            val density = LocalDensity.current
            navigationInsetBottomPx = WindowInsets.navigationBars.getBottom(density)
            composeView = LocalView.current
            window = LocalActivity.current?.window
            val baseConfiguration = LocalConfiguration.current
            val configuration =
                Configuration(baseConfiguration).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        if (systemDark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
            val windowInfo = LocalWindowInfo.current
            val expandedInfo =
                object : WindowInfo by windowInfo {
                    override val containerSize: IntSize
                        get() =
                            with(density) {
                                IntSize(EXPANDED_SIZE.width.roundToPx(), EXPANDED_SIZE.height.roundToPx())
                            }
                }
            CompositionLocalProvider(
                LocalWindowInfo provides if (expandedWidth) expandedInfo else windowInfo,
                LocalConfiguration provides configuration,
            ) {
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
    }

    private fun name(destination: TopLevelDestination) = context.getString(destination.labelRes)

    private fun tab(destination: TopLevelDestination) = composeRule.onNodeWithTag(destination.testTag)

    /** O ícone dentro da aba, achado pela descrição (o nome da aba). */
    private fun icon(destination: TopLevelDestination) =
        composeRule.onNode(
            hasContentDescription(name(destination)) and hasAnyAncestor(hasTestTag(destination.testTag)),
            useUnmergedTree = true,
        )

    /** Troca de aba pela ação de clique, sem toque: nenhuma ondulação fica no desenho. */
    private fun select(destination: TopLevelDestination) {
        tab(destination).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun tabsShowOnlyIconsWithNameForScreenReaderAndTooltip() {
        setApp()

        TopLevelDestination.entries.forEach { destination ->
            tab(destination)
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                // P35b: o leitor de tela lê o nome da aba (chave tab_*) e o estado selecionado.
                .assert(hasContentDescription(name(destination)))
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
                // P35a: nenhum texto visível na aba.
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        }
        tab(TopLevelDestination.TODAY).assertIsSelected()
        TopLevelDestination.entries.drop(1).forEach { tab(it).assertIsNotSelected() }
        composeRule.onNodeWithText(name(TopLevelDestination.FRIENDS)).assertDoesNotExist()

        // P35b: o toque longo mostra o nome numa dica e não troca de aba.
        composeRule.mainClock.autoAdvance = false
        tab(TopLevelDestination.FRIENDS).performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(TOOLTIP_FADE_IN_MILLIS)

        composeRule.onNodeWithText(name(TopLevelDestination.FRIENDS)).assertIsDisplayed()
        tab(TopLevelDestination.TODAY).assertIsSelected()
        tab(TopLevelDestination.FRIENDS).assertIsNotSelected()
        composeRule.onNodeWithText(context.getString(R.string.friends_soon_title)).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun selectedTabShowsFilledIconWithoutPill() {
        setApp()

        // Hoje: barra sobre media-background com os papéis do tema escuro (seção 7, P3).
        val onToday =
            BarColors(
                container = MoonglishDarkExtendedColors.mediaBackground,
                selected = MoonglishDarkExtendedColors.brand,
                unselected = MoonglishDarkColorScheme.onSurfaceVariant,
            )
        val todayPixels = capture()
        assertNoPillBehind(todayPixels, TopLevelDestination.TODAY, onToday)
        assertIconColors(todayPixels, selected = TopLevelDestination.TODAY, colors = onToday)
        val todayInkSelected = ink(todayPixels, TopLevelDestination.TODAY, onToday.container)
        val progressInkUnselected = ink(todayPixels, TopLevelDestination.PROGRESS, onToday.container)

        // Progresso: desde o P37a, a barra fica na cor de Hoje também fora dela (tema do sistema claro
        // no teste); antes, ficava sobre surface-container do tema do sistema.
        select(TopLevelDestination.PROGRESS)
        val onProgress = onToday
        val progressPixels = capture()
        assertNoPillBehind(progressPixels, TopLevelDestination.PROGRESS, onProgress)
        assertIconColors(progressPixels, selected = TopLevelDestination.PROGRESS, colors = onProgress)
        val progressInkSelected = ink(progressPixels, TopLevelDestination.PROGRESS, onProgress.container)
        val todayInkUnselected = ink(progressPixels, TopLevelDestination.TODAY, onProgress.container)

        // P35c: a forma muda; o ícone preenchido cobre bem mais área que o só com contorno. Progresso
        // ganhou a versão preenchida (antes era o mesmo desenho nos dois estados).
        assertTrue(
            "Progresso preenchido ($progressInkSelected px) contra contorno ($progressInkUnselected px)",
            progressInkSelected > progressInkUnselected * FILLED_TO_OUTLINED_MIN_RATIO,
        )
        assertTrue(
            "Hoje preenchido ($todayInkSelected px) contra contorno ($todayInkUnselected px)",
            todayInkSelected > todayInkUnselected * FILLED_TO_OUTLINED_MIN_RATIO,
        )
    }

    @Test
    fun tabBarIs48dpWithTargetsOfAtLeast48dp() {
        setApp()

        // Largura compacta: barra curta de 48 dp (P35f), logo acima do inset de navegação do sistema.
        val bar =
            composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
                    hasAnyDescendant(hasTestTag(TopLevelDestination.TODAY.testTag)),
            )
        bar.assertHeightIsEqualTo(BAR_HEIGHT)
        val rootBottom = composeRule.onRoot().getBoundsInRoot().bottom
        val navigationInset = with(composeRule.density) { navigationInsetBottomPx.toDp() }
        assertEquals((rootBottom - navigationInset).value, bar.getBoundsInRoot().bottom.value, DP_TOLERANCE)
        val barBounds = bar.getBoundsInRoot()
        TopLevelDestination.entries.forEach { destination ->
            assertTarget(tab(destination))
            // Cada aba ocupa a altura inteira da barra.
            assertEquals(BAR_HEIGHT.value, tab(destination).getBoundsInRoot().height.value, DP_TOLERANCE)
            assertEquals(barBounds.top.value, tab(destination).getBoundsInRoot().top.value, DP_TOLERANCE)
            icon(destination).assertWidthIsEqualTo(ICON_SIZE).assertHeightIsEqualTo(ICON_SIZE)
            // Ícone no centro da fatia da aba: 12 dp acima e abaixo do ícone de 24 dp.
            val tabBounds = tab(destination).getBoundsInRoot()
            val iconBounds = icon(destination).getBoundsInRoot()
            assertEquals(ICON_VERTICAL_SPACE.value, (iconBounds.top - tabBounds.top).value, DP_TOLERANCE)
            assertEquals(ICON_VERTICAL_SPACE.value, (tabBounds.bottom - iconBounds.bottom).value, DP_TOLERANCE)
            assertEquals(
                ((tabBounds.left + tabBounds.right) / 2).value,
                ((iconBounds.left + iconBounds.right) / 2).value,
                DP_TOLERANCE,
            )
            assertEquals(
                ((tabBounds.top + tabBounds.bottom) / 2).value,
                ((iconBounds.top + iconBounds.bottom) / 2).value,
                DP_TOLERANCE,
            )
        }
        // As 4 abas dividem a largura da barra em partes iguais.
        TopLevelDestination.entries.forEach { destination ->
            assertEquals(
                (barBounds.width / TopLevelDestination.entries.size).value,
                tab(destination).getBoundsInRoot().width.value,
                DP_TOLERANCE,
            )
        }

        // Com a faixa da navegação por 3 botões embaixo, a barra continua com 48 dp logo acima dela,
        // e a faixa fica pintada na cor da barra (em Hoje, media-background), fora dos 48 dp.
        val insetPx = with(composeRule.density) { THREE_BUTTON_NAVIGATION_INSET.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, insetPx))
                    .build(),
            )
        }
        composeRule.waitForIdle()
        assertEquals(insetPx, navigationInsetBottomPx)
        bar.assertHeightIsEqualTo(BAR_HEIGHT)
        assertEquals(
            (rootBottom - THREE_BUTTON_NAVIGATION_INSET).value,
            bar.getBoundsInRoot().bottom.value,
            DP_TOLERANCE,
        )
        TopLevelDestination.entries.forEach { destination ->
            assertEquals(BAR_HEIGHT.value, tab(destination).getBoundsInRoot().height.value, DP_TOLERANCE)
            icon(destination).assertWidthIsEqualTo(ICON_SIZE).assertHeightIsEqualTo(ICON_SIZE)
        }
        val insetPixels = capture()
        val insetMiddleY = insetPixels.height - insetPx / 2
        listOf(1, insetPixels.width / 2, insetPixels.width - 2).forEach { x ->
            val color = insetPixels[x, insetMiddleY]
            assertTrue(
                "faixa de navegação em ($x, $insetMiddleY): $color",
                color.isClose(MoonglishDarkExtendedColors.mediaBackground),
            )
        }

        // Largura expandida: NavigationRail, também só com ícones e alvos de 48 x 48 dp.
        expandedWidth = true
        composeRule.waitForIdle()

        var previousBottom = Dp.Unspecified
        val left = tab(TopLevelDestination.TODAY).getBoundsInRoot().left
        TopLevelDestination.entries.forEach { destination ->
            tab(destination)
                .assertIsDisplayed()
                .assert(hasContentDescription(name(destination)))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            assertTarget(tab(destination))
            icon(destination).assertWidthIsEqualTo(ICON_SIZE).assertHeightIsEqualTo(ICON_SIZE)
            val bounds = tab(destination).getBoundsInRoot()
            // Trilho lateral: abas uma embaixo da outra, na mesma coluna.
            assertEquals(left.value, bounds.left.value, DP_TOLERANCE)
            if (previousBottom != Dp.Unspecified) assertTrue("${destination.name} abaixo da anterior", bounds.top >= previousBottom)
            previousBottom = bounds.bottom
        }
    }

    /**
     * P37a (estados.md 2.7, seção 9, "Cores por lugar"): em Hoje, Amigos, Progresso e Conta, no tema
     * claro e no escuro, a barra fica em `media-background` com os papéis do tema escuro, sem linha
     * entre ela e o conteúdo (P37-q2); a faixa de navegação do sistema abaixo dela também, com ícones
     * claros. O conteúdo das outras abas e os ícones da barra de status seguem o tema do sistema. No
     * trilho da largura expandida, o mesmo, e a faixa da barra de status acima do trilho fica na cor do
     * conteúdo (P37-q1).
     */
    @Test
    fun tabBarKeepsTheTodayColorOnEveryTabInBothThemes() {
        setApp()
        val navigationInsetPx = with(composeRule.density) { THREE_BUTTON_NAVIGATION_INSET.roundToPx() }
        val statusInsetPx = with(composeRule.density) { STATUS_BAR_INSET.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigationInsetPx))
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusInsetPx, 0, 0))
                    .build(),
            )
        }
        composeRule.waitForIdle()
        val barColors =
            BarColors(
                container = MoonglishDarkExtendedColors.mediaBackground,
                selected = MoonglishDarkExtendedColors.brand,
                unselected = MoonglishDarkColorScheme.onSurfaceVariant,
            )
        val bar =
            composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
                    hasAnyDescendant(hasTestTag(TopLevelDestination.TODAY.testTag)),
            )

        listOf(false, true).forEach { dark ->
            systemDark = dark
            composeRule.waitForIdle()
            TopLevelDestination.entries.forEach { destination ->
                select(destination)
                val where = "${destination.name}, tema ${if (dark) "escuro" else "claro"}"
                val pixels = capture()
                val barRect = bar.fetchSemanticsNode().boundsInRoot

                // Contêiner da barra, de ponta a ponta e já na primeira linha (sem divisória, P37-q2).
                listOf(
                    Offset(1f, barRect.center.y),
                    Offset(barRect.right - 2f, barRect.center.y),
                    Offset(barRect.center.x, barRect.top + 1f),
                    Offset(barRect.width / 8f, barRect.top + 1f),
                ).forEach { point ->
                    val color = pixels[point.x.roundToInt(), point.y.roundToInt()]
                    assertTrue("barra em $point ($where): $color", color.isClose(barColors.container))
                }
                assertNoPillBehind(pixels, destination, barColors)
                assertIconColors(pixels, selected = destination, colors = barColors)

                // Faixa de navegação do sistema: media-background embaixo da barra, com ícones claros.
                val insetMiddleY = pixels.height - navigationInsetPx / 2
                listOf(1, pixels.width / 2, pixels.width - 2).forEach { x ->
                    val color = pixels[x, insetMiddleY]
                    assertTrue("faixa de navegação em ($x, $insetMiddleY) ($where): $color", color.isClose(barColors.container))
                }
                val controller = WindowCompat.getInsetsController(requireNotNull(window), composeView)
                assertFalse("ícones claros na faixa de navegação ($where)", controller.isAppearanceLightNavigationBars)

                // Conteúdo e barra de status: Hoje sempre escuro; as outras abas no tema do sistema.
                val contentDark = dark || destination == TopLevelDestination.TODAY
                assertEquals("ícones da barra de status ($where)", !contentDark, controller.isAppearanceLightStatusBars)
                if (destination != TopLevelDestination.TODAY) {
                    val surface = if (dark) MoonglishDarkColorScheme.surface else MoonglishLightColorScheme.surface
                    val content = pixels[1, (barRect.top / 2).roundToInt()]
                    assertTrue("conteúdo no tema do sistema ($where): $content", content.isClose(surface))
                }
            }
        }

        // Largura expandida: o trilho também em media-background, nos dois temas, e a faixa da barra
        // de status acima dele na cor do conteúdo (P37-q1).
        expandedWidth = true
        listOf(false, true).forEach { dark ->
            systemDark = dark
            composeRule.waitForIdle()
            select(TopLevelDestination.PROGRESS)
            val where = "trilho, tema ${if (dark) "escuro" else "claro"}"
            val pixels = capture()
            val rail = iconRect(TopLevelDestination.TODAY)
            val railX = rail.center.x.roundToInt()
            val belowIcons =
                (
                    iconRect(TopLevelDestination.ACCOUNT).bottom +
                        (pixels.height - iconRect(TopLevelDestination.ACCOUNT).bottom) / 2
                ).roundToInt()
            assertTrue("trilho ($where)", pixels[railX, belowIcons].isClose(barColors.container))
            assertTrue(
                "trilho, primeira linha abaixo da barra de status ($where)",
                pixels[railX, statusInsetPx + 1].isClose(barColors.container),
            )
            assertIconColors(pixels, selected = TopLevelDestination.PROGRESS, colors = barColors)
            val surface = if (dark) MoonglishDarkColorScheme.surface else MoonglishLightColorScheme.surface
            val statusStrip = pixels[railX, statusInsetPx / 2]
            assertTrue("barra de status acima do trilho ($where): $statusStrip", statusStrip.isClose(surface))
        }
    }

    private fun assertTarget(tab: SemanticsNodeInteraction) {
        val bounds = tab.getBoundsInRoot()
        assertTrue("largura ${bounds.width} >= ${MoonglishSize.touchMin}", bounds.width >= MoonglishSize.touchMin)
        assertTrue("altura ${bounds.height} >= ${MoonglishSize.touchMin}", bounds.height >= MoonglishSize.touchMin)
    }

    private data class BarColors(
        val container: Color,
        val selected: Color,
        val unselected: Color,
    )

    private fun capture(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    private fun iconRect(destination: TopLevelDestination): Rect = icon(destination).fetchSemanticsNode().boundsInRoot

    /**
     * Sem pílula (P35c): em volta do ícone selecionado, onde ficava o indicador do M3, aparece a cor
     * do contêiner da barra.
     */
    private fun assertNoPillBehind(
        pixels: PixelMap,
        selected: TopLevelDestination,
        colors: BarColors,
    ) {
        val rect = iconRect(selected)
        val side = with(composeRule.density) { PILL_PROBE_SIDE.toPx() }
        val vertical = with(composeRule.density) { PILL_PROBE_VERTICAL.toPx() }
        listOf(
            Offset(rect.left - side, rect.center.y),
            Offset(rect.right + side, rect.center.y),
            Offset(rect.center.x, rect.top - vertical),
            Offset(rect.center.x, rect.bottom + vertical),
            // Cantos de cima do quadro do ícone: vazios nos 4 desenhos.
            Offset(rect.left + 1, rect.top + 1),
            Offset(rect.right - 2, rect.top + 1),
        ).forEach { point ->
            val color = pixels[point.x.roundToInt(), point.y.roundToInt()]
            assertTrue(
                "atrás de ${selected.name} em $point: $color, contêiner ${colors.container}",
                color.isClose(colors.container),
            )
        }
    }

    /** Selecionada em `brand` (DD-0003); as outras em `on-surface-variant`, sem pixel em `brand`. */
    private fun assertIconColors(
        pixels: PixelMap,
        selected: TopLevelDestination,
        colors: BarColors,
    ) {
        TopLevelDestination.entries.forEach { destination ->
            val iconPixels = pixelsIn(pixels, iconRect(destination))
            if (destination == selected) {
                assertTrue("${destination.name} em brand", iconPixels.any { it.isClose(colors.selected) })
            } else {
                assertTrue("${destination.name} em on-surface-variant", iconPixels.any { it.isClose(colors.unselected) })
                assertTrue("${destination.name} sem brand", iconPixels.none { it.isClose(colors.selected) })
            }
        }
    }

    /** Pixels do desenho do ícone: os que se afastam da cor do contêiner. */
    private fun ink(
        pixels: PixelMap,
        destination: TopLevelDestination,
        container: Color,
    ): Int = pixelsIn(pixels, iconRect(destination)).count { !it.isClose(container, INK_TOLERANCE) }

    private fun pixelsIn(
        pixels: PixelMap,
        rect: Rect,
    ): List<Color> =
        (rect.top.roundToInt() until rect.bottom.roundToInt()).flatMap { y ->
            (rect.left.roundToInt() until rect.right.roundToInt()).map { x -> pixels[x, y] }
        }

    private fun Color.isClose(
        other: Color,
        tolerance: Float = COLOR_TOLERANCE,
    ): Boolean =
        abs(red - other.red) <= tolerance &&
            abs(green - other.green) <= tolerance &&
            abs(blue - other.blue) <= tolerance

    private companion object {
        val BAR_HEIGHT = 48.dp
        val ICON_SIZE = 24.dp
        val ICON_VERTICAL_SPACE = 12.dp

        /** Altura comum da faixa da navegação por 3 botões. */
        val THREE_BUTTON_NAVIGATION_INSET = 48.dp

        /** Altura comum da barra de status. */
        val STATUS_BAR_INSET = 24.dp
        val EXPANDED_SIZE = DpSize(1280.dp, 800.dp)

        /** Pontos dentro da área da antiga pílula (64 x 32 dp), fora do ícone de 24 dp. */
        val PILL_PROBE_SIDE = 10.dp
        val PILL_PROBE_VERTICAL = 2.dp

        const val TOOLTIP_FADE_IN_MILLIS = 300L
        const val COLOR_TOLERANCE = 0.02f
        const val INK_TOLERANCE = 0.1f
        const val FILLED_TO_OUTLINED_MIN_RATIO = 1.3f
        const val DP_TOLERANCE = 0.5f
    }
}
