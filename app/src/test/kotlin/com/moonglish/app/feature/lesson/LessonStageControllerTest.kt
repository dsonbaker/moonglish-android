package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Máquina de etapas da S-09 (D1, estados.md seções 5 e 10), com relógio virtual: começa sozinha
 * sem legenda, 2,5 s, etapa 2 com legenda em inglês, 1,5 s, exercício; e os controles.
 */
class LessonStageControllerTest {
    private val player = FakeClipPlayer()
    private val events = RecordingAnalyticsEvents()
    private val repository = FakeLessonsRepository()
    private val detail = lessonDetail()
    private val clipId = detail.clip.id

    private lateinit var controller: LessonStageController

    private val state get() = controller.state.value

    private fun TestScope.newController(): LessonStageController =
        LessonStageController(
            lessonId = detail.id,
            clip = detail.clip,
            player = player,
            renewPlayback = repository::renewPlayback,
            events = events,
            scope = backgroundScope,
            now = { TEST_NOW },
            isOnline = { true },
        ).also { controller = it }

    /** Página encaixada, trecho pronto e S-40 resolvida: o trecho começa sozinho em 300 ms. */
    private fun TestScope.startPlaying(screenReader: Boolean = false) {
        newController()
        controller.start(LessonArrival.OPEN, screenReaderOn = screenReader)
        controller.setAutoPlayAllowed(true)
        runCurrent()
        player.emit(ClipPlayerEvent.Ready(clipId))
        runCurrent()
        advanceTimeBy(if (screenReader) 1_801 else 301)
        runCurrent()
    }

    private fun TestScope.endClip() {
        player.emit(ClipPlayerEvent.Ended(clipId))
        runCurrent()
    }

    /** Etapa 1 até o fim e a contagem de 2,5 s inteira: a etapa 2 toca. */
    private fun TestScope.reachStage2() {
        endClip()
        advanceTimeBy(2_501)
        runCurrent()
    }

    @Test
    fun startsByItselfWithoutSubtitleAfterThePageSettles() =
        runTest {
            newController()
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)
            runCurrent()
            player.emit(ClipPlayerEvent.Ready(clipId))
            runCurrent()

            advanceTimeBy(299)
            runCurrent()
            assertFalse("antes dos 300 ms do encaixe", state.playing)

