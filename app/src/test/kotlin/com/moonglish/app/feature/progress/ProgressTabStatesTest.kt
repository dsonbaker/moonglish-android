package com.moonglish.app.feature.progress

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.WeekXpDto
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StoredTotals
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 06 do Progresso diário, C2: os estados da S-07 (estados.md seção 9). Vazio da primeira sessão com
 * "O que aparece aqui" acima dos números reais (com 0 lições, também "Ver lições de hoje", que leva a Hoje);
 * carregando com o esqueleto do tamanho dos blocos, sem brilho, ou os números guardados; erro sem números
 * com "Tentar de novo"; erro com números e o aviso de números da última vez; sem internet com os números do
 * aparelho e o aviso, atualizando sozinho quando a rede volta.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ProgressTabStatesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val streak = StreakSummary(current = 5, longest = 12, freezes = 1)
    private val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
    private val firstLesson = ProgressTotals(xpWeek = 30, xpTotal = 30, lessonsCompleted = 1, reductionsUnderstood = 1)
    private val noLessons = ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)

    private fun text(id: Int) = context.getString(id)

    /** A S-07 ligada ao ViewModel e ao repositório falso, como na aba. */
    private fun setScreen(
        progress: FakeDailyProgressSource,
        onSeeToday: () -> Unit = {},
    ) {
        val viewModel = ProgressViewModel(progress)
        composeRule.setContent {
            MoonglishTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                ProgressScreen(state = state, onRetry = viewModel::retry, onOpenStreak = {}, onSeeTodayLessons = onSeeToday)
            }
        }
    }

    private fun top(tag: String) = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top

    /** O nó com [text] dentro do nó com a tag [parent]. */
    private fun inside(
        parent: String,
        text: String,
    ) = composeRule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(parent)))

    // Mapeamento dos estados

    @Test
    fun statesFollowTheStoredNumbersAndTheLastServerConversation() {
        assertEquals(ProgressUiState.Loading, progressUiStateOf(streak, null, ProgressSyncState.LOADING))
        assertEquals(ProgressUiState.Error, progressUiStateOf(streak, null, ProgressSyncState.FAILED))
        assertEquals(ProgressUiState.Error, progressUiStateOf(streak, null, ProgressSyncState.OFFLINE))
        assertEquals(ProgressUiState.Numbers(streak, totals), progressUiStateOf(streak, totals, ProgressSyncState.LOADING))
        assertEquals(ProgressUiState.Numbers(streak, totals), progressUiStateOf(streak, totals, ProgressSyncState.FRESH))
        assertEquals(
            ProgressUiState.Numbers(streak, totals, notice = ProgressStaleNotice.ERROR),
            progressUiStateOf(streak, totals, ProgressSyncState.FAILED),
        )
        assertEquals(
            ProgressUiState.Numbers(streak, totals, notice = ProgressStaleNotice.OFFLINE),
            progressUiStateOf(streak, totals, ProgressSyncState.OFFLINE),
        )
        assertEquals(
            ProgressIntro.EXPLAIN_WITH_TODAY,
            (progressUiStateOf(streak, noLessons, ProgressSyncState.FRESH) as ProgressUiState.Numbers).intro,
        )
        assertEquals(
            ProgressIntro.EXPLAIN,
            (progressUiStateOf(streak, firstLesson, ProgressSyncState.FRESH) as ProgressUiState.Numbers).intro,
        )
        assertEquals(
            null,
            (progressUiStateOf(streak, totals.copy(lessonsCompleted = 2), ProgressSyncState.FRESH) as ProgressUiState.Numbers).intro,
        )
    }

    // Vazio (primeira sessão)

    @Test
    fun firstSessionShowsTheIntroCardAboveTheRealNumbers() {
        setScreen(FakeDailyProgressSource(streak = StreakSummary(current = 1, longest = 1, freezes = 1), totals = firstLesson))

        composeRule.onNodeWithTag(ProgressTestTags.INTRO).assertIsDisplayed()
        inside(ProgressTestTags.INTRO, text(R.string.progress_intro_title)).assertIsDisplayed().assert(isHeading())
        inside(ProgressTestTags.INTRO, text(R.string.progress_intro_body)).assertIsDisplayed()
        // Com uma lição feita, sem "Ver lições de hoje".
        composeRule.onNodeWithTag(ProgressTestTags.TODAY_ACTION).assertDoesNotExist()
        // Os números reais logo abaixo: sequência de 1 dia, 1 lição, o XP ganho.
        composeRule.onNodeWithTag(ProgressTestTags.STREAK).assert(hasContentDescription("Sequência de 1 dia", substring = true))
        composeRule
            .onNodeWithTag(ProgressTestTags.LESSONS)
            .assert(hasContentDescription(context.getString(R.string.progress_block_a11y, "1", text(R.string.progress_lessons_done))))
        composeRule.onNodeWithTag(ProgressTestTags.XP_TOTAL).assert(hasContentDescription("30 XP no total"))
        assertTrue("o cartão fica acima dos números", top(ProgressTestTags.INTRO) < top(ProgressTestTags.STREAK))
    }

    @Test
    fun withNoLessonsTheIntroAlsoLeadsToToday() {
        var seeToday = 0
        setScreen(FakeDailyProgressSource(totals = noLessons), onSeeToday = { seeToday++ })

        composeRule
            .onNodeWithTag(ProgressTestTags.TODAY_ACTION)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.soon_action_today)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()

        assertEquals(1, seeToday)
        composeRule.onNodeWithTag(ProgressTestTags.STREAK).assert(hasContentDescription("Sequência de 0 dias", substring = true))
    }

    @Test
    fun seeTodayLessonsGoesToTheTodayTab() {
        val progress = FakeDailyProgressSource(totals = noLessons)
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

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()
        composeRule.onNodeWithTag(ProgressTestTags.TODAY_ACTION).performClick()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithTag(ProgressTestTags.SCREEN).assertDoesNotExist()
    }

    // Carregando

    @Test
    fun loadingWithoutStoredNumbersShowsTheSkeletonAnnouncedToTheScreenReader() {
        setScreen(FakeDailyProgressSource(sync = ProgressSyncState.LOADING))

        composeRule
            .onNodeWithTag(ProgressTestTags.LOADING)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.progress_loading_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        listOf(
            ProgressTestTags.STREAK,
            ProgressTestTags.XP_WEEK,
            ProgressTestTags.XP_TOTAL,
            ProgressTestTags.LESSONS,
            ProgressTestTags.REDUCTIONS,
        ).forEach { block ->
            composeRule.onNodeWithTag(ProgressTestTags.skeleton(block)).assertIsDisplayed()
            composeRule.onNodeWithTag(block).assertDoesNotExist()
        }
        composeRule.onNodeWithTag(ProgressTestTags.ERROR).assertDoesNotExist()
    }

    @Test
    fun skeletonBlocksHaveTheSizeOfTheRealBlocks() {
        val progress = FakeDailyProgressSource(streak = StreakSummary.NEW_LEARNER, sync = ProgressSyncState.LOADING)
        setScreen(progress)
        val blocks =
            listOf(
                ProgressTestTags.STREAK,
                ProgressTestTags.XP_WEEK,
                ProgressTestTags.XP_TOTAL,
                ProgressTestTags.LESSONS,
                ProgressTestTags.REDUCTIONS,
            )
        val skeleton = blocks.associateWith { composeRule.onNodeWithTag(ProgressTestTags.skeleton(it)).getUnclippedBoundsInRoot() }

        progress.totals.value = noLessons.copy(lessonsCompleted = 2)
        composeRule.waitForIdle()

        blocks.forEach { block ->
            val real = composeRule.onNodeWithTag(block).getUnclippedBoundsInRoot()
            assertEquals("altura de $block", real.height, skeleton.getValue(block).height)
            assertEquals("largura de $block", real.width, skeleton.getValue(block).width)
        }
    }

    @Test
    fun skeletonHasNoShimmerSoNothingMovesWithRemoveAnimations() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            setScreen(FakeDailyProgressSource(sync = ProgressSyncState.LOADING))
            composeRule.mainClock.autoAdvance = false

            val first = composeRule.onNodeWithTag(ProgressTestTags.LOADING).captureToImage().toPixelMap()
            composeRule.mainClock.advanceTimeBy(SHIMMER_WINDOW_MILLIS)
            val later = composeRule.onNodeWithTag(ProgressTestTags.LOADING).captureToImage().toPixelMap()

            assertEquals(first.width, later.width)
            assertEquals(first.height, later.height)
            for (x in 0 until first.width step PIXEL_STEP) {
                for (y in 0 until first.height step PIXEL_STEP) {
                    assertEquals("pixel ($x, $y) mudou", first[x, y], later[x, y])
                }
            }
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun loadingWithStoredNumbersShowsThemInsteadOfTheSkeleton() {
        setScreen(FakeDailyProgressSource(streak = streak, totals = totals, sync = ProgressSyncState.LOADING))

        composeRule.onNodeWithTag(ProgressTestTags.LOADING).assertDoesNotExist()
        composeRule.onNodeWithTag(ProgressTestTags.XP_TOTAL).assert(hasContentDescription("1.240 XP no total"))
        composeRule.onNodeWithTag(ProgressTestTags.STALE).assertDoesNotExist()
    }

    // Erro

    @Test
    fun errorWithoutNumbersShowsTitleBodyAndRetry() {
        val progress = FakeDailyProgressSource(sync = ProgressSyncState.FAILED)
        progress.onRefresh = {
            progress.totals.value = totals
            progress.syncState.value = ProgressSyncState.FRESH
        }
        setScreen(progress)

        composeRule.onNodeWithTag(ProgressTestTags.ERROR).assertIsDisplayed()
        inside(ProgressTestTags.ERROR, text(R.string.progress_error_title))
            .assertIsDisplayed()
            .assert(isHeading())
            .assert(hasText(text(R.string.progress_error_body)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag(ProgressTestTags.CONTENT).assertDoesNotExist()

        composeRule
            .onNodeWithTag(ProgressTestTags.ERROR_RETRY)
            .assert(hasText(text(R.string.common_retry)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()

        assertEquals(1, progress.refreshes)
        composeRule.onNodeWithTag(ProgressTestTags.ERROR).assertDoesNotExist()
        composeRule.onNodeWithTag(ProgressTestTags.XP_TOTAL).assert(hasContentDescription("1.240 XP no total"))
    }

    @Test
    fun errorWithStoredNumbersShowsThemWithTheStaleNoticeAndRetry() {
        val progress = FakeDailyProgressSource(streak = streak, totals = totals, sync = ProgressSyncState.FAILED)
        setScreen(progress)

        composeRule.onNodeWithTag(ProgressTestTags.ERROR).assertDoesNotExist()
        composeRule
            .onNodeWithTag(ProgressTestTags.STALE)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.progress_stale_error)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag(ProgressTestTags.XP_WEEK).assert(hasContentDescription("140 XP esta semana"))
        assertTrue("o aviso fica no topo", top(ProgressTestTags.STALE) < top(ProgressTestTags.STREAK))

        composeRule
            .onNodeWithTag(ProgressTestTags.STALE_RETRY)
            .assert(hasText(text(R.string.common_retry)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()

        assertEquals(1, progress.refreshes)
    }

    // Sem internet

    @Test
    fun offlineShowsTheDeviceNumbersWithTheNoticeAndNoRetry() {
        setScreen(FakeDailyProgressSource(streak = streak, totals = totals, sync = ProgressSyncState.OFFLINE))

        composeRule.onNodeWithTag(ProgressTestTags.STALE).assertIsDisplayed().assert(hasText(text(R.string.progress_stale_offline)))
        composeRule.onNodeWithTag(ProgressTestTags.STALE_RETRY).assertDoesNotExist()
        composeRule.onNodeWithTag(ProgressTestTags.LESSONS).assert(hasContentDescription("23 lições concluídas"))
    }

    @Test
    fun offlineScreenUpdatesByItselfWhenTheSourceChanges() {
        val progress = FakeDailyProgressSource(streak = streak, totals = totals, sync = ProgressSyncState.OFFLINE)
        setScreen(progress)
        composeRule.onNodeWithTag(ProgressTestTags.STALE).assertIsDisplayed()

        // A rede voltou e o repositório buscou sozinho: sem toque nenhum.
        progress.totals.value = totals.copy(xpTotal = 1300)
        progress.syncState.value = ProgressSyncState.FRESH
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ProgressTestTags.STALE).assertDoesNotExist()
        composeRule.onNodeWithTag(ProgressTestTags.XP_TOTAL).assert(hasContentDescription("1.300 XP no total"))
    }

    @Test
    fun theRepositoryFetchesByItselfWhenTheNetworkComesBack() =
        runTest {
            val stored =
                StoredTotals(xpWeek = 140, weekStart = "2026-12-07", xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
            val remote =
                StreakHarness.Remote(
                    ApiResult.Success(
                        StreakHarness.progress().copy(
                            xp = WeekXpDto(week = 150, weekStart = "2026-12-07", total = 1250),
                            lessonsCompleted = 24,
                            reductionsUnderstood = 15,
                        ),
                    ),
                )
            val app = app(stored = DailyProgressSnapshot(totals = stored), remote = remote, online = false)

            val offline = progressUiStateOf(app.repository.streak.value, app.repository.totals.value, app.repository.syncState.value)
            assertEquals(ProgressStaleNotice.OFFLINE, (offline as ProgressUiState.Numbers).notice)
            assertEquals(1240, offline.totals.xpTotal)
            assertEquals(0, remote.progressCalls)

            app.online.value = true
            runCurrent()

            val back = progressUiStateOf(app.repository.streak.value, app.repository.totals.value, app.repository.syncState.value)
            assertEquals(1, remote.progressCalls)
            assertEquals(null, (back as ProgressUiState.Numbers).notice)
            assertEquals(1250, back.totals.xpTotal)
            assertEquals(24, back.totals.lessonsCompleted)
        }

    @Test
    fun aFailedFetchWithStoredNumbersBecomesTheStaleError() =
        runTest {
            val stored =
                StoredTotals(xpWeek = 140, weekStart = "2026-12-07", xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
            val remote = StreakHarness.Remote(ApiResult.Failure(ApiError.Http(status = 500, code = "internal_error")))
            val app = app(stored = DailyProgressSnapshot(totals = stored), remote = remote)

            val state = progressUiStateOf(app.repository.streak.value, app.repository.totals.value, app.repository.syncState.value)

            assertEquals(ProgressStaleNotice.ERROR, (state as ProgressUiState.Numbers).notice)
            assertEquals(1240, state.totals.xpTotal)
        }

    private companion object {
        /** Mais que um ciclo de brilho comum (1 a 1,5 s). */
        const val SHIMMER_WINDOW_MILLIS = 1_600L
        const val PIXEL_STEP = 7
    }
}
