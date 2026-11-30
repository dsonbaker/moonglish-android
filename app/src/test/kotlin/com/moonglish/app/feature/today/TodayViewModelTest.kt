package com.moonglish.app.feature.today

import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.contractLessons
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Modifier

/** Estados do feed de Hoje (estados.md, seção 8) a partir da lista da API. */
class TodayViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lessons = FakeLessonsRepository()
    private val connectivity = FakeConnectivityMonitor(online = true)

    private fun viewModel() = TodayViewModel(lessons, connectivity)

    @Test
    fun startsLoadingThenOpensTheFeedOnTheFirstUnfinishedLesson() =
        runTest {
            lessons.result = ApiResult.Success(contractLessons())
            val gate = CompletableDeferred<Unit>().also { lessons.gate = it }
            val vm = viewModel()
            runCurrent()

            assertEquals(TodayUiState.Loading, vm.uiState.value)

            gate.complete(Unit)
            advanceUntilIdle()

            val feed = vm.uiState.value as TodayUiState.Feed
            assertEquals(2, feed.initialPage)
            assertEquals(
                listOf("Curta de exemplo 1", "Curta de exemplo 2", "Curta de exemplo 3", "Curta de exemplo 4"),
                feed.lessons.map {
                    it.workTitle
                },
            )
            assertEquals(listOf(true, true, false, false), feed.lessons.map { it.completed })
            // Lições e o item de fim.
            assertEquals(5, feed.pageCount)
        }

    @Test
    fun allLessonsCompletedOpensOnTheEndItem() =
        runTest {
            lessons.result = ApiResult.Success(contractLessons(List(4) { LessonStatus.COMPLETED }))
            val vm = viewModel()
            advanceUntilIdle()

            val feed = vm.uiState.value as TodayUiState.Feed
            assertEquals(feed.endPage, feed.initialPage)
        }

    @Test
    fun emptyListShowsEmptyState() =
        runTest {
            lessons.result = ApiResult.Success(emptyList())
            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(TodayUiState.Empty, vm.uiState.value)
        }

    @Test
    fun serverFailureShowsErrorAndRetryLoadsAgain() =
        runTest {
            lessons.result = ApiResult.Failure(ApiError.Http(500, "internal_error"))
            val vm = viewModel()
            advanceUntilIdle()
            assertEquals(TodayUiState.Error, vm.uiState.value)

            lessons.result = ApiResult.Success(contractLessons())
            vm.retry()
            advanceUntilIdle()

            assertTrue(vm.uiState.value is TodayUiState.Feed)
            assertEquals(2, lessons.calls)
        }

    @Test
    fun networkFailureWithNetworkAvailableIsError() =
        runTest {
            lessons.result = ApiResult.Failure(ApiError.Network)
            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(TodayUiState.Error, vm.uiState.value)
        }

    @Test
    fun withoutNetworkOnFirstOpenShowsOfflineAndDoesNotCallTheApi() =
        runTest {
            connectivity.setOnline(false)
            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(TodayUiState.Offline, vm.uiState.value)
            assertEquals(0, lessons.calls)
        }

    @Test
    fun networkLostDuringTheCallShowsOffline() =
        runTest {
            lessons.result = ApiResult.Failure(ApiError.Network)
            val gate = CompletableDeferred<Unit>().also { lessons.gate = it }
            val vm = viewModel()
            runCurrent()

            connectivity.setOnline(false)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(TodayUiState.Offline, vm.uiState.value)
        }

    @Test
    fun whenTheNetworkComesBackTheFeedLoadsByItself() =
        runTest {
            connectivity.setOnline(false)
            lessons.result = ApiResult.Success(contractLessons())
            val vm = viewModel()
            advanceUntilIdle()
            assertEquals(TodayUiState.Offline, vm.uiState.value)

            connectivity.setOnline(true)
            advanceUntilIdle()

            assertTrue(vm.uiState.value is TodayUiState.Feed)
            assertEquals(1, lessons.calls)
        }

    @Test
    fun retryWhileOfflineStaysOffline() =
        runTest {
            connectivity.setOnline(false)
            val vm = viewModel()
            advanceUntilIdle()

            vm.retry()
            advanceUntilIdle()

            assertEquals(TodayUiState.Offline, vm.uiState.value)
        }

    @Test
    fun feedStateIgnoresTheFocusReductionAndUsesNextAsStart() {
        val feed = feedStateOf(contractLessons()) as TodayUiState.Feed

        assertEquals(2, feed.initialPage)
        // A página só leva obra, nível, se está concluída e o BlurHash do primeiro quadro do trecho
        // (P31): nada da redução foco antes da resposta.
        assertEquals(
            setOf("id", "workTitle", "cefrLevel", "completed", "posterBlurHash"),
            TodayLesson::class.java.declaredFields
                .filterNot { Modifier.isStatic(it.modifiers) }
                .map { it.name }
                .toSet(),
        )
    }

    @Test
    fun withoutNextTheFirstNotCompletedLessonStartsTheFeed() {
        val statuses = listOf(LessonStatus.COMPLETED, LessonStatus.AVAILABLE, LessonStatus.AVAILABLE, LessonStatus.AVAILABLE)

        val feed = feedStateOf(contractLessons(statuses)) as TodayUiState.Feed

        assertEquals(1, feed.initialPage)
    }
}
