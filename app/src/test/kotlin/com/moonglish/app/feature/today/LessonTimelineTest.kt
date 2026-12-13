package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishDarkExtendedColors
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.LoopHandle
import com.moonglish.app.feature.lesson.LoopRange
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    /** Relógio virtual do controlador dos testes do pedaço escolhido. */
    private val loopScope = TestScope()

    @After
    fun tearDown() {
        loopScope.cancel()
    }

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

    // --- P36: pedaço escolhido (04x) ----------------------------------------------------------

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "+pt-rBR")
    fun loopHandlesAreAdjustableInHalfSecondSteps() {
        val screen = LoopHarness()
        screen.startPlaying()
        screen.setContent()
        val track = bounds(LessonTestTags.TIMELINE)

        // Duas bolinhas nas pontas da barra, cada uma com alvo de pelo menos 48 x 48 dp: 20 dp acima
        // do trilho, o trilho e 24 dp abaixo (P36a).
        val above = with(composeRule.density) { (MoonglishSize.touchMin - MoonglishSpacing.lg - MoonglishSpacing.xs).toPx() }
        listOf(LessonTestTags.LOOP_START to track.left, LessonTestTags.LOOP_END to track.right).forEach { (tag, x) ->
            node(tag).assertWidthIsAtLeast(MoonglishSize.touchMin).assertHeightIsAtLeast(MoonglishSize.touchMin)
            assertEquals("$tag na ponta da barra", x, bounds(tag).center.x, 1f)
            assertEquals("$tag: área de toque a partir de 20 dp acima do trilho", track.top - above, bounds(tag).top, 1f)
        }
        // Recuo de 24 dp das bordas da tela (era 16 dp).
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(with(composeRule.density) { MoonglishSpacing.lg.toPx() }, track.left - page.left, 1f)

        // No leitor de tela, cada bolinha é um controle ajustável com rótulo e valor (P36g).
        node(LessonTestTags.LOOP_START)
            .assert(hasContentDescription(text(R.string.lesson_loop_start_a11y)))
            .assert(hasStateDescription("0 segundo de 6"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0f, 0f..6f, 11)))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        node(LessonTestTags.LOOP_END)
            .assert(hasContentDescription(text(R.string.lesson_loop_end_a11y)))
            .assert(hasStateDescription("6 segundos de 6"))

        // Tocar na barra fora das bolinhas não faz nada: não pausa, não pula e não move bolinha (P36f).
        val commands = screen.player.commands.size
        node(LessonTestTags.TIMELINE).performTouchInput { click(center) }
        composeRule.waitForIdle()
        assertTrue(screen.state.playing)
        assertNull(screen.state.loopRange)
        assertEquals(commands, screen.player.commands.size)

        // Cada passo anda 0,5 s, pausa e mostra o quadro, sem tocar sozinho.
        screen.step(LessonTestTags.LOOP_START, forward = true)
        assertEquals(LoopRange(500, 6_000), screen.state.loopRange)
        assertFalse(screen.state.playing)
        assertEquals(listOf("pause", "seek:500", "loop:500-6000"), screen.player.commands.takeLast(3))
        node(LessonTestTags.LOOP_START).assert(hasStateDescription("0,5 segundo de 6"))
        repeat(3) { screen.step(LessonTestTags.LOOP_START, forward = true) }
        node(LessonTestTags.LOOP_START).assert(hasStateDescription("2 segundos de 6"))
        screen.step(LessonTestTags.LOOP_END, forward = false)
        screen.step(LessonTestTags.LOOP_END, forward = false)
        node(LessonTestTags.LOOP_END).assert(hasStateDescription("5 segundos de 6"))
        assertEquals(LoopRange(2_000, 5_000), screen.state.loopRange)
        node(LessonTestTags.TIMELINE).assert(hasContentDescription(text(R.string.lesson_loop_range_a11y, "2", "5"), substring = true))
        assertFalse(
            "nenhum passo toca",
            screen.player.commands
                .drop(commands)
                .contains("play"),
        )

        // O mínimo de 1 s vale também para os passos.
        repeat(5) { screen.step(LessonTestTags.LOOP_END, forward = false) }
        assertEquals(LoopRange(2_000, 3_000), screen.state.loopRange)

        // Teclado físico: setas para a esquerda e para a direita com o foco na bolinha, no mesmo passo.
        node(LessonTestTags.LOOP_START).performSemanticsAction(SemanticsActions.RequestFocus)
        node(LessonTestTags.LOOP_START).performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertEquals(LoopRange(1_500, 3_000), screen.state.loopRange)
        node(LessonTestTags.LOOP_START).assert(hasStateDescription("1,5 segundo de 6"))

        // Depois de ajustar, Tocar toca desde o início do pedaço; Repetir é "Repetir pedaço do início".
        node(LessonTestTags.REPEAT).assert(hasContentDescription(text(R.string.lesson_loop_repeat_a11y)))
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.playing)
        assertEquals(listOf("seek:1500", "play"), screen.player.commands.takeLast(2))

        // De volta às pontas pelos passos: vale o trecho inteiro.
        repeat(3) { screen.step(LessonTestTags.LOOP_START, forward = false) }
        repeat(6) { screen.step(LessonTestTags.LOOP_END, forward = true) }
        assertNull(screen.state.loopRange)
        assertEquals("loop:off", screen.player.commands.last())
        node(LessonTestTags.REPEAT).assert(hasContentDescription(text(R.string.lesson_repeat_a11y)))
        node(LessonTestTags.LOOP_END).assert(hasStateDescription("6 segundos de 6"))
    }

    @Test
    fun timelineAnnouncesTheChosenRangeInOneDescription() {
        val screen = LoopHarness()
        screen.startPlaying()
        screen.setContent()
        val resources = ApplicationProvider.getApplicationContext<Context>().resources

        // O Android leva ao sistema só o primeiro item da descrição: tem de ser um item só.
        fun descriptions(): List<String> = node(LessonTestTags.TIMELINE).fetchSemanticsNode().config[SemanticsProperties.ContentDescription]

        // Sem pedaço: só o tempo.
        assertEquals(listOf(resources.getQuantityString(R.plurals.lesson_timeline_a11y, 6, 0, 6)), descriptions())

        // Com pedaço de 2 a 6 s (trecho pausado em 2 s): o tempo seguido do pedaço, no mesmo item.
        repeat(4) { screen.step(LessonTestTags.LOOP_START, forward = true) }
        assertEquals(LoopRange(2_000, 6_000), screen.state.loopRange)
        val time = resources.getQuantityString(R.plurals.lesson_timeline_a11y, 6, 2, 6)
        val range = text(R.string.lesson_loop_range_a11y, "2", "6")
        assertEquals(listOf(text(R.string.lesson_timeline_with_loop_a11y, time, range)), descriptions())

        // De volta às pontas: só o tempo de novo.
        repeat(4) { screen.step(LessonTestTags.LOOP_START, forward = false) }
        assertNull(screen.state.loopRange)
        assertEquals(listOf(resources.getQuantityString(R.plurals.lesson_timeline_a11y, 6, 0, 6)), descriptions())
    }

    @Test
    fun loopHandleDragKeepsTheGestureAndTapsAboveItGoToTheStageSelector() {
        val screen = LoopHarness()
        screen.startPlaying()
        screen.setContent()
        val end = bounds(LessonTestTags.LOOP_END)
        val track = bounds(LessonTestTags.TIMELINE)

        // Arrastar a bolinha do fim até o meio da barra: o trecho pausa e o vídeo segue o dedo; ao
        // soltar, o pedaço toca do início (P36b).
        composeRule.onRoot().performTouchInput {
            down(end.center)
            moveTo(end.center + Offset(-track.width / 4, 0f))
            moveTo(Offset(track.center.x, end.center.y))
        }
        composeRule.waitForIdle()
        assertEquals(LoopHandle.END, screen.state.loopDragging)
        assertFalse(screen.state.playing)
        assertTrue(
            screen.player.commands
                .last()
                .startsWith("scrub:"),
        )
        composeRule.onRoot().performTouchInput { up() }
        composeRule.waitForIdle()
        assertNull(screen.state.loopDragging)
        val chosen = requireNotNull(screen.state.loopRange)
        assertEquals(0L, chosen.startMs)
        assertEquals(3_000f, chosen.endMs.toFloat(), 50f)
        assertTrue(screen.state.playing)
        val released = screen.player.commands.takeLast(3)
        assertEquals("seek:0", released[0])
        assertEquals("loop:0-${chosen.endMs}", released[1])
        assertEquals("play", released[2])

        // Arrasto vertical que começa na bolinha é do feed: a bolinha não sai do lugar.
        val handle = bounds(LessonTestTags.LOOP_END)
        composeRule.onRoot().performTouchInput {
            down(handle.center)
            moveBy(Offset(0f, -handle.height))
            up()
        }
        composeRule.waitForIdle()
        assertNull(screen.state.loopDragging)
        assertEquals(chosen, screen.state.loopRange)

        // Toque nos 12 dp da área da bolinha que ficam sobre o seletor de etapa: fica com o seletor
        // (P36-q6). Na etapa 2, o toque sobre "Sem legenda" volta para a etapa 1.
        screen.controller.selectStage(SubtitleStage.ENGLISH)
        composeRule.waitForIdle()
        val start = bounds(LessonTestTags.LOOP_START)
        val selector = bounds(LessonTestTags.stageSegment(SubtitleStage.NONE))
        // Fora do canto arredondado do segmento, que não recebe toque.
        val overlap = Offset(selector.left + selector.height / 2, start.top + (selector.bottom - start.top) / 2)
        assertTrue("o ponto fica no seletor e na área da bolinha", selector.contains(overlap) && start.contains(overlap))
        composeRule.onRoot().performTouchInput { click(overlap) }
        composeRule.waitForIdle()
        assertEquals(SubtitleStage.NONE, screen.state.stage)
    }

    /** A página da lição ligada a um controlador de verdade, com o player falso e relógio virtual. */
    private inner class LoopHarness {
        private val scope = loopScope
        val player = FakeClipPlayer()
        private val detail = lessonDetail(LESSON_ID)
        val controller =
            LessonStageController(
                lessonId = detail.id,
                clip = detail.clip,
                player = player,
                renewPlayback = FakeLessonsRepository()::renewPlayback,
                events = RecordingAnalyticsEvents(),
                scope = scope,
                now = { TEST_NOW },
                isOnline = { true },
            )
        val state: LessonStageState get() = controller.state.value

        private val actions =
            object : LessonActions {
                override fun onTogglePlay() = controller.togglePlay()

                override fun onRepeat() = controller.repeat()

                override fun onSelectStage(stage: SubtitleStage) = controller.selectStage(stage)

                override fun onLoopDragStart(handle: LoopHandle) = controller.startLoopDrag(handle)

                override fun onLoopDrag(
                    handle: LoopHandle,
                    positionMs: Long,
                ) = controller.dragLoopHandle(handle, positionMs)

                override fun onLoopDragEnd(
                    handle: LoopHandle,
                    settleMillis: Long,
                ): Boolean = controller.releaseLoopHandle(handle, settleMillis)

                override fun onLoopStep(
                    handle: LoopHandle,
                    forward: Boolean,
                ) = controller.stepLoopHandle(handle, forward)
            }

        fun startPlaying() {
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)
            scope.testScheduler.runCurrent()
            player.emit(ClipPlayerEvent.Ready(detail.clip.id))
            scope.testScheduler.advanceTimeBy(301)
            scope.testScheduler.runCurrent()
            assertTrue(state.playing)
        }

        fun setContent() {
            composeRule.setContent {
                val session by controller.state.collectAsStateWithLifecycle()
                val position by controller.position.collectAsStateWithLifecycle()
                MoonglishTheme(darkTheme = true) {
                    LessonPage(
                        lesson = TodayLesson(LESSON_ID, "Curta de exemplo", "A2", completed = false),
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(detail),
                        isActive = true,
                        session = session,
                        actions = actions,
                        positionMs = { position },
                    )
                }
            }
            composeRule.waitForIdle()
        }

        /** Um ajuste do leitor de tela: o valor atual mais ou menos um passo, como o TalkBack pede. */
        fun step(
            tag: String,
            forward: Boolean,
        ) {
            val range = node(tag).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
            val target = range.current + if (forward) STEP_SECONDS else -STEP_SECONDS
            node(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(target) }
            scope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun bounds(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

    private fun hasStateDescription(value: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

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

        /**
         * Fração preenchida da barra: até o último pixel da linha do meio na cor do tempo já tocado
         * (`brand` desde a DD-0003, antes `primary`). Desde o P36 a bolinha de início fica sobre a ponta esquerda da barra, então a
         * cor não pode mais ser lida no primeiro pixel nem os pixels contados a partir dele.
         */
        fun measuredFraction(): Float {
            val pixels =
                composeRule
                    .onNode(hasTestTag(LessonTestTags.TIMELINE) and hasAnyAncestor(hasTestTag(lessonPage(0))))
                    .captureToImage()
                    .toPixelMap()
            val y = pixels.height / 2
            val lastFilled = (0 until pixels.width).lastOrNull { x -> pixels[x, y] == MoonglishDarkExtendedColors.brand } ?: return 0f
            return (lastFilled + 1).toFloat() / pixels.width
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

        /** Passo das bolinhas no leitor de tela (P36g). */
        const val STEP_SECONDS = 0.5f
    }
}
