package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** S-05 Hoje em feed vertical, na JVM com Robolectric (tela de celular em retrato). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class TodayScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var retries = 0

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private val lessons = contractLessons()
    private val feed = feedStateOf(lessons) as TodayUiState.Feed

    /** Obra da lição na posição [index], vinda da API (não é texto do app). */
    private fun work(index: Int) = lessons[index].workTitle

    private fun setScreen(state: TodayUiState) {
        composeRule.setContent {
            MoonglishTheme { TodayScreen(state = state, onRetry = { retries++ }) }
        }
    }

    private fun lessonInfo(page: Int): SemanticsNodeInteraction =
        composeRule.onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(lessonPage(page))))

    @Test
    fun feedOpensOnTheFirstUnfinishedLessonWithWorkAndLevel() {
        setScreen(feed)

        composeRule.onNodeWithTag(TodayTestTags.FEED).assertIsDisplayed().assert(hasContentDescription(text(R.string.today_feed_a11y)))
        lessonInfo(2)
            .assertIsDisplayed()
            .assert(hasText(work(2)))
            .assert(hasContentDescription(text(R.string.lesson_work_line_no_origin_a11y, work(2), lessons[2].cefrLevel)))
        // A redução foco não aparece antes da resposta.
        composeRule.onNodeWithText(lessons[2].focusReduction.form, substring = true).assertDoesNotExist()
    }

    @Test
    fun swipingUpShowsTheNextLessonAndDownGoesBackToACompletedOne() {
        setScreen(feed)

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        lessonInfo(3).assertIsDisplayed().assert(hasText(work(3)))
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 4, 4)))

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeDown() }
        lessonInfo(1).assertIsDisplayed().assert(hasText(work(1)))
        composeRule
            .onNode(hasText(text(R.string.lesson_done_badge)) and hasAnyAncestor(hasTestTag(lessonPage(1))))
            .assertIsDisplayed()
    }

    @Test
    fun afterTheLastLessonComesTheEndItemAndRedoGoesToTheRedoneLessons() {
        // Progresso diário, ticket 05: "Refazer lições" põe as refeitas depois do fim, em vez de voltar uma página.
        var state by mutableStateOf<TodayUiState>(feed)
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = state,
                    onRetry = { retries++ },
                    onRedoLessons = { state = feed.copy(redoStarted = true) },
                )
            }
        }

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }

        composeRule.onNodeWithText(text(R.string.today_end_title)).assertIsDisplayed().assert(isHeading())
        composeRule.onNodeWithText(text(R.string.today_end_body)).assertIsDisplayed()
        // O fim é um ponto de parada, anunciado como tal.
        announcement().assert(hasContentDescription(text(R.string.today_end_a11y)))

        // Sem rolagem infinita: depois do fim o feed não segue.
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()

        composeRule.onNodeWithTag(TodayTestTags.END_ACTION).assert(hasText(text(R.string.today_end_action))).performClick()
        composeRule.waitForIdle()
        // Sem a ordem da API, as concluídas na ordem do catálogo, depois do fim.
        lessonInfo(lessons.size).assertIsDisplayed().assert(hasText(work(0)))
    }

    @Test
    fun allCompletedOpensOnTheEndItem() {
        setScreen(feed.copy(initialPage = feed.endPage))

        composeRule.onNodeWithTag(TodayTestTags.END_ITEM).assertIsDisplayed()
    }

    @Test
    fun screenReaderHearsThePageAndHasNextAndPreviousActions() {
        setScreen(feed)

        announcement()
            .assert(hasContentDescription(text(R.string.today_page_a11y, 3, 4)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        val actions = lessonInfo(2).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        assertEquals(listOf(text(R.string.lesson_menu_next), text(R.string.lesson_menu_previous)), actions.map { it.label })

        // "Próxima lição" troca de página sem o gesto (WCAG 2.5.1).
        composeRule.runOnIdle { assertTrue(actions.first().action()) }
        lessonInfo(3).assertIsDisplayed()
        announcement().assert(hasContentDescription(text(R.string.today_page_a11y, 4, 4)))
    }

    @Test
    fun firstLessonHasNoPreviousAction() {
        setScreen(feed.copy(initialPage = 0))

        val actions = lessonInfo(0).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        assertEquals(listOf(text(R.string.lesson_menu_next)), actions.map { it.label })
    }

    @Test
    fun loadingShowsSkeletonAnnouncedToScreenReader() {
        setScreen(TodayUiState.Loading)

        composeRule
            .onNodeWithTag(TodayTestTags.LOADING)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.today_loading_a11y)))
    }

    @Test
    fun emptyStateShowsNoLessonsYetAndRefreshes() {
        setScreen(TodayUiState.Empty)

        composeRule.onNodeWithText(text(R.string.today_empty_title)).assertIsDisplayed().assert(isHeading())
        composeRule.onNodeWithText(text(R.string.today_empty_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(TodayTestTags.STATE_ACTION).assert(hasText(text(R.string.today_empty_action))).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun errorStateIsAnAlertWithRetry() {
        setScreen(TodayUiState.Error)

        composeRule
            .onNodeWithText(text(R.string.today_error_title))
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText(text(R.string.today_error_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(TodayTestTags.STATE_ACTION).assert(hasText(text(R.string.common_retry))).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun offlineStateHasRetry() {
        setScreen(TodayUiState.Offline)

        composeRule.onNodeWithText(text(R.string.common_offline_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.today_offline_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(TodayTestTags.STATE_ACTION).assert(hasText(text(R.string.common_retry))).performClick()

        assertEquals(1, retries)
    }

    private fun announcement() = composeRule.onNodeWithTag(TodayTestTags.PAGE_ANNOUNCEMENT)
}
