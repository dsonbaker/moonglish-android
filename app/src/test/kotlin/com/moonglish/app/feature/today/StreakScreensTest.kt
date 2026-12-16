package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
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
import java.time.LocalDate

/**
 * Ticket 03 do Progresso diário, C3: a sequência na faixa do topo de Hoje (botão da S-16), na página da
 * meta e na S-11; a S-16 com os dias, a maior, os congelamentos ("1 de 2"), "Esta semana" com os quatro
 * estados de `streak_week` e os estados vazio, erro e sem internet; o cartão do aviso da abertura com o
 * Lumi dormindo (congelamento) ou encorajando (recomeço), que fecha e não volta.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class StreakScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val feed = feedStateOf(contractLessons()) as TodayUiState.Feed
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val goal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false)
    private val monday = LocalDate.parse("2026-12-07")

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun plural(
        id: Int,
        quantity: Int,
        vararg args: Any,
    ): String = context.resources.getQuantityString(id, quantity, *args)

    private fun stripDescription(
        days: Int,
        progress: DailyGoalProgress = goal,
    ) = text(
        R.string.today_progress_a11y_join,
        plural(R.plurals.today_progress_a11y_streak, pluralQuantity(days), days),
        plural(R.plurals.today_goal_progress_a11y, progress.goal, progress.shownCompleted, progress.goal),
    )

    private fun week(vararg states: StreakDayState) =
        states.mapIndexed { index, state -> StreakWeekDay(monday.plusDays(index.toLong()), state) }

    private val fullWeek =
        week(
            StreakDayState.MET,
            StreakDayState.PROTECTED,
            StreakDayState.NONE,
            StreakDayState.TODAY,
            StreakDayState.FUTURE,
            StreakDayState.FUTURE,
            StreakDayState.FUTURE,
        )

    private fun exists(
        tag: String,
        unmerged: Boolean = true,
    ) = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()

    private fun liveRegion(mode: LiveRegionMode) = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    // Faixa do topo

    @Test
    fun theTopOfTodayShowsTheStreakAndIsTheButtonOfS16() {
        var opened = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(state = feed, onRetry = {}, dailyGoal = goal, streak = 5, onOpenStreak = { opened++ })
            }
        }

        val strip = composeRule.onNode(hasTestTag(DailyGoalTestTags.STRIP) and hasAnyAncestor(hasTestTag(lessonPage(2))))
        strip
            .assertIsDisplayed()
            .assert(hasContentDescription(stripDescription(5)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(
                SemanticsMatcher("dica Abre a sequência") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.today_progress_hint)
                },
            ).assertHeightIsAtLeast(MoonglishSize.touchMin)
        // O número aparece com a chama; a sequência é lida junto com a meta, num elemento só.
        composeRule.onNode(hasText("5") and hasAnyAncestor(hasTestTag(lessonPage(2))), useUnmergedTree = true).assertExists()

        strip.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theStreakReadsOneDayAndZeroDays() {
        var days by mutableStateOf(1)
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) { DailyGoalStrip(goal, streak = StripStreak(days), reducedMotion = true) }
        }
        composeRule.onNodeWithTag(DailyGoalTestTags.STRIP).assert(hasContentDescription(stripDescription(1)))
        assertTrue(stripDescription(1).startsWith("Sequência de 1 dia."))

        days = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DailyGoalTestTags.STRIP).assert(hasContentDescription(stripDescription(0)))
        assertTrue("0 no plural de outros", stripDescription(0).startsWith("Sequência de 0 dias."))
        // Sem abrir nada (atrás do scrim da S-11): não é botão.
        composeRule.onNodeWithTag(DailyGoalTestTags.STRIP).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theStreakStaysOnTheStripInTheEmptyErrorOfflineAndLoadingStates() {
        var state by mutableStateOf<TodayUiState>(TodayUiState.Empty)
        composeRule.setContent {
            MoonglishTheme { TodayScreen(state = state, onRetry = {}, dailyGoal = goal, streak = 3, onOpenStreak = {}) }
        }
        listOf(TodayUiState.Empty, TodayUiState.Error, TodayUiState.Offline, TodayUiState.Loading).forEach { shown ->
            state = shown
            composeRule.waitForIdle()
            composeRule
                .onNodeWithTag(DailyGoalTestTags.STRIP)
                .assertIsDisplayed()
                .assert(hasContentDescription(stripDescription(3)))
        }
    }

    @Test
    fun theGoalPageShowsTheStreakAndSeeStreakOpensS16() {
        var opened = 0
        composeRule.setContent {
            MoonglishTheme {
                GoalStopPageContent(
                    progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                    onMoreLesson = {},
                    titleFocus = remember { FocusRequester() },
                    streak = StripStreak(5) { opened++ },
                )
            }
        }
        composeRule.onNodeWithTag(DailyGoalTestTags.STOP_STREAK).assert(hasText(plural(R.plurals.today_goal_streak, 5, 5)))
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STOP_SEE_STREAK)
            .performScrollTo()
            .assert(hasText(text(R.string.today_goal_see_streak)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        assertEquals(1, opened)
    }

    // S-11

    private fun finishedSession(outcome: DailyGoalOutcome) =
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
            dailyGoal = outcome,
        )

    private fun showS11(
        outcome: DailyGoalOutcome,
        progress: DailyGoalProgress = goal,
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = finishedSession(outcome),
                    haptics = {},
                    onNextLesson = {},
                    dailyGoal = progress,
                    streak = StripStreak(outcome.streak ?: 0) {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theS11ShowsTheStreakNextToTodaysGoal() {
        showS11(DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 4, streakBefore = 4))

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.STREAK)
            .assert(hasText(text(R.string.done_streak_label)) and hasText(plural(R.plurals.done_streak_value, 4, 4)))
        composeRule.onNodeWithTag(LessonCompletedTestTags.GOAL).assert(hasText(text(R.string.done_goal_value, 2, 3)))
        // A faixa atrás do scrim mostra a sequência, mas não é botão: o cartão está na frente.
        composeRule
            .onNodeWithTag(DailyGoalTestTags.STRIP)
            .assert(hasContentDescription(stripDescription(4, DailyGoalProgress(completed = 1, goal = 3, dayMet = false))))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theLessonThatMeetsTheGoalShowsTheStreakGoingUp() {
        composeRule.mainClock.autoAdvance = false
        showS11(
            DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 5, streakBefore = 4),
            DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
        )
        // Antes de o Lumi pousar (700 ms), o número de antes.
        composeRule.mainClock.advanceTimeBy(300)
        val rising = composeRule.onNodeWithTag(LessonCompletedTestTags.GOAL_MET_STREAK, useUnmergedTree = true)
        // O leitor de tela lê só o valor final.
        rising.assert(hasText(plural(R.plurals.done_goal_met_streak_a11y, 5, 5)))
        composeRule.onNode(hasText(plural(R.plurals.done_streak_value, 4, 4)), useUnmergedTree = true).assertExists()

        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNode(hasText(plural(R.plurals.done_streak_value, 5, 5)), useUnmergedTree = true).assertExists()
        assertTrue(
            composeRule
                .onAllNodes(
                    hasText(plural(R.plurals.done_streak_value, 4, 4)),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                .isEmpty(),
        )
        // Sem o bloco da lição comum na variação da meta cumprida.
        assertTrue(!exists(LessonCompletedTestTags.STREAK))
    }

    // S-16

    private fun showSheet(
        summary: StreakSummary = StreakSummary(current = 5, longest = 12, freezes = 1, week = fullWeek),
        progress: DailyGoalProgress = goal,
        status: ProgressSyncState = ProgressSyncState.FRESH,
        onRetry: () -> Unit = {},
        onClose: () -> Unit = {},
        fontScale: Float? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                MoonglishTheme {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        StreakSheetContent(summary = summary, goal = progress, status = status, onRetry = onRetry, onClose = onClose)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun s16ShowsTheStreakTheLongestTheFreezesAndTheWeek() {
        var closed = 0
        showSheet(onClose = { closed++ })

        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_TITLE)
            .assert(isHeading())
            .assert(hasText(text(R.string.streak_title)))
            .assertIsFocused()
        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_DAYS)
            .assert(hasText(plural(R.plurals.streak_days, 5, 5)) and hasText(plural(R.plurals.streak_best, 12, 12)))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_TODAY_GOAL).assert(hasText(plural(R.plurals.streak_today_goal, 3, 1, 3)))
        assertTrue("sem erro nem vazio", !exists(StreakTestTags.SHEET_STALE) && !exists(StreakTestTags.SHEET_EMPTY))

        // "Esta semana": cada dia é um elemento com o nome inteiro e o estado; nada de X nem de erro.
        composeRule.onNode(hasText(text(R.string.streak_week_title)) and isHeading()).assertExists()
        val full = context.resources.getStringArray(R.array.streak_weekday_full)
        val expected =
            listOf(
                text(R.string.streak_day_met_a11y, full[0]),
                text(R.string.streak_day_frozen_a11y, full[1]),
                text(R.string.streak_day_none_a11y, full[2]),
                text(R.string.streak_day_today_a11y, full[3]),
                text(R.string.streak_day_future_a11y, full[4]),
            )
        fullWeek.take(5).forEachIndexed { index, day ->
            composeRule.onNodeWithTag(StreakTestTags.day(index, day.state)).assert(hasContentDescription(expected[index]))
        }
        assertEquals("segunda-feira, meta cumprida", expected[0])
        assertEquals("quinta-feira, hoje, meta ainda não cumprida", expected[3])

        // Congelamentos: "1 de 2", um lugar com floco e um vago, lidos juntos.
        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_FREEZES)
            .performScrollTo()
            .assert(hasContentDescription("Congelamentos: 1 de 2. Você ganha 1 toda segunda-feira."))
        assertTrue(exists(StreakTestTags.freezeSlot(0, filled = true)))
        assertTrue(exists(StreakTestTags.freezeSlot(1, filled = false)))

        // "Como funciona": cinco itens, cada um um elemento.
        (0 until 5).forEach { index ->
            composeRule
                .onNodeWithTag(
                    StreakTestTags.howItem(index),
                ).assert(
                    hasText(
                        text(
                            listOf(
                                R.string.streak_how_1,
                                R.string.streak_how_2,
                                R.string.streak_how_3,
                                R.string.streak_how_4,
                                R.string.streak_how_5,
                            )[index],
                        ),
                    ),
                )
        }

        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_CLOSE)
            .assert(hasText(text(R.string.streak_close)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        assertEquals(1, closed)
    }

    @Test
    fun s16WithTwoFreezesSaysItIsTheMaximum() {
        showSheet(summary = StreakSummary(current = 5, longest = 12, freezes = 2, week = fullWeek))
        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_FREEZES)
            .assert(hasContentDescription("Congelamentos: 2 de 2. Você está com o máximo de 2."))
        assertTrue(exists(StreakTestTags.freezeSlot(0, filled = true)) && exists(StreakTestTags.freezeSlot(1, filled = true)))
    }

    @Test
    fun s16EmptyForANewLearnerAndOnTheFirstDay() {
        showSheet(
            summary =
                StreakSummary(
                    current = 0,
                    longest = 0,
                    freezes = 1,
                    week = week(*Array(3) { StreakDayState.NONE }, StreakDayState.TODAY),
                ),
            progress = DailyGoalProgress.NEW_LEARNER,
        )
        val zero = plural(R.plurals.streak_days, pluralQuantity(0), 0)
        assertEquals("0 na forma de outros", "0 dias", zero)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(zero))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_EMPTY).assert(hasText(text(R.string.streak_empty_zero)))
    }

    @Test
    fun s16EmptyOnTheDayTheFirstStreakStarts() {
        showSheet(
            summary = StreakSummary(current = 1, longest = 1, freezes = 1, week = week(StreakDayState.NONE, StreakDayState.MET)),
            progress = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
        )
        val one = plural(R.plurals.streak_days, 1, 1)
        assertEquals("1 dia", one)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(one) and hasText(plural(R.plurals.streak_best, 1, 1)))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_TODAY_GOAL).assert(hasText(text(R.string.streak_today_goal_met)))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_EMPTY).assert(hasText(text(R.string.streak_empty_started)))
    }

    @Test
    fun s16ErrorKeepsTheLastNumbersAndRetries() {
        var retries = 0
        showSheet(status = ProgressSyncState.FAILED, onRetry = { retries++ })
        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_STALE)
            .assert(liveRegion(LiveRegionMode.Polite))
            .assert(hasText(text(R.string.progress_stale_error)))
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(plural(R.plurals.streak_days, 5, 5)))
        composeRule
            .onNodeWithTag(StreakTestTags.SHEET_RETRY)
            .assert(hasText(text(R.string.common_retry)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun s16OfflineShowsTheDeviceNumbersWithoutAnAction() {
        showSheet(status = ProgressSyncState.OFFLINE)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_STALE).assert(hasText(text(R.string.progress_stale_offline)))
        assertTrue(!exists(StreakTestTags.SHEET_RETRY))
    }

    @Test
    fun s16LoadingShowsTheLastNumbersWithoutANotice() {
        showSheet(status = ProgressSyncState.LOADING)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(plural(R.plurals.streak_days, 5, 5)))
        assertTrue(!exists(StreakTestTags.SHEET_STALE))
    }

    @Test
    fun s16WithLargeFontListsTheDaysWithTheFullName() {
        showSheet(fontScale = 2f)
        val full = context.resources.getStringArray(R.array.streak_weekday_full)
        composeRule
            .onNodeWithTag(StreakTestTags.day(1, StreakDayState.PROTECTED))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assert(hasContentDescription(text(R.string.streak_day_frozen_a11y, full[1])))
        composeRule
            .onNode(hasText(text(R.string.streak_day_frozen_a11y, full[1])), useUnmergedTree = true)
            .assertExists()
        val short = context.resources.getStringArray(R.array.streak_weekday_short)
        assertTrue("sem a abreviação", composeRule.onAllNodes(hasText(short[1]), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theSheetOpensAndClosesWithTheButton() {
        var dismissed = 0
        composeRule.setContent {
            MoonglishTheme {
                StreakSheet(
                    summary = StreakSummary(current = 5, longest = 12, freezes = 1, week = fullWeek),
                    goal = goal,
                    status = ProgressSyncState.FRESH,
                    onRetry = {},
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeRule.onNodeWithTag(StreakTestTags.SHEET).assertExists()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_TITLE).assertIsDisplayed()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_CLOSE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
    }

    // Aviso da abertura

    private val freezeNotice = StreakNotice.FreezeUsed(key = "aviso-1", protectedDays = 1, streak = 12, freezesLeft = 1)

    @Test
    fun theFreezeNoticeShowsTheSleepingLumiOnceAndClosesForGood() {
        var notice by mutableStateOf<StreakNotice?>(freezeNotice)
        val shown = mutableListOf<StreakNotice>()
        var dismissed = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = feed,
                    onRetry = {},
                    dailyGoal = goal,
                    streak = 12,
                    onOpenStreak = {},
                    notice = notice,
                    onNoticeShown = { shown += it },
                    onNoticeDismiss = {
                        dismissed++
                        notice = null
                    },
                )
            }
        }

        val card = composeRule.onNode(hasTestTag(StreakTestTags.NOTICE) and hasAnyAncestor(hasTestTag(lessonPage(2))))
        card.assertIsDisplayed().assert(liveRegion(LiveRegionMode.Polite))
        assertEquals("só na página da tela", 1, composeRule.onAllNodes(hasTestTag(StreakTestTags.NOTICE)).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag(StreakTestTags.NOTICE_TITLE, useUnmergedTree = true).assert(hasText(text(R.string.notice_freeze_title)))
        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_BODY, useUnmergedTree = true)
            .assert(
                hasText(
                    text(
                        R.string.notice_body_join,
                        plural(R.plurals.notice_freeze_body, 12, 12),
                        plural(R.plurals.notice_freeze_left, 1, 1),
                    ),
                ),
            )
        assertTrue("Lumi dormindo", exists(MascotTestTags.still(MascotExpression.SLEEPING)))
        assertEquals("avisa uma vez que apareceu", listOf<StreakNotice>(freezeNotice), shown)

        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_CLOSE)
            .assert(hasContentDescription(text(R.string.notice_close_a11y)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
        assertTrue("fechado, não volta", !exists(StreakTestTags.NOTICE))
        assertEquals(1, shown.size)
    }

    @Test
    fun theResetNoticeShowsTheEncouragingLumiAndSeeStreakOpensS16() {
        var notice by mutableStateOf<StreakNotice?>(StreakNotice.Reset(key = "aviso-2", longest = 12))
        var opened = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = TodayUiState.Empty,
                    onRetry = {},
                    dailyGoal = goal,
                    streak = 0,
                    onOpenStreak = { opened++ },
                    notice = notice,
                    onNoticeDismiss = { notice = null },
                )
            }
        }
        composeRule.onNodeWithTag(StreakTestTags.NOTICE_TITLE, useUnmergedTree = true).assert(hasText(text(R.string.notice_reset_title)))
        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_BODY, useUnmergedTree = true)
            .assert(hasText(plural(R.plurals.notice_reset_body, 12, 12)))
        assertTrue("Lumi encorajando", exists(MascotTestTags.still(MascotExpression.ENCOURAGING)))
        assertTrue(!exists(MascotTestTags.still(MascotExpression.SLEEPING)))

        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_SEE_STREAK)
            .assert(hasText(text(R.string.notice_see_streak)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, opened)
        assertTrue(!exists(StreakTestTags.NOTICE))
    }

    @Test
    fun severalFreezesAndNoneLeftUseThePluralTexts() {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                StreakNoticeCard(
                    NoticeSlot(StreakNotice.FreezeUsed(key = "c1+c2", protectedDays = 2, streak = 1, freezesLeft = 0)),
                    reducedMotion = true,
                )
            }
        }
        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_TITLE, useUnmergedTree = true)
            .assert(hasText(text(R.string.notice_freeze_title_many, 2)))
        composeRule
            .onNodeWithTag(StreakTestTags.NOTICE_BODY, useUnmergedTree = true)
            .assert(
                hasText(
                    text(R.string.notice_body_join, plural(R.plurals.notice_freeze_body_many, 1, 2, 1), text(R.string.notice_freeze_none)),
                ),
            )
        assertEquals(
            "2 dias ficaram sem meta, e sua sequência de 1 dia continua.",
            plural(R.plurals.notice_freeze_body_many, 1, 2, 1),
        )
    }

    @Test
    fun swipingToAnotherPageClosesTheNotice() {
        var notice by mutableStateOf<StreakNotice?>(freezeNotice)
        var dismissed = 0
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = feed,
                    onRetry = {},
                    dailyGoal = goal,
                    streak = 12,
                    onOpenStreak = {},
                    notice = notice,
                    onNoticeDismiss = {
                        dismissed++
                        notice = null
                    },
                )
            }
        }
        assertTrue(exists(StreakTestTags.NOTICE))
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
        assertTrue(!exists(StreakTestTags.NOTICE))
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun withLargeFontOnANarrowScreenTheNoticeHasNoLumi() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MoonglishTheme(darkTheme = true) { StreakNoticeCard(NoticeSlot(freezeNotice), reducedMotion = true) }
            }
        }
        composeRule.onNodeWithTag(StreakTestTags.NOTICE_TITLE, useUnmergedTree = true).assertExists()
        assertTrue(!exists(MascotTestTags.still(MascotExpression.SLEEPING)))
    }
}
