package com.moonglish.app.feature.progress

import android.content.Context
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
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
import com.moonglish.app.feature.today.StreakIdentityTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Progresso (S-07) com a identidade nova (06b; entrega.md, seção 5): com dados (o disco da chama aceso e a
 * pílula "Ver sequência", fora da leitura), vazio (o cartão com o Lumi feliz e a chama apagada com 0), carregando
 * (esqueleto), erro sem números (o Lumi pensando no lugar do ícone), erro com números e offline (o aviso com o
 * símbolo próprio). A animação do bloco da sequência só quando ela subiu desde a última vez que o Progresso a
 * mostrou; com "Remover animações", o estado final na hora.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ProgressIdentityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val streak = StreakSummary(current = 5, longest = 12, freezes = 1)
    private val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
    private val zero = ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)

    private fun text(id: Int) = context.getString(id)

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun setScreen(
        state: ProgressUiState,
        shown: ShownNumbers = ShownNumbers.inMemory(),
    ) {
        composeRule.setContent {
            // Como o ProgressViewModel (06e): o último número lido por Flow, e o de agora guardado depois da leitura.
            val last by remember { shown.lastShown(ShownNumbers.PROGRESS_STREAK) }
                .collectAsStateWithLifecycle(shown.lastShownNow(ShownNumbers.PROGRESS_STREAK))
            MoonglishTheme {
                ProgressScreen(
                    state = state,
                    onRetry = {},
                    onOpenStreak = {},
                    onSeeTodayLessons = {},
                    streakShown = last,
                    onStreakShown = { shown.markShown(ShownNumbers.PROGRESS_STREAK, it) },
                )
            }
        }
    }

    @Test
    fun withDataTheFlameIsLitAndThePillIsNotRead() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))
        composeRule.waitForIdle()
        assertTrue(exists(StreakIdentityTestTags.FLAME_LIT))
        // A pílula "Ver sequência" fica fora da leitura: o bloco já diz "Abre a sequência".
        assertTrue(
            composeRule
                .onAllNodes(hasText(text(R.string.progress_streak_open)), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        composeRule.onNodeWithTag(ProgressTestTags.STREAK).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theEmptyStateShowsTheHappyLumiAndTheFlameOff() {
        setScreen(
            ProgressUiState.Numbers(streak = StreakSummary.NEW_LEARNER, totals = zero, intro = ProgressIntro.EXPLAIN_WITH_TODAY),
        )
        composeRule.waitForIdle()
        assertTrue(exists(ProgressTestTags.INTRO))
        assertTrue("o Lumi feliz parado no cartão", exists(MascotTestTags.still(MascotExpression.HAPPY)))
        assertTrue(exists(ProgressTestTags.TODAY_ACTION))
        assertTrue(exists(StreakIdentityTestTags.FLAME_OFF))
        assertFalse("sequência 0: chama apagada", exists(StreakIdentityTestTags.FLAME_LIT))
    }

    @Test
    fun loadingShowsTheSkeleton() {
        setScreen(ProgressUiState.Loading)
        composeRule.waitForIdle()
        assertTrue(exists(ProgressTestTags.LOADING))
        assertTrue(exists(ProgressTestTags.skeleton(ProgressTestTags.STREAK)))
    }

    @Test
    fun anErrorWithoutNumbersShowsTheThinkingLumi() {
        setScreen(ProgressUiState.Error)
        composeRule.waitForIdle()
        assertTrue(exists(ProgressTestTags.ERROR))
        assertTrue("o Lumi pensando no lugar do ícone de erro", exists(MascotTestTags.still(MascotExpression.THINKING)))
        composeRule.onNodeWithTag(ProgressTestTags.ERROR_RETRY).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
    }

    @Test
    fun anErrorWithNumbersShowsTheNoticeWithRetry() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals, notice = ProgressStaleNotice.ERROR))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ProgressTestTags.STALE).assert(hasText(text(R.string.progress_stale_error)))
        assertTrue(exists(ProgressTestTags.STALE_RETRY))
    }

    @Test
    fun offlineShowsTheNoticeWithoutRetry() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals, notice = ProgressStaleNotice.OFFLINE))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ProgressTestTags.STALE).assert(hasText(text(R.string.progress_stale_offline)))
        assertFalse(exists(ProgressTestTags.STALE_RETRY))
    }

    @Test
    fun theStreakBlockAnimatesOnlyWhenItWentUpSinceLastShown() {
        val shown = ShownNumbers.inMemory().apply { markShown(ShownNumbers.PROGRESS_STREAK, 4) }
        composeRule.mainClock.autoAdvance = false
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals), shown)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(100)
        assertTrue("no começo, o número antigo", daysOnScreen().contains(days(4)))
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(days(5)), daysOnScreen())
        assertEquals(5, shown.last(ShownNumbers.PROGRESS_STREAK))

        // Abrir de novo sem mudança não anima.
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun withoutARiseTheNumberIsFinalRightAway() {
        val shown = ShownNumbers.inMemory().apply { markShown(ShownNumbers.PROGRESS_STREAK, 5) }
        composeRule.mainClock.autoAdvance = false
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals), shown)
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(listOf(days(5)), daysOnScreen())
    }

    private fun days(count: Int): String = context.resources.getQuantityString(R.plurals.progress_streak_days, count, count)

    /** O número de dias desenhado agora no bloco (o leitor de tela lê o bloco inteiro, não este texto). */
    private fun daysOnScreen(): List<String> =
        composeRule
            .onAllNodes(hasTestTag(ProgressTestTags.value(ProgressTestTags.STREAK)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrElseNullable(ProgressShownText) { null } }
}
