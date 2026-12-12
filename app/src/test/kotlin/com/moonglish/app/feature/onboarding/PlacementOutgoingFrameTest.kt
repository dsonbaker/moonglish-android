package com.moonglish.app.feature.onboarding

import android.graphics.Bitmap
import android.os.Looper
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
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
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import org.junit.Assert.assertEquals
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
 * Ticket 05 do Teste de nível, subtarefa b2, critério C2: o player da S-03 é um só e carrega o próximo trecho antes de
 * a página do item respondido sair. Essa página fica parada no último quadro do trecho dela, como imagem, e nunca
 * mostra a superfície do player com o trecho novo; na troca, a página que entra é a única com o player.
 *
 * A S-03 de verdade, no tamanho do Galaxy A26, com o player falso do controlador ([OnboardingRig]) e, na tela, um
 * player do Media3 que só guarda a `TextureView` que recebe ([VideoPlayer]). O Robolectric não desenha vídeo: a leitura
 * do quadro ([LocalPlacementFrameGrabber]) devolve uma imagem de cor única ([FROZEN_RGB]) e guarda de qual `TextureView`
 * leu e quantos trechos o player já tinha recebido nesse momento.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp")
class PlacementOutgoingFrameTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var rig: OnboardingRig
    private val videoPlayer = VideoPlayer()

    /** Cada leitura do quadro: a `TextureView` lida e quantos trechos o player do controlador já tinha carregado. */
    private val grabs = mutableListOf<Pair<TextureView, Int>>()

    private fun open() {
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        PlacementServer(rig.api).install()
        val vm = rig.viewModel()
        val grabber =
            PlacementFrameGrabber { view ->
                grabs += view to rig.player.loads.size
                uniformFrame().asImageBitmap()
            }
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val test by vm.placementTest.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalPlacementFrameGrabber provides grabber) {
                MoonglishTheme {
                    (state as? OnboardingUiState.Placement)?.let { placement ->
                        PlacementScreen(state = placement, test = test, actions = vm, player = videoPlayer, reducedMotion = false)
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

    private fun pages(): List<SemanticsNode> =
        composeRule
            .onAllNodes(hasTestTag(OnboardingTestTags.PLACEMENT_PAGE), useUnmergedTree = true)
            .fetchSemanticsNodes()

    private fun SemanticsNode.key(): String? = config.getOrNull(PlacementPageKey)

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

    private fun allSurfaces(): List<SemanticsNode> =
        composeRule.onAllNodes(hasTestTag(OnboardingTestTags.PLACEMENT_VIDEO_SURFACE), useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.surfaceShown(): Boolean? = config.getOrNull(PlacementSurfaceShown)

    /** A página do item [position] está parada: a imagem do último quadro por cima e nenhuma superfície à mostra. */
    private fun assertFrozen(position: Int) {
        assertEquals("imagem parada na página do item $position", 1, inPage(position, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).size)
        assertTrue(
            "nenhuma superfície do player à mostra na página do item $position",
            inPage(position, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).none { it.surfaceShown() == true },
        )
    }

    /** A página do item 1 depois de "Responder", com o próximo item pedido. */
    private fun answerFirstItem() {
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(1)))
        emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        assertEquals(1, rig.player.loads.size)
        val surfaceOfItem1 = videoPlayer.videoOutput
        assertTrue("o player desenha na página do item 1", surfaceOfItem1 is TextureView)
        assertEquals(true, inPage(1, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).single().surfaceShown())
        assertTrue(inPage(1, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).isEmpty())

        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(0)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        composeRule.waitForIdle()

        // "Responder": o quadro é lido uma vez, da superfície do item 1, antes de o player receber o trecho 2.
        assertEquals(1, grabs.size)
        assertSame(surfaceOfItem1, grabs.single().first)
        assertEquals("lido com só o trecho 1 no player", 1, grabs.single().second)
        assertFrozen(1)
    }

    @Test
    fun theAnsweredPageNeverShowsThePlayerWhileItLoadsTheNextClip() {
        open()
        answerFirstItem()

        // A API responde: o player já carrega o trecho 2, que ainda não tem o primeiro quadro (Q19). A página do
        // item 1 continua parada no quadro dela, com a imagem lida, e a superfície não aparece.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.MIN_LOADING_MILLIS))
        composeRule.waitForIdle()
        assertEquals(2, rig.player.loads.size)
        assertEquals(
            PlacementServer.clipId(2),
            rig.player.loads
                .last()
                .first,
        )
        assertEquals(listOf(PlacementServer.itemId(1)), pages().map { it.key() })
        assertFrozen(1)
        val frozen = inPage(1, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).single()
        val pixels =
            composeRule
                .onNode(
                    hasTestTag(OnboardingTestTags.PLACEMENT_FROZEN_FRAME),
                    useUnmergedTree = true,
                ).captureToImage()
                .toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        assertEquals(
            "a imagem parada é o quadro lido (${frozen.boundsInRoot})",
            listOf(16, 8, 0).map { (FROZEN_RGB shr it) and CHANNEL },
            listOf(center.red, center.green, center.blue).map { (it * CHANNEL).toInt() },
        )

        // O primeiro quadro chega e a troca anda quadro a quadro: em todos os quadros com as duas páginas, a que sai
        // tem a imagem parada e nenhuma superfície, e a que entra é a única com o player.
        composeRule.mainClock.autoAdvance = false
        rig.player.firstFramePages.value = setOf(0)
        shadowOf(Looper.getMainLooper()).idle()
        var transitionFrames = 0
        var frames = 0
        while (frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames++
            val keys = pages().map { it.key() }
            if (keys == listOf(PlacementServer.itemId(2))) break
            if (keys.size < 2) continue
            transitionFrames++
            assertEquals(setOf(PlacementServer.itemId(1), PlacementServer.itemId(2)), keys.toSet())
            assertFrozen(1)
            assertTrue("a página que sai não tem a superfície", inPage(1, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).isEmpty())
            val incoming = inPage(2, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).single()
            assertEquals(true, incoming.surfaceShown())
            assertTrue(inPage(2, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).isEmpty())
            assertEquals("uma superfície só na tela", listOf(incoming.id), allSurfaces().map { it.id })
            // O player nunca desenha numa superfície à mostra na página que sai: a dela saiu da janela com a página.
            val surface = videoPlayer.videoOutput as? TextureView
            val outgoingSurface = grabs.single().first
            assertTrue("superfície da página que sai fora da janela", !outgoingSurface.isAttachedToWindow)
            assertTrue(
                "o player não desenha na página que sai",
                surface == null || surface !== outgoingSurface || !surface.isAttachedToWindow,
            )
        }
        assertTrue("a troca tem quadros com as duas páginas", transitionFrames > 0)

        // Depois da troca: só o item 2, com o player à mostra e sem imagem parada.
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(listOf(PlacementServer.itemId(2)), pages().map { it.key() })
        assertEquals(true, inPage(2, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).single().surfaceShown())
        assertTrue(inPage(2, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).isEmpty())
        val surface = videoPlayer.videoOutput
        assertTrue("o player desenha na página que entrou", surface is TextureView && surface.isAttachedToWindow)
        assertNotSame(grabs.single().first, surface)
        assertEquals("uma leitura por resposta", 1, grabs.size)
    }

    @Test
    fun aFailedSendShowsThePlayerAgainOnTheSameItem() {
        open()
        rig.connectivity.setOnline(false)
        answerFirstItem()

        // Sem internet, o envio falha: o item 1 continua na tela e volta a mostrar a superfície do player, que ainda
        // tem o trecho dele (nada novo foi carregado).
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.MIN_LOADING_MILLIS))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_SEND_NOTICE).fetchSemanticsNode()
        assertEquals(1, rig.player.loads.size)
        assertEquals(true, inPage(1, OnboardingTestTags.PLACEMENT_VIDEO_SURFACE).single().surfaceShown())
        assertTrue(inPage(1, OnboardingTestTags.PLACEMENT_FROZEN_FRAME).isEmpty())
        assertSame(grabs.single().first, videoPlayer.videoOutput)
    }

    private fun uniformFrame(): Bitmap =
        Bitmap.createBitmap(
            IntArray(FRAME_WIDTH * FRAME_HEIGHT) { OPAQUE or FROZEN_RGB },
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
        /** Cor do quadro lido: nada mais na tela tem esta cor. */
        const val FROZEN_RGB = 0xE0_30_A0
        const val CHANNEL = 0xFF
        const val OPAQUE = 0xFF shl 24

        /** O quadro na proporção 9:16 do trecho vertical. */
        const val FRAME_WIDTH = 90
        const val FRAME_HEIGHT = 160

        const val MAX_FRAMES = 200
    }
}
