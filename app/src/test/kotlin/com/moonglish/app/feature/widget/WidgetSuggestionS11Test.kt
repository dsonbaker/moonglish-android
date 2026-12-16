package com.moonglish.app.feature.widget

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.reminder.ReminderTestTags
import com.moonglish.app.feature.today.LessonCompletedTestTags
import com.moonglish.app.feature.today.LessonPage
import com.moonglish.app.feature.today.TodayLesson
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Ticket 02 da feature adicionar-widget, critério C3 na S-11 (H3; estados.md seção 6): o cartão da sugestão aparece
 * no lugar do card do lembrete, só na S-11 que cumpre a meta e pelas regras; "Ver os tamanhos" abre a S-42 por cima e
 * "Agora não" tira o cartão e leva o foco ao botão da S-11. Nunca junto do card do lembrete, nunca na primeira lição.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR-w411dp-h891dp")
class WidgetSuggestionS11Test {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val met = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 4, streakBefore = 3)

    private fun text(id: Int): String = context.getString(id)

    private fun finishedSession(dailyGoal: DailyGoalOutcome) =
        LessonStageState(
            lessonId = detail.id,
            durationMs = 6_000,
            visitId = "visita-1",
            clipStatus = ClipStatus.Ready,
            started = true,
            stage3Available = true,
            exercise =
                ExerciseProgress(
                    index = 1,
                    total = 2,
                    attemptNumber = 2,
                    phase = ExercisePhase.FINISHED,
                    result = LessonResult(correctCount = 2, total = 2),
                    xpEarned = 20,
                ),
            dailyGoal = dailyGoal,
        )

    /** A S-11 com a sugestão ligada ao [rig], como Hoje faz, e a S-42 por cima quando abre. */
    private fun showS11(
        rig: AddWidgetRig,
        dailyGoal: DailyGoalOutcome = met,
        firstLesson: Boolean = false,
        reminder: ReminderCardSlot? = null,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            val ui by rig.viewModel.uiState.collectAsStateWithLifecycle()
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    LessonPage(
                        lesson = lesson,
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(detail),
                        isActive = true,
                        session = finishedSession(dailyGoal),
                        haptics = {},
                        onNextLesson = {},
                        dailyGoal =
                            DailyGoalProgress(
                                completed = dailyGoal.completedToday,
                                goal = dailyGoal.goal,
                                dayMet = dailyGoal.metNow,
                            ),
                        reminder = reminder,
                        widgetSuggestion =
                            WidgetSuggestionSlot(
                                visitId = ui.suggestionVisit,
                                onCompletionShown = rig.viewModel::onCompletionShown,
                                onOpen = rig.viewModel::onSuggestionOpen,
                                onLater = rig.viewModel::onSuggestionLater,
                            ),
                        noLessonCompletedYet = firstLesson,
                    )
                }
                ui.sheet?.let { sheet ->
                    MoonglishTheme {
                        AddWidgetSheet(
                            sheet = sheet,
                            hasWidget = ui.hasWidget,
                            onAdd = rig.viewModel::onAdd,
                            onDismiss = rig.viewModel::onSheetDismiss,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun exists(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theS11ThatMeetsTheGoalShowsTheCardOnceAndSeeTheSizesOpensTheSheet() {
        val rig = AddWidgetRig()
        showS11(rig)

        composeRule.onNodeWithTag(WidgetOfferTestTags.CARD).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.widget_add_offer_title))).assertExists()
        composeRule.onNode(hasText(text(R.string.widget_add_offer_body))).assertExists()
        // Já conta como mostrada: sair desta S-11 sem tocar não deixa a sugestão voltar.
        assertTrue(rig.store.stored)

        composeRule
            .onNodeWithTag(WidgetOfferTestTags.OPEN)
            .assert(hasText(text(R.string.widget_add_offer_open)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule.waitForIdle()

        assertFalse("o cartão sai", exists(WidgetOfferTestTags.CARD))
        composeRule.onNodeWithTag(AddWidgetTestTags.SHEET).assertExists()
        assertEquals(
            WidgetOrigin.TODAY,
            rig.viewModel.uiState.value.sheet
                ?.origin,
        )
    }

    @Test
    fun notNowRemovesTheCardAndMovesTheFocusToTheS11Button() {
        val rig = AddWidgetRig()
        showS11(rig)

        composeRule
            .onNodeWithTag(WidgetOfferTestTags.LATER)
            .performScrollTo()
            .assert(hasText(text(R.string.widget_add_offer_later)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule.waitForIdle()

        assertFalse(exists(WidgetOfferTestTags.CARD))
        assertNull(rig.viewModel.uiState.value.sheet)
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
    }

    @Test
    fun theFirstLessonOfTheAppNeverShowsIt() {
        val rig = AddWidgetRig()
        showS11(rig, firstLesson = true)

        assertFalse(exists(WidgetOfferTestTags.CARD))
        assertFalse("a marca fica para outra S-11", rig.store.stored)
    }

    @Test
    fun aLessonThatDoesNotMeetTheGoalNeverShowsIt() {
        val rig = AddWidgetRig()
        showS11(rig, dailyGoal = DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false))

        assertFalse(exists(WidgetOfferTestTags.CARD))
        assertFalse(rig.store.stored)
    }

    @Test
    fun theReminderCardOnThisS11WinsAndTheSuggestionWaits() {
        val rig = AddWidgetRig()
        val seven = LocalTime.of(19, 0)
        showS11(rig, dailyGoal = met.copy(reminderOffer = seven), reminder = ReminderCardSlot(time = seven, onEnable = {}, onLater = {}))

        composeRule.onNodeWithTag(ReminderTestTags.CARD).performScrollTo().assertIsDisplayed()
        assertFalse(exists(WidgetOfferTestTags.CARD))
        assertFalse(rig.store.stored)
    }

    @Test
    fun atLargeFontTheButtonsStackAndStillFit() {
        val rig = AddWidgetRig()
        showS11(rig, fontScale = 2f)

        val open =
            composeRule
                .onNodeWithTag(WidgetOfferTestTags.OPEN)
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        val later =
            composeRule
                .onNodeWithTag(WidgetOfferTestTags.LATER)
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        assertTrue("empilhados com fonte grande", later.top >= open.bottom)
    }
}
