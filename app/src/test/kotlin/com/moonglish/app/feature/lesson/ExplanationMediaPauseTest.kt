package com.moonglish.app.feature.lesson

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Occurrence
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.Media3ExplanationPlayer
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeExplanationPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.explanationDetail
import com.moonglish.app.testing.gonnaOccurrences
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/**
 * As mídias da S-10 param de verdade quando a S-10 fica em segundo plano (estados.md seções 11 e 13):
 * abrir a S-12 pela S-10 pausa o "Ouvir a 0,75x" (tocando ou carregando) e nada volta a tocar sozinho;
 * pausar durante a carga ou a renovação da URL cancela a carga e devolve o "Ouvir a 0,75x" a parado, sem
 * indicador girando; a pausa que o próprio player faz (foco de áudio, fone desconectado) mostra o
 * controle de tocar, e um toque volta a tocar.
 */
@RunWith(AndroidJUnit4::class)
class ExplanationMediaPauseTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = TestScope()
    private val player = FakeExplanationPlayer()
    private val connectivity = FakeConnectivityMonitor()
    private val renewRequests = mutableListOf<String>()
    private var renewDelayMillis = 0L

    private val media =
        ExplanationMediaController(
            player = player,
            renewPlayback = { clipId ->
                renewRequests += clipId
                delay(renewDelayMillis)
                ApiResult.Success(Playback(clipId, "https://stream.example/$clipId/token-2/video.m3u8", TEST_NOW.plusSeconds(3_600)))
            },
            scope = scope,
            now = { TEST_NOW },
            isOnline = connectivity::isOnline,
            online = connectivity.online,
        )

    private val freshClip: Clip = lessonDetail().clip
    private val expiredClip: Clip = lessonDetail(expiresAt = TEST_NOW.minusSeconds(1)).clip

    @After
    fun tearDown() {
        scope.cancel()
    }

    // --- Segundo plano durante a carga do "Ouvir a 0,75x" (item 2) ----------------------------------

    @Test
    fun pausingWhileTheExpiredUrlRenewsCancelsTheLoadAndNothingPlaysLater() {
        open(expiredClip)
        renewDelayMillis = 1_000
        media.toggleSlowListen()
        advance(0)
        assertEquals(SlowListenStatus.Loading, media.state.value.slow)
        assertEquals(listOf(expiredClip.id), renewRequests)

        // O app vai para segundo plano no meio da renovação.
        advance(500)
        media.pause()
        advance(0)
        assertEquals("parado, sem indicador girando", SlowListenStatus.Idle, media.state.value.slow)

        // A renovação cancelada não carrega nem toca depois.
        advance(2_000)
        assertTrue("nada carregou depois da pausa", player.loads.isEmpty())
        assertFalse(player.playing)
        assertFalse("play" in player.commands)
        assertEquals(SlowListenStatus.Idle, media.state.value.slow)

        // Na volta, um toque carrega e toca.
        renewDelayMillis = 0
        media.toggleSlowListen()
        advance(0)
        readyAndPlaying(expiredClip.id)
    }

    @Test
    fun pausingBetweenLoadAndReadyLeavesTheSlowListenStoppedInsteadOfLoadingForever() {
        open(freshClip)
        media.toggleSlowListen()
        advance(0)
        assertEquals(freshClip.id, player.loadedClipId)
        assertEquals(SlowListenStatus.Loading, media.state.value.slow)

        // Segundo plano entre o load e o STATE_READY.
        media.pause()
        advance(0)
        assertEquals(SlowListenStatus.Idle, media.state.value.slow)
        assertEquals("stop", player.commands.last())

        // O player termina de preparar depois: nada toca e o botão continua parado.
        player.emit(ClipPlayerEvent.Ready(freshClip.id))
        advance(1_000)
        assertFalse(player.playing)
        assertFalse("play" in player.commands)
        assertEquals(SlowListenStatus.Idle, media.state.value.slow)

        // Um toque volta a funcionar (antes, o Loading preso ignorava o toque).
        media.toggleSlowListen()
        advance(0)
        assertEquals(SlowListenStatus.Loading, media.state.value.slow)
        readyAndPlaying(freshClip.id)
    }

    @Test
    fun pausingWhileARefusedUrlRenewsDoesNotResumeInTheBackground() {
        open(freshClip)
        media.toggleSlowListen()
        advance(0)
        readyAndPlaying(freshClip.id)

        // URL recusada tocando: renova sem erro visível; o app vai para segundo plano no meio.
        renewDelayMillis = 1_000
        player.emit(ClipPlayerEvent.Failed(freshClip.id, httpStatus = 403))
        advance(0)
        assertEquals(listOf(freshClip.id), renewRequests)
        val loadsBefore = player.loads.size
        media.pause()
        advance(2_000)

        assertEquals("a renovação cancelada não recarrega", loadsBefore, player.loads.size)
        assertFalse(player.playing)
        assertEquals(SlowListenStatus.Idle, media.state.value.slow)
    }

    @Test
    fun pausingWhileTheOccurrenceRenewsReloadsItWithoutPlaying() {
        val occurrences = gonnaOccurrences()
        open(freshClip, occurrences)
        val occurrence = occurrences[0].clip.id
        media.openOccurrence(0)
        advance(0)
        player.emit(ClipPlayerEvent.Ready(occurrence))
        advance(SETTLE_MILLIS)
        assertTrue(media.state.value.occurrencePlaying)

        renewDelayMillis = 1_000
        player.emit(ClipPlayerEvent.Failed(occurrence, httpStatus = 401))
        advance(0)
        val commandsAtPause = player.commands.size
        media.pause()
        advance(2_000)
        player.emit(ClipPlayerEvent.Ready(occurrence))
        advance(SETTLE_MILLIS + SCREEN_READER_MILLIS)

        // A ocorrência fica pronta e parada no player aberto; só o toque do aluno toca.
        val after = player.commands.drop(commandsAtPause)
        assertFalse("nada tocou sozinho depois da pausa: $after", "play" in after)
        assertTrue(media.state.value.occurrenceReady)
        assertFalse(media.state.value.occurrencePlaying)
        assertEquals(0, media.state.value.playerIndex)
        media.toggleOccurrencePlay()
        advance(0)
        assertTrue(media.state.value.occurrencePlaying)
        assertTrue(player.playing)
    }

    // --- Pausa do próprio player (item 6) ----------------------------------------------------------

    @Test
    fun aPauseTheAppDidNotAskForShowsPlayAndATapPlaysAgain() {
        val occurrences = gonnaOccurrences()
        open(freshClip, occurrences)
        media.toggleSlowListen()
        advance(0)
        readyAndPlaying(freshClip.id)

        // Fone desconectado ou outro app com o foco de áudio: o player pausa sozinho.
        player.positionMs = 1_200
        player.pauseBySystem()
        advance(0)
        assertEquals(SlowListenStatus.Paused, media.state.value.slow)
        assertEquals(1_200, media.position.value)

        // Um toque volta a tocar, de onde parou.
        media.toggleSlowListen()
        advance(0)
        assertEquals(SlowListenStatus.Playing, media.state.value.slow)
        assertTrue(player.playing)
        assertEquals("play", player.commands.last())

        // O mesmo na ocorrência em tela cheia.
        media.openOccurrence(1)
        advance(0)
        player.emit(ClipPlayerEvent.Ready(occurrences[1].clip.id))
        advance(SETTLE_MILLIS)
        assertTrue(media.state.value.occurrencePlaying)
        player.pauseBySystem()
        advance(0)
        assertFalse(media.state.value.occurrencePlaying)
        media.toggleOccurrencePlay()
        advance(0)
        assertTrue(media.state.value.occurrencePlaying)
        assertTrue(player.playing)
    }

    @Test
    fun theMedia3PlayerReportsOnlyThePausesTheAppDidNotAskFor() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val real = Media3ExplanationPlayer(context)
        val events = mutableListOf<ClipPlayerEvent>()
        scope.launch { real.events.collect { events += it } }
        try {
            real.load("clip-1", "https://stream.example/clip-1/video.m3u8", 1f)
            real.play()
            idleMain()
            real.pause()
            idleMain()
            assertTrue("a pausa do app não vira evento: $events", events.none { it is ClipPlayerEvent.PausedBySystem })

            real.play()
            idleMain()
            context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            idleMain()
            assertTrue("fone desconectado: $events", ClipPlayerEvent.PausedBySystem("clip-1") in events)
        } finally {
            real.release()
        }
    }

    // --- Abrir a S-12 pela S-10 (item 1) -------------------------------------------------------------

    @Test
    fun openingTheReportFromTheExplanationPausesThePlayingSlowListen() =
        runFeedTest { vm, media ->
            vm.onToggleSlowListen()
            runCurrent()
            media.emit(ClipPlayerEvent.Ready(checkNotNull(media.loadedClipId)))
            runCurrent()
            assertEquals(SlowListenStatus.Playing, vm.state.value.explanationMedia.slow)
            assertTrue(media.playing)

            vm.onOpenReport(ReportSource.EXPLANATION)
            runCurrent()
            assertNotNull(vm.state.value.report.form)
            assertEquals(SlowListenStatus.Paused, vm.state.value.explanationMedia.slow)
            assertFalse("só uma mídia: nada toca atrás da S-12", media.playing)

            // Fechar a S-12 deixa a S-10 como estava, pausada; o aluno toca para continuar.
            vm.onCloseReport()
            advanceTimeBy(1_000)
            runCurrent()
            assertFalse(media.playing)
            assertEquals(SlowListenStatus.Paused, vm.state.value.explanationMedia.slow)
        }

    @Test
    fun openingTheReportWhileTheSlowListenLoadsCancelsItAndNothingStartsBehindTheSheet() =
        runFeedTest { vm, media ->
            vm.onToggleSlowListen()
            runCurrent()
            val loaded = checkNotNull(media.loadedClipId)
            assertEquals(SlowListenStatus.Loading, vm.state.value.explanationMedia.slow)

            vm.onOpenReport(ReportSource.EXPLANATION)
            runCurrent()
            assertEquals(SlowListenStatus.Idle, vm.state.value.explanationMedia.slow)

            // A carga termina com a S-12 aberta: nada começa sozinho.
            media.emit(ClipPlayerEvent.Ready(loaded))
            advanceTimeBy(1_000)
            runCurrent()
            assertFalse(media.playing)
            assertFalse("play" in media.commands)
            assertEquals(SlowListenStatus.Idle, vm.state.value.explanationMedia.slow)
        }

    @Test
    fun openingTheReportFromTheMenuDoesNotTouchTheExplanationMedia() =
        runFeedTest { vm, media ->
            vm.onToggleSlowListen()
            runCurrent()
            media.emit(ClipPlayerEvent.Ready(checkNotNull(media.loadedClipId)))
            runCurrent()
            val commands = media.commands.toList()

            vm.onOpenReport(ReportSource.MENU)
            runCurrent()
            assertEquals(commands, media.commands)
        }

    // --- Apoio -------------------------------------------------------------------------------------

    private fun open(
        clip: Clip,
        occurrences: List<Occurrence> = emptyList(),
    ) {
        media.start(occurrences, clip)
        advance(0)
    }

    private fun advance(millis: Long) {
        scope.testScheduler.advanceTimeBy(millis)
        scope.testScheduler.runCurrent()
    }

    private fun readyAndPlaying(clipId: String) {
        player.emit(ClipPlayerEvent.Ready(clipId))
        advance(0)
        assertEquals(SlowListenStatus.Playing, media.state.value.slow)
        assertTrue(player.playing)
    }

    /** O ExoPlayer registra o receptor do fone e trata o aviso nas threads dele: espera todas ficarem livres. */
    private fun idleMain() {
        repeat(IDLE_ROUNDS) {
            ShadowLooper.getAllLoopers().forEach { looper -> shadowOf(looper).idle() }
            scope.testScheduler.runCurrent()
        }
    }

    /**
     * A lição pelo `LessonFeedViewModel`, com o player da S-10 falso: toca, erra a escolha e espera a
     * S-10 abrir; no fim, sai da lição para nada ficar agendado.
     */
    private fun runFeedTest(body: suspend TestScope.(LessonFeedViewModel, FakeExplanationPlayer) -> Unit) =
        runTest {
            val detail = explanationDetail()
            val repository = FakeLessonsRepository().apply { details[detail.id] = ApiResult.Success(detail) }
            val clipPlayer = FakeClipPlayer()
            val explanationPlayer = FakeExplanationPlayer()
            val vm =
                LessonFeedViewModel(
                    repository = repository,
                    player = clipPlayer,
                    events = RecordingAnalyticsEvents(),
                    connectivity = FakeConnectivityMonitor(),
                    now = { TEST_NOW },
                    explanationPlayer = explanationPlayer,
                )
            try {
                vm.setPlaybackAllowed(true)
                vm.onPageSettled(0, listOf(detail.id), LessonArrival.OPEN)
                runCurrent()
                clipPlayer.emit(ClipPlayerEvent.Ready(detail.clip.id))
                advanceTimeBy(SETTLE_MILLIS)
                runCurrent()
                vm.onFollow()
                vm.onSelectOption(CHOICE_EXERCISE.options.first { it.id != CHOICE_EXERCISE.correctOptionId }.id)
                vm.onCheckAnswer("")
                runCurrent()
                advanceTimeBy(WRONG_FEEDBACK_MILLIS + 1)
                runCurrent()
                assertNotNull(
                    "a S-10 abriu",
                    vm.state.value.active
                        ?.explanation,
                )
                body(vm, explanationPlayer)
            } finally {
                vm.onTodayVisibilityChanged(false)
            }
        }

    private companion object {
        const val SETTLE_MILLIS = 301L
        const val SCREEN_READER_MILLIS = 1_500L
        const val WRONG_FEEDBACK_MILLIS = 900L
        const val IDLE_ROUNDS = 5
    }
}
