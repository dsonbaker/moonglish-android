package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Barra de tempo contínua (04p): com o trecho tocando, o preenchimento acompanha a posição do vídeo
 * quadro a quadro, e não só quando o segundo vira (C1); a 0,75x anda na velocidade do vídeo, pausada
 * fica no ponto da pausa e repetir volta ao início (C2). Com "Remover animações" anda a cada segundo,
 * como antes da 04p (C6, P34e).
 *
 * O relógio do Compose anda quadro a quadro (16 ms) e o teste faz o papel do player: a posição
 * contínua muda a cada 50 ms, como a leitura do controlador, enquanto a posição do estado da lição
 * só muda quando o segundo vira (como no app). A fração preenchida é medida nos pixels da barra.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class LessonTimelineTest {
    @get:Rule
    val composeRule = createComposeRule()

    // --- C1 ------------------------------------------------------------------------------------

    @Test
    fun timelineFollowsThePlaybackContinuously() {
        val screen = Harness(startMs = 1_100)
        // Relógio parado desde a montagem: o tempo da tela só anda junto com o "player" do teste.
        composeRule.mainClock.autoAdvance = false
        screen.setContent()

        // Entre 1,1 s e 1,9 s o segundo não vira: antes da 04p a barra ficava parada em 1 s.
        val fractions = mutableListOf<Float>()
        screen.play(untilMs = 1_900) { fractions += screen.measuredFraction() }

        val steps = fractions.zipWithNext { a, b -> b - a }
        assertTrue("a barra não pode voltar: $fractions", steps.all { it >= -PIXEL_FRACTION })
        assertTrue("a barra anda quase todo quadro: $fractions", steps.count { it > 0f } >= steps.size * 2 / 3)
        assertTrue("passos pequenos, sem salto: $steps", steps.all { it < MAX_STEP_FRACTION })
        // No fim, perto da posição real.
        assertNear(screen.positionMs, fractions.last())
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun timelineFollowsSlowSpeedAndStopsOnPause() {
        val screen = Harness(startMs = 2_050, slow = true)
        // Relógio parado desde a montagem: o tempo da tela só anda junto com o "player" do teste.
        composeRule.mainClock.autoAdvance = false
        screen.setContent()

        // A 0,75x, a posição lida anda 37,5 ms a cada 50 ms; a barra fica junto dela.
        val gaps = mutableListOf<Long>()
        screen.play(untilMs = 2_800) { gaps += abs(screen.measuredMs() - screen.positionMs) }
        assertTrue("a 0,75x a barra fica perto da posição: $gaps", gaps.all { it <= TOLERANCE_MS })

        // Pausa: a barra fica no ponto da pausa, mesmo com o tempo passando.
        screen.pause()
        val paused = screen.positionMs
        repeat(PAUSED_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        assertNear(paused, screen.measuredFraction())

        // Repetir: volta ao início.
        screen.restart()
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(0f, screen.measuredFraction(), PIXEL_FRACTION * 2)
    }

    // --- C6 ------------------------------------------------------------------------------------

    @Test
    fun timelineMovesPerSecondWithAnimationsRemoved() {
        // "Remover animações": escala de animação em zero (P34e).
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        val screen = Harness(startMs = 1_100)
        composeRule.mainClock.autoAdvance = false
        screen.setContent()

        // Entre 1,1 s e 1,9 s o segundo não vira: a barra fica parada em 1,1 s, onde o estado está.
        val fractions = mutableListOf<Float>()
        screen.play(untilMs = 1_900) { fractions += screen.measuredFraction() }
        assertTrue("a barra fica parada dentro do segundo: $fractions", fractions.all { it == fractions.first() })
        assertNear(1_100, fractions.first())

        // Quando o segundo vira, ela salta para a posição do estado (a página recompõe com ele).
        screen.play(untilMs = 2_100) {}
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertNear(screen.stateMs, screen.measuredFraction())
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private inner class Harness(
        startMs: Long,
        private val slow: Boolean = false,
    ) {
        private var continuous by mutableLongStateOf(startMs)
        var stateMs by mutableLongStateOf(startMs)
            private set
        private var playing by mutableStateOf(true)

        val positionMs: Long get() = continuous

        fun setContent() {
            composeRule.setContent {
                TodayScreen(
                    state = TodayUiState.Feed(listOf(TodayLesson(LESSON_ID, "Curta de exemplo", "A2", completed = false)), 0),
                    onRetry = {},
                    lessonState =
                        LessonFeedState(
                            details = mapOf(LESSON_ID to LessonDetailState.Loaded(lessonDetail(LESSON_ID))),
                            activeLessonId = LESSON_ID,
                            active =
                                LessonStageState(
                                    lessonId = LESSON_ID,
                                    durationMs = DURATION_MS,
                                    clipStatus = ClipStatus.Ready,
                                    playing = playing,
                                    slow = slow,
                                    positionMs = stateMs,
                                    started = true,
                                ),
                        ),
                    firstFramePages = setOf(0),
                    positionMs = { continuous },
                )
            }
            composeRule.waitForIdle()
        }

        /**
         * Toca até [untilMs]: um quadro de 16 ms por vez; a posição lida muda a cada 50 ms (na
         * velocidade do trecho) e a do estado só quando o segundo vira. [onFrame] roda a cada quadro.
         */
        fun play(
            untilMs: Long,
            onFrame: () -> Unit,
        ) {
            val speed = if (slow) SLOW_SPEED else 1f
            var clockMs = 0L
            var nextRead = READ_EVERY_MS
            var exact = continuous.toFloat()
            while (continuous < untilMs) {
                composeRule.mainClock.advanceTimeByFrame()
                clockMs += FRAME_MS
                exact += FRAME_MS * speed
                if (clockMs >= nextRead) {
                    nextRead += READ_EVERY_MS
                    continuous = exact.toLong()
                    if (continuous / 1_000 != stateMs / 1_000) stateMs = continuous
                }
                onFrame()
            }
        }

        fun pause() {
            playing = false
            stateMs = continuous
            composeRule.mainClock.advanceTimeByFrame()
        }

        fun restart() {
            continuous = 0
            stateMs = 0
        }

        /** Fração preenchida da barra: pixels da linha do meio com a cor do começo da barra. */
        fun measuredFraction(): Float {
            val pixels =
                composeRule
                    .onNode(hasTestTag(LessonTestTags.TIMELINE) and hasAnyAncestor(hasTestTag(lessonPage(0))))
                    .captureToImage()
                    .toPixelMap()
            val y = pixels.height / 2
            val fill = pixels[1, y]
            val empty = pixels[pixels.width - 2, y]
            if (fill == empty) return if (continuous * 2 >= DURATION_MS) 1f else 0f
            val filled = (0 until pixels.width).count { x -> pixels[x, y] == fill }
            return filled.toFloat() / pixels.width
        }

        fun measuredMs(): Long = (measuredFraction() * DURATION_MS).toLong()
    }

    private fun assertNear(
        positionMs: Long,
        fraction: Float,
    ) {
        val shownMs = (fraction * DURATION_MS).toLong()
        assertTrue("barra em $shownMs ms, vídeo em $positionMs ms", abs(shownMs - positionMs) <= TOLERANCE_MS)
    }

    private companion object {
        const val LESSON_ID = "0197c9e0-1a00-7000-8000-000000000001"
        const val DURATION_MS = 6_000L
        const val FRAME_MS = 16L
        const val READ_EVERY_MS = 50L
        const val SLOW_SPEED = 0.75f
        const val PAUSED_FRAMES = 60

        /** Um pixel da barra na largura do teste, mais folga de arredondamento. */
        const val PIXEL_FRACTION = 0.004f

        /** Maior passo aceito num quadro: cerca de 100 ms do trecho (o antigo salto era de 1 s). */
        const val MAX_STEP_FRACTION = 100f / DURATION_MS

        /** Distância aceita entre a barra e a posição lida: menos de duas leituras e um quadro. */
        const val TOLERANCE_MS = 120L
    }
}
