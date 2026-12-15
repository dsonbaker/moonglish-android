package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishM3Typography
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.widget.WidgetHarness.cuts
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 02 do widget, critério C3 (plano de teste, `WidgetLayoutTest`): o widget pequeno como a prévia aprovada
 * (hub `docs/design/widget/previa`) e os textos de `docs/design/widget/textos.md`:
 * - meta do dia com o rótulo, "1 de 3 lições" (plural pela meta) e as bolinhas; a lua com a meta cumprida;
 * - o Lumi neutro ou feliz, decorativo; a frase do TalkBack na raiz e nada mais lido;
 * - antes do teste de nível, só "Abra o Moonglish para começar";
 * - fonte grande sem corte: Lumi de 40 dp e sem rótulo; no vazio, sem Lumi;
 * - nada de XP, nível ou ranking; medidas tiradas dos tokens.
 *
 * Ticket 03 do widget, subtarefa a, critério C1: o médio como a prévia (P1, P2, P3 e P5):
 * - meta, chama com "N dias" e o botão "Fazer lição"; com a sequência em 0, a linha some;
 * - antes do teste de nível, só "Abra o Moonglish para começar", sem botão;
 * - fonte grande em linhas (meta, sequência, botão), sem Lumi, rótulo nem bolinhas, e nada cortado;
 * - TalkBack: a raiz lê a meta e a sequência (quando aparece); o botão é o segundo elemento;
 * - o desenho segue o tamanho que o launcher dá ao widget.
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

    // ---- Médio (ticket 03) ----

    private val open5 = WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5)
    private val met6 = WidgetState.Goal(done = 3, goal = 3, met = true, streak = 6)

    private fun View.lumiIn(id: Int): Int? =
        findViewById<ImageView>(id)
            ?.takeIf {
                it.visibility == View.VISIBLE
            }?.let { shadowOf(it.drawable).createdFromResId }

    private fun mediumDots(view: View): List<Boolean?> = dotsDone(view)

    @Test
    fun theMediumShowsTheGoalTheStreakWithTheFlameAndTheLessonButton() {
        val view = WidgetHarness.applyMedium(context, open5)

        assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), view.visibleTexts())
        assertEquals(listOf(true, false, false), mediumDots(view))
        assertFalse(view.shown(R.id.widget_moon))
        assertTrue(view.shown(R.id.widget_flame))
        assertEquals(R.drawable.ic_sym_chama, shadowOf(view.findViewById<ImageView>(R.id.widget_flame).drawable).createdFromResId)
        assertEquals(R.drawable.ill_lumi_neutro, view.lumiIn(R.id.widget_lumi))
        assertTrue(view.shown(R.id.widget_button))
    }

    @Test
    fun aMetGoalInTheMediumShowsTheMoonTheHappyLumiAndStillTheLessonButton() {
        val view = WidgetHarness.applyMedium(context, met6)

        // P1: "Fazer lição" com a meta aberta e cumprida.
        assertEquals(listOf("Meta cumprida", "3 de 3 lições", "6 dias", "Fazer lição"), view.visibleTexts())
        assertTrue(view.shown(R.id.widget_moon))
        assertFalse(view.shown(R.id.widget_dots))
        assertEquals(R.drawable.ill_lumi_feliz, view.lumiIn(R.id.widget_lumi))
    }

    @Test
    fun withAZeroStreakTheWholeStreakLineIsGone() {
        val view = WidgetHarness.applyMedium(context, WidgetState.Goal(done = 0, goal = 3, met = false, streak = 0))

        assertFalse(view.shown(R.id.widget_streak_row))
        assertFalse(view.shown(R.id.widget_flame))
        assertEquals(listOf("Meta de hoje", "0 de 3 lições", "Fazer lição"), view.visibleTexts())
        assertEquals("Moonglish. Meta de hoje: 0 de 3 lições.", view.root().contentDescription)
        // Também com a fonte grande.
        val large = WidgetHarness.applyMedium(context, WidgetState.Goal(done = 0, goal = 3, met = false, streak = 0), largeFont = true)
        assertEquals(listOf("0 de 3 lições", "Fazer lição"), large.visibleTexts())
    }

    @Test
    fun theStreakPluralCountsByTheDays() {
        fun streakText(days: Int) =
            WidgetHarness.applyMedium(context, WidgetState.Goal(1, 3, false, streak = days)).text(R.id.widget_streak)
        assertEquals("1 dia", streakText(1))
        assertEquals("2 dias", streakText(2))
        assertEquals("365 dias", streakText(365))
    }

    @Test
    fun beforeThePlacementTestTheMediumShowsOnlyTheStartTextWithoutAButton() {
        listOf(false, true).forEach { largeFont ->
            val view = WidgetHarness.applyMedium(context, WidgetState.Start, largeFont)

            assertEquals(listOf("Abra o Moonglish para começar"), view.visibleTexts())
            // P3: sem botão, sem meta, sem sequência.
            assertFalse(view.shown(R.id.widget_goal_content))
            assertFalse(view.shown(R.id.widget_button))
            assertFalse(view.shown(R.id.widget_streak_row))
            assertEquals(R.drawable.ill_lumi_neutro, view.lumiIn(R.id.widget_start_lumi))
            assertEquals("Abra o Moonglish para começar.", view.root().contentDescription)
        }
    }

    @Test
    fun theLessonButtonIsFlatWith48DpTargetAnd16DpCornersInTheTokenColors() {
        val view = WidgetHarness.applyMedium(context, open5)
        val button = view.findViewById<Button>(R.id.widget_button)
        val density = context.resources.displayMetrics.density

        assertEquals("Fazer lição", button.text.toString())
        assertEquals(context.getColor(R.color.moonglish_on_primary), button.currentTextColor)
        // O retorno ao toque (ripple) por cima da mesma forma: sem máscara, ele fica dentro dos cantos do botão.
        val ripple = button.background as RippleDrawable
        assertEquals(1, ripple.numberOfLayers)
        assertNull(ripple.findDrawableByLayerId(android.R.id.mask))
        val background = ripple.getDrawable(0) as GradientDrawable
        assertEquals(context.getColor(R.color.moonglish_primary), background.color?.defaultColor)
        assertEquals(MoonglishRadius.button.value * density, background.cornerRadius)
        assertEquals((MoonglishSize.touchMin.value * density).toInt(), button.minHeight)
        assertEquals((MoonglishSize.touchMin.value * density).toInt(), button.minWidth)
        // Liso (P5): sem a sombra nem o afundar do botão do tema do launcher, e sem caixa alta.
        assertNull(button.stateListAnimator)
        assertNull(button.transformationMethod)
        // Chama e lua em primary.
        assertEquals(
            context.getColor(R.color.moonglish_primary),
            view.findViewById<ImageView>(R.id.widget_flame).imageTintList?.defaultColor,
        )
        assertEquals(
            context.getColor(R.color.moonglish_primary),
            view.findViewById<ImageView>(R.id.widget_moon).imageTintList?.defaultColor,
        )
    }

    @Test
    fun talkBackReadsTheGoalAndTheStreakOnTheRootAndThenTheButton() {
        val open = WidgetHarness.applyMedium(context, open5)
        assertEquals("Moonglish. Meta de hoje: 1 de 3 lições. Sequência de 5 dias.", open.root().contentDescription)
        val met = WidgetHarness.applyMedium(context, met6)
        assertEquals("Moonglish. Meta de hoje cumprida, 3 de 3 lições. Sequência de 6 dias.", met.root().contentDescription)
        val oneDay = WidgetHarness.applyMedium(context, WidgetState.Goal(1, 3, false, streak = 1))
        assertEquals("Moonglish. Meta de hoje: 1 de 3 lições. Sequência de 1 dia.", oneDay.root().contentDescription)
        // O pequeno não lê a sequência, mesmo com ela no estado.
        assertEquals("Moonglish. Meta de hoje: 1 de 3 lições.", WidgetHarness.apply(context, open5).root().contentDescription)

        // A raiz é o primeiro elemento; o resto do conteúdo fica fora da leitura, e o botão é o segundo, com o
        // próprio texto e a função de botão ("Fazer lição, botão").
        listOf(false, true).forEach { largeFont ->
            val view = WidgetHarness.applyMedium(context, open5, largeFont)
            assertTrue(view.root().isClickable)
            val content = view.findViewById<View>(R.id.widget_content)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, content.importantForAccessibility)
            val button = view.findViewById<Button>(R.id.widget_button)
            assertTrue(button.isImportantForAccessibility)
            assertTrue(button.isClickable)
            assertEquals(Button::class.java.name, button.accessibilityClassName)
            assertNull(button.contentDescription)
            assertEquals("Fazer lição", button.text.toString())
            view.findViewById<ImageView>(R.id.widget_flame).let { assertNull(it.contentDescription) }
        }
        val lumi = open.findViewById<ImageView>(R.id.widget_lumi)
        assertNull(lumi.contentDescription)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, lumi.importantForAccessibility)
    }

    @Test
    fun largeFontLaysTheMediumOutInRowsWithoutLumiLabelOrDots() {
        val view = WidgetHarness.applyMedium(context, WidgetState.Goal(done = 2, goal = 3, met = false, streak = 365), largeFont = true)

        assertEquals(listOf("2 de 3 lições", "365 dias", "Fazer lição"), view.visibleTexts())
        assertNull(view.findViewById<View>(R.id.widget_lumi))
        assertNull(view.findViewById<View>(R.id.widget_label))
        assertNull(view.findViewById<View>(R.id.widget_dots))
        assertFalse(view.shown(R.id.widget_moon))
        assertEquals("Moonglish. Meta de hoje: 2 de 3 lições. Sequência de 365 dias.", view.root().contentDescription)
        // A lua fica ao lado da meta cumprida, mesmo sem as bolinhas (prévia).
        val met = WidgetHarness.applyMedium(context, WidgetState.Goal(done = 3, goal = 3, met = true, streak = 365), largeFont = true)
        assertTrue(met.shown(R.id.widget_moon))
    }

    @Test
    @Config(fontScale = 2.0f, qualifiers = "pt-rBR")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun largeFontInTheMediumFitsInRowsWithoutCutting() {
        val renderer = WidgetRenderer(context)
        assertTrue(renderer.isLargeFont())
        val states = listOf(WidgetState.Goal(2, 3, false, streak = 365), WidgetState.Goal(3, 3, true, streak = 365), WidgetState.Start)
        states.forEach { state ->
            // O médio da prévia no Galaxy A26: 336 x 160 dp.
            val view = WidgetHarness.laidOut(context, renderer.renderMedium(state), widthDp = 336, heightDp = 160)
            assertEquals("$state", emptyList<String>(), view.cuts())
            if (state is WidgetState.Goal) {
                // Um por linha: a meta em cima, a sequência embaixo dela e o botão por último.
                val goal = view.findViewById<View>(R.id.widget_goal)
                val streak = view.findViewById<View>(R.id.widget_streak)
                val button = view.findViewById<View>(R.id.widget_button)

                fun top(child: View): Int {
                    val box = android.graphics.Rect()
                    child.getDrawingRect(box)
                    (view as android.view.ViewGroup).offsetDescendantRectToMyCoords(child, box)
                    return box.top
                }
                assertTrue(top(goal) < top(streak))
                assertTrue(top(streak) < top(button))
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theMediumFitsWithoutCuttingFromItsSmallestWidthToThePreviewSize() {
        val renderer = WidgetRenderer(context)
        val states =
            listOf(
                WidgetState.Goal(2, 3, false, streak = 365),
                WidgetState.Goal(3, 3, true, streak = 365),
                WidgetState.Goal(0, 3, false, streak = 0),
                WidgetState.Start,
            )
        val smallest = WidgetSizeRules.mediumMinWidthDp(context.resources).toInt()
        states.forEach { state ->
            listOf(smallest to 160, 336 to 160, smallest to 110).forEach { (width, height) ->
                val view = WidgetHarness.laidOut(context, renderer.renderMedium(state, largeFont = false), width, height)
                assertEquals("$state em $width x $height", emptyList<String>(), view.cuts())
                if (state is WidgetState.Goal) {
                    val button = view.findViewById<Button>(R.id.widget_button)
                    val density = context.resources.displayMetrics.density
                    assertTrue("alvo de 48 dp", button.height >= (MoonglishSize.touchMin.value * density).toInt())
                    // A meta e as bolinhas cabem numa linha a partir da largura do médio.
                    assertEquals(1, view.findViewById<android.widget.TextView>(R.id.widget_goal).lineCount)
                }
            }
        }
    }

    @Test
    fun theLauncherPicksSmallOrMediumByTheWidgetSize() {
        // Android 12 ou mais novo: os dois desenhos vão juntos e o launcher escolhe o maior que cabe.
        val renderer = WidgetRenderer(context)
        listOf(false, true).forEach { largeFont ->
            val both = renderer.renderResponsive(open5, largeFont)
            val medium = if (largeFont) R.layout.widget_medium_large_font else R.layout.widget_medium

            // O pequeno da prévia (2 x 2, 160 x 160 dp) e o mínimo do widget.
            assertEquals(R.layout.widget_small, WidgetHarness.chosenFor(context, both, 160f, 160f).layoutId)
            assertEquals(R.layout.widget_small, WidgetHarness.chosenFor(context, both, 110f, 110f).layoutId)
            // 3 colunas no Galaxy (cerca de 250 dp): ainda o pequeno, que não corta.
            assertEquals(R.layout.widget_small, WidgetHarness.chosenFor(context, both, 250f, 160f).layoutId)
            // O médio da prévia (4 x 2, 336 x 160 dp) e a partir da largura mínima dele.
            assertEquals(medium, WidgetHarness.chosenFor(context, both, 336f, 160f).layoutId)
            assertEquals(medium, WidgetHarness.chosenFor(context, both, WidgetSizeRules.mediumMinWidthDp(context.resources), 110f).layoutId)
        }
        // O que o launcher mostra no médio é o médio de verdade, com o botão.
        val chosen = WidgetHarness.chosenFor(context, renderer.renderResponsive(open5, false), 336f, 160f)
        val view = chosen.apply(context, android.widget.FrameLayout(context))
        assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), view.visibleTexts())
    }

    @Test
    fun beforeAndroid12TheSizeComesFromTheLauncherMeasures() {
        val res = context.resources
        val mediumMin = WidgetSizeRules.mediumMinWidthDp(res)

        fun options(
            minWidth: Int,
            maxWidth: Int,
        ) = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minWidth)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxWidth)
        }

        // Em retrato vale a largura mínima; em paisagem, a máxima (guia de widgets do Android).
        assertEquals(336f, WidgetSizeRules.widthFromOptions(options(336, 600), portrait = true))
        assertEquals(600f, WidgetSizeRules.widthFromOptions(options(336, 600), portrait = false))
        assertEquals(WidgetSize.MEDIUM, WidgetSizeRules.sizeFor(336f, mediumMin))
        assertEquals(WidgetSize.SMALL, WidgetSizeRules.sizeFor(160f, mediumMin))
        assertEquals(WidgetSize.SMALL, WidgetSizeRules.sizeFor(250f, mediumMin))
        assertEquals(WidgetSize.MEDIUM, WidgetSizeRules.sizeFor(mediumMin, mediumMin))
        // Sem as medidas (launcher que não passa): o pequeno.
        assertEquals(WidgetSize.SMALL, WidgetSizeRules.sizeFor(WidgetSizeRules.widthFromOptions(Bundle(), true), mediumMin))
        assertEquals(WidgetSize.SMALL, WidgetSizeRules.sizeFor(WidgetSizeRules.widthFromOptions(null, true), mediumMin))
        // Pela orientação de agora.
        assertEquals(WidgetSize.MEDIUM, WidgetSizeRules.sizeFromOptions(options(336, 600), res))
        assertEquals(WidgetSize.SMALL, WidgetSizeRules.sizeFromOptions(options(160, 250), res))
        assertEquals(Configuration.ORIENTATION_PORTRAIT, res.configuration.orientation)
    }

    @Test
    fun theMediumNeverShowsXpLevelOrRanking() {
        val states =
            listOf(
                WidgetState.Start,
                WidgetState.Goal(0, 3, false, streak = 0),
                WidgetState.Goal(2, 3, false, streak = 5),
                WidgetState.Goal(3, 3, true, streak = 365),
            )
        val forbidden = Regex("\\bXP\\b|nível|ranking", RegexOption.IGNORE_CASE)
        states.forEach { state ->
            listOf(false, true).forEach { largeFont ->
                val view = WidgetHarness.applyMedium(context, state, largeFont)
                val read = view.visibleTexts() + view.root().contentDescription.toString()
                read.forEach { assertFalse("$state: $it", forbidden.containsMatchIn(it)) }
            }
        }
    }

    @Test
    fun theMediumStringsUseTheKeysOfTheTextsSheet() {
        val res = context.resources
        assertEquals("1 dia", res.getQuantityString(R.plurals.widget_streak, 1, 1))
        assertEquals("5 dias", res.getQuantityString(R.plurals.widget_streak, 5, 5))
        assertEquals("Fazer lição", res.getString(R.string.widget_lesson_button))
        assertEquals("Sequência de 1 dia.", res.getQuantityString(R.plurals.widget_streak_a11y, 1, 1))
        assertEquals("Sequência de 365 dias.", res.getQuantityString(R.plurals.widget_streak_a11y, 365, 365))
    }

    @Test
    fun theMediumMeasuresComeFromTheTokens() {
        val res = context.resources
        val metrics = res.displayMetrics

        fun dp(id: Int): Float = res.getDimension(id) / metrics.density

        fun sp(id: Int): Float = res.getDimension(id) / (metrics.density * res.configuration.fontScale)

        assertEquals(MoonglishSpacing.md.value, dp(R.dimen.widget_medium_gap))
        assertEquals(MoonglishSpacing.sm.value, dp(R.dimen.widget_goal_row_gap))
        assertEquals(MoonglishSpacing.xs.value, dp(R.dimen.widget_large_font_row_gap))
        assertEquals((MoonglishSize.touchMin + MoonglishSpacing.md).value, dp(R.dimen.widget_lumi_start_medium))
        assertEquals((MoonglishSpacing.md + MoonglishSpacing.xs).value, dp(R.dimen.widget_flame))
        assertEquals((MoonglishSpacing.xs + MoonglishSpacing.xs / 2).value, dp(R.dimen.widget_flame_gap))
        assertEquals(MoonglishSize.touchMin.value, dp(R.dimen.widget_button_min_height))
        assertEquals(MoonglishRadius.button.value, dp(R.dimen.widget_button_corner_radius))
        assertEquals((MoonglishSpacing.md + MoonglishSpacing.xs).value, dp(R.dimen.widget_button_padding_horizontal))
        assertEquals(MoonglishM3Typography.bodyLarge.fontSize.value, sp(R.dimen.widget_text_streak))
        assertEquals(MoonglishM3Typography.labelLarge.fontSize.value, sp(R.dimen.widget_text_button))
    }

    @Test
    fun theSmallIsUnchangedByTheStreak() {
        // O pequeno aprovado na 02a não mostra a sequência nem botão, com ou sem ela no estado.
        val view = WidgetHarness.apply(context, open5)
        assertEquals(listOf("Meta de hoje", "1 de 3 lições"), view.visibleTexts())
        assertNull(view.findViewById<View>(R.id.widget_button))
        assertNull(view.findViewById<View>(R.id.widget_streak))
        val viewsOf: (RemoteViews) -> Int = { it.layoutId }
        assertEquals(R.layout.widget_small, viewsOf(WidgetRenderer(context).renderFor(WidgetSize.SMALL, open5, false)))
    }
}
