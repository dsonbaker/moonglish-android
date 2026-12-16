package com.moonglish.app.feature.progress

import android.content.Context
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.testing.hasTextLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Componentes, ticket 06 (P7), C2: na S-07 o título "Progresso" fica dentro da tela, sem a `LargeTopAppBar`. É o
 * primeiro item do conteúdo que rola, no estilo do título expandido de antes (`headlineMedium`), lido como cabeçalho,
 * com o topo `space.md` abaixo da barra de status (com a barra grande eram uns 100 dp), no mesmo lugar carregando, com
 * erro, sem dados e com dados; ao rolar, sobe e sai da tela junto com o conteúdo.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class ProgressScreenTitleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val streak = StreakSummary(current = 5, longest = 12, freezes = 1)
    private val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
    private val zero = ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)

    private val withData = ProgressUiState.Numbers(streak = streak, totals = totals)
    private val empty =
        ProgressUiState.Numbers(streak = StreakSummary.NEW_LEARNER, totals = zero, intro = ProgressIntro.EXPLAIN_WITH_TODAY)

    private var state by mutableStateOf<ProgressUiState>(ProgressUiState.Loading)
    private lateinit var composeView: View
    private lateinit var screenTitleStyle: TextStyle

    private fun setScreen(initial: ProgressUiState) {
        state = initial
        composeRule.setContent {
            composeView = LocalView.current
            MoonglishTheme {
                screenTitleStyle = MaterialTheme.typography.headlineMedium
                ProgressScreen(state = state, onRetry = {}, onOpenStreak = {}, onSeeTodayLessons = {})
            }
        }
        composeRule.waitForIdle()
    }

    /** Uma barra de status de [STATUS_BAR] no topo, como no aparelho em tela cheia (edge-to-edge). */
    private fun applyStatusBar() {
        val statusPx = with(composeRule.density) { STATUS_BAR.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                    .build(),
            )
        }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    /** O estilo com que o texto de [tag] foi desenhado. */
    private fun drawnStyle(tag: String): TextStyle {
        val layout = mutableListOf<TextLayoutResult>()
        val getLayout = composeRule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        getLayout.action?.invoke(layout)
        return layout.single().layoutInput.style
    }

    @Test
    fun theTitleIsAHeadingInTheStyleOfTheExpandedBarTitle() {
        setScreen(withData)

        composeRule
            .onNodeWithTag(ProgressTestTags.TITLE)
            .assertIsDisplayed()
            .assert(isHeading())
            .assert(hasTextLabel(context.getString(R.string.progress_title)))
        val drawn = drawnStyle(ProgressTestTags.TITLE)
        assertEquals(screenTitleStyle.fontSize, drawn.fontSize)
        assertEquals(screenTitleStyle.fontWeight, drawn.fontWeight)
        // Só um cabeçalho "Progresso": não sobrou título numa barra.
        val headings = composeRule.onAllNodes(isHeading() and hasText(context.getString(R.string.progress_title)))
        assertEquals(1, headings.fetchSemanticsNodes().size)
    }

    @Test
    fun theTitleSits16DpBelowTheStatusBarInTheSamePlaceInEveryState() {
        setScreen(ProgressUiState.Loading)
        applyStatusBar()
        val screen = bounds(ProgressTestTags.SCREEN)
        val expectedTop = screen.top + STATUS_BAR + MoonglishSpacing.md

        val states =
            listOf(
                "carregando" to ProgressUiState.Loading,
                "erro" to ProgressUiState.Error,
                "sem dados" to empty,
                "com dados" to withData,
                "números antigos" to withData.copy(notice = ProgressStaleNotice.OFFLINE),
            )
        states.forEach { (name, shown) ->
            state = shown
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ProgressTestTags.TITLE).assertIsDisplayed().assert(isHeading())
            val title = bounds(ProgressTestTags.TITLE)
            assertEquals("topo do título ($name)", expectedTop.value, title.top.value, DP_TOLERANCE)
            assertTrue("no máximo 16 dp abaixo da barra de status ($name)", title.top - (screen.top + STATUS_BAR) <= MAX_GAP)
            assertEquals("margem lateral ($name)", (screen.left + MoonglishSpacing.md).value, title.left.value, DP_TOLERANCE)
        }
    }

    @Test
    fun loadingAndErrorSitBelowTheTitle() {
        setScreen(ProgressUiState.Loading)
        assertTrue(bounds(ProgressTestTags.LOADING).top >= bounds(ProgressTestTags.TITLE).bottom)

        state = ProgressUiState.Error
        composeRule.waitForIdle()
        assertTrue(bounds(ProgressTestTags.ERROR).top >= bounds(ProgressTestTags.TITLE).bottom)
        composeRule.onNodeWithTag(ProgressTestTags.ERROR_RETRY).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp-xhdpi")
    fun scrollingTakesTheTitleOffScreenWithTheContent() {
        setScreen(withData.copy(notice = ProgressStaleNotice.ERROR))
        applyStatusBar()
        val titleBefore = bounds(ProgressTestTags.TITLE)
        val streakBefore = bounds(ProgressTestTags.STREAK)

        composeRule.onNodeWithTag(ProgressTestTags.REDUCTIONS_HELP).performScrollTo()
        composeRule.waitForIdle()

        val titleAfter = bounds(ProgressTestTags.TITLE)
        val streakAfter = bounds(ProgressTestTags.STREAK)
        val moved = titleBefore.top - titleAfter.top
        assertTrue("a tela rolou ($moved)", moved > 0.dp)
        assertEquals("o título sobe junto com o conteúdo", (streakBefore.top - streakAfter.top).value, moved.value, DP_TOLERANCE)
        composeRule.onNodeWithTag(ProgressTestTags.TITLE).assertIsNotDisplayed()
    }

    private companion object {
        /** Uma barra de status de aparelho com câmera no topo. */
        val STATUS_BAR = 32.dp

        /** O vão máximo entre a barra de status e o título (P7). */
        val MAX_GAP: Dp = 16.dp

        const val DP_TOLERANCE = 0.5f
    }
}
