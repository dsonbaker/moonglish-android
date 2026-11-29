package com.moonglish.app.feature.lesson

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager.PreloadStatus
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ClipReadiness
import com.moonglish.app.media.Media3ClipPlayer
import com.moonglish.app.media.PreloadWindow
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Pré-carga da lição anterior e das 2 seguintes (P30 do ticket 04): a janela (P30a) e a chegada
 * numa lição pré-carregada sem o estado Carregando, para a frente ou para trás (P30b). O Carregando
 * continua para a página sem pré-carga e para a renovação da reprodução assinada.
 */
@OptIn(ExperimentalCoroutinesApi::class, UnstableApi::class)
class LessonFeedPreloadTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeLessonsRepository()
    private val player = FakeClipPlayer()
    private val events = RecordingAnalyticsEvents()
    private val ids = (1..5).map { "licao-$it" }

    /** Roda o teste e, no fim, sai da lição (o trecho tocando lê a posição em laço). */
    private fun runLessonTest(body: suspend TestScope.(LessonFeedViewModel) -> Unit) =
        runTest {
            val vm =
                LessonFeedViewModel(
                    repository = repository,
                    player = player,
                    events = events,
                    connectivity = FakeConnectivityMonitor(),
                    now = { TEST_NOW },
                )
            try {
                body(vm)
            } finally {
                vm.onTodayVisibilityChanged(false)
            }
        }

    private fun clipOf(index: Int) = lessonDetail(ids[index]).clip.id

    private fun urlOf(index: Int) =
        lessonDetail(ids[index])
            .clip.playback.hlsUrl

    /** A página [index] encaixa, o trecho fica pronto e, com a S-40 resolvida, toca. */
    private fun TestScope.settleAndPlay(
        vm: LessonFeedViewModel,
        index: Int,
        arrival: LessonArrival = LessonArrival.OPEN,
    ) {
        vm.onPageSettled(index, ids, arrival)
        runCurrent()
        player.emit(ClipPlayerEvent.Ready(clipOf(index)))
        advanceTimeBy(SETTLE_MILLIS)
        runCurrent()
    }

    /** Tudo o que a página da lição [lessonId] mostra de estado do trecho, emissão por emissão. */
    private fun TestScope.statusesShownBy(
        vm: LessonFeedViewModel,
        lessonId: String,
    ): List<ClipStatus?> {
        val shown = mutableListOf<ClipStatus?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state.collect { shown += it.clipStatusOf(lessonId) }
        }
        return shown
    }

    @Test
    fun preloadWindowIsThePreviousAndTheNextTwoLessons() =
        runLessonTest { vm ->
            vm.onPageSettled(2, ids, LessonArrival.OPEN)
            runCurrent()

            assertEquals(2, player.preloadIndex)
            assertEquals(setOf(1, 3, 4), player.preloads.map { it.feedIndex }.toSet())
            player.preloads.forEach { request ->
                assertEquals(clipOf(request.feedIndex), request.clipId)
                assertEquals(urlOf(request.feedIndex), request.url)
            }

            // Na primeira lição, só as 2 seguintes.
            vm.onPageSettled(0, ids, LessonArrival.SWIPE_DOWN)
            runCurrent()

            assertEquals(0, player.preloadIndex)
            assertEquals(setOf(1, 2), player.preloads.map { it.feedIndex }.toSet())
            // Na última, só a anterior; no item de fim, a última lição.
            assertEquals(listOf(3), PreloadWindow.around(4, ids.size))
            assertEquals(listOf(4), PreloadWindow.around(ids.size, ids.size))
        }

    @Test
    fun everyLessonInTheWindowLoadsAtLeastTheFirstThreeSeconds() =
        runLessonTest { vm ->
            vm.onPageSettled(2, ids, LessonArrival.OPEN)
            runCurrent()

            val window = player.preloads.map { it.feedIndex }
            assertEquals(3, window.size)
            window.forEach { feedIndex ->
                val status = Media3ClipPlayer.preloadStatusFor(currentIndex = 2, feedIndex = feedIndex)
                assertEquals("página $feedIndex", PreloadStatus.STAGE_SPECIFIED_RANGE_LOADED, status.stage)
                assertEquals("do começo do trecho, página $feedIndex", 0L, status.startPositionMs)
                assertTrue("pelo menos 3 s, página $feedIndex", status.durationMs >= 3_000L)
            }
            // Fora da janela, nada pré-carregado.
            listOf(0, 5, 6).forEach { feedIndex ->
                val status = Media3ClipPlayer.preloadStatusFor(currentIndex = 2, feedIndex = feedIndex)
                assertEquals("página $feedIndex", PreloadStatus.STAGE_NOT_PRELOADED, status.stage)
            }
            assertFalse("a lição fora da janela nem é buscada", repository.detailRequests.contains("licao-1"))
            assertFalse(player.preloads.any { it.clipId == clipOf(0) })
        }

    @Test
    fun arrivingAtAPreloadedNextLessonNeverShowsLoading() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            assertTrue(player.preloads.any { it.feedIndex == 1 && it.clipId == clipOf(1) })
            // A seguinte ficou com o player preparado, parada no primeiro quadro.
            player.readiness[clipOf(1)] = ClipReadiness.READY
            val shown = statusesShownBy(vm, "licao-2")
            player.calls.clear()

            vm.onPageSettled(1, ids, LessonArrival.SWIPE_UP)
            runCurrent()

            assertFalse("passou pelo Carregando: $shown", shown.contains(ClipStatus.Loading))
            assertEquals(ClipStatus.Ready, shown.last())
            // O player da página nova virou o da tela antes de a lição carregar o trecho.
            assertEquals("preload:1", player.calls.first())
            assertTrue(player.calls.contains("load:${clipOf(1)}"))
            assertEquals(Triple(clipOf(1), urlOf(1), 0L), player.loads.last())

            // Toca 300 ms depois do encaixe, sem esperar outro aviso do player.
            advanceTimeBy(SETTLE_MILLIS)
            runCurrent()
            val active = requireNotNull(vm.state.value.active)
            assertEquals("licao-2", active.lessonId)
            assertTrue(active.playing)
            assertFalse(shown.contains(ClipStatus.Loading))
        }

    @Test
    fun goingBackToThePreviousLessonNeverShowsLoading() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            vm.onSelectStage(SubtitleStage.ENGLISH)
            runCurrent()
            player.readiness[clipOf(1)] = ClipReadiness.READY
            vm.onPageSettled(1, ids, LessonArrival.SWIPE_UP)
            runCurrent()
            advanceTimeBy(SETTLE_MILLIS)
            runCurrent()

            // A lição que saiu é a anterior: fica na janela, parada no começo do trecho.
            assertTrue(player.preloads.any { it.feedIndex == 0 && it.clipId == clipOf(0) })
            player.readiness[clipOf(0)] = ClipReadiness.READY
            val shown = statusesShownBy(vm, "licao-1")

            vm.onPageSettled(0, ids, LessonArrival.SWIPE_DOWN)
            runCurrent()

            assertFalse("passou pelo Carregando: $shown", shown.contains(ClipStatus.Loading))
            assertEquals(ClipStatus.Ready, shown.last())
            // Recomeça do início (H9): trecho do começo, etapa 1, sem nada guardado da visita anterior.
            assertEquals(Triple(clipOf(0), urlOf(0), 0L), player.loads.last())
            advanceTimeBy(SETTLE_MILLIS)
            runCurrent()
            val back = requireNotNull(vm.state.value.active)
            assertEquals("licao-1", back.lessonId)
            assertEquals(SubtitleStage.NONE, back.stage)
            assertEquals(0L, back.positionMs)
            assertTrue(back.playing)
            assertEquals("swipe_down", events.last(LessonEvents.LESSON_STARTED)[LessonEvents.PROP_ARRIVAL])
            assertFalse(shown.contains(ClipStatus.Loading))
        }

    @Test
    fun arrivingAtALessonWithoutPreloadStillShowsLoading() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            val shown = statusesShownBy(vm, "licao-2")

            vm.onPageSettled(1, ids, LessonArrival.SWIPE_UP)
            runCurrent()

            assertEquals(ClipStatus.Loading, shown.last())
            player.emit(ClipPlayerEvent.Ready(clipOf(1)))
            runCurrent()
            assertEquals(ClipStatus.Ready, shown.last())
        }

    @Test
    fun aLessonOnlyInMemoryWaitsForTheDecoderWithoutLoading() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            // O começo do trecho está na memória, mas o player da página ainda não abriu o decodificador.
            player.readiness[clipOf(2)] = ClipReadiness.PRELOADED
            val shown = statusesShownBy(vm, "licao-3")

            vm.onPageSettled(2, ids, LessonArrival.SWIPE_UP)
            runCurrent()

            assertEquals(ClipStatus.Preparing, shown.last())
            assertFalse(requireNotNull(vm.state.value.active).canAnswer)
            player.emit(ClipPlayerEvent.Ready(clipOf(2)))
            advanceTimeBy(SETTLE_MILLIS)
            runCurrent()
            assertFalse(shown.contains(ClipStatus.Loading))
            assertEquals(ClipStatus.Ready, shown.last())
            assertTrue(requireNotNull(vm.state.value.active).playing)
        }

    @Test
    fun anExpiredPlaybackStillShowsLoadingWhileItIsRenewed() =
        runLessonTest { vm ->
            val expired = lessonDetail(ids[1], expiresAt = TEST_NOW.minusSeconds(1))
            repository.details[ids[1]] = ApiResult.Success(expired)
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            // URL vencida não entra na pré-carga.
            assertFalse(player.preloads.any { it.feedIndex == 1 })
            player.readiness[clipOf(1)] = ClipReadiness.READY
            val shown = statusesShownBy(vm, "licao-2")

            vm.onPageSettled(1, ids, LessonArrival.SWIPE_UP)
            runCurrent()

            assertTrue(shown.contains(ClipStatus.Loading))
            assertEquals(listOf(clipOf(1)), repository.renewRequests)
        }

    private companion object {
        /** 300 ms depois do encaixe, e mais 1. */
        const val SETTLE_MILLIS = 301L
    }
}
