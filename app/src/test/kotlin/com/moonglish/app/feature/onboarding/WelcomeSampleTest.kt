package com.moonglish.app.feature.onboarding

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.PhraseHighlightDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.network.WelcomeSampleDto
import com.moonglish.app.data.network.WelcomeSampleLineDto
import com.moonglish.app.data.onboarding.NetworkWelcomeSampleRemote
import com.moonglish.app.data.onboarding.WelcomeSample
import com.moonglish.app.data.onboarding.WelcomeSampleRepository
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeExplanationPlayer
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.InMemoryWelcomeSampleStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PLAYBACK_EXPIRES_AT
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.httpError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * O cartão "como se escreve e como se fala" da página 1 da S-02 (onboarding 03a; spec H1 e seção 7; estados.md,
 * seção 3.2): `GET /v1/welcome-sample`, o texto guardado no aparelho para o sem conexão, o 404 sem cartão e o
 * "Ouvir", "Parar" e "Ouvir de novo" com a reprodução assinada renovada quando vence ou é recusada.
 */
class WelcomeSampleTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeMoonglishApi()
    private val connectivity = FakeConnectivityMonitor()
    private val store = InMemoryWelcomeSampleStore()
    private val player = FakeExplanationPlayer()
    private var now: Instant = TEST_NOW
    private var players = 0

    private fun repository(): WelcomeSampleRepository {
        val learner =
            LearnerRepository(
                api = api,
                store = InMemoryLearnerSessionStore(),
                clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
                newInstallationId = { "0d6c5b4a-3f2e-4d1c-8b7a-6f5e4d3c2b1a" },
            )
        return WelcomeSampleRepository(
            remote = NetworkWelcomeSampleRemote(api = api, learner = learner, json = NetworkModule.json),
            store = store,
            isOnline = connectivity::isOnline,
        )
    }

    /** No `Dispatchers.Main` de teste, como o `viewModelScope`: o `advanceUntilIdle` anda com ele. */
    private fun controller(): WelcomeSampleController =
        WelcomeSampleController(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            repository = repository(),
            playerFactory = {
                players++
                player
            },
            isOnline = connectivity::isOnline,
            now = { now },
        )

    private fun shown(controller: WelcomeSampleController): WelcomeSampleUiState.Shown =
        controller.state.value as WelcomeSampleUiState.Shown

    @Test
    fun theSampleComesFromTheApiAndIsKeptOnTheDevice() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            val controller = controller()
            assertEquals("o esqueleto enquanto a amostra não chega", WelcomeSampleUiState.Loading, controller.state.value)

            controller.load()
            advanceUntilIdle()

            assertEquals(WelcomeSampleUiState.Shown(SAMPLE), controller.state.value)
            assertEquals("gonna", SAMPLE.shortened)
            assertEquals("guardada para o sem conexão", SAMPLE, store.stored)
            assertEquals("uma vez por S-02", 1, api.welcomeSampleCalls)
            controller.load()
            advanceUntilIdle()
            assertEquals(1, api.welcomeSampleCalls)
        }

    @Test
    fun withoutSampleOnTheServer404TheCardIsNotShownAndTheOldCopyIsForgotten() =
        runTest {
            store.stored = SAMPLE
            val controller = controller()
            controller.load()
            advanceUntilIdle()

            assertEquals(WelcomeSampleUiState.Missing, controller.state.value)
            assertNull(store.stored)
        }

    @Test
    fun aServerErrorShowsNoCardAndNoNotice() =
        runTest {
            api.welcomeSampleResponse = { throw httpError(500) }
            val controller = controller()
            controller.load()
            advanceUntilIdle()

            assertEquals(WelcomeSampleUiState.Missing, controller.state.value)
        }

    @Test
    fun aSampleWithoutTextIsLeftOutAndAHighlightOutsideThePhraseShowsThePhraseWithoutHighlight() =
        runTest {
            assertNull(WelcomeSample.from(SAMPLE_DTO.copy(meaning = " ")))
            val outside = SAMPLE.copy(highlightStart = 30, highlightLength = 4)
            assertTrue(!outside.validHighlight())
            assertEquals(outside.spoken, outside.shortened)
        }

    @Test
    fun offlineTheSavedTextShowsAndListenSaysItNeedsTheInternet() =
        runTest {
            store.stored = SAMPLE
            connectivity.setOnline(false)
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            assertEquals("sem pedir ao servidor", 0, api.welcomeSampleCalls)
            assertEquals(WelcomeSampleUiState.Shown(SAMPLE), controller.state.value)

            controller.listen()
            advanceUntilIdle()
            assertEquals(SampleNotice.OFFLINE, shown(controller).notice)
            assertEquals(SampleAudio.IDLE, shown(controller).audio)
            assertTrue("nada toca", player.loads.isEmpty())

            // A conexão voltou: o toque toca, com uma reprodução nova (o texto veio do aparelho, sem a URL).
            connectivity.setOnline(true)
            api.playbackResponse = { PlaybackDto(it, "https://cdn.moonglish.app/novo.m3u8", PLAYBACK_EXPIRES_AT.toString()) }
            controller.listen()
            advanceUntilIdle()
            assertEquals(listOf(SAMPLE.clipId), api.playbackRequests)
            assertEquals(Triple(SAMPLE.clipId, "https://cdn.moonglish.app/novo.m3u8", 1f), player.loads.single())
            assertNull("a linha de aviso sai", shown(controller).notice)
        }

    @Test
    fun offlineWithNothingSavedThereIsNoCardUntilTheNetworkComesBack() =
        runTest {
            connectivity.setOnline(false)
            api.welcomeSampleResponse = { SAMPLE_DTO }
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            assertEquals(WelcomeSampleUiState.Missing, controller.state.value)

            connectivity.setOnline(true)
            controller.onBackOnline()
            advanceUntilIdle()
            assertEquals(WelcomeSampleUiState.Shown(SAMPLE), controller.state.value)
        }

    @Test
    fun aNetworkFailureThatTurnsOutOfflineFallsBackToTheSavedText() =
        runTest {
            store.stored = SAMPLE
            api.welcomeSampleResponse = {
                connectivity.setOnline(false)
                throw IOException("sem rota")
            }
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            assertEquals(WelcomeSampleUiState.Shown(SAMPLE), controller.state.value)
        }

    @Test
    fun listenPlaysThenStopThenListenAgainAfterTheEnd() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            val controller = controller()
            controller.load()
            advanceUntilIdle()

            controller.listen()
            advanceUntilIdle()
            assertEquals("carregando: o botão continua Ouvir", SampleAudio.LOADING, shown(controller).audio)
            assertEquals("a reprodução que veio com a amostra", Triple(SAMPLE.clipId, SAMPLE_URL, 1f), player.loads.single())
            assertTrue(player.playing)
            assertTrue("sem renovar", api.playbackRequests.isEmpty())

            player.emit(ClipPlayerEvent.Ready(SAMPLE.clipId))
            advanceUntilIdle()
            assertEquals("Parar", SampleAudio.PLAYING, shown(controller).audio)

            // "Parar".
            controller.listen()
            advanceUntilIdle()
            assertEquals(SampleAudio.IDLE, shown(controller).audio)
            assertTrue(!player.playing)

            controller.listen()
            advanceUntilIdle()
            player.emit(ClipPlayerEvent.Ready(SAMPLE.clipId))
            player.emit(ClipPlayerEvent.Ended(SAMPLE.clipId))
            advanceUntilIdle()
            assertEquals("Ouvir de novo", SampleAudio.ENDED, shown(controller).audio)
            assertEquals("um player só", 1, players)
        }

    @Test
    fun stopForThePageChangeOrStartStopsTheClip() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            controller.listen()
            advanceUntilIdle()
            player.emit(ClipPlayerEvent.Ready(SAMPLE.clipId))
            advanceUntilIdle()

            controller.stop()
            advanceUntilIdle()
            assertEquals(SampleAudio.IDLE, shown(controller).audio)
            assertTrue(!player.playing)
            assertEquals("stop", player.commands.last())
        }

    @Test
    fun anExpiredPlaybackIsRenewedBeforePlaying() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            api.playbackResponse = { PlaybackDto(it, "https://cdn.moonglish.app/novo.m3u8", "2026-11-29T15:00:00Z") }
            val controller = controller()
            controller.load()
            advanceUntilIdle()

            now = PLAYBACK_EXPIRES_AT
            controller.listen()
            advanceUntilIdle()
            assertEquals(listOf(SAMPLE.clipId), api.playbackRequests)
            assertEquals("https://cdn.moonglish.app/novo.m3u8", player.loads.single().second)
        }

    @Test
    fun aRefusedUrlIsRenewedOnceWithoutNoticeAndOtherFailuresShowThePlayError() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            api.playbackResponse = { PlaybackDto(it, "https://cdn.moonglish.app/novo.m3u8", "2026-11-29T15:00:00Z") }
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            controller.listen()
            advanceUntilIdle()

            player.emit(ClipPlayerEvent.Failed(SAMPLE.clipId, httpStatus = 403))
            advanceUntilIdle()
            assertEquals("renovou sem aviso", listOf(SAMPLE.clipId), api.playbackRequests)
            assertNull(shown(controller).notice)
            assertEquals(2, player.loads.size)

            // Recusada de novo: não renova outra vez; a linha "não deu para tocar".
            player.emit(ClipPlayerEvent.Failed(SAMPLE.clipId, httpStatus = 403))
            advanceUntilIdle()
            assertEquals(1, api.playbackRequests.size)
            assertEquals(SampleNotice.PLAY_ERROR, shown(controller).notice)
            assertEquals(SampleAudio.IDLE, shown(controller).audio)

            // "Ouvir" tenta de novo e a linha sai.
            controller.listen()
            advanceUntilIdle()
            assertNull(shown(controller).notice)
            assertEquals(SampleAudio.LOADING, shown(controller).audio)
        }

    @Test
    fun theAudioFailingWhenTheNetworkDropsShowsTheOfflineLine() =
        runTest {
            api.welcomeSampleResponse = { SAMPLE_DTO }
            val controller = controller()
            controller.load()
            advanceUntilIdle()
            controller.listen()
            advanceUntilIdle()

            connectivity.setOnline(false)
            player.emit(ClipPlayerEvent.Failed(SAMPLE.clipId, httpStatus = null))
            advanceUntilIdle()
            assertEquals(SampleNotice.OFFLINE, shown(controller).notice)
        }

    @Test
    fun theViewModelLoadsTheSampleOnTheWelcomeAndStopsTheClipOnStartAndOnPageChange() =
        runTest {
            val rig = OnboardingRig(samplePlayer = player)
            rig.api.welcomeSampleResponse = { SAMPLE_DTO }
            val vm = rig.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Welcome(), vm.uiState.value)
            assertEquals(WelcomeSampleUiState.Shown(SAMPLE), vm.welcomeSample.value)

            vm.onSampleListen()
            advanceUntilIdle()
            player.emit(ClipPlayerEvent.Ready(SAMPLE.clipId))
            advanceUntilIdle()
            assertTrue(player.playing)

            // Encaixar a página 1 de novo não para; a página 2 para.
            vm.onWelcomePageSettled(0)
            assertTrue(player.playing)
            vm.onWelcomePageSettled(1)
            advanceUntilIdle()
            assertTrue(!player.playing)

            vm.onSampleListen()
            advanceUntilIdle()
            player.emit(ClipPlayerEvent.Ready(SAMPLE.clipId))
            advanceUntilIdle()
            assertTrue(player.playing)
            vm.onStart()
            advanceUntilIdle()
            assertTrue("Começar para o trecho", !player.playing)
            assertTrue("nenhum evento do cartão nem do carrossel", (rig.events as RecordingAnalyticsEvents).events.isEmpty())
        }

    companion object {
        const val SAMPLE_URL = "https://cdn.moonglish.app/amostra.m3u8"

        val SAMPLE_DTO =
            WelcomeSampleDto(
                written = WelcomeSampleLineDto("I'm going to be late.", PhraseHighlightDto(4, 8)),
                spoken = WelcomeSampleLineDto("I'm gonna be late.", PhraseHighlightDto(4, 5)),
                meaning = "Vou me atrasar.",
                clipId = "0197c9e0-2a00-7000-8000-0000000000a1",
                playback = PlaybackDto("0197c9e0-2a00-7000-8000-0000000000a1", SAMPLE_URL, PLAYBACK_EXPIRES_AT.toString()),
            )

        val SAMPLE =
            WelcomeSample(
                written = "I'm going to be late.",
                spoken = "I'm gonna be late.",
                highlightStart = 4,
                highlightLength = 5,
                meaning = "Vou me atrasar.",
                clipId = "0197c9e0-2a00-7000-8000-0000000000a1",
            )
    }
}
