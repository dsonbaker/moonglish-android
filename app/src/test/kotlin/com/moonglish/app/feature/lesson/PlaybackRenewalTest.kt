package com.moonglish.app.feature.lesson

import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.PLAYBACK_EXPIRES_AT
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Reprodução só pela URL assinada (P26): o app pede `POST /v1/clips/{id}/playback` quando passa do
 * `expires_at` e quando o player recebe 401 ou 403, sem erro visível. Se a renovação falhar, o
 * trecho mostra o erro com "Tentar de novo" e não deixa responder (H9).
 */
class PlaybackRenewalTest {
    private val player = FakeClipPlayer()
    private val events = RecordingAnalyticsEvents()
    private val repository = FakeLessonsRepository()
    private var now: Instant = TEST_NOW
    private var online = true

    private lateinit var controller: LessonStageController
    private val statuses = mutableListOf<ClipStatus>()
    private val state get() = controller.state.value

    private fun renewed(
        clipId: String,
        token: String,
    ) = ApiResult.Success(
        Playback(clipId, "https://stream.example/$clipId/$token/video.m3u8", now.plus(Duration.ofHours(1))),
    )

    private fun TestScope.startPlaying(expiresAt: Instant = PLAYBACK_EXPIRES_AT): String {
        val detail = lessonDetail(expiresAt = expiresAt)
        controller =
            LessonStageController(
                lessonId = detail.id,
                clip = detail.clip,
                player = player,
                renewPlayback = repository::renewPlayback,
                events = events,
                scope = backgroundScope,
                now = { now },
                isOnline = { online },
            )
        controller.state.onEach { statuses += it.clipStatus }.launchIn(backgroundScope)
        controller.start(LessonArrival.OPEN, screenReaderOn = false)
        controller.setAutoPlayAllowed(true)
        runCurrent()
        player.emit(ClipPlayerEvent.Ready(detail.clip.id))
        advanceTimeBy(301)
        runCurrent()
        return detail.clip.id
    }

    private fun assertNoVisibleError() = assertFalse("nenhum erro visível", statuses.any { it is ClipStatus.Failed })

    @Test
    fun expiredUrlIsRenewedBeforeTheClipLoads() =
        runTest {
            val clipId = lessonDetail().clip.id
            repository.renewals += renewed(clipId, "token-2")

            startPlaying(expiresAt = TEST_NOW.minusSeconds(1))

            assertEquals(listOf(clipId), repository.renewRequests)
            assertEquals(listOf("https://stream.example/$clipId/token-2/video.m3u8"), player.loads.map { it.second })
            assertEquals(ClipStatus.Ready, state.clipStatus)
            assertTrue(state.playing)
            assertNoVisibleError()
        }

    @Test
    fun repeatingAfterTheUrlExpiredRenewsWithoutVisibleError() =
        runTest {
            val clipId = startPlaying()
            assertTrue(repository.renewRequests.isEmpty())
            repository.renewals += renewed(clipId, "token-2")
            player.positionMs = 6_000
            player.emit(ClipPlayerEvent.Ended(clipId))
            runCurrent()

            now = PLAYBACK_EXPIRES_AT.plusSeconds(1)
            controller.repeat()
            runCurrent()

            assertEquals(listOf(clipId), repository.renewRequests)
            val load = player.loads.last()
            assertEquals("https://stream.example/$clipId/token-2/video.m3u8", load.second)
            assertEquals(0L, load.third)
            assertEquals("play", player.commands.last())
            player.emit(ClipPlayerEvent.Ready(clipId))
            runCurrent()
            assertEquals(ClipStatus.Ready, state.clipStatus)
            assertTrue(state.playing)
            assertNoVisibleError()
        }

    @Test
    fun playerRefusedWith403RenewsAndContinuesFromTheSamePoint() =
        runTest {
            val clipId = startPlaying()
            repository.renewals += renewed(clipId, "token-2")
            player.positionMs = 2_500
            advanceTimeBy(60)

            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            runCurrent()

            assertEquals(listOf(clipId), repository.renewRequests)
            assertEquals(Triple(clipId, "https://stream.example/$clipId/token-2/video.m3u8", 2_500L), player.loads.last())
            assertTrue(player.playing)
            player.emit(ClipPlayerEvent.Ready(clipId))
            runCurrent()
            assertEquals(ClipStatus.Ready, state.clipStatus)
            assertTrue(state.playing)
            assertNoVisibleError()
        }

