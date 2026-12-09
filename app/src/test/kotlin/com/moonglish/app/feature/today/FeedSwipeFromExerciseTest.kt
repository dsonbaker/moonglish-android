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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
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
 *
 * Decisão P29 do ticket 04 (gesto de feed de vídeo): sem rolagem no painel, ou com ele já na borda,
 * o gesto a partir dele é igual ao do resto da página e um deslize curto e rápido troca de lição
 * (P29b). Com o conteúdo do painel maior que o espaço, o arrasto que começa rolando o painel fica
 * nele até soltar, sem mover o feed nem passar a velocidade que sobra; na borda, o arrasto seguinte
 * move o feed (P29c).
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
                        // Só a lição em que o feed abre já está no exercício, com o exercício de
                        // escolha do contrato no painel (ticket 05).
                        LessonFeedState(
                            details = mapOf(id to LessonDetailState.Loaded(lessonDetail(id = id))),
                            activeLessonId = id,
                            active = session(id, inExercise = settled.size == 1),
                        )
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

    /**
     * O feed encaixou em [page]: ela começa no topo (deslocamento 0) e a vizinha de cima saiu. O topo
     * da página é lido sem o recorte do pager, que prende os limites recortados ao topo do feed.
     */
    private fun assertSettledOn(page: Int) {
        val feedTop = feedNode().getBoundsInRoot().top
        assertEquals("página $page fora do encaixe", feedTop, pageTop(page))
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

    /** Tela baixa com fonte grande: o exercício de escolha passa do espaço da parte que rola do painel. */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun nestedPanelScrollsFirstAndAtTheEdgeTheNextDragMovesTheFeed() {
        setFeed(fontScale = LARGE_FONT)
        val overflow = panelRange().maxValue()
        assertTrue("o conteúdo do painel deveria passar do espaço (máximo $overflow px)", overflow > 0f)
        val feedHeight = feedNode().getBoundsInRoot().let { it.bottom - it.top }
        val panel = composeRule.onNode(panelScroll()).getBoundsInRoot()
        val from = (panel.top + (panel.bottom - panel.top) * PANEL_TOUCH_POINT) / feedHeight
        // Arrastos curtos, menores que um terço da página: rolam o painel até a borda e o feed
        // continua encaixado na mesma lição. O último passa da borda e, pelo P29c, o resto dele
        // fica no painel.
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

    /**
     * P29b: o painel do exercício cabe no espaço (sem rolagem). Um deslize curto e rápido a partir
     * dele, 30% da tela em 100 ms, troca de lição pelo limite de velocidade padrão do pager, como
     * acima do painel. Antes do P29b, a velocidade do deslize no painel era descartada e o feed
     * voltava para a mesma lição.
     */
    @Test
    fun quickFlickFromThePanelWithoutScrollChangesLesson() {
        setFeed()
        assertEquals("o painel não deveria ter rolagem nesta tela", 0f, panelRange().maxValue(), 0f)

        swipeUpFromExercise(durationMillis = QUICK_FLICK_MS, fromFraction = 0.75f, toFraction = 0.75f - QUICK_FLICK)

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /** Referência do C1: o mesmo deslize curto e rápido acima do painel (no vídeo) troca de lição. */
    @Test
    fun quickFlickAboveThePanelChangesLesson() {
        setFeed()
        val feedBounds = feedNode().getBoundsInRoot()
        val panel = composeRule.onNode(exerciseOf(startPage)).getBoundsInRoot()
        val from = 0.35f
        val startY = feedBounds.top + (feedBounds.bottom - feedBounds.top) * from
        assertTrue("início $startY deveria ficar acima do painel ${panel.top}", startY < panel.top)

        feedNode().performTouchInput {
            val x = width / 2f
            swipe(Offset(x, height * from), Offset(x, height * (from - QUICK_FLICK)), durationMillis = QUICK_FLICK_MS)
        }
        composeRule.waitForIdle()

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /**
     * P29c: o arrasto começa com o painel no topo, então ele rola o painel. O dedo passa da borda e
     * solta rápido: o feed não se move em nenhum momento, nem com a velocidade que sobra.
     */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun dragThatStartsScrollingThePanelNeverMovesTheFeed() {
        setFeed(fontScale = LARGE_FONT)
        val overflow = panelRange().maxValue()
        assertTrue("o conteúdo do painel deveria passar do espaço (máximo $overflow px)", overflow > 0f)
        assertEquals(0f, panelOffset(), 0f)
        val from = panelTouchFraction()

        // Um arrasto só, bem maior que a rolagem do painel: a primeira parte leva o painel à borda.
        feedNode().performTouchInput {
            down(Offset(width / 2f, height * from))
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -height * DRAG_STEP)) }
        }
        composeRule.waitForIdle()
        assertEquals("o painel deveria chegar à borda neste arrasto", overflow, panelOffset(), 0.5f)
        assertFeedDidNotMove()

        // O mesmo arrasto continua depois da borda e solta rápido.
        feedNode().performTouchInput { repeat(MORE_DRAG_STEPS) { moveBy(Offset(0f, -height * DRAG_STEP)) } }
        composeRule.waitForIdle()
        assertFeedDidNotMove()
        composeRule.mainClock.autoAdvance = false
        feedNode().performTouchInput { up() }
        repeat(RELEASE_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            assertFeedDidNotMove()
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertSettledOn(startPage)
        assertEquals(overflow, panelOffset(), 0.5f)
        assertEquals(listOf(startPage), settled)
    }

    /**
     * P29c: com o painel já na borda, o arrasto seguinte a partir dele move o feed junto com o dedo
     * e, ao soltar, o feed encaixa na próxima lição inteira.
     */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun nextDragWithThePanelAtTheEdgeMovesTheFeed() {
        setFeed(fontScale = LARGE_FONT)
        val overflow = panelRange().maxValue()
        assertTrue("o conteúdo do painel deveria passar do espaço (máximo $overflow px)", overflow > 0f)
        val from = panelTouchFraction()

        // Primeiro arrasto: rola o painel até a borda e o feed fica na mesma lição.
        swipeUpFromExercise(durationMillis = 400, fromFraction = from, toFraction = from - FEED_DRAG)
        assertEquals(overflow, panelOffset(), 0.5f)
        assertSettledOn(startPage)
        assertEquals(listOf(startPage), settled)

        // Arrasto seguinte: o feed acompanha o dedo, e o painel fica na borda.
        val feedTop = feedNode().getBoundsInRoot().top
        feedNode().performTouchInput {
            down(Offset(width / 2f, height * from))
            repeat(HOLD_STEPS) { moveBy(Offset(0f, -height * HOLD_STEP)) }
        }
        composeRule.waitForIdle()
        val movedTop = pageTop(startPage)
        assertTrue("o feed deveria seguir o dedo (topo da página $movedTop, feed $feedTop)", movedTop < feedTop)
        composeRule.onNodeWithTag(lessonPage(startPage + 1)).assertIsDisplayed()
        assertEquals(overflow, panelOffset(), 0.5f)
        assertEquals(listOf(startPage), settled)

        feedNode().performTouchInput { up() }
        composeRule.waitForIdle()

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /** P29b na borda: com o painel já no fim, o deslize curto e rápido a partir dele troca de lição. */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun quickFlickFromThePanelAtTheEdgeChangesLesson() {
        setFeed(fontScale = LARGE_FONT)
        val overflow = panelRange().maxValue()
        assertTrue("o conteúdo do painel deveria passar do espaço (máximo $overflow px)", overflow > 0f)
        val from = panelTouchFraction()
        swipeUpFromExercise(durationMillis = 400, fromFraction = from, toFraction = from - FEED_DRAG)
        assertEquals(overflow, panelOffset(), 0.5f)
        assertSettledOn(startPage)

        swipeUpFromExercise(durationMillis = QUICK_FLICK_MS, fromFraction = from, toFraction = from - QUICK_FLICK)

        assertSettledOn(startPage + 1)
        assertEquals(listOf(startPage, startPage + 1), settled)
    }

    /**
     * Ponto de toque na parte que rola do painel do exercício, como fração da altura do feed. O botão
     * do rodapé ("Conferir resposta") fica fixo fora da rolagem (seção 10) e não é ponto de arrasto do painel.
     */
    private fun panelTouchFraction(): Float {
        val feedBounds = feedNode().getBoundsInRoot()
        val panel = composeRule.onNode(panelScroll()).getBoundsInRoot()
        return (panel.top + (panel.bottom - panel.top) * PANEL_TOUCH_POINT - feedBounds.top) / (feedBounds.bottom - feedBounds.top)
    }

    /** Topo da página [page] sem o recorte do pager. */
    private fun pageTop(page: Int) = composeRule.onNodeWithTag(lessonPage(page)).getUnclippedBoundsInRoot().top

    /** O feed continua na página de início: topo no topo do feed e a seguinte fora da tela. */
    private fun assertFeedDidNotMove() {
        val feedTop = feedNode().getBoundsInRoot().top
        assertEquals("o feed se moveu", feedTop, pageTop(startPage))
        composeRule.onNodeWithTag(lessonPage(startPage + 1)).assertIsNotDisplayed()
    }

    private operator fun Dp.div(other: Dp): Float = value / other.value

    private companion object {
        /** A maior escala de fonte do sistema (200%, Android 14+). */
        const val LARGE_FONT = 2f
        const val PANEL_TOUCH_POINT = 0.8f
        const val SHORT_DRAG_SHARE = 0.4f
        const val MAX_SHORT_DRAGS = 6
        const val FEED_DRAG = 0.7f

        /** Deslize curto e rápido do C1: 30% da tela em 100 ms. */
        const val QUICK_FLICK = 0.3f
        const val QUICK_FLICK_MS = 100L

        /**
         * Arrasto longo do P29c, um passo de 5% da altura a cada quadro de evento: 14 passos (70%,
         * mais que a rolagem do painel com o exercício de escolha) e mais 2 depois da borda, soltando
         * em movimento, sem o dedo sair do feed.
         */
        const val DRAG_STEPS = 14
        const val MORE_DRAG_STEPS = 2
        const val DRAG_STEP = 0.05f

        /** Quadros conferidos depois de soltar: mais que a animação de encaixe do pager. */
        const val RELEASE_FRAMES = 90

        /** 30 passos de 2% da altura: o dedo fica parado com a página seguinte a 60% da tela. */
        const val HOLD_STEPS = 30
        const val HOLD_STEP = 0.02f
    }
}
