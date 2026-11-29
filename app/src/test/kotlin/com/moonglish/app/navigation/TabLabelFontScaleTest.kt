package com.moonglish.app.navigation

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.generated.MoonglishM3Typography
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

/**
 * Bug da 03e (hub `qa/bugs/2026-11-28-abas-quebram-palavra-com-fonte-200.md`): com a fonte do
 * sistema em 200% e tela de 360 dp, "Amigos" e "Progresso" quebravam no meio da palavra. O rótulo
 * fica em uma linha, inteiro, sem reticências, e os quatro rótulos ficam do mesmo tamanho (D2 da
 * revisão de padrões da 03g). Medição de texto real (gráficos nativos).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
class TabLabelFontScaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Com [fontScale], troca a escala de fonte do aparelho (200% pelo `@Config`) só no Compose. */
    private fun showApp(fontScale: Float? = null) {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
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

    /** Layout do rótulo de cada aba, na ordem das abas. */
    private fun tabLabelLayouts(): Map<String, TextLayoutResult> =
        TopLevelDestination.entries.associate { destination ->
            val label = context.getString(destination.labelRes)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule
                .onNode(hasText(label) and hasAnyAncestor(hasTestTag(destination.testTag)), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
            label to layouts.single()
        }

    private fun assertWholeOnOneLine(layouts: Map<String, TextLayoutResult>) {
        layouts.forEach { (label, layout) ->
            assertEquals("$label em uma linha", 1, layout.lineCount)
            assertFalse("$label sem corte na largura", layout.didOverflowWidth)
            assertFalse("$label sem reticências", layout.isLineEllipsized(0))
            assertEquals(label.length, layout.getLineEnd(0))
        }
    }

    @Test
    fun tabLabelsStayWholeOnOneLineWithFontAt200Percent() {
        showApp()

        assertWholeOnOneLine(tabLabelLayouts())
    }

    /**
     * D2 da revisão de padrões: com a fonte em 200% e 360 dp (o Moto X), só "Progresso" encolhia.
     * Os quatro rótulos usam o mesmo tamanho: menor que o da barra (o mais longo não cabe nele) e o
     * maior em que o mais longo ainda cabe (um passo acima, ele passaria da largura da aba).
     */
    @Test
    fun allFourTabLabelsShareTheSameFontSizeWithFontAt200Percent() {
        showApp()

        val layouts = tabLabelLayouts()
        val sizes = layouts.mapValues { (label, layout) -> renderedFontSize(label, layout) }

        assertEquals("tamanhos dos rótulos: $sizes", 1, sizes.values.toSet().size)
        val shared = requireNotNull(sizes.values.first()) { "tamanho não encontrado: $sizes" }
        assertTrue("os rótulos encolheram: $shared", shared < barFontSize())
        assertTrue("a escala comum é a maior que cabe: $shared", longestLabelOverflowsAt(layouts, (shared.value + STEP_SP).sp))
        assertWholeOnOneLine(layouts)
    }

    /** Com a fonte em 100%, tudo cabe e os quatro ficam no tamanho da barra. */
    @Test
    fun withDefaultFontAllTabLabelsKeepTheBarSize() {
        showApp(fontScale = 1f)

        val sizes = tabLabelLayouts().map { (label, layout) -> renderedFontSize(label, layout) }.toSet()

        assertEquals(setOf(barFontSize()), sizes)
    }

    private fun barFontSize(): TextUnit = MoonglishM3Typography.labelMedium.fontSize

    private fun measure(
        label: String,
        layout: TextLayoutResult,
        fontSize: TextUnit,
        maxWidth: Int = Constraints.Infinity,
    ): TextLayoutResult {
        val input = layout.layoutInput
        return TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection).measure(
            text = label,
            style = input.style.copy(fontSize = fontSize),
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(maxWidth = maxWidth),
        )
    }

    /**
     * Tamanho com que o rótulo foi desenhado. O `layoutInput` do resultado exposto à semântica
     * traz o estilo de antes do autoajuste, então o tamanho sai da largura: é o passo da grade do
     * autoajuste (de metade do tamanho da barra até ele) em que o rótulo mede a mesma largura.
     */
    private fun renderedFontSize(
        label: String,
        layout: TextLayoutResult,
    ): TextUnit? {
        val max = barFontSize().value
        val steps = ((max - max * MIN_SCALE) / STEP_SP).toInt()
        return (0..steps)
            .map { (max - it * STEP_SP).sp }
            .firstOrNull { size ->
                abs(measure(label, layout, size).multiParagraph.width - layout.multiParagraph.width) < WIDTH_TOLERANCE_PX
            }
    }

    /** Mede o rótulo mais largo de novo, no [fontSize] dado, com a largura que a aba deu a ele. */
    private fun longestLabelOverflowsAt(
        layouts: Map<String, TextLayoutResult>,
        fontSize: TextUnit,
    ): Boolean {
        val (label, layout) = layouts.maxBy { (_, layout) -> layout.multiParagraph.width }
        return measure(label, layout, fontSize, layout.layoutInput.constraints.maxWidth).didOverflowWidth
    }

    private companion object {
        /** Mesma grade do autoajuste das abas (MoonglishApp.kt). */
        const val STEP_SP = 0.25f
        const val MIN_SCALE = 0.5f
        const val WIDTH_TOLERANCE_PX = 0.01f
    }
}
