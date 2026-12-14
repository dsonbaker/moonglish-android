package com.moonglish.app.feature.onboarding

import android.graphics.Bitmap
import android.os.Looper
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ClipTextureView
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Ticket 05 do Teste de nível, subtarefa b3, critério C1: a página que entra nunca aparece vazia. Do primeiro quadro
 * do deslize (ou do esmaecimento, com animações reduzidas) até a superfície dela desenhar, ela mostra parado o
 * primeiro quadro do trecho novo, no mesmo enquadramento do vídeo; quando a superfície desenha, a imagem sai.
 *
 * A S-03 de verdade, no tamanho do Galaxy A26, com o player falso do controlador ([OnboardingRig]) e, na tela, um
 * player do Media3 que só guarda a `TextureView` que recebe ([VideoPlayer]). O Robolectric não desenha vídeo:
 * - o teste faz o papel do sistema e avisa os quadros novos de cada superfície ([ClipTextureView.onFrameUpdated]),
 *   como o `onSurfaceTextureUpdated` do aparelho: o primeiro quadro do trecho novo na superfície escondida da página
 *   que sai e, depois, o primeiro desenho da superfície da página que entra;
 * - a leitura do primeiro quadro ([LocalPlacementIncomingFrameReader]) devolve uma imagem de cor única
 *   ([INCOMING_RGB]) e guarda de que `TextureView` leu e em que condição ela estava.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp")
class PlacementIncomingFrameTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var rig: OnboardingRig
    private val videoPlayer = VideoPlayer()

    /** As leituras do último quadro do item respondido (b2): a `TextureView` lida. */
    private val frozenGrabs = mutableListOf<TextureView>()

    /** As leituras do primeiro quadro do trecho novo. */
    private val incomingReads = mutableListOf<IncomingRead>()

    private class IncomingRead(
        val view: TextureView,
        val attached: Boolean,
        val frameUpdates: Int,
        val loads: Int,
        val width: Int,
        val height: Int,
    )

    private fun open(reducedMotion: Boolean) {
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        PlacementServer(rig.api).install()
        val vm = rig.viewModel()
        val grabber =
            PlacementFrameGrabber { view ->
                frozenGrabs += view
                uniformFrame(FROZEN_RGB).asImageBitmap()
            }
        val reader =
            PlacementIncomingFrameReader { view, width, height ->
                incomingReads +=
                    IncomingRead(
                        view = view,
                        attached = view.isAttachedToWindow,
                        frameUpdates = (view as ClipTextureView).frameUpdates,
                        loads = rig.player.loads.size,
                        width = width,
                        height = height,
                    )
                uniformFrame(INCOMING_RGB).asImageBitmap()
            }
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val test by vm.placementTest.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalPlacementFrameGrabber provides grabber,
                LocalPlacementIncomingFrameReader provides reader,
            ) {
                MoonglishTheme {
                    (state as? OnboardingUiState.Placement)?.let { placement ->
                        PlacementScreen(state = placement, test = test, actions = vm, player = videoPlayer, reducedMotion = reducedMotion)
                    }
                }
            }
        }
        composeRule.waitForIdle()
        vm.onStart()
        composeRule.waitForIdle()
    }

    private fun emit(event: ClipPlayerEvent) {
        rig.player.emit(event)
        composeRule.waitForIdle()
    }

    private fun pages(): List<String?> =
        composeRule
            .onAllNodes(hasTestTag(OnboardingTestTags.PLACEMENT_PAGE), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.config.getOrNull(PlacementPageKey) }

    /** Os nós com [tag] dentro da página do item [position]. */
    private fun inPage(
        position: Int,
        tag: String,
    ): List<SemanticsNode> =
        composeRule
            .onAllNodes(
                hasTestTag(tag) and
                    hasAnyAncestor(SemanticsMatcher.expectValue(PlacementPageKey, PlacementServer.itemId(position))),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()

    /** O que a página do item 2 mostra no vídeo neste quadro. */
    private enum class Incoming { FRAME, DRAWN_SURFACE, NOTHING }

    /**
     * A página do item 2 tem a imagem parada do primeiro quadro, no mesmo enquadramento do vídeo, ou a superfície já
     * desenhada, nunca nenhuma das duas. Com as duas, a imagem fica por cima (mesmo quadro, ela sai no seguinte).
     */
    private fun incomingShows(): Incoming {
        val frame = inPage(2, OnboardingTestTags.PLACEMENT_INCOMING_FRAME)
        val surface = inPage(2, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).single()
        if (frame.isNotEmpty()) {
            val video = inPage(2, OnboardingTestTags.PLACEMENT_VIDEO).single()
            assertEquals("a imagem ocupa a área do vídeo", video.boundsInRoot, frame.single().boundsInRoot)
            val scale = video.config.getOrNull(PlacementClipContentScale)
            assertEquals("o vídeo da página que entra fica cortado como no feed", ContentScale.Crop, scale)
            assertEquals("a superfície continua à mostra por baixo", true, surface.config.getOrNull(PlacementSurfaceShown))
            return Incoming.FRAME
        }
        return if (surface.config.getOrNull(PlacementSurfaceDrawn) == true) Incoming.DRAWN_SURFACE else Incoming.NOTHING
    }

    /** O item 1 respondido e o envio aceito: o player já carrega o trecho 2 na superfície escondida do item 1. */
    private fun answerFirstItemAndLoadTheNext(): ClipTextureView {
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(1)))
        emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(0)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.MIN_LOADING_MILLIS))
        composeRule.waitForIdle()
        assertEquals(2, rig.player.loads.size)
        assertEquals(listOf(PlacementServer.itemId(1)), pages())
        val hidden = frozenGrabs.single() as ClipTextureView
        assertSame("o player desenha na superfície escondida do item 1", hidden, videoPlayer.videoOutput)
        assertTrue("nada lido antes de a troca ser liberada", incomingReads.isEmpty())
        return hidden
    }

    /**
     * Libera a troca pelo primeiro quadro (Q19) e anda quadro a quadro até a página do item 2 ficar sozinha,
     * conferindo em cada quadro com ela na tela o que ela mostra. A superfície dela desenha no quadro [drawAtFrame] da
     * troca (contado a partir de 1), ou nunca. Devolve o que a página mostrou em cada quadro da troca.
     */
    private fun swapFrameByFrame(drawAtFrame: Int?): List<Incoming> {
        composeRule.mainClock.autoAdvance = false
        rig.player.firstFramePages.value = setOf(0)
        shadowOf(Looper.getMainLooper()).idle()
        val shown = mutableListOf<Incoming>()
        var frames = 0
        while (frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames++
            val keys = pages()
            if (PlacementServer.itemId(2) !in keys) continue
            if (keys.size == 1) break
            shown += incomingShows()
            if (shown.size == drawAtFrame) {
                val surface = videoPlayer.videoOutput as ClipTextureView
                assertTrue("o player já desenha na página que entra", surface.isAttachedToWindow)
                composeRule.runOnUiThread { surface.onFrameUpdated() }
            }
        }
        assertEquals("a troca terminou", listOf(PlacementServer.itemId(2)), pages())
        assertTrue("a troca tem quadros com as duas páginas", shown.size > 1)
        return shown
    }

    /** A leitura única do primeiro quadro: da superfície escondida do item 1, ainda na janela, já com o trecho 2. */
    private fun assertReadFromTheHiddenSurface(hidden: ClipTextureView) {
        val read = incomingReads.single()
        assertSame(hidden, read.view)
        assertTrue("lida antes de sair da janela com a página", read.attached)
        assertEquals("lida com o trecho 2 no player", 2, read.loads)
        assertEquals("lida depois do primeiro quadro do trecho 2", 1, read.frameUpdates)
        assertTrue("no tamanho do vídeo: ${read.width} x ${read.height}", read.width > 0 && read.height > 0)
        assertNotSame("a página que entra tem outra superfície", hidden, videoPlayer.videoOutput)
    }

    @Test
    fun theIncomingPageShowsTheNewClipFirstFrameFromTheFirstSlideFrameUntilItsSurfaceDraws() {
        open(reducedMotion = false)
        val hidden = answerFirstItemAndLoadTheNext()

        // O primeiro quadro do trecho 2 chega à superfície escondida da página do item 1, e a troca é liberada.
        composeRule.runOnUiThread { hidden.onFrameUpdated() }
        val shown = swapFrameByFrame(drawAtFrame = SURFACE_DRAWS_AT)

        assertEquals("nenhum quadro do deslize com a página vazia: $shown", emptyList<Incoming>(), shown.filter { it == Incoming.NOTHING })
        assertEquals("a imagem desde o primeiro quadro do deslize até a superfície desenhar: $shown", Incoming.FRAME, shown.first())
        assertEquals(
            "a imagem sai no quadro seguinte ao desenho da superfície: $shown",
            List(SURFACE_DRAWS_AT) { Incoming.FRAME } + List(shown.size - SURFACE_DRAWS_AT) { Incoming.DRAWN_SURFACE },
            shown,
        )
        assertReadFromTheHiddenSurface(hidden)

        // Depois da troca: só a superfície, sem a imagem.
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(Incoming.DRAWN_SURFACE, incomingShows())
        assertEquals("uma leitura por troca", 1, incomingReads.size)
        assertEquals("a leitura do último quadro do item 1 continua uma só", 1, frozenGrabs.size)
    }

    @Test
    fun withReducedMotionTheIncomingPageFadesInWithTheFrameAndKeepsItUntilItsSurfaceDraws() {
        open(reducedMotion = true)
        val hidden = answerFirstItemAndLoadTheNext()

        composeRule.runOnUiThread { hidden.onFrameUpdated() }
        val shown = swapFrameByFrame(drawAtFrame = null)

        assertTrue("a imagem em todos os quadros do esmaecimento: $shown", shown.all { it == Incoming.FRAME })
        assertReadFromTheHiddenSurface(hidden)

        // A superfície ainda não desenhou depois do esmaecimento: a imagem continua, com o quadro lido.
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(Incoming.FRAME, incomingShows())
        val pixels =
            composeRule
                .onNode(hasTestTag(OnboardingTestTags.PLACEMENT_INCOMING_FRAME), useUnmergedTree = true)
                .captureToImage()
                .toPixelMap()
        // 07b: o Lumi neutro do carregando entre trechos fica no centro, por cima do quadro; a amostra é perto do
        // topo, fora dele.
        val center = pixels[pixels.width / 2, pixels.height / SAMPLE_FROM_TOP]
        assertEquals(
            "a imagem é o quadro lido",
            listOf(16, 8, 0).map { (INCOMING_RGB shr it) and CHANNEL },
            listOf(center.red, center.green, center.blue).map { (it * CHANNEL).toInt() },
        )

        // A superfície desenha: a imagem sai e não volta.
        composeRule.runOnUiThread { (videoPlayer.videoOutput as ClipTextureView).onFrameUpdated() }
        composeRule.waitForIdle()
        assertEquals(Incoming.DRAWN_SURFACE, incomingShows())
        assertTrue(inPage(2, OnboardingTestTags.PLACEMENT_INCOMING_FRAME).isEmpty())
    }

    @Test
    fun withoutTheNewClipFirstFrameTheIncomingPageNeverShowsTheOldClip() {
        open(reducedMotion = false)
        val hidden = answerFirstItemAndLoadTheNext()

        // A troca sai pelo teto de 1 s (Q19), sem o primeiro quadro do trecho 2: a superfície escondida ainda tem o
        // quadro do trecho 1, que não pode aparecer na página que entra.
        composeRule.mainClock.autoAdvance = false
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.SWAP_TIMEOUT_MILLIS))
        var frames = 0
        var transitionFrames = 0
        while (frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames++
            val keys = pages()
            if (PlacementServer.itemId(2) !in keys) continue
            if (keys.size == 1) break
            transitionFrames++
            assertTrue("sem o quadro do trecho 1 na página que entra", inPage(2, OnboardingTestTags.PLACEMENT_INCOMING_FRAME).isEmpty())
        }
        assertTrue("a troca tem quadros com as duas páginas", transitionFrames > 0)
        val read = incomingReads.single()
        assertSame(hidden, read.view)
        assertEquals("a superfície escondida não pegou quadro novo", 0, read.frameUpdates)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(inPage(2, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).isEmpty())
        assertTrue(inPage(2, OnboardingTestTags.PLACEMENT_INCOMING_FRAME).isEmpty())
    }

    private fun uniformFrame(rgb: Int): Bitmap =
        Bitmap.createBitmap(
            IntArray(FRAME_WIDTH * FRAME_HEIGHT) { OPAQUE or rgb },
            FRAME_WIDTH,
            FRAME_HEIGHT,
            Bitmap.Config.ARGB_8888,
        )

    /** Player do Media3 só com a superfície de vídeo: guarda a `TextureView` que recebe. */
    @UnstableApi
    private class VideoPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        var videoOutput: Any? = null
            private set

        override fun getState(): State =
            State
                .Builder()
                .setAvailableCommands(
                    Player.Commands
                        .Builder()
                        .add(Player.COMMAND_SET_VIDEO_SURFACE)
                        .build(),
                ).build()

        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
            this.videoOutput = videoOutput
            return Futures.immediateVoidFuture()
        }

        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
            if (videoOutput == null || videoOutput == this.videoOutput) this.videoOutput = null
            return Futures.immediateVoidFuture()
        }
    }

    private companion object {
        /** Cor do último quadro do item 1 (b2). */
        const val FROZEN_RGB = 0xE0_30_A0

        /** Cor do primeiro quadro do trecho 2: nada mais na tela tem esta cor. */
        const val INCOMING_RGB = 0x20_C0_60
        const val CHANNEL = 0xFF
        const val OPAQUE = 0xFF shl 24

        /** O quadro na proporção 9:16 do trecho vertical. */
        const val FRAME_WIDTH = 90
        const val FRAME_HEIGHT = 160

        /** A superfície da página que entra desenha no 3º quadro do deslize, como no Galaxy (05b2, seção c). */
        const val SURFACE_DRAWS_AT = 3

        const val MAX_FRAMES = 200
    }
}

/** Onde a amostra do quadro é lida: a um oitavo da altura, acima do Lumi do carregando (07b). */
private const val SAMPLE_FROM_TOP = 8
