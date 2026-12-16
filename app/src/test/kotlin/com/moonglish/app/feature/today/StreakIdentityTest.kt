package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Sequência (S-16) com a identidade nova (06b; entrega.md, seção 4): o disco da chama apagado com 0 e aceso
 * subindo; a semana com a lua cheia nos dias cumpridos e o cristal no dia protegido (congelamento usado); a
 * sequência perdida com `streak_restart`, sem culpa; a meta de hoje com as bolinhas (0 de 3, 2 de 3) ou a lua
 * (cumprida); os avisos de números antigos com o símbolo próprio. A animação só quando a sequência subiu desde a
 * última vez que o sheet a mostrou; com "Remover animações", o estado final na hora.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class StreakIdentityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val monday = LocalDate.parse("2026-12-07")

    private fun week(vararg states: StreakDayState): List<StreakWeekDay> =
        states.mapIndexed { index, state -> StreakWeekDay(monday.plusDays(index.toLong()), state) }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun text(id: Int): String = context.getString(id)

    private fun days(count: Int): String = context.resources.getQuantityString(R.plurals.streak_days, pluralQuantity(count), count)

    private fun show(
        summary: StreakSummary,
        goal: DailyGoalProgress = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
        status: ProgressSyncState = ProgressSyncState.FRESH,
        shown: ShownNumbers = ShownNumbers.inMemory(),
        reducedMotion: Boolean = false,
    ) {
        composeRule.setContent {
            // Como o TodayViewModel (06e): o último número lido por Flow, e o de agora guardado depois da leitura.
            val last by remember { shown.lastShown(ShownNumbers.STREAK_SHEET) }
                .collectAsStateWithLifecycle(shown.lastShownNow(ShownNumbers.STREAK_SHEET))
            MoonglishTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    StreakSheetContent(
                        summary = summary,
                        goal = goal,
                        status = status,
                        onRetry = {},
                        onClose = {},
                        reducedMotion = reducedMotion,
                        shown = last,
                        onShown = { shown.markShown(ShownNumbers.STREAK_SHEET, it) },
                    )
                }
            }
        }
    }

    private val rest = arrayOf(StreakDayState.FUTURE, StreakDayState.FUTURE, StreakDayState.FUTURE)

    @Test
    fun streakZeroShowsTheFlameOffAndTheStartingPhrase() {
        show(
            StreakSummary(
                current = 0,
                longest = 0,
                freezes = 1,
                week = week(StreakDayState.NONE, StreakDayState.NONE, StreakDayState.NONE, StreakDayState.TODAY, *rest),
            ),
        )
        composeRule.waitForIdle()
        assertTrue(exists(StreakIdentityTestTags.FLAME_OFF))
        assertFalse(exists(StreakIdentityTestTags.FLAME_LIT))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_EMPTY).assert(hasText(text(R.string.streak_empty_zero)))
        assertTrue("hoje com o anel", exists(StreakTestTags.day(3, StreakDayState.TODAY)))
    }

    @Test
    fun aRisingStreakIsLitWithTheMoonOnMetDays() {
        show(
            StreakSummary(
                current = 5,
                longest = 12,
                freezes = 1,
                week = week(StreakDayState.MET, StreakDayState.MET, StreakDayState.MET, StreakDayState.TODAY, *rest),
            ),
            goal = DailyGoalProgress(completed = 2, goal = 3, dayMet = false),
        )
        composeRule.waitForIdle()
        assertTrue(exists(StreakIdentityTestTags.FLAME_LIT))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days(5)))
        assertTrue("2 de 3: duas cheias", exists(StreakIdentityTestTags.goalDot(1, done = true)))
        assertTrue(exists(StreakIdentityTestTags.goalDot(2, done = false)))
        assertFalse("sem frase com a sequência de pé", exists(StreakTestTags.SHEET_EMPTY))
    }

    @Test
    fun theGoalLineShowsZeroOfThreeAndTheMoonWhenMet() {
        show(StreakSummary(current = 3, longest = 3, freezes = 1), goal = DailyGoalProgress(completed = 0, goal = 3, dayMet = false))
        composeRule.waitForIdle()
        (0..2).forEach { assertTrue(exists(StreakIdentityTestTags.goalDot(it, done = false))) }
    }

    @Test
    fun theMetGoalLineShowsTheMoon() {
        show(StreakSummary(current = 4, longest = 4, freezes = 1), goal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_TODAY_GOAL).assert(hasText(text(R.string.streak_today_goal_met)))
        assertTrue(exists(StreakIdentityTestTags.GOAL_MOON))
    }

    @Test
    fun aFreezeUsedShowsTheCrystalOnTheProtectedDay() {
        show(
            StreakSummary(
                current = 5,
                longest = 12,
                freezes = 0,
                week = week(StreakDayState.MET, StreakDayState.PROTECTED, StreakDayState.MET, StreakDayState.TODAY, *rest),
            ),
        )
        composeRule.waitForIdle()
        assertTrue(exists(StreakTestTags.day(1, StreakDayState.PROTECTED)))
        assertTrue("o lugar vago é só o anel", exists(StreakTestTags.freezeSlot(0, filled = false)))
        assertTrue(exists(StreakIdentityTestTags.FLAME_LIT))
    }

    @Test
    fun aLostStreakRestartsWithoutBlame() {
        show(
            StreakSummary(
                current = 0,
                longest = 12,
                freezes = 0,
                week = week(StreakDayState.NONE, StreakDayState.NONE, StreakDayState.NONE, StreakDayState.TODAY, *rest),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_EMPTY).assert(hasText(text(R.string.streak_restart)))
        assertTrue("a chama apagada, como a de quem começa", exists(StreakIdentityTestTags.FLAME_OFF))
        assertFalse(exists(StreakIdentityTestTags.FLAME_LIT))
        assertTrue("dias passados só com o nome", exists(StreakTestTags.day(0, StreakDayState.NONE)))
    }

    @Test
    fun theStaleNoticesUseTheTextAndOnlyTheErrorRetries() {
        show(StreakSummary(current = 5, longest = 12, freezes = 1), status = ProgressSyncState.FAILED)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_STALE).assert(hasText(text(R.string.progress_stale_error)))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_RETRY).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theOfflineNoticeHasNoRetry() {
        show(StreakSummary(current = 5, longest = 12, freezes = 1), status = ProgressSyncState.OFFLINE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_STALE).assert(hasText(text(R.string.progress_stale_offline)))
        assertFalse(exists(StreakTestTags.SHEET_RETRY))
    }

    @Test
    fun itAnimatesWhenTheStreakWentUpSinceItWasLastShown() {
        val shown = ShownNumbers.inMemory().apply { markShown(ShownNumbers.STREAK_SHEET, 4) }
        composeRule.mainClock.autoAdvance = false
        show(StreakSummary(current = 5, longest = 12, freezes = 1), shown = shown)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days(4)))
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days(5)))
        assertEquals("guarda o número mostrado", 5, shown.last(ShownNumbers.STREAK_SHEET))
    }

    @Test
    fun itDoesNotAnimateWithoutARise() {
        val shown = ShownNumbers.inMemory().apply { markShown(ShownNumbers.STREAK_SHEET, 5) }
        composeRule.mainClock.autoAdvance = false
        show(StreakSummary(current = 5, longest = 12, freezes = 1), shown = shown)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days(5)))
    }

    @Test
    fun withRemoveAnimationsTheFinalStateShowsRightAway() {
        val shown = ShownNumbers.inMemory().apply { markShown(ShownNumbers.STREAK_SHEET, 4) }
        composeRule.mainClock.autoAdvance = false
        show(StreakSummary(current = 5, longest = 12, freezes = 1), shown = shown, reducedMotion = true)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days(5)))
        assertTrue(exists(StreakIdentityTestTags.FLAME_LIT))
    }
}
