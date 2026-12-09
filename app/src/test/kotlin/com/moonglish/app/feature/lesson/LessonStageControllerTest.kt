package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.launch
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
 * Máquina de etapas da S-09 (D1 com o círculo Seguir do P39, estados.md seções 5 e 10), com relógio
 * virtual: começa sozinha sem legenda, anel de 5 s, etapa 2 com legenda em inglês, anel de 5 s,
 * exercício; e os controles.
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

    /** Etapa 1 até o fim e a contagem de 5 s inteira: a etapa 2 toca. */
    private fun TestScope.reachStage2() {
        endClip()
        advanceTimeBy(5_001)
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
    fun endOfStage1RunsTheFollowRingFor5sThenPlaysAgainWithEnglishCaption() =
        runTest {
            startPlaying()
            endClip()

            val countdown = requireNotNull(state.countdown)
            assertEquals(CountdownTarget.ENGLISH_STAGE, countdown.target)
            assertEquals(5_000, countdown.totalMillis)
            assertEquals(5, countdown.remainingSeconds)
            assertTrue(countdown.running)
            assertEquals(LessonStep.COUNTDOWN, state.step)

            advanceTimeBy(4_900)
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
    fun endOfStage2RunsTheFollowRingFor5sThenOpensTheExerciseWithTheClipPaused() =
        runTest {
            startPlaying()
            reachStage2()
            endClip()

            val countdown = requireNotNull(state.countdown)
            assertEquals(CountdownTarget.EXERCISE, countdown.target)
            assertEquals(5_000, countdown.totalMillis)
            advanceTimeBy(4_900)
            runCurrent()
            assertFalse(state.inExercise)

            advanceTimeBy(101)
            runCurrent()
            assertTrue(state.inExercise)
            assertFalse(state.playing)
            assertEquals(LessonStep.EXERCISE, state.step)
            assertEquals(SubtitleStage.ENGLISH, state.attempt.answeredAfterStage)
            assertFalse(state.canFollowToExercise)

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
    fun countdownPausesWithTheMenuStopsOnPlayAndFollowsNow() =
        runTest {
            startPlaying()
            endClip()

            // Menu aberto: "Contagem pausada", o anel fica onde estava e retoma de onde parou.
            controller.setHold(LessonHold.MENU, true)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(5_000, requireNotNull(state.countdown).remainingMillis)
            assertTrue(requireNotNull(state.countdown).paused)

            controller.setHold(LessonHold.MENU, false)
            assertFalse(requireNotNull(state.countdown).paused)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(4_000, requireNotNull(state.countdown).remainingMillis)

            // Pausar (o mesmo que tocar no vídeo) para a contagem, sem tocar o trecho; o círculo volta
            // a levar ao exercício (P39b, P39-q3).
            controller.togglePlay()
            runCurrent()
            assertNull(state.countdown)
            assertFalse(state.playing)
            assertEquals(1, state.countdownStops)
            assertTrue(state.canFollowToExercise)
            assertEquals(CountdownTarget.EXERCISE, state.followTarget)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            assertFalse(state.inExercise)

            // Tocar de novo toca o trecho do início; no fim, o anel corre de novo e o círculo segue na hora.
            controller.togglePlay()
            assertTrue(state.playing)
            assertEquals("seek:0", player.commands.last { it.startsWith("seek") })
            endClip()
            assertEquals(5_000, requireNotNull(state.countdown).totalMillis)
            controller.follow()
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)
        }

    @Test
    fun followCountdownPublishesStateOnlyWhenTheShownSecondChanges() =
        runTest {
            startPlaying(screenReader = true)
            // Cada estado novo da página, como o LessonFeedViewModel o recebe.
            val states = mutableListOf<LessonStageState>()
            backgroundScope.launch { controller.state.collect { states += it } }
            runCurrent()

            // Com leitor de tela: 10 s depois de um anúncio de 2,5 s.
            endClip()
            assertEquals(Countdown(CountdownTarget.ENGLISH_STAGE, 10_000, 10_000, announcementMillis = 2_500), state.countdown)
            states.clear()
            val published = mutableListOf<Countdown?>()
            backgroundScope.launch { controller.state.collect { published += it.countdown } }
            runCurrent()
            assertEquals(1, published.size)

            // Durante o anúncio, nada; quando ele acaba, o anel passa a correr.
            advanceTimeBy(2_499)
            runCurrent()
            assertEquals(1, published.size)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(2, published.size)
            assertEquals(10_000L, published.last()?.remainingMillis)
            assertTrue(requireNotNull(published.last()).running)

            // Os ticks de 100 ms no meio do segundo não publicam; o segundo que vira, sim.
            advanceTimeBy(999)
            runCurrent()
            assertEquals(2, published.size)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(3, published.size)
            assertEquals(9_000L, published.last()?.remainingMillis)
            assertEquals(9, published.last()?.remainingSeconds)

            // Pausar no meio do segundo publica o restante exato; parado, nada muda; retomar publica de novo.
            advanceTimeBy(300)
            runCurrent()
            assertEquals(3, published.size)
            controller.setHold(LessonHold.MENU, true)
            runCurrent()
            assertEquals(4, published.size)
            assertEquals(8_700L, published.last()?.remainingMillis)
            assertTrue(requireNotNull(published.last()).paused)
            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(4, published.size)
            controller.setHold(LessonHold.MENU, false)
            runCurrent()
            assertEquals(5, published.size)
            assertEquals(8_700L, published.last()?.remainingMillis)
            assertTrue(requireNotNull(published.last()).running)

            // Segue publicando só quando o segundo vira: 8, 7, ..., 1, e o fim tira a contagem.
            advanceTimeBy(8_699)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            advanceTimeBy(1)
            runCurrent()
            val rest = published.drop(5)
            assertEquals((8 downTo 1).toList(), rest.takeWhile { it != null }.map { it?.remainingSeconds })
            assertEquals((8 downTo 1).map { it * 1_000L }, rest.takeWhile { it != null }.map { it?.remainingMillis })
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)

            // A página inteira recebeu só esses estados durante a contagem: anúncio acabou, 9, pausa,
            // retomada, 8 a 1 e o fim (o primeiro estado sem contagem).
            val duringCountdown = states.takeWhile { it.countdown != null }
            assertEquals(1 + 1 + 1 + 1 + 8, duringCountdown.size)
            assertNull(states[duringCountdown.size].countdown)
        }

    @Test
    fun turningTheLoopOnStopsTheFollowCountdown() =
        runTest {
            startPlaying()
            endClip()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(4, requireNotNull(state.countdown).remainingSeconds)

            // Ação "Ligar laço" do leitor de tela com o anel correndo: a contagem para, como no Repetir.
            assertEquals(true, controller.toggleLoop())
            runCurrent()
            assertNull(state.countdown)
            assertTrue(state.loopOn)

            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            assertFalse(state.inExercise)
            assertTrue(state.loopOn)
            assertNull(state.countdown)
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
            // A contagem dobra para 10 s e só anda depois do anúncio (P39d).
            val countdown = requireNotNull(state.countdown)
            assertEquals(10_000, countdown.totalMillis)
            assertFalse(countdown.running)
            advanceTimeBy(2_500)
            runCurrent()
            assertEquals(10_000, requireNotNull(state.countdown).remainingMillis)
            assertTrue(requireNotNull(state.countdown).running)
            advanceTimeBy(9_950)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            advanceTimeBy(100)
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.ENGLISH, state.stage)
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

            // Repetir durante a contagem a para e toca de novo na mesma etapa.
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
    fun followCircleFromStage1OpensTheExerciseAndKeepsThatItWasAnsweredAfterStage1() =
        runTest {
            startPlaying()
            assertTrue(state.canFollowToExercise)

            controller.follow()
            runCurrent()

            assertTrue(state.inExercise)
            assertFalse(state.playing)
            assertEquals(SubtitleStage.NONE, state.attempt.answeredAfterStage)
            assertFalse(state.canFollowToExercise)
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
            controller.follow()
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
            assertEquals("contagem parada em segundo plano", 5_000, requireNotNull(state.countdown).remainingMillis)

            controller.setHold(LessonHold.BACKGROUND, false)
            controller.follow()
            runCurrent()
            assertTrue(state.playing)
            controller.setHold(LessonHold.BACKGROUND, true)
            assertFalse(state.playing)
            controller.setHold(LessonHold.BACKGROUND, false)
            runCurrent()

            assertFalse("na volta, fica pausado", state.playing)
            assertFalse(events.names.contains(LessonEvents.LESSON_EXITED))
        }

    /** O aluno arrasta a bolinha [handle] até [atMs] e solta (P36b). */
    private fun TestScope.choose(
        handle: LoopHandle,
        atMs: Long,
    ) {
        controller.startLoopDrag(handle)
        controller.dragLoopHandle(handle, atMs)
        controller.releaseLoopHandle(handle)
        runCurrent()
    }

    private val lastSeek: String get() = player.commands.last { it.startsWith("seek") }

    // --- Pedaço escolhido (P36) ----------------------------------------------------------------

    @Test
    fun chosenRangeLoopsAndHoldsTheStage() =
        runTest {
            startPlaying()
            player.positionMs = 1_000
            advanceTimeBy(60)

            // Arrastar o fim: o trecho pausa sem som e o vídeo mostra o quadro sob o dedo (P36b).
            controller.startLoopDrag(LoopHandle.END)
            assertEquals(LoopHandle.END, state.loopDragging)
            assertFalse(state.playing)
            assertFalse(player.playing)
            assertEquals("pause", player.commands.last())
            controller.dragLoopHandle(LoopHandle.END, 3_000)
            assertEquals("scrub:3000", player.commands.last())
            assertEquals(3_000, state.positionMs)
            assertEquals(LoopRange(0, 3_000), state.loopRange)
            // Mínimo de 1 s: a bolinha para a 1 s da outra, sem empurrá-la (P36e).
            controller.dragLoopHandle(LoopHandle.END, 400)
            assertEquals(LoopRange(0, 1_000), state.loopRange)
            assertEquals("scrub:1000", player.commands.last())
            controller.dragLoopHandle(LoopHandle.END, 4_000)

            // Soltar longe da ponta: sem encaixe; toca com som desde o início do pedaço, que fica no player.
            assertFalse(controller.releaseLoopHandle(LoopHandle.END))
            runCurrent()
            assertNull(state.loopDragging)
            assertEquals(listOf("seek:0", "loop:0-4000", "play"), player.commands.takeLast(3))
            assertTrue(state.playing)
            assertTrue("pedaço tocou antes de responder", state.attempt.loopRangeUsed)

            // O início: para a 1 s do fim e, solto em 2 s, o pedaço vai de 2 a 4 s.
            controller.startLoopDrag(LoopHandle.START)
            controller.dragLoopHandle(LoopHandle.START, 3_500)
            assertEquals(LoopRange(3_000, 4_000), state.loopRange)
            controller.dragLoopHandle(LoopHandle.START, 2_000)
            controller.releaseLoopHandle(LoopHandle.START)
            runCurrent()
            assertEquals(LoopRange(2_000, 4_000), state.loopRange)
            assertEquals(listOf("seek:2000", "loop:2000-4000", "play"), player.commands.takeLast(3))

            // O fim solto a menos de 0,3 s do fim do trecho encaixa nele (vibração leve) e toca depois
            // de a bolinha deslizar até a ponta.
            controller.startLoopDrag(LoopHandle.END)
            controller.dragLoopHandle(LoopHandle.END, 5_800)
            assertTrue("encaixou", controller.releaseLoopHandle(LoopHandle.END, settleMillis = 200))
            assertEquals(LoopRange(2_000, 6_000), state.loopRange)
            runCurrent()
            assertFalse("toca depois do encaixe", state.playing)
            advanceTimeBy(201)
            runCurrent()
            assertTrue(state.playing)
            assertEquals("play", player.commands.last())

            // O trecho chega ao fim do pedaço: volta na hora ao início dele, sem contagem, e a etapa
            // não avança sozinha (P36c).
            endClip()
            assertNull(state.countdown)
            assertTrue(state.playing)
            assertEquals("seek:2000", lastSeek)
            assertEquals("play", player.commands.last())
            endClip()
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            assertNull(state.countdown)
            assertEquals("voltar no pedaço não é repetir", 0, state.attempt.replayCount)

            // Repetir volta ao início do pedaço (P36e).
            player.positionMs = 4_500
            advanceTimeBy(60)
            controller.repeat()
            runCurrent()
            assertEquals("seek:2000", lastSeek)
            assertTrue(state.playing)
            assertEquals(1, state.attempt.replayCount)

            // Pausar e Tocar: dentro do pedaço retoma do mesmo ponto; fora dele, do início do pedaço.
            player.positionMs = 3_000
            advanceTimeBy(60)
            controller.togglePlay()
            val seeks = player.commands.count { it.startsWith("seek") }
            controller.togglePlay()
            assertEquals(seeks, player.commands.count { it.startsWith("seek") })
            assertEquals(3_000, player.positionMs)
            controller.togglePlay()
            player.positionMs = 1_000
            controller.togglePlay()
            assertEquals("seek:2000", lastSeek)

            // O início solto perto do começo do trecho encaixa: com as duas bolinhas nas pontas vale
            // o trecho inteiro, sem pedaço no player.
            controller.startLoopDrag(LoopHandle.START)
            controller.dragLoopHandle(LoopHandle.START, 200)
            assertTrue(controller.releaseLoopHandle(LoopHandle.START))
            runCurrent()
            assertNull(state.loopRange)
            assertEquals(listOf("seek:0", "loop:off", "play"), player.commands.takeLast(3))
            assertNull(player.loop)

            // Sem pedaço, o fim do trecho volta a levar à etapa 2; arrastar com o anel correndo para
            // a contagem e a etapa fica.
            endClip()
            assertEquals(CountdownTarget.ENGLISH_STAGE, state.countdown?.target)
            controller.startLoopDrag(LoopHandle.END)
            assertNull(state.countdown)
            controller.dragLoopHandle(LoopHandle.END, 3_000)
            controller.releaseLoopHandle(LoopHandle.END)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(SubtitleStage.NONE, state.stage)
            assertEquals(LoopRange(0, 3_000), state.loopRange)
        }

    @Test
    fun chosenRangeResetsOnStageChangeAndKeepsWithExercise() =
        runTest {
            startPlaying()

            // Um passo do leitor de tela pausa e mostra o quadro, sem tocar: o pedaço ainda não tocou.
            controller.stepLoopHandle(LoopHandle.END, forward = false)
            assertEquals(LoopRange(0, 5_500), state.loopRange)
            assertFalse(state.playing)
            assertEquals("seek:5500", lastSeek)
            assertFalse(state.attempt.loopRangeUsed)
            // Tocar depois de ajustar: desde o início do pedaço, e agora o pedaço tocou.
            controller.togglePlay()
            assertEquals("seek:0", lastSeek)
            assertTrue(state.playing)
            assertTrue(state.attempt.loopRangeUsed)

            choose(LoopHandle.START, 1_000)
            choose(LoopHandle.END, 3_000)
            assertEquals(LoopRange(1_000, 3_000), state.loopRange)

            // A mesma etapa de novo toca o pedaço; outra etapa volta às pontas e toca o trecho
            // inteiro (P36d).
            controller.selectStage(SubtitleStage.NONE)
            assertEquals(LoopRange(1_000, 3_000), state.loopRange)
            assertEquals("seek:1000", lastSeek)
            controller.selectStage(SubtitleStage.ENGLISH)
            runCurrent()
            assertNull(state.loopRange)
            assertNull(player.loop)
            assertEquals("seek:0", lastSeek)
            assertTrue(state.playing)

            // Etapa 2, pedaço de 2 s até o fim do trecho e o círculo Seguir parado: o pedaço continua.
            choose(LoopHandle.START, 2_000)
            assertEquals(LoopRange(2_000, 6_000), state.loopRange)
            controller.follow()
            runCurrent()
            assertTrue(state.inExercise)
            assertFalse(state.playing)
            assertEquals(LoopRange(2_000, 6_000), state.loopRange)
            assertEquals(2_000L..6_000L, player.loop)
            // No exercício aberto, Tocar toca o pedaço e ele repete; nada avança.
            controller.togglePlay()
            endClip()
            assertEquals("seek:2000", lastSeek)
            assertTrue(state.playing)
            assertTrue(state.inExercise)
            assertNull(state.countdown)

            // Recolhido: no fim do pedaço ele volta ao início e o exercício não reabre (P36-q2).
            controller.collapseExercise()
            assertEquals(LoopRange(2_000, 6_000), state.loopRange)
            controller.togglePlay()
            endClip()
            advanceTimeBy(5_000)
            runCurrent()
            assertNull(state.countdown)
            assertFalse(state.inExercise)
            assertTrue(state.exerciseCollapsed)
            assertTrue(state.playing)
            assertEquals(SubtitleStage.ENGLISH, state.stage)

            // A resposta que libera a etapa 3 volta as bolinhas às pontas; a tentativa leva o pedaço
            // escolhido usado antes de responder (P36d, P36h).
            controller.returnToExercise()
            val helps = controller.answerExercise()
            assertTrue(helps.loopRangeUsed)
            assertTrue(state.stage3Available)
            assertNull(state.loopRange)
            assertNull(player.loop)

            // Nas respostas seguintes o pedaço continua (P36-q1).
            controller.collapseExercise()
            choose(LoopHandle.START, 1_500)
            controller.returnToExercise()
            controller.answerExercise()
            assertEquals(LoopRange(1_500, 6_000), state.loopRange)
            assertEquals(1_500L..6_000L, player.loop)

            // Sair da lição descarta o pedaço (H9): o player para sem ele e nada mais o muda.
            controller.exit(LessonExitReason.SWIPE)
            assertNull(player.loop)
            assertEquals("stop", player.commands.last())
            controller.startLoopDrag(LoopHandle.START)
            controller.stepLoopHandle(LoopHandle.START, forward = true)
            assertNull(state.loopDragging)
            assertEquals("stop", player.commands.last())
        }

    @Test
    fun movingTheEndHandleToTheClipEndDoesNotAdvanceTheStage() =
        runTest {
            // Como o Media3: buscar o fim exato do trecho deixa o player no fim e avisa Ended.
            player.clipEndMs = detail.clip.durationMs
            startPlaying()

            // Arrastar o fim até a ponta direita: o quadro do fim aparece, nada avança.
            controller.startLoopDrag(LoopHandle.END)
            controller.dragLoopHandle(LoopHandle.END, 3_000)
            controller.dragLoopHandle(LoopHandle.END, 6_000)
            runCurrent()
            assertEquals("scrub:6000", player.commands.last())
            assertNull(state.countdown)
            assertEquals(LoopHandle.END, state.loopDragging)
            // Soltar na ponta: o trecho inteiro toca do início, na mesma etapa, sem contagem.
            controller.releaseLoopHandle(LoopHandle.END)
            runCurrent()
            advanceTimeBy(5_000)
            runCurrent()
            assertNull(state.countdown)
            assertEquals(SubtitleStage.NONE, state.stage)
            assertTrue(state.playing)
            assertEquals("seek:0", lastSeek)

            // Com um início escolhido, o fim arrastado até a ponta e solto: toca do início do pedaço.
            choose(LoopHandle.START, 2_000)
            choose(LoopHandle.END, 4_000)
            choose(LoopHandle.END, 6_000)
            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(LoopRange(2_000, 6_000), state.loopRange)
            assertNull(state.countdown)
            assertTrue(state.playing)
            assertEquals("seek:2000", lastSeek)

            // Passos do leitor de tela até a ponta: pausa e mostra o quadro do fim, sem tocar nem avisar.
            controller.stepLoopHandle(LoopHandle.END, forward = false)
            controller.stepLoopHandle(LoopHandle.END, forward = true)
            runCurrent()
            assertEquals("seek:6000", lastSeek)
            advanceTimeBy(5_000)
            runCurrent()
            assertNull(state.countdown)
            assertFalse(state.playing)
            assertEquals(SubtitleStage.NONE, state.stage)

            // Com o exercício recolhido, o passo até a ponta não reabre o exercício (P33d só ao tocar).
            controller.follow()
            controller.collapseExercise()
            controller.stepLoopHandle(LoopHandle.END, forward = false)
            controller.stepLoopHandle(LoopHandle.END, forward = true)
            advanceTimeBy(5_000)
            runCurrent()
            assertNull(state.countdown)
            assertFalse(state.inExercise)
            assertTrue(state.exerciseCollapsed)
            assertFalse(state.playing)
        }

    @Test
    fun clipEndingWhilePlayingStillStartsTheCountdown() =
        runTest {
            player.clipEndMs = detail.clip.durationMs
            startPlaying()

            // Sem pedaço, o fim tocando leva à contagem entre etapas, como antes.
            endClip()
            assertEquals(CountdownTarget.ENGLISH_STAGE, state.countdown?.target)
            controller.follow()
            runCurrent()
            assertEquals(SubtitleStage.ENGLISH, state.stage)

            // Exercício recolhido: o fim tocando reabre o mesmo exercício depois da contagem (P33d).
            controller.follow()
            controller.collapseExercise()
            controller.togglePlay()
            endClip()
            assertEquals(CountdownTarget.EXERCISE, state.countdown?.target)
            advanceTimeBy(5_001)
            runCurrent()
            assertTrue(state.inExercise)
            assertNull(state.countdown)

            // Com pedaço até o fim do trecho, o fim tocando volta ao início dele, sem contagem.
            controller.collapseExercise()
            choose(LoopHandle.START, 2_000)
            assertTrue(state.playing)
            endClip()
            assertNull(state.countdown)
            assertTrue(state.playing)
            assertEquals("seek:2000", lastSeek)
            assertFalse(state.inExercise)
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
