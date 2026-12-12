package com.moonglish.app.feature.account

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DayCompletion
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.ZoneOffset

/**
 * Ticket 05 do Progresso diário, subtarefa f, C3 (estados.md seções 10 e 15, PD-02-02): baixar a Meta diária
 * na Conta para um valor já alcançado hoje cumpre o dia e mostra o Snackbar "Meta do dia cumprida. Sua
 * sequência agora é de N dias.", com a sequência nova e o plural da plataforma. Aumentar a meta, ou baixá-la
 * com o dia já cumprido, não mostra nada.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class AccountGoalMetConfirmTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = StreakHarness.today

    /** A meta do dia no aparelho, sem rede, com a sequência de ontem em [streakYesterday] e [done] lições hoje. */
    private fun progress(
        streakYesterday: Int?,
        done: Int,
    ): DailyProgressRepository {
        val stored =
            DailyProgressSnapshot(
                dailyGoal = 3,
                streak = streakYesterday?.let { StreakHarness.base(today.minusDays(1).toString(), current = it) },
            )
        val repository =
            DailyProgressRepository(
                store = StreakHarness.MemoryStore(stored),
                remote = StreakHarness.Remote(),
                events = { _, _ -> },
                scope = CoroutineScope(Dispatchers.Unconfined),
                isOnline = { false },
                queuedCompletionKeys = { emptySet() },
                online = MutableStateFlow(false),
                clock = Clock.fixed(StreakHarness.now, ZoneOffset.UTC),
                zone = { StreakHarness.saoPaulo },
                watchMidnight = false,
            )
        repository.start()
        repeat(done) { lesson -> repository.recordCompletion(DayCompletion("chave-$lesson", "licao-$lesson", today)) }
        return repository
    }

    private fun confirm(streak: Int): String = context.resources.getQuantityString(R.plurals.account_goal_met_confirm, streak, streak)

    // A regra: só quando a mudança cumpre o dia

    @Test
    fun loweringTheGoalToAReachedValueReturnsTheNewStreakOnlyThatTime() {
        val repository = progress(streakYesterday = 4, done = 2)

        assertNull("subir não cumpre nada", repository.setDailyGoal(3))
        assertEquals("de 3 para 2 com 2 feitas: o dia conta e a sequência sobe", 5, repository.setDailyGoal(2))
        assertEquals(5, repository.streak.value.current)
        // Com o dia já cumprido, mudar de novo não pede outra confirmação.
        assertNull(repository.setDailyGoal(3))
        assertNull(repository.setDailyGoal(1))
    }

    @Test
    fun loweringTheGoalBelowWhatWasDoneButNotReachedShowsNothing() {
        val repository = progress(streakYesterday = 4, done = 1)

        assertNull("de 3 para 2 com 1 feita: ainda falta", repository.setDailyGoal(2))
        assertEquals("de 2 para 1 com 1 feita: agora conta", 5, repository.setDailyGoal(1))
    }

    @Test
    fun theTextFollowsTextosMdWithThePlatformPlural() {
        assertEquals("Meta do dia cumprida. Sua sequência agora é de 1 dia.", confirm(1))
        assertEquals("Meta do dia cumprida. Sua sequência agora é de 5 dias.", confirm(5))
    }

    // A tela

    private fun setApp(repository: DailyProgressRepository) {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor(), progress = repository)
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                )
            }
        }
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
    }

    private fun chooseGoal(goal: Int) {
        composeRule.onNodeWithTag(AccountGoalTestTags.GOAL_ROW).performScrollTo().performClick()
        composeRule.onNodeWithTag(AccountGoalTestTags.option(goal)).performClick()
        composeRule.waitForIdle()
    }

    private fun shown(message: String): Boolean = composeRule.onAllNodes(hasText(message)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theAccountShowsTheSnackbarWithTheNewStreakWhenTheLowerGoalMeetsTheDay() {
        setApp(progress(streakYesterday = 4, done = 2))

        chooseGoal(2)

        composeRule.onNode(hasText(confirm(5))).assertIsDisplayed()
        // O Snackbar do M3 é uma região anunciada com educação (estados.md seção 10).
        composeRule
            .onNode(
                hasText(confirm(5)).and(
                    hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)),
                ),
            ).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsDisplayed()
    }

    @Test
    fun theFirstDayOfTheStreakSaysOneDay() {
        setApp(progress(streakYesterday = null, done = 1))

        chooseGoal(1)

        composeRule.onNode(hasText(confirm(1))).assertIsDisplayed()
        assertTrue(confirm(1).endsWith("1 dia."))
    }

    @Test
    fun raisingTheGoalShowsNothing() {
        val repository = progress(streakYesterday = 4, done = 2)
        repository.setDailyGoal(1)
        setApp(repository)

        chooseGoal(3)

        assertTrue(listOf(1, 2, 3, 4, 5, 6).none { shown(confirm(it)) })
    }
}
