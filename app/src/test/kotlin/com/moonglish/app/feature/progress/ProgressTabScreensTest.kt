package com.moonglish.app.feature.progress

import android.content.Context
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.network.WeekXpDto
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.ProgressTotalsRules
import com.moonglish.app.data.progress.StoredTotals
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.StreakTestTags
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

/**
 * Ticket 06 do Progresso diário, C1: a S-07 mostra os números do `GET /v1/progress` (H7, estados.md seção 9):
 * a sequência atual e a maior, os congelamentos "N de 2", o XP da semana e o total com o separador de milhar
 * do pt-BR, as lições concluídas e as reduções entendidas, com o apoio fixo; o bloco da sequência abre a S-16;
 * sem nível CEFR; a casca "Progresso chega em breve" saiu.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ProgressTabScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val streak = StreakSummary(current = 5, longest = 12, freezes = 1)
    private val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)

    private fun text(id: Int) = context.getString(id)

    private fun setScreen(state: ProgressUiState) {
        composeRule.setContent {
            MoonglishTheme {
                ProgressScreen(state = state, onRetry = {}, onOpenStreak = {}, onSeeTodayLessons = {})
            }
        }
    }

    /** O app inteiro, com Hoje e a S-07 lendo do mesmo repositório de progresso falso. */
    private fun setApp(progress: FakeDailyProgressSource) {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(
                lessonsRepository = FakeLessonsRepository(ApiResult.Success(contractLessons())),
                connectivity = FakeConnectivityMonitor(),
                progress = progress,
            )
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        val progressViewModel = ProgressViewModel(progress)
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    progressViewModel = progressViewModel,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
    }

    // Tela

    @Test
    fun showsEveryNumberOfH7WithTheFixedHelpAndTheTitle() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        composeRule.onNodeWithText(text(R.string.progress_title)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(ProgressTestTags.STREAK)
            .assertIsDisplayed()
            .assert(hasContentDescription("Sequência de 5 dias. Maior: 12 dias. Congelamentos: 1 de 2. Abre a sequência."))
        composeRule.onNodeWithTag(ProgressTestTags.XP_SECTION).assert(hasText(text(R.string.progress_xp_section)))
        composeRule.onNodeWithTag(ProgressTestTags.XP_WEEK).assert(hasContentDescription("140 XP esta semana"))
        composeRule.onNodeWithTag(ProgressTestTags.XP_TOTAL).assert(hasContentDescription("1.240 XP no total"))
        composeRule.onNodeWithTag(ProgressTestTags.LESSONS_SECTION).assert(hasText(text(R.string.progress_lessons_section)))
        composeRule.onNodeWithTag(ProgressTestTags.LESSONS).assert(hasContentDescription("23 lições concluídas"))
        composeRule.onNodeWithTag(ProgressTestTags.REDUCTIONS).assert(hasContentDescription("15 reduções entendidas"))
        composeRule
            .onNodeWithTag(ProgressTestTags.REDUCTIONS_HELP)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.progress_reductions_help)))
        // Sucesso: sem aviso, sem o cartão da primeira sessão.
        composeRule.onNodeWithTag(ProgressTestTags.STALE).assertDoesNotExist()
        composeRule.onNodeWithTag(ProgressTestTags.INTRO).assertDoesNotExist()
    }

    @Test
    fun blockTextsComeFromStringsAndAreReadOnlyThroughTheBlock() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        // O que aparece escrito nos blocos (fora da leitura, que é a do bloco inteiro).
        listOf("5 dias", "Maior: 12 dias", "Congelamentos: 1 de 2", "140", "esta semana", "1.240", "no total", "23", "lições concluídas")
            .forEach { composeRule.onNodeWithText(it, useUnmergedTree = true).assertDoesNotExist() }
        composeRule.onNodeWithTag(ProgressTestTags.value(ProgressTestTags.XP_TOTAL), useUnmergedTree = true).assertIsDisplayed()
        assertEquals("5 dias", context.resources.getQuantityString(R.plurals.progress_streak_days, 5, 5))
        assertEquals("1 dia", context.resources.getQuantityString(R.plurals.progress_streak_days, 1, 1))
        assertEquals("Maior: 12 dias", context.resources.getQuantityString(R.plurals.progress_streak_best, 12, 12))
        assertEquals("Congelamentos: 1 de 2", context.getString(R.string.progress_streak_freezes, 1))
        assertEquals("esta semana", text(R.string.progress_xp_week))
        assertEquals("no total", text(R.string.progress_xp_total))
        assertEquals("lições concluídas", context.resources.getQuantityString(R.plurals.progress_lessons_done, 23))
        assertEquals("reduções entendidas", context.resources.getQuantityString(R.plurals.progress_reductions, 15))
    }

    @Test
    fun streakFreezesAreShownAsNOfTwo() {
        setScreen(ProgressUiState.Numbers(streak = StreakSummary(current = 3, longest = 3, freezes = 2), totals = totals))

        composeRule
            .onNodeWithTag(ProgressTestTags.STREAK)
            .assert(hasContentDescription("Sequência de 3 dias. Maior: 3 dias. Congelamentos: 2 de 2. Abre a sequência."))
    }

    @Test
    fun numbersUseThePtBrThousandSeparatorWhateverTheDeviceLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("1.240", formatProgressNumber(1240))
            assertEquals("1.234.567", formatProgressNumber(1_234_567))
            assertEquals("999", formatProgressNumber(999))
            assertEquals("0", formatProgressNumber(0))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun noCefrLevelOnTheTab() {
        setScreen(ProgressUiState.Numbers(streak = streak, totals = totals))

        listOf("CEFR", "Nível", "A1", "A2", "B1", "B2").forEach { word ->
            composeRule.onNodeWithText(word, substring = true).assertDoesNotExist()
            composeRule.onNode(hasContentDescription(word, substring = true)).assertDoesNotExist()
        }
    }

    // App

    @Test
    fun tappingTheStreakBlockOpensTheS16() {
        val progress = FakeDailyProgressSource(streak = streak, totals = totals)
        setApp(progress)

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()
        composeRule.onNodeWithTag(ProgressTestTags.STREAK).performClick()

        composeRule.onNodeWithTag(StreakTestTags.SHEET).assertExists()
        val days = context.resources.getQuantityString(R.plurals.streak_days, 5, 5)
        composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(days))
    }

    @Test
    fun theComingSoonShellIsGone() {
        val progress = FakeDailyProgressSource(streak = streak, totals = totals)
        setApp(progress)

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()

        composeRule.onNodeWithTag(ProgressTestTags.CONTENT).assertIsDisplayed()
        // Nada do aviso "chega em breve" na aba: nem o botão dele.
        composeRule.onNodeWithTag(ComingSoonTestTags.TODAY_ACTION).assertDoesNotExist()
        assertEquals(0, context.resources.getIdentifier("progress_soon_title", "string", context.packageName))
        assertEquals(0, context.resources.getIdentifier("progress_soon_body", "string", context.packageName))
    }

    @Test
    fun openingTheTabAsksForTheProgressAgain() {
        val progress = FakeDailyProgressSource(streak = streak, totals = totals)
        setApp(progress)
        assertEquals(0, progress.refreshes)

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()
        composeRule.waitForIdle()

        assertEquals(1, progress.refreshes)
    }

    // Dados do GET /v1/progress

    @Test
    fun theContractExampleDecodesTheTotals() {
        val progress =
            NetworkModule.json.decodeFromString(
                ProgressDto.serializer(),
                """{"daily_goal":3,"timezone":"America/Sao_Paulo","today":{"date":"2026-12-10","lessons_completed":2,"goal_met":false},""" +
                    """"streak":{"current":5,"longest":12,"streak_freezes_available":1},"pending_notices":[],"streak_week":[],""" +
                    """"xp":{"week":115,"week_start":"2026-12-07","total":590},"lessons_completed":34,"reductions_understood":27}""",
            )

        assertEquals(WeekXpDto(week = 115, weekStart = "2026-12-07", total = 590), progress.xp)
        assertEquals(34, progress.lessonsCompleted)
        assertEquals(27, progress.reductionsUnderstood)
        assertEquals(
            StoredTotals(xpWeek = 115, weekStart = "2026-12-07", xpTotal = 590, lessonsCompleted = 34, reductionsUnderstood = 27),
            ProgressTotalsRules.stored(progress),
        )
    }

    @Test
    fun theRepositoryShowsAndKeepsTheServerTotals() =
        runTest {
            val remote = StreakHarness.Remote(ApiResult.Success(serverProgress(week = 140, total = 1240, lessons = 23, reductions = 15)))
            val app = app(remote = remote)

            assertEquals(
                ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15),
                app.repository.totals.value,
            )
            assertEquals(
                StreakSummary(current = 5, longest = 12, freezes = 1),
                app.repository.streak.value
                    .copy(week = emptyList()),
            )
            runCurrent()
            // Guardados no aparelho: a próxima abertura sem rede mostra os mesmos números.
            assertEquals(
                1240,
                app.store.stored.totals
                    ?.xpTotal,
            )
            val offline = app(stored = app.store.stored, online = false)
            assertEquals(app.repository.totals.value, offline.repository.totals.value)
        }

    @Test
    fun weekXpFromAnotherWeekShowsZeroUntilTheServerAnswers() {
        val stored = StoredTotals(xpWeek = 140, weekStart = "2026-11-30", xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)

        // Quinta, 10/12: a semana começou na segunda, 07/12.
        val shown = ProgressTotalsRules.shown(stored, LocalDate.parse("2026-12-10"))
        val sameWeek = ProgressTotalsRules.shown(stored.copy(weekStart = "2026-12-07"), LocalDate.parse("2026-12-13"))

        assertEquals(0, shown.xpWeek)
        assertEquals(1240, shown.xpTotal)
        assertEquals(140, sameWeek.xpWeek)
    }

    @Test
    fun aResponseWithoutTotalsKeepsTheStoredOnes() =
        runTest {
            val old = serverProgress(week = 140, total = 1240, lessons = 23, reductions = 15)
            val remote = StreakHarness.Remote(ApiResult.Success(old))
            val app = app(remote = remote)

            remote.progress = ApiResult.Success(old.copy(xp = null, lessonsCompleted = null, reductionsUnderstood = null))
            app.repository.refreshFromServer()
            runCurrent()

            assertEquals(
                1240,
                app.repository.totals.value
                    ?.xpTotal,
            )
            assertNull(ProgressTotalsRules.stored(old.copy(xp = null)))
            assertFalse(app.repository.syncState.value == ProgressSyncState.FAILED)
        }

    private fun serverProgress(
        week: Int,
        total: Int,
        lessons: Int,
        reductions: Int,
    ): ProgressDto =
        StreakHarness
            .progress(streak = StreakDto(current = 5, longest = 12, streakFreezesAvailable = 1))
            .copy(
                xp = WeekXpDto(week = week, weekStart = "2026-12-07", total = total),
                lessonsCompleted = lessons,
                reductionsUnderstood = reductions,
            )
}
