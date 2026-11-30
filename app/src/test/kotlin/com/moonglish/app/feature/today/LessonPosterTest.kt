package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.media.BlurHash
import com.moonglish.app.media.FirstFrameTracker
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Imagem borrada do primeiro quadro do trecho (P31 do ticket 04): o `poster_blurhash` da lista de
 * lições decodificado numa imagem pequena (C1), a página coberta por ela até o player avisar que
 * desenhou o primeiro quadro do trecho no início, ao chegar (C2) e ao voltar (C3), e no máximo 6
 * vizinhas com a imagem guardada (C4).
 *
 * Nos testes de tela, o [FirstFrameTracker] recebe as mesmas chamadas que o `Media3ClipPlayer` faz:
 * `placed` quando um player recebe o trecho de uma página ou volta ao início dela, e
 * `renderedFirstFrame` no `onRenderedFirstFrame` do player.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class LessonPosterTest {
    @get:Rule
    val composeRule = createComposeRule()

    // --- C1 ------------------------------------------------------------------------------------

    @Test
    fun blurhashDecodesToTheExpectedColors() {
        // Vetores conferidos à mão com o Algorithm.md da referência (woltapp/blurhash): imagem preta
        // tem todo AC em "fQ" (zero) e DC "0000"; branco 1x1 tem DC "TSUA" (0xFFFFFF).
        assertUniform(0xFF000000.toInt(), BlurHash.decode("L00000fQfQfQfQfQfQfQfQfQfQfQ", 32, 57))
        assertUniform(0xFF000000.toInt(), BlurHash.decode("v00000" + "fQ".repeat(27), 32, 57))
        assertUniform(0xFFFFFFFF.toInt(), BlurHash.decode("00TSUA", 8, 8))

        // Exemplo do README da referência (4x3) em 32 x 32, e o exemplo 4x7 do contrato em 32 x 57:
        // os mesmos pixels que o decodificador de referência (mesmas fórmulas no TypeScript oficial e
        // no `internal/blurhash` do backend) desenha, com 1 de folga por arredondamento.
        val readme = requireNotNull(BlurHash.decode("LEHV6nWB2yk8pyo0adR*.7kCMdnj", 32, 32))
        assertColor(0x87A4B1, readme, 32, 0, 0)
        assertColor(0x9E7D6C, readme, 32, 16, 16)
        assertColor(0x848B92, readme, 32, 5, 20)
        assertColor(0x89A6B5, readme, 32, 31, 0)
        assertColor(0x858E93, readme, 32, 31, 31)

        val contract = requireNotNull(BlurHash.decode(CONTRACT_POSTER, 32, 57))
        assertEquals(32 * 57, contract.size)
        assertColor(0xF29858, contract, 32, 0, 0)
        assertColor(0xBC9B7F, contract, 32, 16, 28)
        assertColor(0x5C5043, contract, 32, 8, 40)
        assertColor(0x00362C, contract, 32, 31, 56)

        // A imagem da página: 32 de largura, na proporção 9:16 do trecho, com as mesmas cores.
        val poster = requireNotNull(decodePoster(CONTRACT_POSTER))
        assertEquals(LessonPosters.POSTER_WIDTH, poster.width)
        assertEquals(57, poster.height)
        assertColor(0xF29858, intArrayOf(poster.asAndroidBitmap().getPixel(0, 0)), 1, 0, 0)

        // Valor inválido não quebra: sem imagem, a página fica com o fundo de mídia de hoje.
        listOf(
            null,
            "",
            "00TSU",
            "L00000fQfQfQ fQfQfQfQfQfQfQ",
            "L00000fQfQfQ\"fQfQfQfQfQfQfQ",
            "L00000fQfQfQfQfQfQfQfQfQfQ",
            "}" + "0".repeat(165),
            "é" + "0".repeat(5),
        ).forEach { invalid ->
            assertNull("decode($invalid)", BlurHash.decode(invalid, 32, 57))
            if (invalid != null) assertNull("decodePoster($invalid)", decodePoster(invalid))
        }
        assertNull(BlurHash.decode(CONTRACT_POSTER, 0, 57))
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun pageShowsThePosterUntilTheFirstFrameAtTheStart() {
        val screen = FeedHarness(initialPage = 0)
        // Abertura: o player 0 recebe o trecho da página 0; depois de ele ficar pronto, o player 1
        // prepara a seguinte. A lição já está pronta (Ready) antes de o primeiro quadro aparecer.
        screen.tracker.placed(PLAYER_A, 0)
        screen.setContent()
        screen.awaitPoster(0)
        screen.poster(0).assertIsDisplayed()

        screen.tracker.renderedFirstFrame(PLAYER_A)
        composeRule.waitForIdle()
        screen.poster(0).assertDoesNotExist()

        // A seguinte, preparada e ainda sem quadro; a outra seguinte (N+2) só com dados na memória,
        // sem player: as duas com a imagem borrada.
        screen.tracker.placed(PLAYER_B, 1)
        composeRule.waitForIdle()
        screen.awaitPoster(1)
        screen.awaitPoster(2)

        // Chega na seguinte: a página encaixa e a lição fica pronta, mas o vídeo ainda não mostrou o
        // primeiro quadro (decodificador abrindo): a imagem continua até o aviso do player.
        screen.feed().performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertEquals(1, screen.settled)
        screen.poster(1).assertIsDisplayed()

        screen.tracker.renderedFirstFrame(PLAYER_B)
        composeRule.waitForIdle()
        screen.poster(1).assertDoesNotExist()
        // A página de onde saiu não tem por que mudar enquanto o player dela não volta ao início.
        screen.poster(0).assertDoesNotExist()
    }

    // --- C3 ------------------------------------------------------------------------------------

    @Test
    fun posterCoversTheOldFrameWhenGoingBack() {
        val screen = FeedHarness(initialPage = 2)
        // Lição 2 tocando (player 0), vizinhas 1 e 3 preparadas no primeiro quadro: nada coberto.
        screen.tracker.placed(PLAYER_A, 2)
        screen.tracker.placed(PLAYER_B, 1)
        screen.tracker.placed(PLAYER_C, 3)
        listOf(PLAYER_A, PLAYER_B, PLAYER_C).forEach(screen.tracker::renderedFirstFrame)
        screen.setContent()
        screen.awaitPoster(4)
        listOf(1, 2, 3).forEach { screen.poster(it).assertDoesNotExist() }

        // Desliza para a 3: a janela anda. O player da 1 é solto e vai para a 4; o da 2, parado no
        // meio do trecho, volta ao início (seekTo 0) e ainda tem o quadro antigo na superfície.
        screen.feed().performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertEquals(3, screen.settled)
        screen.tracker.released(PLAYER_B)
        screen.tracker.placed(PLAYER_B, 4)
        screen.tracker.placed(PLAYER_A, 2)
        composeRule.waitForIdle()
        screen.awaitPoster(2)

        // Volta para a 2 antes de o player desenhar o quadro do início: a lição já está pronta, e a
        // imagem borrada cobre o quadro antigo.
        screen.feed().performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        assertEquals(2, screen.settled)
        screen.poster(2).assertIsDisplayed()

        // O player avisa que desenhou o primeiro quadro do trecho no início: a imagem some.
        screen.tracker.renderedFirstFrame(PLAYER_A)
        composeRule.waitForIdle()
        screen.poster(2).assertDoesNotExist()
    }

    // --- C4 ------------------------------------------------------------------------------------

    @Test
    fun postersAreDecodedForAtMostSixNeighbors() =
        runTest {
            val decodeDispatcher = StandardTestDispatcher(testScheduler)
            val decoded = mutableListOf<String>()
            val image = requireNotNull(decodePoster(CONTRACT_POSTER))
            val posters =
                LessonPosters(scope = this, decodeDispatcher = decodeDispatcher) { hash ->
                    decoded += hash
                    image.takeUnless { hash == INVALID_HASH }
                }
            val lessons = (0 until 20).map { TodayLesson("l$it", "Obra $it", "A2", completed = false, posterBlurHash = "h$it") }

            posters.keepAround(10, lessons)
            // Fora da chamada (e da thread principal): nada decodificado ainda.
            assertTrue(decoded.isEmpty())
            advanceUntilIdle()

            assertEquals((7..13).map { "l$it" }.toSet(), posters.images.value.keys)
            assertEquals(6, (posters.images.value.keys - "l10").size)
            // A página encaixada primeiro, depois as mais perto.
            assertEquals("h10", decoded.first())

            // Um passo para a frente: só a nova vizinha é decodificada; a mais longe para trás sai.
            decoded.clear()
            posters.keepAround(11, lessons)
            advanceUntilIdle()
            assertEquals(listOf("h14"), decoded)
            assertEquals((8..14).map { "l$it" }.toSet(), posters.images.value.keys)

            // Salto (toque na aba Hoje): as de longe são soltas na hora.
            posters.keepAround(0, lessons)
            assertTrue(
                posters.images.value.keys
                    .isEmpty(),
            )
            advanceUntilIdle()
            assertEquals((0..3).map { "l$it" }.toSet(), posters.images.value.keys)

            // Item de fim (depois da última lição): as 3 últimas.
            posters.keepAround(lessons.size, lessons)
            advanceUntilIdle()
            assertEquals((17..19).map { "l$it" }.toSet(), posters.images.value.keys)

            // Lição sem código ou com código inválido não tem imagem, e o inválido não é refeito.
            val mixed =
                lessons.mapIndexed { index, lesson ->
                    when (index) {
                        18 -> lesson.copy(posterBlurHash = null)
                        19 -> lesson.copy(posterBlurHash = INVALID_HASH)
                        else -> lesson
                    }
                }
            decoded.clear()
            posters.keepAround(lessons.size, mixed)
            advanceUntilIdle()
            posters.keepAround(lessons.size - 1, mixed)
            advanceUntilIdle()
            assertEquals(listOf(INVALID_HASH, "h16"), decoded)
            assertEquals(setOf("l16", "l17"), posters.images.value.keys)
        }

    @Test
    fun postersAreDecodedOffTheMainThread() =
        runTest {
            val threads = mutableListOf<String>()
            val posters =
                LessonPosters(scope = this, decodeDispatcher = Dispatchers.Default) { hash ->
                    synchronized(threads) { threads += Thread.currentThread().name }
                    decodePoster(hash)
                }
            val lessons = listOf(TodayLesson("a", "Obra", "A2", completed = false, posterBlurHash = CONTRACT_POSTER))

            posters.keepAround(0, lessons)
            val image = posters.images.first { it.isNotEmpty() }.getValue("a")

            assertEquals(LessonPosters.POSTER_WIDTH, image.width)
            assertTrue(threads.toString(), threads.single().startsWith("DefaultDispatcher"))
        }

    // --- Recuo e movimento -----------------------------------------------------------------------

    @Test
    fun pageWithoutAValidPosterKeepsTheMediaBackground() {
        val screen =
            FeedHarness(
                initialPage = 1,
                hashes = listOf(CONTRACT_POSTER, null, "curto", CONTRACT_POSTER),
            )
        screen.setContent()
        screen.awaitPoster(0)
        screen.awaitPoster(3)

        screen.poster(1).assertDoesNotExist()
        screen.poster(2).assertDoesNotExist()
    }

    @Test
    fun posterLeavesAtOnceWithReducedMotion() {
        setAnimationScale(0f)
        val screen = FeedHarness(initialPage = 0)
        screen.tracker.placed(PLAYER_A, 0)
        screen.setContent()
        screen.awaitPoster(0)

        composeRule.mainClock.autoAdvance = false
        screen.tracker.renderedFirstFrame(PLAYER_A)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        // "Remover animações": some na hora, sem esmaecer.
        screen.poster(0).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun posterFadesOutInTheShortMotionDuration() {
        setAnimationScale(1f)
        val screen = FeedHarness(initialPage = 0)
        screen.tracker.placed(PLAYER_A, 0)
        screen.setContent()
        screen.awaitPoster(0)

        composeRule.mainClock.autoAdvance = false
        screen.tracker.renderedFirstFrame(PLAYER_A)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        // Esmaecendo: ainda desenhada por cima do primeiro quadro.
        screen.poster(0).assertExists()

        composeRule.mainClock.advanceTimeBy(FADE_MILLIS)
        screen.poster(0).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
    }

    // --- Apoio ---------------------------------------------------------------------------------

    /**
     * A tela de Hoje com 6 lições, como o app liga: a lição da página encaixada pronta (Ready), sem
     * player do Media3 (nos testes, a página mostra o quadro de espera ou a imagem) e as páginas com
     * o primeiro quadro vindas do [tracker].
     */
    private inner class FeedHarness(
        private val initialPage: Int,
        hashes: List<String?> = listOf(CONTRACT_POSTER, SECOND_POSTER, THIRD_POSTER, CONTRACT_POSTER, SECOND_POSTER, THIRD_POSTER),
    ) {
        val tracker = FirstFrameTracker()
        private val lessons =
            hashes.mapIndexed { index, hash ->
                TodayLesson(
                    id = lessonId(index),
                    workTitle = "Curta de exemplo ${index + 1}",
                    cefrLevel = "A2",
                    completed = false,
                    posterBlurHash = hash,
                )
            }
        var settled by mutableStateOf(-1)
            private set

        private val actions =
            object : LessonActions {
                override fun onPageSettled(
                    index: Int,
                    lessonIds: List<String>,
                    arrival: LessonArrival,
                ) {
                    settled = index
                }
            }

        fun setContent() {
            composeRule.setContent {
                val firstFramePages by tracker.pages.collectAsStateWithLifecycle()
                val active = lessons.getOrNull(settled)?.id
                MoonglishTheme {
                    TodayScreen(
                        state = TodayUiState.Feed(lessons, initialPage),
                        onRetry = {},
                        lessonState =
                            LessonFeedState(
                                details = lessons.associate { it.id to LessonDetailState.Loaded(lessonDetail(it.id)) },
                                activeLessonId = active,
                                active = active?.let { LessonStageState(lessonId = it, durationMs = 6_000, clipStatus = ClipStatus.Ready) },
                            ),
                        lessonActions = actions,
                        firstFramePages = firstFramePages,
                    )
                }
            }
            composeRule.waitForIdle()
        }

        fun feed(): SemanticsNodeInteraction = composeRule.onNodeWithTag(TodayTestTags.FEED)

        fun poster(page: Int): SemanticsNodeInteraction =
            composeRule.onNode(hasTestTag(LessonTestTags.POSTER) and hasAnyAncestor(hasTestTag(lessonPage(page))))

        /** A imagem é decodificada fora da thread principal: espera ela chegar. */
        fun awaitPoster(page: Int) {
            composeRule.waitUntil(AWAIT_MILLIS) {
                composeRule
                    .onAllNodes(hasTestTag(LessonTestTags.POSTER) and hasAnyAncestor(hasTestTag(lessonPage(page))))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }
    }

    /** "Remover animações" do Android: escala de animação 0. */
    private fun setAnimationScale(scale: Float) {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun assertUniform(
        expected: Int,
        pixels: IntArray?,
    ) {
        assertNotNull(pixels)
        assertTrue(requireNotNull(pixels).all { it == expected })
    }

    /** O pixel ([x], [y]) é [rgb] com até 1 de diferença por canal, e opaco. */
    private fun assertColor(
        rgb: Int,
        pixels: IntArray,
        width: Int,
        x: Int,
        y: Int,
    ) {
        val pixel = pixels[y * width + x]
        assertEquals("alfa em ($x,$y)", 0xFF, pixel ushr 24)
        listOf(16, 8, 0).forEach { shift ->
            val got = (pixel shr shift) and 0xFF
            val want = (rgb shr shift) and 0xFF
            assertTrue("pixel ($x,$y) = ${Integer.toHexString(pixel)}, quer ${Integer.toHexString(rgb)}", abs(got - want) <= 1)
        }
    }

    private companion object {
        /** Exemplos do contrato (`lista-com-proxima`): BlurHash 4x7 de 60 caracteres. */
        const val CONTRACT_POSTER = "vzH^9RoLIpoL}rj@ayj@wcj@xtj@n\$fQj[fQs.fQR*fQoKfQj[fQs.jtjsjt"
        const val SECOND_POSTER = "vKAery=YsUt5lzkAfQf%g0fjfQfjknj@fQfjf%fQfQfQkUjtfQfQf%fQfQfQ"
        const val THIRD_POSTER = "vD8q5b9iIZ^#?KE8N0-lIvxYs-N00W?B\$}9g4_-jxp9gWZj?j?a#-mIsRm\$~"
        const val INVALID_HASH = "invalido"

        const val PLAYER_A = 0
        const val PLAYER_B = 1
        const val PLAYER_C = 2

        const val AWAIT_MILLIS = 5_000L
        const val FADE_MILLIS = 250L

        fun lessonId(index: Int) = "0197c9e0-1a00-7000-8000-00000000000${index + 1}"
    }
}
