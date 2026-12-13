package com.moonglish.app.feature.today

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 05e: o que o TalkBack recebe na S-11, olhado no [AccessibilityNodeInfo] de verdade da View do Compose (o que
 * o uiautomator e o TalkBack veem), não só na semântica mesclada. O nó do título traz, na descrição, o título
 * e os valores finais de XP, Acertos e Tempo (na meta cumprida, também a meta e a sequência), em todas as
 * variações. Os cartões não são lidos de novo e o número que conta não é lido.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonCompletedAccessibilityNodeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var view: View

    @Before
    fun turnOnTheScreenReader() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        shadowOf(manager).setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
    }

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun showS11(
        result: LessonResult,
        xp: Int = 20,
        firstLesson: Boolean = false,
        goal: DailyGoalOutcome? = null,
        completedBadge: Boolean = false,
    ) {
        composeRule.setContent {
            view = LocalView.current
            MoonglishTheme(darkTheme = true) {
                LessonCompletedLayout(
                    result = result,
                    delivery = null,
                    reduction = null,
                    onNextLesson = {},
                    completedBadge = completedBadge,
                    xpEarned = xp,
                    goal = goal,
                    firstLesson = firstLesson,
                    lessonTimeMillis = 84_000,
                    reducedMotion = true,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val provider get() = requireNotNull(view.accessibilityNodeProvider) { "a View do Compose expõe a árvore de acessibilidade" }

    /** O nó virtual que o Compose entrega ao TalkBack para a tag [tag]. */
    private fun node(tag: String): AccessibilityNodeInfo {
        val id = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().id
        return requireNotNull(provider.createAccessibilityNodeInfo(id))
    }

    /** O que o TalkBack fala de um nó: a descrição, ou o texto sem ela. */
    private fun AccessibilityNodeInfo.spoken(): String = (contentDescription ?: text)?.toString().orEmpty()

    private fun AccessibilityNodeInfo.area(): Int {
        val rect = Rect()
        getBoundsInScreen(rect)
        return rect.width() * rect.height()
    }

    /**
     * O que o TalkBack lê no título: ele junta o que está nele, então fala o próprio nó e cada filho que
     * está de fato na árvore do Android (nó criado e com tamanho na tela), na ordem.
     */
    private fun titleRead(): String {
        val semantics = composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE, useUnmergedTree = true).fetchSemanticsNode()
        val title = requireNotNull(provider.createAccessibilityNodeInfo(semantics.id))
        val children =
            semantics.children.mapNotNull { child -> provider.createAccessibilityNodeInfo(child.id)?.takeIf { it.area() > 0 } }
        return (listOf(title) + children).map { it.spoken() }.filter { it.isNotEmpty() }.joinToString(", ")
    }

    private val time = "Tempo: 1 minuto e 24 segundos"

    private fun assertTitleReads(vararg parts: String) {
        val read = titleRead()
        parts.forEach { part -> assertTrue("o título lê \"$part\": \"$read\"", part in read) }
    }

    /** Os cartões não são lidos de novo: nem texto, nem descrição (o número que conta também não). */
    private fun assertCardsAreNotReadAgain() {
        val cards = listOf(LessonCelebrationTestTags.STAT_XP, LessonCelebrationTestTags.STAT_CORRECT, LessonCelebrationTestTags.STAT_TIME)
        cards.forEach { tag ->
            val card = node(tag)
            assertEquals("$tag sem leitura própria", "", card.spoken())
        }
    }

    @Test
    fun theCommonLessonTitleReadsXpCorrectAndTime() {
        showS11(LessonResult(correctCount = 1, total = 2))
        assertTitleReads(text(R.string.done_title), text(R.string.done_xp, 20), text(R.string.done_score, 1, 2), time)
        assertEquals(
            "${text(R.string.done_title)}, ${text(R.string.done_xp, 20)}, ${text(R.string.done_score, 1, 2)}, $time",
            titleRead(),
        )
        assertCardsAreNotReadAgain()
    }

    @Test
    fun thePerfectLessonTitleReadsTheValues() {
        showS11(LessonResult(correctCount = 2, total = 2))
        assertTitleReads(text(R.string.done_title_perfect), text(R.string.done_xp, 20), text(R.string.done_score, 2, 2), time)
        assertCardsAreNotReadAgain()
    }

    @Test
    fun theFirstLessonTitleReadsTheValues() {
        showS11(LessonResult(correctCount = 2, total = 2), firstLesson = true)
        assertTitleReads(text(R.string.done_title_first), text(R.string.done_xp, 20), text(R.string.done_score, 2, 2), time)
        assertCardsAreNotReadAgain()
    }

    @Test
    fun theRedoneLessonTitleReadsZeroXp() {
        showS11(LessonResult(correctCount = 1, total = 2), xp = 0, completedBadge = true)
        assertTitleReads(text(R.string.done_title), text(R.string.done_xp, 0), text(R.string.done_score, 1, 2), time)
        assertCardsAreNotReadAgain()
    }

    @Test
    fun theGoalMetTitleReadsTheGoalTheStreakAndTheValues() {
        showS11(
            LessonResult(correctCount = 1, total = 2),
            goal = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 5, streakBefore = 4),
        )
        val count = context.resources.getQuantityString(R.plurals.done_goal_met_count, 3, 3, 3)
        val streak = context.resources.getQuantityString(R.plurals.done_goal_met_streak_a11y, 5, 5)
        assertTitleReads(
            text(R.string.done_goal_met_title),
            count,
            streak,
            text(R.string.done_xp, 20),
            text(R.string.done_score, 1, 2),
            time,
        )
        assertCardsAreNotReadAgain()
    }

    @Test
    fun theGoalMetTitleWithoutStreakReadsTheGoalAndTheValues() {
        // Sem sequência (streak nulo), os valores dos cartões vêm na leitura da meta "3 de 3 lições hoje".
        showS11(
            LessonResult(correctCount = 1, total = 2),
            goal = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = null),
        )
        val count = context.resources.getQuantityString(R.plurals.done_goal_met_count, 3, 3, 3)
        assertTitleReads(text(R.string.done_goal_met_title), count, text(R.string.done_xp, 20), text(R.string.done_score, 1, 2), time)
        assertEquals(
            "${text(R.string.done_goal_met_title)}, $count, ${text(R.string.done_xp, 20)}, ${text(R.string.done_score, 1, 2)}, $time",
            titleRead(),
        )
        assertCardsAreNotReadAgain()
    }
}
