package com.moonglish.app.feature.progress

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 06 do Progresso diário, C3: acessibilidade e fonte grande da S-07 (estados.md seções 9 e 14). Cada
 * bloco é lido como um elemento só ("140 XP esta semana"); o bloco da sequência é botão, com
 * `progress_streak_a11y` e 48 dp ou mais; a ordem de leitura é título, aviso, sequência, XP da semana, XP
 * total, lições, reduções e apoio; com fonte 200%, os blocos ficam numa coluna, os números não encolhem e
 * nada é cortado.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ProgressTabAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val streak = StreakSummary(current = 5, longest = 12, freezes = 1)
    private val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
    private val numberBlocks =
        listOf(ProgressTestTags.XP_WEEK, ProgressTestTags.XP_TOTAL, ProgressTestTags.LESSONS, ProgressTestTags.REDUCTIONS)

    private fun text(id: Int) = context.getString(id)

    /** A escala da fonte da tela; mudar recompõe a mesma tela com a fonte nova. */
    private val fontScale = mutableFloatStateOf(1f)

    private fun setScreen(
        state: ProgressUiState,
        fontScale: Float = 1f,
        onOpenStreak: () -> Unit = {},
    ) {
        this.fontScale.floatValue = fontScale
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, this.fontScale.floatValue)) {
                MoonglishTheme {
                    ProgressScreen(state = state, onRetry = {}, onOpenStreak = onOpenStreak, onSeeTodayLessons = {})
                }
            }
        }
    }

    private fun bounds(
        tag: String,
        unmerged: Boolean = false,
    ): DpRect = composeRule.onNodeWithTag(tag, useUnmergedTree = unmerged).getUnclippedBoundsInRoot()

    // Leitura

    @Test
    fun eachBlockIsReadAsOneElementWithTheNumberAndItsUnit() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        val expected =
            mapOf(
                ProgressTestTags.XP_WEEK to "140 XP esta semana",
                ProgressTestTags.XP_TOTAL to "1.240 XP no total",
                ProgressTestTags.LESSONS to "23 lições concluídas",
                ProgressTestTags.REDUCTIONS to "15 reduções entendidas",
            )
        expected.forEach { (tag, description) ->
            val node = composeRule.onNodeWithTag(tag).assert(hasContentDescription(description)).fetchSemanticsNode()
            // Um elemento só: nenhum texto solto dentro, e nenhum filho que o leitor de tela pare.
            assertEquals("texto solto em $tag", null, node.config.getOrNull(SemanticsProperties.Text))
            assertTrue("filhos focáveis em $tag", node.children.none { it.isScreenReaderFocusable() })
            // Os blocos de número só leem: não são botão.
            assertEquals(null, node.config.getOrNull(SemanticsActions.OnClick))
        }
    }

    @Test
    fun streakBlockIsAButtonWithItsSentenceAndAtLeast48dp() {
        var opened = 0
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals), onOpenStreak = { opened++ })

        composeRule
            .onNodeWithTag(ProgressTestTags.STREAK)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasContentDescription("Sequência de 5 dias. Maior: 12 dias. Congelamentos: 1 de 2. Abre a sequência."))
            .assertHasClickAction()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()

        assertEquals(1, opened)
        val node = composeRule.onNodeWithTag(ProgressTestTags.STREAK).fetchSemanticsNode()
        assertEquals(null, node.config.getOrNull(SemanticsProperties.Text))
    }

    @Test
    fun streakSentenceUsesThePlatformPluralForEachDayCount() {
        val resources = context.resources
        val best1 = resources.getQuantityString(R.plurals.progress_streak_best, 1, 1)
        val best0 = resources.getQuantityString(R.plurals.progress_streak_best, 2, 0)

        assertEquals(
            "Sequência de 1 dia. Maior: 1 dia. Congelamentos: 1 de 2. Abre a sequência.",
            resources.getQuantityString(R.plurals.progress_streak_a11y, 1, 1, best1, 1),
        )
        // O 0 vai para a forma "outros" ("0 dias"), como no resto da sequência.
        setScreen(ProgressUiState.Numbers(streak = StreakSummary(current = 0, longest = 0, freezes = 1), totals = totals))
        composeRule
            .onNodeWithTag(ProgressTestTags.STREAK)
            .assert(hasContentDescription(resources.getQuantityString(R.plurals.progress_streak_a11y, 2, 0, best0, 1)))
            .assert(hasContentDescription("Sequência de 0 dias. Maior: 0 dias.", substring = true))
    }

    @Test
    fun titleIsAHeadingAndGroupsHaveHeadings() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        val headings =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .descendants()
                .filter { it.config.contains(SemanticsProperties.Heading) }
                .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        assertTrue(text(R.string.progress_title) in headings)
        assertTrue(text(R.string.progress_xp_section) in headings)
        assertTrue(text(R.string.progress_lessons_section) in headings)
    }

    @Test
    fun readingOrderIsTitleNoticeStreakXpLessonsAndHelp() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals, notice = ProgressStaleNotice.ERROR))

        val wanted =
            listOf(
                ProgressTestTags.TITLE,
                ProgressTestTags.STALE,
                ProgressTestTags.STREAK,
                ProgressTestTags.XP_WEEK,
                ProgressTestTags.XP_TOTAL,
                ProgressTestTags.LESSONS,
                ProgressTestTags.REDUCTIONS,
                ProgressTestTags.REDUCTIONS_HELP,
            )
        val order = screenReaderOrder().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.filter { it in wanted }

        assertEquals(wanted, order.distinct())
    }

    // Fonte grande

    @Test
    fun withTwoColumnsTheBlocksArePairedSideBySide() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        val week = bounds(ProgressTestTags.XP_WEEK)
        val total = bounds(ProgressTestTags.XP_TOTAL)
        assertEquals(week.top, total.top)
        assertTrue(total.left >= week.right)
    }

    @Test
    fun at200PercentTheBlocksStackInOneColumn() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals), fontScale = 2f)

        val streakBlock = bounds(ProgressTestTags.STREAK)
        val ordered = numberBlocks.map { bounds(it) }
        ordered.forEach { block ->
            assertEquals("um bloco por linha, na largura toda", streakBlock.width, block.width)
            assertEquals(streakBlock.left, block.left)
        }
        ordered.zipWithNext().forEach { (above, below) -> assertTrue("empilhados", below.top >= above.bottom) }
    }

    @Test
    fun at200PercentNumbersDoNotShrinkAndNothingIsCut() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))
        val normal = (numberBlocks + ProgressTestTags.STREAK).associateWith { bounds(ProgressTestTags.value(it), unmerged = true).height }

        setScreenLarge()

        (numberBlocks + ProgressTestTags.STREAK).forEach { tag ->
            val value = bounds(ProgressTestTags.value(tag), unmerged = true)
            val block = bounds(tag)
            // Cresce com a fonte: a escala do Android 14 em diante não é linear (o texto grande cresce menos), mas
            // nunca encolhe nem fica igual.
            assertTrue(
                "o número de $tag cresceu com a fonte: ${value.height} contra ${normal.getValue(tag)}",
                value.height > normal.getValue(tag),
            )
            assertTrue("o número de $tag cabe no bloco", value.top >= block.top && value.bottom <= block.bottom)
            assertTrue("o número de $tag cabe na largura", value.left >= block.left && value.right <= block.right)
        }
        composeRule.onNodeWithTag(ProgressTestTags.REDUCTIONS_HELP).performScrollTo().assertIsDisplayed()
        val help = bounds(ProgressTestTags.REDUCTIONS_HELP)
        val screen = bounds(ProgressTestTags.SCREEN)
        assertTrue("o apoio cabe na largura", help.left >= screen.left && help.right <= screen.right)
    }

    /** A mesma tela, agora com fonte 200%. */
    private fun setScreenLarge() {
        fontScale.floatValue = 2f
        composeRule.waitForIdle()
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.isScreenReaderFocusable(): Boolean =
        config.contains(SemanticsProperties.ContentDescription) ||
            config.contains(SemanticsProperties.Text) ||
            config.contains(SemanticsActions.OnClick)

    /**
     * A ordem em que o leitor de tela passa pelos elementos: a árvore fundida, de cima para baixo e da esquerda
     * para a direita, como o TalkBack ordena os irmãos sem `traversalIndex`.
     */
    private fun screenReaderOrder(): List<SemanticsNode> =
        composeRule
            .onRoot()
            .fetchSemanticsNode()
            .descendants()
            .filter { it.isScreenReaderFocusable() }
            .sortedWith(compareBy<SemanticsNode>({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
}
