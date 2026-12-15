package com.moonglish.app.widget

import android.content.Context
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishM3Typography
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.widget.WidgetHarness.lumi
import com.moonglish.app.widget.WidgetHarness.root
import com.moonglish.app.widget.WidgetHarness.shown
import com.moonglish.app.widget.WidgetHarness.text
import com.moonglish.app.widget.WidgetHarness.visibleTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 02 do widget, critério C3 (plano de teste, `WidgetLayoutTest`): o widget pequeno como a prévia aprovada
 * (hub `docs/design/widget/previa`) e os textos de `docs/design/widget/textos.md`:
 * - meta do dia com o rótulo, "1 de 3 lições" (plural pela meta) e as bolinhas; a lua com a meta cumprida;
 * - o Lumi neutro ou feliz, decorativo; a frase do TalkBack na raiz e nada mais lido;
 * - antes do teste de nível, só "Abra o Moonglish para começar";
 * - fonte grande sem corte: Lumi de 40 dp e sem rótulo; no vazio, sem Lumi;
 * - nada de XP, nível ou ranking; medidas tiradas dos tokens.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetLayoutTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun dotsDone(view: View): List<Boolean?> =
        listOf(
            Triple(R.id.widget_dot_1, R.id.widget_dot_1_done, R.id.widget_dot_1_todo),
            Triple(R.id.widget_dot_2, R.id.widget_dot_2_done, R.id.widget_dot_2_todo),
            Triple(R.id.widget_dot_3, R.id.widget_dot_3_done, R.id.widget_dot_3_todo),
        ).mapNotNull { (slot, done, todo) ->
            if (!view.shown(slot)) return@mapNotNull null
            assertTrue("uma bolinha por vez", view.shown(done) != view.shown(todo))
            view.shown(done)
        }

    @Test
    fun anOpenGoalShowsTheLabelTheNumbersTheDotsAndTheNeutralLumi() {
        val view = WidgetHarness.apply(context, WidgetState.Goal(done = 1, goal = 3, met = false))

        assertEquals("Meta de hoje", view.text(R.id.widget_label))
        assertEquals("1 de 3 lições", view.text(R.id.widget_goal))
        assertEquals(listOf(true, false, false), dotsDone(view))
        assertFalse(view.shown(R.id.widget_moon))
        assertEquals(R.drawable.ill_lumi_neutro, view.lumi())
        assertEquals(listOf("Meta de hoje", "1 de 3 lições"), view.visibleTexts())
    }

    @Test
    fun theSymbolsUseTheTokenColorsOfThePhoneTheme() {
        val view = WidgetHarness.apply(context, WidgetState.Goal(done = 1, goal = 3, met = false))
        val primary = context.getColor(R.color.moonglish_primary)
        val outline = context.getColor(R.color.moonglish_outline)

        fun tintOf(id: Int): Int? = view.findViewById<ImageView>(id).imageTintList?.defaultColor

        assertEquals(primary, tintOf(R.id.widget_dot_1_done))
        assertEquals(outline, tintOf(R.id.widget_dot_2_todo))
        assertEquals(outline, tintOf(R.id.widget_dot_3_todo))
        assertEquals(primary, tintOf(R.id.widget_moon))
    }

    @Test
    fun aMetGoalShowsTheMoonInsteadOfTheDotsAndTheHappyLumi() {
        val view = WidgetHarness.apply(context, WidgetState.Goal(done = 3, goal = 3, met = true))

        assertEquals("Meta cumprida", view.text(R.id.widget_label))
        assertEquals("3 de 3 lições", view.text(R.id.widget_goal))
        assertTrue(view.shown(R.id.widget_moon))
        assertFalse(view.shown(R.id.widget_dots))
        assertEquals(R.drawable.ill_lumi_feliz, view.lumi())
    }

    @Test
    fun theProgressPluralCountsByTheGoal() {
        // Em pt-BR, "one" vale para 0 e 1: a meta 1 dá "lição", mesmo com 0 feita; a meta 2 ou 3 dá "lições".
        assertEquals("0 de 1 lição", WidgetHarness.apply(context, WidgetState.Goal(0, 1, false)).text(R.id.widget_goal))
        assertEquals("1 de 1 lição", WidgetHarness.apply(context, WidgetState.Goal(1, 1, true)).text(R.id.widget_goal))
        assertEquals("1 de 2 lições", WidgetHarness.apply(context, WidgetState.Goal(1, 2, false)).text(R.id.widget_goal))
        assertEquals("0 de 3 lições", WidgetHarness.apply(context, WidgetState.Goal(0, 3, false)).text(R.id.widget_goal))
        // Uma bolinha por lição da meta.
        assertEquals(listOf(false), dotsDone(WidgetHarness.apply(context, WidgetState.Goal(0, 1, false))))
        assertEquals(listOf(true, false), dotsDone(WidgetHarness.apply(context, WidgetState.Goal(1, 2, false))))
        assertEquals(listOf(true, true, false), dotsDone(WidgetHarness.apply(context, WidgetState.Goal(2, 3, false))))
    }

    @Test
    fun beforeThePlacementTestOnlyTheStartTextAndTheNeutralLumiShow() {
        val view = WidgetHarness.apply(context, WidgetState.Start)

        assertEquals(listOf("Abra o Moonglish para começar"), view.visibleTexts())
        assertFalse(view.shown(R.id.widget_dots))
        assertFalse(view.shown(R.id.widget_moon))
        assertEquals(R.drawable.ill_lumi_neutro, view.lumi())
        assertEquals("Abra o Moonglish para começar.", view.root().contentDescription)
    }

    @Test
    fun talkBackReadsTheGoalSentenceOnTheRootOnly() {
        val open = WidgetHarness.apply(context, WidgetState.Goal(done = 1, goal = 3, met = false))
        assertEquals("Moonglish. Meta de hoje: 1 de 3 lições.", open.root().contentDescription)
        val met = WidgetHarness.apply(context, WidgetState.Goal(done = 3, goal = 3, met = true))
        assertEquals("Moonglish. Meta de hoje cumprida, 3 de 3 lições.", met.root().contentDescription)
        val one = WidgetHarness.apply(context, WidgetState.Goal(done = 0, goal = 1, met = false))
        assertEquals("Moonglish. Meta de hoje: 0 de 1 lição.", one.root().contentDescription)

        // O widget é um elemento só: o conteúdo fica fora da leitura, e o Lumi e os símbolos não têm descrição.
        assertTrue(open.root().isClickable)
        val content = open.findViewById<View>(R.id.widget_content)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, content.importantForAccessibility)
        listOf(R.id.widget_lumi, R.id.widget_lumi_large_font, R.id.widget_dot_1_done, R.id.widget_dot_1_todo, R.id.widget_moon)
            .forEach { assertNull(open.findViewById<ImageView>(it).contentDescription) }
    }

    @Test
    fun largeFontShrinksTheLumiAndDropsTheLabelWithoutCuttingTheGoal() {
        val view = WidgetHarness.apply(context, WidgetState.Goal(done = 2, goal = 3, met = false), largeFont = true)

        assertFalse(view.shown(R.id.widget_lumi))
        assertTrue(view.shown(R.id.widget_lumi_large_font))
        assertEquals(R.drawable.ill_lumi_neutro, view.lumi())
        assertNull(view.text(R.id.widget_label))
        assertEquals(listOf("2 de 3 lições"), view.visibleTexts())
        assertEquals("Moonglish. Meta de hoje: 2 de 3 lições.", view.root().contentDescription)

        val met = WidgetHarness.apply(context, WidgetState.Goal(done = 3, goal = 3, met = true), largeFont = true)
        assertEquals(R.drawable.ill_lumi_feliz, met.lumi())
        assertTrue(met.shown(R.id.widget_moon))

        // No vazio, o Lumi sai e o texto usa o papel supporting, para as linhas caberem.
        val start = WidgetHarness.apply(context, WidgetState.Start, largeFont = true)
        assertNull(start.lumi())
        assertTrue(start.shown(R.id.widget_start_large_font))
        assertEquals(listOf("Abra o Moonglish para começar"), start.visibleTexts())
    }

    @Test
    @Config(fontScale = 2.0f)
    fun theRendererPicksTheLargeFontLayoutFromTheSystemFontScale() {
        assertTrue(WidgetRenderer(context).isLargeFont())
        val view = WidgetRenderer(context).render(WidgetState.Goal(1, 3, false)).apply(context, android.widget.FrameLayout(context))
        assertTrue(view.shown(R.id.widget_lumi_large_font))
    }

    @Test
    fun theWidgetNeverShowsXpLevelOrRanking() {
        val states =
            listOf(
                WidgetState.Start,
                WidgetState.Goal(0, 3, false),
                WidgetState.Goal(2, 3, false),
                WidgetState.Goal(3, 3, true),
            )
        val forbidden = Regex("\\bXP\\b|nível|ranking", RegexOption.IGNORE_CASE)
        states.forEach { state ->
            listOf(false, true).forEach { largeFont ->
                val view = WidgetHarness.apply(context, state, largeFont)
                val read = view.visibleTexts() + view.root().contentDescription.toString()
                read.forEach { assertFalse("$state: $it", forbidden.containsMatchIn(it)) }
            }
        }
    }

    @Test
    fun theWidgetStringsUseTheKeysOfTheTextsSheet() {
        val res = context.resources
        assertEquals("Meta de hoje e sequência na tela inicial.", res.getString(R.string.widget_description))
        assertEquals("Abra o Moonglish para começar", res.getString(R.string.widget_start))
        assertEquals("Meta de hoje", res.getString(R.string.widget_goal_label))
        assertEquals("Meta cumprida", res.getString(R.string.widget_goal_met_label))
        assertEquals("3 de 3 lições", res.getQuantityString(R.plurals.widget_goal_progress, 3, 3, 3))
        assertEquals("Meta de hoje: 1 de 3 lições.", res.getQuantityString(R.plurals.widget_goal_a11y, 3, 1, 3))
        assertEquals("Meta de hoje cumprida, 1 de 1 lição.", res.getQuantityString(R.plurals.widget_goal_met_a11y, 1, 1, 1))
        assertEquals("Abra o Moonglish para começar.", res.getString(R.string.widget_start_a11y))
    }

    @Test
    fun theWidgetMeasuresComeFromTheTokens() {
        val res = context.resources
        val metrics = res.displayMetrics

        fun dp(id: Int): Float = res.getDimension(id) / metrics.density

        fun sp(id: Int): Float = res.getDimension(id) / (metrics.density * res.configuration.fontScale)

        assertEquals(MoonglishSpacing.md.value, dp(R.dimen.widget_padding))
        assertEquals((MoonglishSize.touchMin + MoonglishSpacing.sm).value, dp(R.dimen.widget_lumi))
        assertEquals((MoonglishSpacing.xl + MoonglishSpacing.sm).value, dp(R.dimen.widget_lumi_large_font))
        assertEquals((MoonglishSpacing.md - MoonglishSpacing.xs / 2).value, dp(R.dimen.widget_dot))
        assertEquals(MoonglishSpacing.xs.value, dp(R.dimen.widget_dot_gap))
        assertEquals((MoonglishSpacing.md + MoonglishSpacing.xs / 2).value, dp(R.dimen.widget_moon))
        assertEquals(MoonglishRadius.lg.value, dp(R.dimen.widget_corner_radius_compat))
        assertEquals(MoonglishM3Typography.bodyMedium.fontSize.value, sp(R.dimen.widget_text_label))
        assertEquals(MoonglishM3Typography.titleMedium.fontSize.value, sp(R.dimen.widget_text_goal))
    }

    @Test
    fun fromAndroid12TheCornersAreTheSystemOnes() {
        // Os testes rodam no Android 16: vale o raio do sistema (values-v31), não o do Android 8 a 11.
        val res = context.resources
        assertEquals(res.getDimension(android.R.dimen.system_app_widget_background_radius), res.getDimension(R.dimen.widget_corner_radius))
    }
}