            advanceTimeBy(2)
            runCurrent()
            assertTrue(state.playing)
            assertTrue(player.playing)
            assertEquals(SubtitleStage.NONE, state.stage)
            assertFalse(state.captionOn)
            player.positionMs = 1_500
            advanceTimeBy(60)
            assertNull("etapa 1 sem legenda", state.captionCue(detail.clip))
            assertEquals(LessonStep.STAGE_1, state.step)
            assertEquals(
                mapOf(LessonEvents.PROP_LESSON_ID to detail.id, LessonEvents.PROP_ARRIVAL to "open"),
                events.last(LessonEvents.LESSON_STARTED),
            )
        }

    @Test
    fun doesNotStartWhileTheConsentSheetIsOpen() =
        runTest {
            newController()
            controller.start(LessonArrival.SWIPE_UP, screenReaderOn = false)
            runCurrent()
            player.emit(ClipPlayerEvent.Ready(clipId))
            advanceTimeBy(5_000)
            runCurrent()
            assertFalse(state.playing)
            assertTrue(events.events.isEmpty())

            controller.setAutoPlayAllowed(true)
            runCurrent()

            assertTrue(state.playing)
            assertEquals("swipe_up", events.last(LessonEvents.LESSON_STARTED)[LessonEvents.PROP_ARRIVAL])
        }

    @Test
    fun endOfStage1Waits2500msWithCountdownThenPlaysAgainWithEnglishCaption() =
        runTest {
            startPlaying()
            endClip()

            val countdown = requireNotNull(state.countdown)
            assertEquals(CountdownTarget.ENGLISH_STAGE, countdown.target)
            assertEquals(2_500, countdown.totalMillis)
            assertEquals(3, countdown.remainingSeconds)
            assertEquals(LessonStep.COUNTDOWN, state.step)

            advanceTimeBy(2_400)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            assertEquals(1, requireNotNull(state.countdown).remainingSeconds)

            advanceTimeBy(101)
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)
            assertTrue(state.captionOn)
            assertTrue(state.playing)
            assertEquals("seek:0", player.commands.last { it.startsWith("seek") })
            assertEquals(
                mapOf(
                    LessonEvents.PROP_LESSON_ID to detail.id,
                    LessonEvents.PROP_FROM_STAGE to 1,
                    LessonEvents.PROP_TO_STAGE to 2,
                    LessonEvents.PROP_TRIGGER to "automatic",
                ),
                events.last(LessonEvents.SUBTITLE_STAGE_CHANGED),
            )
        }

    @Test
    fun englishCaptionFollowsTheTimeOfTheSpeech() =
        runTest {
            startPlaying()
            reachStage2()

            fun captionAt(position: Long): String? {
                player.positionMs = position
                advanceTimeBy(60)
                runCurrent()
                return state.captionCue(detail.clip)?.text
            }

            assertEquals("Hold on.", captionAt(200))
            assertNull("entre as falas não há legenda", captionAt(1_000))
            assertEquals("I'm gonna grab some coffee.", captionAt(1_100))
            assertEquals("I'm gonna grab some coffee.", captionAt(3_399))
            assertNull("sai no fim da fala", captionAt(3_400))
            assertEquals("Want one?", captionAt(3_700))
        }

    @Test
    fun endOfStage2Waits1500msThenOpensTheExerciseWithTheClipPaused() =
        runTest {
            startPlaying()
            reachStage2()
            endClip()

            val countdown = requireNotNull(state.countdown)
            assertEquals(CountdownTarget.EXERCISE, countdown.target)
            assertEquals(1_500, countdown.totalMillis)
            advanceTimeBy(1_400)
            runCurrent()
            assertFalse(state.inExercise)

            advanceTimeBy(101)
            runCurrent()
            assertTrue(state.inExercise)
            assertFalse(state.playing)
            assertEquals(LessonStep.EXERCISE, state.step)
            assertEquals(SubtitleStage.ENGLISH, state.attempt.answeredAfterStage)
            assertFalse(state.canSkip)

            // Depois do exercício nada avança sozinho e o trecho não toca em laço.
            controller.togglePlay()
            runCurrent()
            endClip()
            advanceTimeBy(10_000)
            runCurrent()
            assertNull(state.countdown)
            assertTrue(state.inExercise)
            assertFalse(state.playing)
        }

    @Test
    fun countdownPausesResumesAndGoesNow() =
        runTest {
            startPlaying()
            endClip()

            controller.countdownTogglePause()
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(2_500, requireNotNull(state.countdown).remainingMillis)
            assertTrue(requireNotNull(state.countdown).paused)

            controller.countdownTogglePause()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(1_500, requireNotNull(state.countdown).remainingMillis)

            controller.countdownGoNow()
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)
        }

    @Test
    fun withScreenReaderTheClipWaitsForTheAnnouncementAndTheCountdownDoubles() =
        runTest {
            newController()
            controller.start(LessonArrival.OPEN, screenReaderOn = true)
            controller.setAutoPlayAllowed(true)
            runCurrent()
            player.emit(ClipPlayerEvent.Ready(clipId))
            advanceTimeBy(1_000)
            runCurrent()
            assertFalse(state.playing)

            advanceTimeBy(801)
            runCurrent()
            assertTrue(state.playing)
            endClip()
            assertEquals(5_000, requireNotNull(state.countdown).totalMillis)
        }

    @Test
    fun repeatGoesBackToTheStartInTheSameStage() =
        runTest {
            startPlaying()
            reachStage2()
            player.positionMs = 3_000
            advanceTimeBy(60)

            controller.repeat()
            runCurrent()

            assertEquals(SubtitleStage.ENGLISH, state.stage)
            assertEquals(0, state.positionMs)
            assertEquals(0, player.positionMs)
            assertTrue(state.playing)
            assertEquals(1, state.attempt.replayCount)

            // Repetir durante a contagem cancela o aviso e toca de novo na mesma etapa.
            endClip()
            controller.repeat()
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)
            assertEquals(2, state.attempt.replayCount)
        }

    @Test
    fun pauseStopsTheClipAndPlayResumesFromTheSamePoint() =
        runTest {
            startPlaying()
            player.positionMs = 3_000
            advanceTimeBy(60)

            controller.togglePlay()
            runCurrent()
            assertFalse(state.playing)
            assertFalse(player.playing)
            assertEquals(3_000, state.positionMs)

            advanceTimeBy(5_000)
            controller.togglePlay()
            runCurrent()
            assertTrue(state.playing)
            assertEquals(3_000, player.positionMs)
            assertEquals("play", player.commands.last())
            assertEquals(0, state.attempt.replayCount)
        }

    @Test
    fun slowPlaybackStaysOnAcrossRepeatAndStageChangeUntilTurnedOff() =
        runTest {
            startPlaying()

            controller.toggleSlow()
            controller.repeat()
            controller.selectStage(SubtitleStage.ENGLISH)
            runCurrent()
            assertTrue(state.slow)
            assertTrue(player.slowOn)
            assertEquals(listOf("slow:true"), player.commands.filter { it.startsWith("slow") })

            controller.toggleSlow()
            assertFalse(state.slow)
            assertFalse(player.slowOn)
            assertTrue("0,75x usado fica para a tentativa", state.attempt.slowPlaybackUsed)
        }

    @Test
    fun manualCaptionInStage1ShowsEnglishAndIsKeptForTheAttempt() =
        runTest {
            startPlaying()
            player.positionMs = 1_200
            advanceTimeBy(60)

            controller.toggleCaption()
            assertTrue(state.captionOn)
            assertEquals(SubtitleStage.NONE, state.stage)
            assertEquals("I'm gonna grab some coffee.", state.captionCue(detail.clip)?.text)
            assertTrue(state.attempt.subtitleManuallyEnabled)

            controller.toggleCaption()
            assertFalse(state.captionOn)
            assertTrue(state.attempt.subtitleManuallyEnabled)
        }

    @Test
    fun skipToExerciseFromStage1OpensItAndKeepsThatItWasAnsweredAfterStage1() =
        runTest {
            startPlaying()
            assertTrue(state.canSkip)

            controller.skipToExercise()
            runCurrent()

            assertTrue(state.inExercise)
            assertFalse(state.playing)
            assertEquals(SubtitleStage.NONE, state.attempt.answeredAfterStage)
            assertFalse(state.canSkip)
            assertEquals("skip", events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)[LessonEvents.PROP_TRIGGER])
            assertEquals(1, events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)[LessonEvents.PROP_FROM_STAGE])
        }

    @Test
    fun choosingAnotherStagePlaysInItAndStage3StaysLockedBeforeTheAnswer() =
        runTest {
            startPlaying()
            player.positionMs = 2_000
            advanceTimeBy(60)

            controller.selectStage(SubtitleStage.ENGLISH)
            runCurrent()
            assertEquals(SubtitleStage.ENGLISH, state.stage)
            assertTrue(state.captionOn)
            assertEquals(0, player.positionMs)
            assertTrue(state.playing)
            assertEquals("selector", events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)[LessonEvents.PROP_TRIGGER])

            controller.selectStage(SubtitleStage.NONE)
            assertEquals(SubtitleStage.NONE, state.stage)
            assertFalse(state.captionOn)

            val changes = events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED }
            controller.selectStage(SubtitleStage.PORTUGUESE)
            assertEquals(SubtitleStage.NONE, state.stage)
            assertEquals(changes, events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED })
        }

    @Test
    fun leavingStopsTheClipDiscardsProgressAndRecordsTheStep() =
        runTest {
            startPlaying()
            reachStage2()

            controller.exit(LessonExitReason.SWIPE)
            runCurrent()

            assertEquals("stop", player.commands.last())
            assertFalse(state.playing)
            assertEquals(
                mapOf(
                    LessonEvents.PROP_LESSON_ID to detail.id,
                    LessonEvents.PROP_STEP to "stage_2",
                    LessonEvents.PROP_STAGE to 2,
                    LessonEvents.PROP_REASON to "swipe",
                ),
                events.last(LessonEvents.LESSON_EXITED),
            )
            // Depois de sair, nada mais toca nem conta.
            val commands = player.commands.size
            controller.togglePlay()
            controller.repeat()
            endClip()
            advanceTimeBy(5_000)
            assertEquals(commands, player.commands.size)
            assertEquals(1, events.names.count { it == LessonEvents.LESSON_EXITED })
        }

    @Test
    fun leavingRecordsCountdownAndExerciseSteps() =
        runTest {
            startPlaying()
            endClip()
            controller.exit(LessonExitReason.TAB)
            assertEquals("countdown", events.last(LessonEvents.LESSON_EXITED)[LessonEvents.PROP_STEP])
            assertEquals("tab", events.last(LessonEvents.LESSON_EXITED)[LessonEvents.PROP_REASON])

            startPlaying()
            controller.skipToExercise()
            controller.exit(LessonExitReason.SWIPE)
            assertEquals("exercise", events.last(LessonEvents.LESSON_EXITED)[LessonEvents.PROP_STEP])
        }

    @Test
    fun leavingBeforeTheClipStartedRecordsNothing() =
        runTest {
            newController()
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            runCurrent()

            controller.exit(LessonExitReason.SWIPE)

            assertTrue(events.events.isEmpty())
        }

    @Test
    fun backgroundPausesWithoutExitEventAndTheClipStaysPausedOnReturn() =
        runTest {
            startPlaying()
            endClip()

            controller.setHold(LessonHold.BACKGROUND, true)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals("contagem parada em segundo plano", 2_500, requireNotNull(state.countdown).remainingMillis)

            controller.setHold(LessonHold.BACKGROUND, false)
            controller.countdownGoNow()
            runCurrent()
            assertTrue(state.playing)
            controller.setHold(LessonHold.BACKGROUND, true)
            assertFalse(state.playing)
            controller.setHold(LessonHold.BACKGROUND, false)
            runCurrent()

            assertFalse("na volta, fica pausado", state.playing)
            assertFalse(events.names.contains(LessonEvents.LESSON_EXITED))
        }

    @Test
    fun stageMenuPausesTheClipAndTheCountdown() =
        runTest {
            startPlaying()
            controller.setHold(LessonHold.MENU, true)
            assertFalse(state.playing)

            controller.setHold(LessonHold.MENU, false)
            controller.selectStage(SubtitleStage.ENGLISH)
            runCurrent()
            assertTrue(state.playing)
        }
}
