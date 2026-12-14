package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Faixa do topo de Hoje com a identidade nova (06b; entrega.md, seção 3): a chama própria acesa com a
 * sequência de pé e apagada com 0 (também logo depois de recomeçar, Q5); as bolinhas da meta (0 de 3, 2 de 3)
 * e, com a meta cumprida, a lua cheia no lugar delas; a faixa anima só quando o número sobe, e com "Remover
 * animações" o estado novo aparece sem crescer nem subir. A leitura do leitor de tela não muda.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class TodayStripIdentityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun show(
        progress: () -> DailyGoalProgress,
        days: () -> Int,
        reducedMotion: Boolean = false,
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                DailyGoalStrip(progress(), streak = StripStreak(days(), onOpen = {}), reducedMotion = reducedMotion)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aNewLearnerSeesTheFlameOffAndThreeEmptyDots() {
        show(progress = { DailyGoalProgress(completed = 0, goal = 3, dayMet = false) }, days = { 0 })
        assertTrue(exists(StreakIdentityTestTags.FLAME_OFF))
        assertFalse("sequência 0: a chama apagada, cinza", exists(StreakIdentityTestTags.FLAME_LIT))
        (0..2).forEach { assertTrue("bolinha $it vazia", exists(StreakIdentityTestTags.goalDot(it, done = false))) }
        assertFalse(exists(StreakIdentityTestTags.GOAL_MOON))
        // A leitura não muda: "Sequência de 0 dias. Meta de hoje: 0 de 3 lições."
        val expected =
            context.getString(
                R.string.today_progress_a11y_join,
                context.resources.getQuantityString(R.plurals.today_progress_a11y_streak, 2, 0),
                context.resources.getQuantityString(R.plurals.today_goal_progress_a11y, 3, 0, 3),
            )
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STRIP)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(expected)))
    }

    @Test
    fun aStandingStreakKeepsTheFlameLitWithTheGoalOpen() {
        show(progress = { DailyGoalProgress(completed = 2, goal = 3, dayMet = false) }, days = { 5 })
        assertTrue("acesa, mesmo com a meta de hoje aberta", exists(StreakIdentityTestTags.FLAME_LIT))
        assertTrue(exists(StreakIdentityTestTags.goalDot(0, done = true)))
        assertTrue(exists(StreakIdentityTestTags.goalDot(1, done = true)))
        assertTrue(exists(StreakIdentityTestTags.goalDot(2, done = false)))
    }

    @Test
    fun theMetGoalShowsTheFullMoonInsteadOfTheDots() {
        show(progress = { DailyGoalProgress(completed = 3, goal = 3, dayMet = true) }, days = { 6 })
        assertTrue(exists(StreakIdentityTestTags.GOAL_MOON))
        assertFalse(exists(StreakIdentityTestTags.goalDot(0, done = true)))
        assertTrue(exists(StreakIdentityTestTags.FLAME_LIT))
    }

    @Test
    fun theStripAnimatesOnlyWhenTheNumberGoesUp() {
        val two = StripValues(days = 5, done = 2, reached = false)
        assertEquals(StripRise.DOT, StripMotion.rise(StripValues(5, 1, false), two))
        assertEquals(StripRise.MET, StripMotion.rise(two, StripValues(6, 3, true)))
        assertEquals(StripRise.IGNITE, StripMotion.rise(StripValues(0, 2, false), StripValues(1, 3, true)))
        assertNull("desceu: troca na hora", StripMotion.rise(two, StripValues(5, 1, false)))
        assertNull("igual: troca na hora", StripMotion.rise(two, two))
        assertEquals(700L, StripRise.DOT.end)
        assertEquals(850L, StripRise.MET.end)
        assertEquals(1_200L, StripRise.IGNITE.end)
    }

    @Test
    fun closingTheGoalTurnsTheDotsIntoTheMoonOverTime() {
        var progress by mutableStateOf(DailyGoalProgress(completed = 2, goal = 3, dayMet = false))
        var days by mutableStateOf(5)
        show(progress = { progress }, days = { days })
        composeRule.mainClock.autoAdvance = false
        progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true)
        days = 6
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(200)
        assertTrue("no começo, as bolinhas ainda estão lá, enchendo", exists(StreakIdentityTestTags.goalDot(2, done = true)))
        composeRule.mainClock.advanceTimeBy(1_000)
        assertFalse("no fim, só a lua", exists(StreakIdentityTestTags.goalDot(0, done = true)))
        assertTrue(exists(StreakIdentityTestTags.GOAL_MOON))
    }

    @Test
    fun goingDownChangesRightAway() {
        var progress by mutableStateOf(DailyGoalProgress(completed = 2, goal = 3, dayMet = false))
        show(progress = { progress }, days = { 5 })
        composeRule.mainClock.autoAdvance = false
        progress = DailyGoalProgress(completed = 1, goal = 3, dayMet = false)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(exists(StreakIdentityTestTags.goalDot(1, done = false)))
    }

    @Test
    fun withRemoveAnimationsTheNewStateAppearsWithoutGrowing() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var progress by mutableStateOf(DailyGoalProgress(completed = 2, goal = 3, dayMet = false))
        var days by mutableStateOf(0)
        show(progress = { progress }, days = { days }, reducedMotion = true)
        composeRule.mainClock.autoAdvance = false
        progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true)
        days = 1
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(50)
        assertTrue("a lua já no lugar", exists(StreakIdentityTestTags.GOAL_MOON))
        assertFalse("sem as bolinhas encolhendo", exists(StreakIdentityTestTags.goalDot(0, done = true)))
        assertTrue("a chama acesa, sem acender de baixo para cima", exists(StreakIdentityTestTags.FLAME_LIT))
    }
}
