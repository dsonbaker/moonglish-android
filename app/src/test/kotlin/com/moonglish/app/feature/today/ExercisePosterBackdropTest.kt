package com.moonglish.app.feature.today

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings
import android.view.TextureView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Fundo borrado atrás do vídeo no exercício (P32 do ticket 04, ajuste 1): o quadro em que o vídeo
 * parou, lido da `TextureView` da página e borrado, preenche a área do vídeo na parte de cima, com o
 * vídeo encolhido por cima (C1); já está lá no primeiro quadro em que o exercício abre, com a imagem
 * do `poster_blurhash` até o quadro parado chegar (C2); sem quadro parado, a imagem do poster, e sem
 * os dois, o fundo de mídia de hoje (C3).
 *
 * A página tem um player de verdade do Media3 ([VideoPlayer], um `SimpleBasePlayer`) para a página
 * criar a `TextureView` e passá-la ao player. O Robolectric não desenha vídeo, então a leitura do
 * quadro é trocada por uma que devolve uma imagem de cor única ([STILL_RGB]) e anota de qual
 * `TextureView` leu. O poster é um BlurHash de cor única ([POSTER_RGB]), e a cor dos pixels diz o
 * que está desenhado em cada ponto: nas laterais da parte de cima (fora do vídeo e dos controles) e
 * no meio do vídeo, que antes do primeiro quadro mostra o poster inteiro (Fit) por cima do fundo.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
@androidx.annotation.OptIn(UnstableApi::class)
class ExercisePosterBackdropTest {
    @get:Rule
    val composeRule = createComposeRule()

    // --- C1 ------------------------------------------------------------------------------------

