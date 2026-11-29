package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Deslizar para cima começando no painel do exercício (bug do hub
 * `qa/bugs/2026-11-29-feed-para-entre-paginas-ao-deslizar-no-exercicio.md`, estados.md 4.3): o feed
 * encaixa na lição seguinte inteira, rápido ou devagar, sem parar entre páginas e sem pular lição.
 * Com o conteúdo do painel maior que o espaço, o painel rola primeiro e, na borda, o arrasto
 * seguinte move o feed.
 *
 * A lição da página encaixada fica ativa como no app: a de índice 2 abre já no exercício; a que
 * entra começa na etapa 1. Medição de texto real (gráficos nativos), para a fonte grande fazer o
 * conteúdo do painel passar do espaço.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class FeedSwipeFromExerciseTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val feed = feedStateOf(contractLessons()) as TodayUiState.Feed
    private val startPage = feed.initialPage

    /** Páginas que encaixaram, na ordem (cada troca de página chama `onPageSettled` uma vez). */
    private val settled = mutableListOf<Int>()
    private var lessonState by mutableStateOf(LessonFeedState())

    private val actions =
        object : LessonActions {
            override fun onPageSettled(
                index: Int,
                lessonIds: List<String>,
                arrival: LessonArrival,
            ) {
                settled += index
                val id = lessonIds.getOrNull(index)
                lessonState =
                    if (id == null) {
                        LessonFeedState()
                    } else {
                        // Só a lição em que o feed abre já está no exercício.
                        LessonFeedState(activeLessonId = id, active = session(id, inExercise = settled.size == 1))
                    }
            }
        }

    private fun session(
        lessonId: String,
        inExercise: Boolean,
    ) = LessonStageState(
        lessonId = lessonId,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        playing = !inExercise,
        inExercise = inExercise,
        started = true,
    )

    private fun setFeed(fontScale: Float? = null) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                MoonglishTheme {
                    TodayScreen(state = feed, onRetry = {}, lessonState = lessonState, lessonActions = actions)
                }
            }
        }
        composeRule.onNode(exerciseOf(startPage)).assertIsDisplayed()
        assertEquals(listOf(startPage), settled)
    }

    private fun exerciseOf(page: Int) = hasTestTag(LessonTestTags.EXERCISE) and hasAnyAncestor(hasTestTag(lessonPage(page)))

    private fun panelScroll() =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(exerciseOf(startPage))

    private fun feedNode(): SemanticsNodeInteraction = composeRule.onNodeWithTag(TodayTestTags.FEED)

    /**
     * Deslizar para cima de [fromFraction] a [toFraction] da altura do feed. O padrão é o gesto do
     * Maestro e do QA (75% a 15% da tela). Confere que o dedo começa dentro do painel do exercício.
     */
    private fun swipeUpFromExercise(
        durationMillis: Long,
        fromFraction: Float = 0.75f,
        toFraction: Float = 0.15f,
    ) {
        val feedBounds = feedNode().getBoundsInRoot()
        val panel = composeRule.onNode(exerciseOf(startPage)).getBoundsInRoot()
        val startY = feedBounds.top + (feedBounds.bottom - feedBounds.top) * fromFraction
        assertTrue("início $startY fora do painel ${panel.top}..${panel.bottom}", startY > panel.top && startY < panel.bottom)
        feedNode().performTouchInput {
            val x = width / 2f
            swipe(start = Offset(x, height * fromFraction), end = Offset(x, height * toFraction), durationMillis = durationMillis)
        }
        composeRule.waitForIdle()
    }

    /** O feed encaixou em [page]: ela começa no topo (deslocamento 0) e a vizinha de cima saiu. */
    private fun assertSettledOn(page: Int) {
        val feedTop = feedNode().getBoundsInRoot().top
        assertEquals("página $page fora do encaixe", feedTop, composeRule.onNodeWithTag(lessonPage(page)).getBoundsInRoot().top)
        composeRule.onNodeWithTag(lessonPage(page)).assertIsDisplayed()
        composeRule.onNodeWithTag(lessonPage(page - 1)).assertIsNotDisplayed()
        composeRule
            .onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)
            .assert(hasContentDescription(context.getString(R.string.today_page_a11y, page + 1, feed.lessons.size)))
    }

    /** Rolagem do painel do exercício: posição e máximo, em px. */
    private fun panelRange(): ScrollAxisRange {
        val node = composeRule.onNode(panelScroll()).fetchSemanticsNode()
        return node.config[SemanticsProperties.VerticalScrollAxisRange]
    }

    private fun panelOffset(): Float = panelRange().value()

    @Test
    fun fastSwipeFromTheExercisePanelSettlesOnTheNextLesson() {
        setFeed()

        // O gesto do QA: 75% a 15% da tela em 400 ms.
        swipeUpFromExercise(durationMillis = 400)

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    @Test
    fun flickFromTheExercisePanelSettlesOnTheNextLesson() {
        setFeed()

        swipeUpFromExercise(durationMillis = 200)

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    @Test
    fun slowSwipeFromTheExercisePanelSettlesOnTheNextLessonWithoutSkippingOne() {
        setFeed()

        swipeUpFromExercise(durationMillis = 1_500)

        assertSettledOn(startPage + 1)
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsNotDisplayed()
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /**
     * A causa do bug: com o dedo ainda na tela e a página seguinte já passada da metade, o feed não
     * dá a página como encaixada. O painel do exercício, dono do gesto, continua na tela até soltar,
     * e só então o feed encaixa (igual ao arrasto fora do painel).
     */
    @Test
    fun holdingTheFingerPastHalfKeepsThePanelThatOwnsTheGestureUntilRelease() {
        setFeed()

        feedNode().performTouchInput {
            down(Offset(width / 2f, height * 0.75f))
            repeat(HOLD_STEPS) { moveBy(Offset(0f, -height * HOLD_STEP)) }
        }
        composeRule.waitForIdle()
        // A posição do trecho muda com o dedo parado e a tela recompõe: nada encaixa por isso.
        composeRule.runOnIdle { lessonState = lessonState.copy(active = lessonState.active?.copy(positionMs = 1_000)) }
        composeRule.waitForIdle()

        composeRule.onNode(exerciseOf(startPage)).assertExists()
        assertEquals(listOf(startPage), settled)

        feedNode().performTouchInput { up() }
        composeRule.waitForIdle()

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /** Tela baixa com fonte grande: o painel fica com 136 dp e o conteúdo dele passa disso. */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun nestedPanelScrollsFirstAndAtTheEdgeTheNextDragMovesTheFeed() {
        setFeed(fontScale = LARGE_FONT)
        val overflow = panelRange().maxValue()
        assertTrue("o conteúdo do painel deveria passar do espaço (máximo $overflow px)", overflow > 0f)
        val feedHeight = feedNode().getBoundsInRoot().let { it.bottom - it.top }
        val panel = composeRule.onNode(exerciseOf(startPage)).getBoundsInRoot()
        val from = (panel.top + (panel.bottom - panel.top) * PANEL_TOUCH_POINT) / feedHeight
        // Arrastos curtos, menores que um terço da página: rolam o painel até a borda e o feed
        // continua encaixado na mesma lição.
        val shortDrag = with(composeRule.density) { overflow.toDp() } / feedHeight * SHORT_DRAG_SHARE
        var drags = 0
        while (panelOffset() < overflow && drags < MAX_SHORT_DRAGS) {
            swipeUpFromExercise(durationMillis = 400, fromFraction = from, toFraction = from - shortDrag)
            assertTrue("o painel deveria rolar com o arrasto", panelOffset() > 0f)
            assertSettledOn(startPage)
            drags++
        }
        assertEquals(overflow, panelOffset(), 0.5f)
        assertEquals(listOf(startPage), settled)

        // Na borda, o arrasto seguinte no painel move o feed, que encaixa na lição seguinte.
        swipeUpFromExercise(durationMillis = 400, fromFraction = from, toFraction = from - FEED_DRAG)

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    private operator fun Dp.div(other: Dp): Float = value / other.value

    private companion object {
        const val LARGE_FONT = 3f
        const val PANEL_TOUCH_POINT = 0.8f
        const val SHORT_DRAG_SHARE = 0.4f
        const val MAX_SHORT_DRAGS = 6
        const val FEED_DRAG = 0.7f

        /** 30 passos de 2% da altura: o dedo fica parado com a página seguinte a 60% da tela. */
        const val HOLD_STEPS = 30
        const val HOLD_STEP = 0.02f
    }
}
