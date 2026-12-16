package com.moonglish.app.feature.progress

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 06 do Progresso diário, subtarefa e (dono, 2026-12-12): os rótulos de lições concluídas e de
 * reduções entendidas concordam com o número do bloco, na tela e na leitura. Com 1, "1 lição concluída" e
 * "1 redução entendida"; com 0 e com 2 ou mais, o plural ("0 lições concluídas"), mesmo com o pt do CLDR
 * pondo o 0 na forma "um".
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ProgressTabPluralTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private var totals by mutableStateOf(totalsWith(lessons = 0, reductions = 0))

    private fun totalsWith(
        lessons: Int,
        reductions: Int,
    ) = ProgressTotals(xpWeek = 10, xpTotal = 10, lessonsCompleted = lessons, reductionsUnderstood = reductions)

    private fun setScreen() {
        composeRule.setContent {
            MoonglishTheme {
                ProgressScreen(
                    state = ProgressUiState.Numbers(streak = StreakSummary.NEW_LEARNER, totals = totals),
                    onRetry = {},
                    onOpenStreak = {},
                    onSeeTodayLessons = {},
                )
            }
        }
    }

    private fun show(
        lessons: Int,
        reductions: Int,
    ) {
        totals = totalsWith(lessons, reductions)
        composeRule.waitForIdle()
    }

    /** O rótulo que aparece escrito no bloco [block]. */
    private fun shownLabel(block: String): String? =
        composeRule
            .onNodeWithTag(ProgressTestTags.label(block), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config
            .getOrNull(ProgressShownText)

    private fun assertBlocks(
        lessonsLabel: String,
        reductionsLabel: String,
        lessons: Int,
        reductions: Int,
    ) {
        assertEquals(lessonsLabel, shownLabel(ProgressTestTags.LESSONS))
        assertEquals(reductionsLabel, shownLabel(ProgressTestTags.REDUCTIONS))
        composeRule.onNodeWithTag(ProgressTestTags.LESSONS).assert(hasContentDescription("$lessons $lessonsLabel"))
        composeRule.onNodeWithTag(ProgressTestTags.REDUCTIONS).assert(hasContentDescription("$reductions $reductionsLabel"))
    }

    @Test
    fun oneIsSingularOnScreenAndInTheReading() {
        setScreen()
        show(lessons = 1, reductions = 1)

        assertBlocks("lição concluída", "redução entendida", lessons = 1, reductions = 1)
    }

    @Test
    fun zeroIsPlural() {
        setScreen()
        show(lessons = 0, reductions = 0)

        assertBlocks("lições concluídas", "reduções entendidas", lessons = 0, reductions = 0)
    }

    @Test
    fun twoOrMoreArePlural() {
        setScreen()
        show(lessons = 2, reductions = 2)
        assertBlocks("lições concluídas", "reduções entendidas", lessons = 2, reductions = 2)

        show(lessons = 23, reductions = 1)
        assertBlocks("lições concluídas", "redução entendida", lessons = 23, reductions = 1)
    }

    @Test
    fun thePluralsCarryTheTextsOfTheDesign() {
        val resources = context.resources

        assertEquals("lição concluída", resources.getQuantityString(R.plurals.progress_lessons_done, pluralQuantity(1)))
        assertEquals("lições concluídas", resources.getQuantityString(R.plurals.progress_lessons_done, pluralQuantity(0)))
        assertEquals("lições concluídas", resources.getQuantityString(R.plurals.progress_lessons_done, pluralQuantity(2)))
        assertEquals("redução entendida", resources.getQuantityString(R.plurals.progress_reductions, pluralQuantity(1)))
        assertEquals("reduções entendidas", resources.getQuantityString(R.plurals.progress_reductions, pluralQuantity(0)))
        assertEquals("reduções entendidas", resources.getQuantityString(R.plurals.progress_reductions, pluralQuantity(2)))
    }
}