    @Test
    fun exerciseShowsTheBlurredPosterFillingBehindTheVideo() {
        val screen = Harness()
        screen.setContent()
        screen.awaitBackdrop()

        screen.inExercise = true
        composeRule.waitForIdle()

        // Uma leitura, da TextureView em que o player da página desenha, ao abrir o exercício.
        assertEquals(1, screen.grabbed.size)
        assertSame(screen.player.videoOutput, screen.grabbed.single())

        // O fundo ocupa a parte de cima inteira, de lado a lado; o vídeo encolhido fica dentro dele.
        val page = screen.pageBounds()
        val backdrop = screen.boundsOf(LessonTestTags.POSTER_BACKDROP)
        val video = screen.boundsOf(LessonTestTags.CLIP_FRAME)
        assertEquals(page.left, backdrop.left, 1f)
        assertEquals(page.right, backdrop.right, 1f)
        assertEquals(page.top, backdrop.top, 1f)
        assertEquals(screen.topHeightPx(), backdrop.height, 1f)
        assertTrue("vídeo $video dentro do fundo $backdrop", video.left > backdrop.left && video.right < backdrop.right)
        assertTrue(video.top >= backdrop.top && video.bottom <= backdrop.bottom)

        // Laterais: o quadro parado borrado, com corte (com Fit, a imagem 9:16 deixaria as laterais
        // com o fundo de mídia). No meio, o vídeo por cima do fundo.
        screen.assertSidesShow(STILL_RGB)
        screen.assertVideoCenterShows(POSTER_RGB)
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun blurredBackgroundIsThereWhileTheExerciseOpens() {
        // O borrão do quadro parado fica preso até o teste soltar: o começo da abertura sem ele.
        val blur = StandardTestDispatcher()
        val screen = Harness(blurDispatcher = blur)
        screen.setContent()
        screen.awaitBackdrop()

        // Assistindo: o fundo ocupa a página toda, por baixo do vídeo em tela cheia.
        assertEquals(screen.pageBounds().height, screen.boundsOf(LessonTestTags.POSTER_BACKDROP).height, 1f)

        listOf(1f, 0f).forEachIndexed { opening, animationScale ->
            // A segunda abertura com "Remover animações": o fundo também não depende de animação.
            setAnimationScale(animationScale)
            composeRule.mainClock.autoAdvance = false
            screen.inExercise = true
            // Quadro a quadro até o primeiro com o exercício na tela.
            var frames = 0
            while (!screen.has(LessonTestTags.EXERCISE) && frames++ < MAX_FRAMES) composeRule.mainClock.advanceTimeByFrame()
            assertTrue(screen.has(LessonTestTags.EXERCISE))

            // Primeiro quadro do exercício: o fundo já tem o tamanho da parte de cima e a imagem do
            // poster cobre as laterais enquanto o quadro parado não chega.
            assertEquals(screen.topHeightPx(), screen.boundsOf(LessonTestTags.POSTER_BACKDROP).height, 1f)
            screen.assertSidesShow(POSTER_RGB)
            composeRule.mainClock.autoAdvance = true

            // O quadro parado chega e toma o lugar do poster.
            blur.scheduler.advanceUntilIdle()
            composeRule.waitForIdle()
            screen.assertSidesShow(STILL_RGB)
            assertEquals(opening + 1, screen.grabbed.size)

            screen.inExercise = false
            composeRule.waitForIdle()
        }
    }

    // --- C3 ------------------------------------------------------------------------------------

    @Test
    fun exerciseFallsBackToPosterThenToMediaBackground() {
        // A leitura falha (TextureView sem superfície, por exemplo).
        val screen = Harness(grabResult = { null })
        screen.setContent()
        screen.awaitBackdrop()

        screen.inExercise = true
        composeRule.waitForIdle()
        assertEquals(1, screen.grabbed.size)
        screen.assertSidesShow(POSTER_RGB)

        // A mesma lição sem poster_blurhash válido: nem quadro nem poster, o fundo de mídia de hoje.
        listOf(null, "curto").forEach { hash ->
            screen.posterHash = hash
            composeRule.waitUntil(AWAIT_MILLIS) { !screen.hasBackdrop() }
            screen.assertSidesShow(MEDIA_BACKGROUND_RGB)
        }
    }

    // --- Borrão ---------------------------------------------------------------------------------

    @Test
    fun stillFrameBlurAveragesNeighborsAndStaysOpaque() {
        // Uma linha de 5 pixels, só o do meio branco, raio 1: a média de cada um com os vizinhos,
        // repetindo a borda; e a coluna de 1 pixel não muda na passada vertical.
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val row = intArrayOf(black, black, white, black, black)
        val blurred = boxBlur(row, width = 5, height = 1, radius = 1)
        assertEquals(listOf(0x00, 0x55, 0x55, 0x55, 0x00), blurred.map { it and 0xFF })
        assertTrue(blurred.all { it ushr 24 == 0xFF })

        // Imagem de cor única continua da mesma cor, com o tamanho lido da TextureView.
        val still = blurStill(uniformBitmap(STILL_RGB))
        assertEquals(ExerciseStillFrames.STILL_WIDTH, still.width)
        assertEquals(ExerciseStillFrames.STILL_HEIGHT, still.height)
        assertEquals(0xFF000000.toInt() or STILL_RGB, still.getPixel(still.width / 2, still.height / 2))
    }

    // --- Apoio ---------------------------------------------------------------------------------

    /**
     * A tela de Hoje com uma lição pronta (Ready) na página 0, com o player [player], o primeiro
     * quadro do trecho já mostrado e a leitura do quadro parado trocada pela do teste.
     */
    private inner class Harness(
        private val grabResult: () -> Bitmap? = { uniformBitmap(STILL_RGB) },
        private val blurDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    ) {
        val player = VideoPlayer()
        val grabbed = mutableListOf<TextureView>()
        var inExercise by mutableStateOf(false)
        var posterHash by mutableStateOf<String?>(UNIFORM_POSTER)

        private val stills =
            ExerciseStillFrames(
                grab = { view ->
                    grabbed += view
                    grabResult()
                },
                blurDispatcher = blurDispatcher,
            )

        fun setContent() {
            composeRule.setContent {
                val lesson =
                    TodayLesson(
                        id = LESSON_ID,
                        workTitle = "Curta de exemplo",
                        cefrLevel = "A2",
                        completed = false,
                        posterBlurHash = posterHash,
                    )
                CompositionLocalProvider(LocalExerciseStillFrames provides stills) {
                    MoonglishTheme {
                        TodayScreen(
                            state = TodayUiState.Feed(listOf(lesson), 0),
                            onRetry = {},
                            lessonState =
                                LessonFeedState(
                                    details = mapOf(LESSON_ID to LessonDetailState.Loaded(lessonDetail(LESSON_ID))),
                                    activeLessonId = LESSON_ID,
                                    active =
                                        LessonStageState(
                                            lessonId = LESSON_ID,
                                            durationMs = 6_000,
                                            clipStatus = ClipStatus.Ready,
                                            playing = !inExercise,
                                            inExercise = inExercise,
                                            started = true,
                                        ),
                                ),
                            pagePlayers = mapOf(0 to player),
                            firstFramePages = setOf(0),
                        )
                    }
                }
            }
            composeRule.waitForIdle()
        }

        private fun node(tag: String): SemanticsNodeInteraction =
            composeRule.onNode(
                hasTestTag(tag) and hasAnyAncestor(hasTestTag(lessonPage(0))),
            )

        fun has(tag: String): Boolean =
            composeRule
                .onAllNodes(hasTestTag(tag) and hasAnyAncestor(hasTestTag(lessonPage(0))))
                .fetchSemanticsNodes()
                .isNotEmpty()

        fun hasBackdrop(): Boolean = has(LessonTestTags.POSTER_BACKDROP)

        /** O poster é decodificado fora da thread principal: espera ele chegar. */
        fun awaitBackdrop() = composeRule.waitUntil(AWAIT_MILLIS) { hasBackdrop() }

        fun boundsOf(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

        fun pageBounds(): Rect = composeRule.onNode(hasTestTag(lessonPage(0))).fetchSemanticsNode().boundsInRoot

        /** Parte de cima do exercício: 45% da página (fonte normal). */
        fun topHeightPx(): Float = pageBounds().height * TOP_FRACTION

        /** Os dois cantos de baixo da parte de cima, fora do vídeo e das colunas de controles. */
        fun assertSidesShow(rgb: Int) {
            val inset = with(composeRule.density) { SIDE_INSET.toPx() }
            val y = topHeightPx() - inset * 2
            assertPagePixel(rgb, inset, y)
            assertPagePixel(rgb, pageBounds().width - inset, y)
        }

        fun assertVideoCenterShows(rgb: Int) {
            val video = boundsOf(LessonTestTags.CLIP_FRAME)
            val page = pageBounds()
            assertPagePixel(rgb, video.center.x - page.left, video.center.y - page.top)
        }

        private fun assertPagePixel(
            rgb: Int,
            x: Float,
            y: Float,
        ) {
            val pixels = composeRule.onNode(hasTestTag(lessonPage(0))).captureToImage().toPixelMap()
            val pixel = pixels[x.toInt(), y.toInt()]
            val got = listOf(pixel.red, pixel.green, pixel.blue).map { (it * 255).toInt() }
            val want = listOf(16, 8, 0).map { (rgb shr it) and 0xFF }
            assertTrue(
                "pixel (${x.toInt()},${y.toInt()}) = $got, quer $want",
                got.zip(want).all { (g, w) -> abs(g - w) <= COLOR_TOLERANCE },
            )
        }
    }

    /** Player do Media3 só com a superfície de vídeo: guarda a `TextureView` que recebe. */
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

    private fun uniformBitmap(rgb: Int): Bitmap =
        Bitmap.createBitmap(
            IntArray(ExerciseStillFrames.STILL_WIDTH * ExerciseStillFrames.STILL_HEIGHT) { 0xFF000000.toInt() or rgb },
            ExerciseStillFrames.STILL_WIDTH,
            ExerciseStillFrames.STILL_HEIGHT,
            Bitmap.Config.ARGB_8888,
        )

    /** "Remover animações" do Android: escala de animação 0. */
    private fun setAnimationScale(scale: Float) {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private companion object {
        const val LESSON_ID = "0197c9e0-1a00-7000-8000-000000000001"

        /** BlurHash 1x1 de cor única [POSTER_RGB] (componente DC "R+.#", sem AC). */
        const val UNIFORM_POSTER = "00R+.#"
        const val POSTER_RGB = 0xF29858
        const val STILL_RGB = 0x3A7BD5

        /** `media-background` dos tokens, grafite da DD-0003 (o feed é sempre escuro). */
        const val MEDIA_BACKGROUND_RGB = 0x160D11

        const val TOP_FRACTION = 0.45f
        val SIDE_INSET = 4.dp
        const val COLOR_TOLERANCE = 3
        const val AWAIT_MILLIS = 5_000L
        const val MAX_FRAMES = 10
    }
}