    @Test
    fun playerRefusedWith401AlsoRenews() =
        runTest {
            val clipId = startPlaying()
            repository.renewals += renewed(clipId, "token-2")

            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 401))
            runCurrent()
            player.emit(ClipPlayerEvent.Ready(clipId))
            runCurrent()

            assertEquals(listOf(clipId), repository.renewRequests)
            assertEquals(ClipStatus.Ready, state.clipStatus)
            assertNoVisibleError()
        }

    @Test
    fun theRenewedUrlRefusedAgainShowsTheErrorInsteadOfRenewingInALoop() =
        runTest {
            val clipId = startPlaying()
            repository.renewals += renewed(clipId, "token-2")

            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            runCurrent()
            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            runCurrent()

            assertEquals(1, repository.renewRequests.size)
            assertEquals(ClipStatus.Failed(offline = false), state.clipStatus)
        }

    @Test
    fun failedRenewalShowsTheErrorWithRetryAndDoesNotAllowAnswering() =
        runTest {
            val clipId = startPlaying()
            online = false
            repository.renewals += ApiResult.Failure(ApiError.Network)

            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            runCurrent()

            assertEquals(ClipStatus.Failed(offline = true), state.clipStatus)
            assertFalse(state.playing)
            assertFalse("sem o trecho não dá para responder", state.canAnswer)
            assertFalse(state.canFollowToExercise)
            controller.follow()
            controller.togglePlay()
            assertFalse(state.inExercise)
            assertFalse(state.playing)
            // Sem resposta, a contagem para o exercício também não começa.
            player.emit(ClipPlayerEvent.Ended(clipId))
            runCurrent()
            assertFalse(state.inExercise)
        }

    @Test
    fun retryAfterTheErrorRenewsAgainAndPlays() =
        runTest {
            val clipId = startPlaying()
            repository.renewals += ApiResult.Failure(ApiError.Http(500, "internal_error"))
            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            runCurrent()
            assertEquals(ClipStatus.Failed(offline = false), state.clipStatus)

            now = PLAYBACK_EXPIRES_AT.plusSeconds(1)
            repository.renewals.clear()
            repository.renewals += renewed(clipId, "token-3")
            controller.retry()
            runCurrent()
            assertEquals(ClipStatus.Loading, state.clipStatus)
            player.emit(ClipPlayerEvent.Ready(clipId))
            runCurrent()

            assertEquals("https://stream.example/$clipId/token-3/video.m3u8", player.loads.last().second)
            assertEquals(ClipStatus.Ready, state.clipStatus)
            assertTrue("a lição já tinha começado: volta a tocar", state.playing)
        }

    @Test
    fun otherPlaybackFailureShowsTheErrorWithoutRenewing() =
        runTest {
            val clipId = startPlaying()

            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = null))
            runCurrent()

            assertTrue(repository.renewRequests.isEmpty())
            assertEquals(ClipStatus.Failed(offline = false), state.clipStatus)
            assertFalse(state.canAnswer)
        }

    @Test
    fun eventsOfAnotherClipAreIgnored() =
        runTest {
            startPlaying()

            player.emit(ClipPlayerEvent.Failed("outro-trecho", httpStatus = 403))
            runCurrent()

            assertTrue(repository.renewRequests.isEmpty())
            assertEquals(ClipStatus.Ready, state.clipStatus)
        }

    @Test
    fun clipThatNeverGetsReadyShowsTheErrorInsteadOfLoadingForever() =
        runTest {
            val detail = lessonDetail()
            controller =
                LessonStageController(
                    lessonId = detail.id,
                    clip = detail.clip,
                    player = player,
                    renewPlayback = repository::renewPlayback,
                    events = events,
                    scope = backgroundScope,
                    now = { now },
                    isOnline = { online },
                )
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)

            advanceTimeBy(19_999)
            runCurrent()
            assertEquals(ClipStatus.Loading, state.clipStatus)

            advanceTimeBy(2)
            runCurrent()
            assertEquals(ClipStatus.Failed(offline = false), state.clipStatus)
            assertFalse(state.canAnswer)
        }
}
