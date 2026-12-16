package com.moonglish.app.data.progress

import android.content.Context
import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.text.pluralQuantity
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.progress.ProgressScreen
import com.moonglish.app.feature.progress.ProgressShownText
import com.moonglish.app.feature.progress.ProgressTestTags
import com.moonglish.app.feature.progress.ProgressUiState
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.today.StreakSheetContent
import com.moonglish.app.feature.today.StreakTestTags
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.FakeLessonsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * O último número mostrado guardado no aparelho ([StoredShownNumbers], 06b) e lido por Flow no ViewModel (06e): a
 * gravação vai para o arquivo e volta na abertura seguinte; até a leitura terminar, o valor é
 * [LastShown.READING], e a Sequência (S-16) e o Progresso (S-07) que abrem antes dela esperam: animam a mudança
 * certa (do número guardado) e não animam o que não mudou. Uma leitura que falha conta como lida, sem nada.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class StoredShownNumbersTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun file() = folder.root.resolve("${StoredShownNumbers.FILE_NAME}.preferences_pb")

    private fun disk(scope: CoroutineScope): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = ::file)

    /** O aparelho com [values] já guardados, cuja leitura só termina quando o teste abre [gate]. */
    private class GatedDisk(
        private val delegate: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        val gate = CompletableDeferred<Unit>()

        override val data: Flow<Preferences> =
            flow {
                gate.await()
                emitAll(delegate.data)
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = delegate.updateData(transform)
    }

    /** Um aparelho cuja leitura falha. */
    private class BrokenDisk : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("disco ilegível") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("disco cheio")
    }

    // --- Gravação e leitura ---

    @Test
    fun aNumberMarkedShownIsWrittenAndReadOnTheNextOpening() =
        runTest {
            val firstRun = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + firstRun)
            val shown = StoredShownNumbers(disk(opened), opened)
            shown.loaded?.join()
            assertEquals("nada guardado: lido, sem número", LastShown.NONE, shown.lastShownNow(ShownNumbers.STREAK_SHEET))

            shown.markShown(ShownNumbers.STREAK_SHEET, 5)
            shown.markShown(ShownNumbers.PROGRESS_STREAK, 3)
            assertEquals("na memória na hora", 5, shown.last(ShownNumbers.STREAK_SHEET))
            runCurrent()
            shown.lastWrite?.join()
            firstRun.cancelAndJoin()

            // O app fecha e abre de novo: antes de a leitura terminar, nada decidido.
            val secondRun = Job()
            val reopened = CoroutineScope(backgroundScope.coroutineContext + secondRun)
            val again = StoredShownNumbers(disk(reopened), reopened)
            assertEquals(LastShown.READING, again.lastShownNow(ShownNumbers.STREAK_SHEET))
            again.loaded?.join()
            assertEquals(LastShown(loaded = true, value = 5), again.lastShownNow(ShownNumbers.STREAK_SHEET))
            assertEquals(LastShown(loaded = true, value = 3), again.lastShownNow(ShownNumbers.PROGRESS_STREAK))
            assertEquals(5, again.last(ShownNumbers.STREAK_SHEET))
            secondRun.cancelAndJoin()
        }

    @Test
    fun theFlowSaysReadingUntilTheDiskAnswersAndThenEachChange() =
        runTest {
            val run = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + run)
            val seeded = disk(opened)
            seeded.edit { it[intPreferencesKey(ShownNumbers.STREAK_SHEET)] = 4 }
            val gated = GatedDisk(seeded)
            val shown = StoredShownNumbers(gated, opened)
            val seen = mutableListOf<LastShown>()
            val collecting = launch { shown.lastShown(ShownNumbers.STREAK_SHEET).toList(seen) }
            runCurrent()
            assertEquals(listOf(LastShown.READING), seen)

            gated.gate.complete(Unit)
            shown.loaded?.join()
            runCurrent()
            shown.markShown(ShownNumbers.STREAK_SHEET, 5)
            runCurrent()
            assertEquals(
                listOf(LastShown.READING, LastShown(loaded = true, value = 4), LastShown(loaded = true, value = 5)),
                seen,
            )
            collecting.cancel()
            shown.lastWrite?.join()
            run.cancelAndJoin()
        }

    @Test
    fun aNumberMarkedBeforeTheReadingWinsOverTheStoredOne() =
        runTest {
            val run = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + run)
            val seeded = disk(opened)
            seeded.edit {
                it[intPreferencesKey(ShownNumbers.STREAK_SHEET)] = 4
                it[intPreferencesKey(ShownNumbers.PROGRESS_STREAK)] = 2
            }
            val gated = GatedDisk(seeded)
            val shown = StoredShownNumbers(gated, opened)
            shown.markShown(ShownNumbers.STREAK_SHEET, 6)
            assertEquals("antes da leitura, ainda lendo", LastShown.READING, shown.lastShownNow(ShownNumbers.STREAK_SHEET))

            gated.gate.complete(Unit)
            shown.loaded?.join()
            assertEquals(LastShown(loaded = true, value = 6), shown.lastShownNow(ShownNumbers.STREAK_SHEET))
            assertEquals("os outros vêm do aparelho", LastShown(loaded = true, value = 2), shown.lastShownNow(ShownNumbers.PROGRESS_STREAK))
            shown.lastWrite?.join()
            assertEquals(6, seeded.data.first()[intPreferencesKey(ShownNumbers.STREAK_SHEET)])
            run.cancelAndJoin()
        }

    @Test
    fun aFailedReadingCountsAsReadWithNothingStored() =
        runTest {
            val run = Job()
            val opened = CoroutineScope(backgroundScope.coroutineContext + run)
            val shown = StoredShownNumbers(BrokenDisk(), opened)
            shown.loaded?.join()
            assertEquals("a tela não fica esperando", LastShown.NONE, shown.lastShownNow(ShownNumbers.STREAK_SHEET))
            shown.markShown(ShownNumbers.STREAK_SHEET, 5)
            runCurrent()
            shown.lastWrite?.join()
            assertEquals("a gravação que falha fica na memória", 5, shown.last(ShownNumbers.STREAK_SHEET))
            run.cancelAndJoin()
        }

    // --- A tela que abre antes da leitura ---

    /**
     * O aparelho com a sequência [stored] guardada em [key], com a leitura parada no disco. O processo do app é o
     * `backgroundScope` do teste: a leitura e a gravação só andam quando o teste anda o dispatcher dele.
     */
    private suspend fun TestScope.gatedDevice(
        key: String,
        stored: Int,
    ): Pair<GatedDisk, StoredShownNumbers> {
        val seeded = disk(backgroundScope)
        seeded.edit { it[intPreferencesKey(key)] = stored }
        val gated = GatedDisk(seeded)
        val shown = StoredShownNumbers(gated, backgroundScope)
        runCurrent()
        assertEquals("a leitura espera o disco", LastShown.READING, shown.lastShownNow(key))
        return gated to shown
    }

    private fun sheetDays(count: Int): String = context.resources.getQuantityString(R.plurals.streak_days, pluralQuantity(count), count)

    private fun progressDays(count: Int): String = context.resources.getQuantityString(R.plurals.progress_streak_days, count, count)

    /** A S-16 ligada ao TodayViewModel, como no app. */
    private fun showSheet(
        viewModel: TodayViewModel,
        days: Int,
    ) {
        composeRule.setContent {
            val shown by viewModel.streakSheetShown.collectAsStateWithLifecycle()
            MoonglishTheme {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    StreakSheetContent(
                        summary = StreakSummary(current = days, longest = 12, freezes = 1),
                        goal = DailyGoalProgress(completed = 3, goal = 3, dayMet = true),
                        status = ProgressSyncState.FRESH,
                        onRetry = {},
                        onClose = {},
                        reducedMotion = false,
                        shown = shown,
                        onShown = viewModel::onStreakSheetShown,
                    )
                }
            }
        }
    }

    /** A S-07 ligada ao ProgressViewModel, como no app. */
    private fun showProgress(viewModel: ProgressViewModel) {
        composeRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val shown by viewModel.streakShown.collectAsStateWithLifecycle()
            MoonglishTheme {
                ProgressScreen(
                    state = state,
                    onRetry = {},
                    onOpenStreak = {},
                    onSeeTodayLessons = {},
                    streakShown = shown,
                    onStreakShown = viewModel::onStreakShown,
                )
            }
        }
    }

    /** O disco responde, a leitura termina e o ViewModel passa adiante, sem andar o relógio das animações. */
    private fun TestScope.finishReading(
        gated: GatedDisk,
        shown: StoredShownNumbers,
        read: () -> Boolean,
    ) {
        assertFalse("o ViewModel ainda espera a leitura", read())
        gated.gate.complete(Unit)
        // A leitura roda no backgroundScope: runCurrent anda o trabalho de fundo também (advanceUntilIdle só o da frente).
        runCurrent()
        assertTrue("a leitura terminou", shown.loaded?.isCompleted == true)
        // O relógio das animações fica parado: só a fila da thread principal anda, para o ViewModel receber a leitura.
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("o ViewModel recebeu a leitura", read())
    }

    private fun progressDaysOnScreen(): List<String> =
        composeRule
            .onAllNodes(hasTestTag(ProgressTestTags.value(ProgressTestTags.STREAK)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrElseNullable(ProgressShownText) { null } }

    @Test
    fun theSequenceOpenedBeforeTheReadingWaitsAndAnimatesFromTheStoredNumber() =
        runTest {
            val (gated, shown) = gatedDevice(ShownNumbers.STREAK_SHEET, stored = 4)
            val viewModel = TodayViewModel(FakeLessonsRepository(), FakeConnectivityMonitor(online = true), shownNumbers = shown)
            composeRule.mainClock.autoAdvance = false
            showSheet(viewModel, days = 5)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(300)
            assertEquals(LastShown.READING, viewModel.streakSheetShown.value)
            assertNull("antes da leitura, nada decidido nem marcado", shown.last(ShownNumbers.STREAK_SHEET))

            finishReading(gated, shown) { viewModel.streakSheetShown.value.loaded }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(100)
            composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(sheetDays(4)))
            composeRule.mainClock.advanceTimeBy(1_000)
            composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(sheetDays(5)))
            assertEquals("guarda o número mostrado", 5, shown.last(ShownNumbers.STREAK_SHEET))
            shown.lastWrite?.join()
            assertEquals(5, gated.data.first()[intPreferencesKey(ShownNumbers.STREAK_SHEET)])
        }

    @Test
    fun theSequenceOpenedBeforeTheReadingDoesNotAnimateWhatDidNotChange() =
        runTest {
            val (gated, shown) = gatedDevice(ShownNumbers.STREAK_SHEET, stored = 5)
            val viewModel = TodayViewModel(FakeLessonsRepository(), FakeConnectivityMonitor(online = true), shownNumbers = shown)
            composeRule.mainClock.autoAdvance = false
            showSheet(viewModel, days = 5)
            composeRule.mainClock.advanceTimeByFrame()
            finishReading(gated, shown) { viewModel.streakSheetShown.value.loaded }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag(StreakTestTags.SHEET_DAYS).assert(hasText(sheetDays(5)))
            assertEquals(5, shown.last(ShownNumbers.STREAK_SHEET))
        }

    @Test
    fun theProgressOpenedBeforeTheReadingWaitsAndAnimatesFromTheStoredNumber() =
        runTest {
            val (gated, shown) = gatedDevice(ShownNumbers.PROGRESS_STREAK, stored = 4)
            val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
            val source = FakeDailyProgressSource(streak = StreakSummary(current = 5, longest = 12, freezes = 1), totals = totals)
            val viewModel = ProgressViewModel(source, shownNumbers = shown)
            composeRule.mainClock.autoAdvance = false
            showProgress(viewModel)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(300)
            assertTrue(viewModel.uiState.value is ProgressUiState.Numbers)
            assertNull("antes da leitura, nada decidido nem marcado", shown.last(ShownNumbers.PROGRESS_STREAK))

            finishReading(gated, shown) { viewModel.streakShown.value.loaded }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(100)
            assertTrue("no começo, o número guardado", progressDaysOnScreen().contains(progressDays(4)))
            composeRule.mainClock.advanceTimeBy(1_000)
            assertEquals(listOf(progressDays(5)), progressDaysOnScreen())
            assertEquals(5, shown.last(ShownNumbers.PROGRESS_STREAK))
        }

    @Test
    fun theProgressOpenedBeforeTheReadingDoesNotAnimateWhatDidNotChange() =
        runTest {
            val (gated, shown) = gatedDevice(ShownNumbers.PROGRESS_STREAK, stored = 5)
            val totals = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 15)
            val source = FakeDailyProgressSource(streak = StreakSummary(current = 5, longest = 12, freezes = 1), totals = totals)
            val viewModel = ProgressViewModel(source, shownNumbers = shown)
            composeRule.mainClock.autoAdvance = false
            showProgress(viewModel)
            composeRule.mainClock.advanceTimeByFrame()
            finishReading(gated, shown) { viewModel.streakShown.value.loaded }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(listOf(progressDays(5)), progressDaysOnScreen())
        }
}
