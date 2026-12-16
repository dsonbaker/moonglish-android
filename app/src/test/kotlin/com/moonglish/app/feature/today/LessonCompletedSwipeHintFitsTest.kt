package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * A dica de deslizar cabe na S-11 (identidade nova, 08f, O11 do Galaxy de 2026-12-16): no Galaxy A26 (411 x 891 dp,
 * fonte 1.0, barra de abas embaixo, navegação de 3 botões), a dica de deslizar (08b) e, sem ela, "Ou deslize para
 * cima." ficavam abaixo de "Próxima lição", fora da página. Decisão do dono: o Lumi da S-11 diminui quando falta
 * altura; com altura de sobra, o tamanho da entrega; nenhum cartão nem o resumo somem; com fonte 200%, a tela rola e
 * nada fica fora de alcance.
 *
 * A página é montada como no app: a barra de status em cima e, embaixo, a barra de abas com a faixa de navegação do
 * sistema (no Galaxy, a página termina em 2070 px de 2340, na densidade 2,625: 103 dp de barras embaixo).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class LessonCompletedSwipeHintFitsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hintText: String get() = context.getString(R.string.lesson_done_swipe_hint)
    private val oldHintText: String get() = context.getString(R.string.done_swipe_hint)

    /** O que estava na S-11 do Galaxy: topo com sequência e meta, selo, título, cartões, meta, sequência e a redução com a frase. */
    private fun showS11(
        swipeHint: Boolean = true,
        fontScale: Float = 1f,
        statusBar: Dp = GALAXY_STATUS_BAR,
        bottomBars: Dp = GALAXY_BOTTOM_BARS,
        delivery: CompletionDelivery? = CompletionDelivery.SENT,
        reduction: FocusReduction? = REDUCTION,
        completedBadge: Boolean = true,
        hint: () -> Boolean = { swipeHint },
        onNextLesson: () -> Unit = {},
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.fillMaxWidth().height(statusBar))
                        Box(Modifier.weight(1f).fillMaxWidth().testTag(PAGE)) {
                            LessonCompletedLayout(
                                result = LessonResult(correctCount = 7, total = 8),
                                delivery = delivery,
                                reduction = reduction,
                                onNextLesson = onNextLesson,
                                completedBadge = completedBadge,
                                xpEarned = 20,
                                goal = DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false, streak = 4, streakBefore = 4),
                                goalStrip = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                                stripStreak = 4,
                                lessonTimeMillis = 84_000L,
                                swipeHint = hint(),
                                celebrate = false,
                                reducedMotion = true,
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(bottomBars).testTag(TAB_BAR))
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(SwipeHintMotion.TOTAL_MILLIS + 500L)
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().toRect()

    private fun textBounds(text: String): Rect =
        composeRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().toRect()

    private fun androidx.compose.ui.unit.DpRect.toRect(): Rect = Rect(left.value, top.value, right.value, bottom.value)

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun lumiSide(): Float = bounds(LessonCelebrationTestTags.LUMI_SLOT).width

    /** [what] ([inside]) inteiro entre o botão e a barra de abas, sem rolar, e nada da S-11 sumiu. */
    private fun assertWholeBetweenButtonAndTabBar(
        what: String,
        inside: Rect,
        parts: List<String> = PARTS,
    ) {
        val button = bounds(LessonCompletedTestTags.NEXT)
        val tabBar = bounds(TAB_BAR)
        val page = bounds(PAGE)
        assertTrue("$what abaixo do botão: $inside, botão $button", inside.top >= button.bottom - EPSILON)
        assertTrue("$what acima da barra de abas: $inside, barra $tabBar", inside.bottom <= tabBar.top + EPSILON)
        assertTrue(
            "$what dentro da página: $inside, página $page",
            inside.top >= page.top - EPSILON && inside.bottom <= page.bottom + EPSILON,
        )
        assertTrue("$what com altura de verdade: $inside", inside.height > MoonglishSpacing.md.value)
        parts.forEach { tag ->
            assertTrue("nenhum cartão nem o resumo somem: $tag", exists(tag))
            val shown = bounds(tag)
            assertTrue(
                "$tag na página, acima do botão: $shown, botão $button",
                shown.top >= page.top - EPSILON && shown.bottom <= button.top + EPSILON,
            )
        }
        val lumi = lumiSide()
        assertTrue(
            "o Lumi não passa do tamanho da entrega nem do mínimo: $lumi",
            lumi >= CompletionLumiMinSize.value - EPSILON && lumi <= FULL_LUMI + EPSILON,
        )
    }

    @Test
    fun onTheGalaxyA26TheHintFitsWholeBetweenTheButtonAndTheTabBar() {
        showS11(swipeHint = true)
        assertWholeBetweenButtonAndTabBar("a dica", bounds(SwipeHintTestTags.HINT))
        assertWholeBetweenButtonAndTabBar("o texto da dica", textBounds(hintText))
        assertWholeBetweenButtonAndTabBar("o símbolo da dica", bounds(SwipeHintTestTags.SYMBOL))
        assertTrue("faltava altura: o Lumi diminuiu (${lumiSide()} dp)", lumiSide() < FULL_LUMI)
    }

    @Test
    fun onTheGalaxyA26OrSwipeUpFitsWholeBetweenTheButtonAndTheTabBar() {
        showS11(swipeHint = false)
        assertWholeBetweenButtonAndTabBar("\"Ou deslize para cima.\"", textBounds(oldHintText))
    }

    @Test
    fun withTheSyncNoteTheHintStillFits() {
        showS11(swipeHint = true, delivery = CompletionDelivery.WAITING_FOR_NETWORK)
        assertTrue(exists(LessonCompletedTestTags.SYNC_NOTE))
        assertWholeBetweenButtonAndTabBar("a dica", bounds(SwipeHintTestTags.HINT))
    }

    @Test
    fun withTheShortfallSeenOnTheGalaxyTheHintStillFits() {
        // No aparelho faltavam 56 dp (só 21 px da dica de 64 dp à vista): a barra de status e a fonte do Samsung somam
        // mais que aqui. Com essa falta a mais, a dica continua inteira.
        showS11(swipeHint = true, statusBar = GALAXY_STATUS_BAR + GALAXY_EXTRA_SHORTFALL)
        assertWholeBetweenButtonAndTabBar("a dica", bounds(SwipeHintTestTags.HINT))
        assertTrue("faltava mais altura: o Lumi diminuiu mais (${lumiSide()} dp)", lumiSide() < FULL_LUMI - GALAXY_EXTRA_SHORTFALL.value)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun onA360x640ScreenTheHintFitsWholeBetweenTheButtonAndTheTabBar() {
        // Tela baixa com barra de status, barra de abas e navegação de 3 botões: 520 dp de página. A primeira lição (sem
        // o selo) e sem redução cabe só com o Lumi menor.
        showS11(swipeHint = true, statusBar = SMALL_STATUS_BAR, bottomBars = SMALL_BOTTOM_BARS, reduction = null, completedBadge = false)
        assertTrue("faltava altura: o Lumi diminuiu (${lumiSide()} dp)", lumiSide() < FULL_LUMI)
        assertWholeBetweenButtonAndTabBar("a dica", bounds(SwipeHintTestTags.HINT), SMALL_PARTS)
        assertWholeBetweenButtonAndTabBar("o texto da dica", textBounds(hintText), SMALL_PARTS)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun onA360x640ScreenOrSwipeUpFitsWholeBetweenTheButtonAndTheTabBar() {
        showS11(swipeHint = false, statusBar = SMALL_STATUS_BAR, bottomBars = SMALL_BOTTOM_BARS, reduction = null, completedBadge = false)
        assertWholeBetweenButtonAndTabBar("\"Ou deslize para cima.\"", textBounds(oldHintText), SMALL_PARTS)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun onA360x640ScreenWithEverythingTheLumiGoesToTheMinimumAndThePageScrollsToTheHint() {
        // Tudo da S-11 do Galaxy (selo, redução com a frase) não cabe em 520 dp nem com o Lumi no mínimo: nada some, o
        // Lumi fica no mínimo e a página rola até a dica e o botão.
        showS11(swipeHint = true, statusBar = SMALL_STATUS_BAR, bottomBars = SMALL_BOTTOM_BARS)
        assertEquals(CompletionLumiMinSize.value, lumiSide(), EPSILON)
        assertReachable(PARTS + listOf(LessonCompletedTestTags.NEXT, SwipeHintTestTags.HINT))
    }

    /** Cada parte ([tags]), rolada até ela, fica inteira na página, acima da barra de abas. */
    private fun assertReachable(tags: List<String>) {
        val page = bounds(PAGE)
        val tabBar = bounds(TAB_BAR)
        composeRule
            .onNodeWithTag(LessonCompletedTestTags.CARD, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
        tags.forEach { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()
            composeRule.waitForIdle()
            val shown = bounds(tag)
            assertTrue(
                "$tag alcançável e inteira: $shown, página $page, barra $tabBar",
                shown.top >= page.top - EPSILON && shown.bottom <= tabBar.top + EPSILON,
            )
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp")
    fun withEnoughHeightTheLumiKeepsItsSize() {
        showS11(swipeHint = true)
        assertEquals("altura de sobra: o Lumi da entrega", FULL_LUMI, lumiSide(), EPSILON)
        assertWholeBetweenButtonAndTabBar("a dica", bounds(SwipeHintTestTags.HINT))
    }

    @Test
    fun whenTheHintLeavesTheLumiDoesNotGrowBack() {
        var hint by mutableStateOf(true)
        showS11(hint = { hint })
        val before = lumiSide()
        assertTrue(before < FULL_LUMI)
        // O feed começou a deslizar: a dica sai e o lugar fica vazio; o Lumi não pula na página que está saindo.
        hint = false
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertEquals(before, lumiSide(), EPSILON)
    }

    @Test
    fun theSupermoonFollowsTheSmallerLumi() {
        // Lição perfeita com a montagem: a Superlua toca por cima, no lugar do Lumi menor (âncora, 05d).
        showS11Playing()
        val slot = bounds(LessonCelebrationTestTags.LUMI_SLOT)
        assertTrue("faltava altura: o Lumi diminuiu ($slot)", slot.width < FULL_LUMI)
        val supermoon = bounds(LessonCelebrationTestTags.SUPERMOON_ANIMATION)
        assertEquals("a Superlua no lugar do Lumi: $supermoon, lugar $slot", slot.left, supermoon.left, EPSILON)
        assertEquals(slot.top, supermoon.top, EPSILON)
        assertEquals(slot.width, supermoon.width, EPSILON)
    }

    /** A S-11 perfeita do Galaxy parada no meio da Superlua (1500 ms do relógio da montagem). */
    private fun showS11Playing() {
        // Os arquivos já lidos (como o PreloadMascotAnimations faz no app): a montagem começa no primeiro quadro.
        listOf(R.raw.celebration_licao_concluida_orbita, R.raw.lumi_superlua, R.raw.lumi_comemorando).forEach {
            LottieCompositionFactory.fromRawResSync(context, it)
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.fillMaxWidth().height(GALAXY_STATUS_BAR))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LessonCompletedLayout(
                            result = LessonResult(correctCount = 2, total = 2),
                            delivery = CompletionDelivery.SENT,
                            reduction = REDUCTION,
                            onNextLesson = {},
                            completedBadge = true,
                            xpEarned = 20,
                            goal = DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false, streak = 4, streakBefore = 4),
                            goalStrip = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                            stripStreak = 4,
                            lessonTimeMillis = 84_000L,
                            swipeHint = true,
                            celebrate = true,
                            reducedMotion = false,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(GALAXY_BOTTOM_BARS))
                }
            }
        }
        repeat(STARTING_FRAMES) {
            if (exists(LessonCelebrationTestTags.ORBIT)) return@repeat
            composeRule.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper()
        }
        assertTrue("a órbita começa", exists(LessonCelebrationTestTags.ORBIT))
        composeRule.mainClock.advanceTimeBy(1_500)
        assertTrue("a Superlua toca", exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
    }

    @Test
    fun withFontAt200PercentEverythingIsReachableAndTheButtonStillWorks() {
        var next = 0
        showS11(swipeHint = true, fontScale = 2f, onNextLesson = { next++ })
        // Não cabe: a S-11 rola, e cada parte, rolada até ela, fica inteira na página, acima da barra de abas.
        assertReachable(PARTS + listOf(LessonCompletedTestTags.NEXT, SwipeHintTestTags.HINT))
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performScrollTo().performClick()
        assertEquals("o botão segue funcionando", 1, next)
        composeRule.onAllNodes(hasText(hintText), useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun theLumiSizeIsTheDeliveredOneUntilHeightRunsOutThenShrinksDownToTheMinimum() {
        // Altura de sobra: o da entrega.
        assertEquals(176, fittedLumiSize(available = 800, rest = 500, full = 176, min = 48))
        // Falta altura: o que sobra.
        assertEquals(120, fittedLumiSize(available = 620, rest = 500, full = 176, min = 48))
        // Nem o mínimo cabe: o mínimo, e a tela rola.
        assertEquals(48, fittedLumiSize(available = 520, rest = 500, full = 176, min = 48))
        // A entrega menor que o mínimo (não acontece hoje): nunca maior que a entrega.
        assertEquals(40, fittedLumiSize(available = 400, rest = 500, full = 40, min = 48))
    }

    private companion object {
        const val PAGE = "fits_page"
        const val TAB_BAR = "fits_tab_bar"
        const val EPSILON = 1f
        const val STARTING_FRAMES = 10

        /** O Lumi da entrega com fonte 1.0: 176 dp. */
        val FULL_LUMI: Float = (MoonglishSize.touchMin * 3 + MoonglishSpacing.xl).value

        /** Barra de status de um Samsung de 2340 px (estimada para cima). */
        val GALAXY_STATUS_BAR: Dp = 40.dp

        /** Barra de abas (48 dp) e navegação de 3 botões: 2340 - 2070 px na densidade 2,625. */
        val GALAXY_BOTTOM_BARS: Dp = 103.dp

        /** O que faltava a mais no aparelho (56 dp) além do que falta aqui com fonte de teste (24 dp). */
        val GALAXY_EXTRA_SHORTFALL: Dp = 32.dp
        val SMALL_STATUS_BAR: Dp = 24.dp
        val SMALL_BOTTOM_BARS: Dp = 96.dp

        /** O que fica acima do botão na S-11 do Galaxy: nada disso pode sumir. */
        val PARTS =
            listOf(
                LessonCompletedTestTags.TITLE,
                LessonCelebrationTestTags.LUMI_SLOT,
                LessonCelebrationTestTags.STAT_XP,
                LessonCelebrationTestTags.STAT_CORRECT,
                LessonCelebrationTestTags.STAT_TIME,
                LessonCompletedTestTags.GOAL,
                LessonCompletedTestTags.STREAK,
                LessonCompletedTestTags.REDUCTION,
            )

        /** Na tela baixa, sem a redução. */
        val SMALL_PARTS = PARTS - LessonCompletedTestTags.REDUCTION

        val REDUCTION = FocusReduction(id = "r3", form = "gonna", fullForm = "going to", phrase = "I'm gonna grab some coffee.")
    }
}
