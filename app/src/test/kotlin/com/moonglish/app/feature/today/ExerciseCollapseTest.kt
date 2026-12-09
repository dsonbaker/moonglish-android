package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.lessons.TranscriptCue
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AttemptHelps
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonExitReason
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.feature.lesson.countdownAfterClipEnds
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
 * Legenda e recolher no exercício (P33 do ticket 04, estados.md 2.3 seção 10): a legenda é uma
 * camada sobre a parte de baixo do vídeo e não move nada (C1); a seta no topo do painel recolhe o
 * exercício para o arranjo de assistir, com o trecho pausado no mesmo ponto (C2); e, recolhido,
 * o círculo Seguir e o fim do trecho reabrem o mesmo exercício sem avançar de etapa (C3). Desde o
 * P40 (estados.md 2.9), o círculo Seguir fica sempre à vista no recolhido, no lugar do antigo botão
 * "Voltar ao exercício", com esse nome no leitor de tela e o foco ao recolher.
 *
 * C2 e C3 usam a página de verdade ligada a um [LessonStageController] de verdade, com o player
 * falso e um relógio virtual para a contagem; o relógio do Compose anda à parte, para ver a
 * transição quadro a quadro.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class ExerciseCollapseTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
        setAnimationScale(1f)
    }

    // --- C1 ------------------------------------------------------------------------------------

    @Test
    fun exerciseCaptionDoesNotMoveThePanel() {
        // Uma frase curta e uma que quebra linha, para ver a legenda crescer para cima.
        val clip =
            lessonDetail().clip.copy(
                englishCues =
                    listOf(
                        TranscriptCue(1_100, 3_400, SHORT_CUE),
                        TranscriptCue(3_700, 5_600, LONG_CUE),
                    ),
            )
        val detail = lessonDetail().copy(clip = clip)
        var position by mutableLongStateOf(NO_CUE_MS)
        var mediaScrim = Color.Unspecified
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                mediaScrim = MoonglishTheme.extendedColors.mediaScrim
                LessonPage(
                    lesson = lesson(detail.id),
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session =
                        LessonStageState(
                            lessonId = detail.id,
                            durationMs = 6_000,
                            clipStatus = ClipStatus.Ready,
                            stage = SubtitleStage.ENGLISH,
                            captionOn = true,
                            inExercise = true,
                            started = true,
                            positionMs = position,
                        ),
                    positionMs = { position },
                )
            }
        }
        composeRule.waitForIdle()

        // Sem frase no momento: a faixa some e o vídeo aparece inteiro.
        node(LessonTestTags.CAPTION).assertDoesNotExist()
        val info = bounds(TodayTestTags.LESSON_INFO)
        val source = bounds(LessonTestTags.SOURCE)
        val panel = bounds(LessonTestTags.EXERCISE)
        val probe = captionBackgroundProbe(shortCaptionAt = SHORT_CUE_MS, setPosition = { position = it })
        val beforeCaption = pixelAt(probe.x, probe.y)

        position = SHORT_CUE_MS
        composeRule.waitForIdle()
        val short = bounds(LessonTestTags.CAPTION)
        node(LessonTestTags.CAPTION).assertIsDisplayed().assert(hasText(SHORT_CUE))
        assertUnmoved(info, source, panel)

        // Sobre a parte de baixo da área de cima, entre a coluna da esquerda e a da direita.
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val topBottom = page.top + page.height * TOP_FRACTION
        val video = bounds(LessonTestTags.CLIP_FRAME)
        // Os limites da legenda para o leitor de tela são os do texto, dentro do recuo do fundo.
        val band = withBackgroundPadding(short)
        assertTrue("legenda $band dentro da área de cima (até $topBottom)", band.bottom <= topBottom + 1f)
        assertEquals("presa à borda de baixo do vídeo", video.bottom, band.bottom, 1f)
        assertTrue("à direita da coluna da esquerda", band.left >= bounds(LessonTestTags.PLAY).right)
        assertTrue("à esquerda da coluna da direita", band.right <= bounds(LessonTestTags.SLOW).left)
        assertTrue("acima da obra", band.bottom <= info.top)

        // Fundo media-scrim por cima do vídeo, como no modo assistindo.
        assertBlended(beforeCaption, mediaScrim, pixelAt(probe.x, probe.y))

        // A frase que quebra linha cresce para cima, sobre o vídeo; nada abaixo se mexe.
        position = LONG_CUE_MS
        composeRule.waitForIdle()
        val long = bounds(LessonTestTags.CAPTION)
        node(LessonTestTags.CAPTION).assert(hasText(LONG_CUE))
        assertTrue("frase longa com mais de uma linha", long.height > short.height * 1.5f)
        assertEquals(short.bottom, long.bottom, 1f)
        assertTrue(long.top < short.top)
        assertUnmoved(info, source, panel)

        // A frase sai: tudo continua no lugar.
        position = NO_CUE_MS
        composeRule.waitForIdle()
        node(LessonTestTags.CAPTION).assertDoesNotExist()
        assertUnmoved(info, source, panel)
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun collapseReturnsToWatchingPausedAtTheSamePoint() {
        setAnimationScale(1f)
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()

        // Etapa 1: o círculo Seguir parado (P39a) e, no exercício, tocar na parte de cima.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.EXERCISE).assertIsDisplayed()
        node(LessonTestTags.PLAY).performClick()
        screen.playerAt(PAUSE_POINT_MS)
        assertTrue(screen.state.playing)

        // A seta: botão no topo do painel, rótulo para o leitor de tela e alvo de 48 dp.
        val panel = bounds(LessonTestTags.EXERCISE)
        val arrow = bounds(LessonTestTags.COLLAPSE_EXERCISE)
        assertEquals("seta no topo do painel", panel.top, arrow.top, 1f)
        assertEquals("centralizada", panel.center.x, arrow.center.x, 1f)
        node(LessonTestTags.COLLAPSE_EXERCISE)
            .assert(hasContentDescription(text(R.string.exercise_collapse_a11y)))
            .assert(hasClickAction())
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)

        // Recolher: o painel desce em 350 ms e o vídeo volta à tela cheia quando ele termina.
        val commandsBefore = screen.player.commands.size
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.mainClock.advanceTimeBy(HALF_SLIDE_MS)
        assertTrue("o painel ainda descendo", has(LessonTestTags.EXERCISE))
        assertTrue("o painel desce", bounds(LessonTestTags.EXERCISE).top > panel.top + 1f)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.MEDIUM_MILLIS.toLong())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        screen.assertWatchingPausedAt(PAUSE_POINT_MS, SubtitleStage.NONE, commandsBefore)

        // Nada toca sozinho depois de recolher.
        screen.advance(10_000)
        assertFalse(screen.state.playing)
        assertFalse(screen.player.playing)

        // De novo com "Remover animações": o painel esmaece em vez de descer.
        setAnimationScale(0f)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        val reopened = bounds(LessonTestTags.EXERCISE)
        assertEquals(panel, reopened)
        val commandsBeforeReduced = screen.player.commands.size
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.mainClock.advanceTimeBy(HALF_FADE_MS)
        assertTrue("o painel ainda esmaecendo", has(LessonTestTags.EXERCISE))
        assertEquals("sem deslocamento", reopened.top, bounds(LessonTestTags.EXERCISE).top, 1f)
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.SHORT_MILLIS.toLong())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        screen.assertWatchingPausedAt(PAUSE_POINT_MS, SubtitleStage.NONE, commandsBeforeReduced)
        screen.advance(10_000)
        assertFalse(screen.state.playing)
    }

    // --- C3 ------------------------------------------------------------------------------------

    @Test
    fun collapsedExerciseReopensWithoutAdvancing() {
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        val stageEventsAfterSkip = screen.events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED }

        // Etapa 1, recolhido: o círculo Seguir, sempre à vista, reabre o mesmo exercício (P40a).
        screen.collapse()
        assertNoBackButton()
        node(LessonTestTags.FOLLOW).assert(hasContentDescription(text(R.string.lesson_back_to_exercise))).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.EXERCISE).assertIsDisplayed()
        node(LessonTestTags.EXERCISE_HEADING).assertIsFocused()
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertEquals(SubtitleStage.NONE, screen.state.attempt.answeredAfterStage)

        // Recolhido, o trecho toca até o fim: o anel do círculo Seguir corre 5 s, com "A seguir:
        // exercício" no rótulo da etapa (P39b, P40b). Pausar para a contagem e o círculo fica, parado;
        // tocar de novo toca o trecho do início e, no fim, o anel corre outra vez e o mesmo exercício
        // reabre, sem a etapa 2 começar.
        screen.collapse()
        node(LessonTestTags.PLAY).performClick()
        screen.endClip()
        assertEquals(CountdownTarget.EXERCISE, screen.state.countdown?.target)
        assertEquals(5_000L, screen.state.countdown?.totalMillis)
        node(LessonTestTags.STAGE_LABEL).assert(hasText(text(R.string.lesson_next_exercise)))
        node(LessonTestTags.FOLLOW).assertIsDisplayed()
        assertNoBackButton()
        node(LessonTestTags.PLAY).performClick()
        screen.advance(10_000)
        assertFalse("contagem parada, nada abre", screen.state.inExercise)
        assertNull(screen.state.countdown)
        node(LessonTestTags.FOLLOW).assertIsDisplayed().assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
        assertNoBackButton()
        node(LessonTestTags.PLAY).performClick()
        screen.endClip()
        val commandsAtEnd = screen.player.commands.size
        screen.advance(4_900)
        assertFalse(screen.state.inExercise)
        screen.advance(101)
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertNull(screen.state.countdown)
        assertFalse(screen.state.playing)
        assertEquals(
            "o trecho não toca em laço",
            emptyList<String>(),
            screen.player.commands.drop(commandsAtEnd).filter {
                it == "play" ||
                    it.startsWith("seek")
            },
        )
        node(LessonTestTags.EXERCISE).assertIsDisplayed()
        node(LessonTestTags.EXERCISE_HEADING).assertIsFocused()

        // Etapa 2, recolhido: tocar no círculo durante a contagem reabre o exercício na hora e a etapa fica.
        screen.collapse()
        node(LessonTestTags.stageSegment(SubtitleStage.ENGLISH)).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.FOLLOW).assertIsDisplayed()
        screen.endClip()
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        screen.advance(10_000)
        assertTrue("nada avança depois", screen.state.inExercise)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)

        // Voltar não conta como avanço nem como nova etapa: só o círculo parado e a troca para a etapa 2.
        assertEquals(stageEventsAfterSkip + 1, screen.events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED })
        assertEquals(SubtitleStage.NONE, screen.state.attempt.answeredAfterStage)

        // Etapa 3 (depois da resposta, ticket 05): o fim do trecho com o exercício recolhido reabre o
        // mesmo painel; sem recolher, nada avança depois da etapa 3 (P33-q4).
        val stage3 =
            LessonStageState(
                lessonId = DETAIL.id,
                durationMs = 6_000,
                clipStatus = ClipStatus.Ready,
                stage = SubtitleStage.PORTUGUESE,
                stage3Available = true,
                captionOn = true,
                started = true,
                exerciseCollapsed = true,
                attempt = AttemptHelps(answeredAfterStage = SubtitleStage.ENGLISH),
            )
        assertEquals(CountdownTarget.EXERCISE, stage3.countdownAfterClipEnds())
        assertNull(stage3.copy(exerciseCollapsed = false).countdownAfterClipEnds())
        assertNull(stage3.copy(exerciseCollapsed = false, inExercise = true).countdownAfterClipEnds())
        // A página na etapa 3 recolhida também mostra o círculo Seguir, levando de volta ao exercício.
        screen.override = stage3
        composeRule.waitForIdle()
        node(LessonTestTags.FOLLOW).assertIsDisplayed().assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
        assertNoBackButton()
        screen.override = null
        composeRule.waitForIdle()

        // Sair da lição com o exercício recolhido (e o anel correndo): passo "exercício".
        screen.collapse()
        node(LessonTestTags.PLAY).performClick()
        screen.endClip()
        assertTrue(screen.state.countdown != null)
        screen.controller.exit(LessonExitReason.SWIPE)
        val exited = screen.events.last(LessonEvents.LESSON_EXITED)
        assertEquals("exercise", exited[LessonEvents.PROP_STEP])
        assertEquals(SubtitleStage.ENGLISH.number, exited[LessonEvents.PROP_STAGE])
    }

    // --- P40 (subtarefa af) ----------------------------------------------------------------------

    @Test
    fun collapsedExerciseShowsTheFollowCircleInEveryStageWithoutTheBackButton() {
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        val eventsAfterFirstOpen = screen.events.names.size

        // Etapa 1, recolhido: o círculo fica à vista abaixo de Legenda, na mesma coluna, com a palavra
        // "Exercício", e o botão "Voltar ao exercício" e a linha dele não existem mais (P40a).
        screen.collapse()
        screen.assertCollapsedWithTheFollowCircle()
        // Ele fica à vista com o trecho tocando ou pausado, fora da contagem, sem anel.
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.playing)
        screen.assertCollapsedWithTheFollowCircle()
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        assertFalse(screen.state.playing)
        screen.assertCollapsedWithTheFollowCircle()

        // Tocar no círculo abre o mesmo exercício, com o trecho pausado, a etapa da primeira abertura
        // e sem Tentativa nem evento novos (P33d, P40a).
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.EXERCISE).assertIsDisplayed()
        node(LessonTestTags.EXERCISE_HEADING).assertIsFocused()
        assertTrue(screen.state.inExercise)
        assertTrue(screen.state.exerciseReopened)
        assertFalse(screen.state.playing)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertEquals(SubtitleStage.NONE, screen.state.attempt.answeredAfterStage)
        assertEquals("nenhum evento ao voltar", eventsAfterFirstOpen, screen.events.names.size)
        node(LessonTestTags.FOLLOW).assertDoesNotExist()

        // Etapa 2, depois do primeiro exercício: o mesmo círculo, levando ao mesmo exercício.
        screen.collapse()
        node(LessonTestTags.stageSegment(SubtitleStage.ENGLISH)).performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        screen.assertCollapsedWithTheFollowCircle()
        val stageEventsBefore = screen.events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED }
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        assertEquals(SubtitleStage.NONE, screen.state.attempt.answeredAfterStage)
        assertEquals(stageEventsBefore, screen.events.names.count { it == LessonEvents.SUBTITLE_STAGE_CHANGED })

        // Etapa 3 (depois da resposta, ticket 05), recolhido: o círculo também fica à vista.
        screen.override =
            LessonStageState(
                lessonId = DETAIL.id,
                durationMs = 6_000,
                clipStatus = ClipStatus.Ready,
                stage = SubtitleStage.PORTUGUESE,
                stage3Available = true,
                captionOn = true,
                started = true,
                exerciseCollapsed = true,
                attempt = AttemptHelps(answeredAfterStage = SubtitleStage.ENGLISH),
            )
        composeRule.waitForIdle()
        screen.assertCollapsedWithTheFollowCircle()
        screen.override = null
        composeRule.waitForIdle()
    }

    @Test
    fun collapsingMovesFocusToTheFollowCircleNamedBackToExercise() {
        setAnimationScale(1f)
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()

        // Fora do recolhido, o círculo continua "Seguir para o exercício".
        node(LessonTestTags.FOLLOW).assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()

        // Recolher: durante a transição o painel ainda está na tela e o círculo não; quando ela
        // termina, o círculo aparece com o foco do leitor de tela, chamado "Voltar ao exercício" (P40c).
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.mainClock.advanceTimeBy(HALF_SLIDE_MS)
        assertTrue("o painel ainda descendo", has(LessonTestTags.EXERCISE))
        assertFalse("o círculo só entra no fim da transição", has(LessonTestTags.FOLLOW))
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.MEDIUM_MILLIS.toLong())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        node(LessonTestTags.FOLLOW)
            .assertIsDisplayed()
            .assertIsFocused()
            .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
        assertNoBackButton()

        // A dica do toque longo diz o mesmo nome e não abre o exercício.
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.FOLLOW).performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(TOOLTIP_FADE_IN_MILLIS)
        composeRule.onNode(hasText(text(R.string.lesson_back_to_exercise)), useUnmergedTree = true).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(TOOLTIP_GONE_MILLIS)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse("tocar e segurar não abre o exercício", screen.state.inExercise)
        composeRule.onAllNodes(hasText(text(R.string.lesson_back_to_exercise)), useUnmergedTree = true).assertCountEquals(0)

        // Com o anel correndo no recolhido, o nome continua "Voltar ao exercício", com o estado da contagem.
        node(LessonTestTags.PLAY).performClick()
        screen.endClip()
        assertEquals(CountdownTarget.EXERCISE, screen.state.countdown?.target)
        node(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_follow_running_a11y)))

        // Ordem de leitura sem o botão: Tocar e pausar, Repetir, 0,75x, Legenda, Seguir e o seletor de
        // etapa, nessa ordem (seção 10, acessibilidade).
        val expected =
            listOf(
                LessonTestTags.PLAY,
                LessonTestTags.REPEAT,
                LessonTestTags.SLOW,
                LessonTestTags.CAPTION_TOGGLE,
                LessonTestTags.FOLLOW,
                LessonTestTags.STAGE_SELECTOR,
            )
        val order = traversalOrder()
        assertEquals(expected, order.filter { it in expected })
        assertNoBackButton()
    }

    // --- Apoio ---------------------------------------------------------------------------------

    /** A página da lição ligada a um controlador de verdade, com o player falso e relógio virtual. */
    private inner class Harness {
        val player = FakeClipPlayer()
        val events = RecordingAnalyticsEvents()
        private val repository = FakeLessonsRepository()
        val controller =
            LessonStageController(
                lessonId = DETAIL.id,
                clip = DETAIL.clip,
                player = player,
                renewPlayback = repository::renewPlayback,
                events = events,
                scope = scope,
                now = { TEST_NOW },
                isOnline = { true },
            )

        /** No lugar do estado do controlador, para mostrar um estado que o ticket 04 não alcança. */
        var override by mutableStateOf<LessonStageState?>(null)

        val state: LessonStageState get() = controller.state.value

        private val actions =
            object : LessonActions {
                override fun onTogglePlay() = controller.togglePlay()

                override fun onSelectStage(stage: SubtitleStage) = controller.selectStage(stage)

                override fun onFollow() = controller.follow()

                override fun onCollapseExercise() = controller.collapseExercise()
            }

        /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca sozinha em 300 ms. */
        fun startPlaying() {
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)
            scope.testScheduler.runCurrent()
            player.emit(ClipPlayerEvent.Ready(DETAIL.clip.id))
            advance(301)
            assertTrue(state.playing)
        }

        fun setContent() {
            composeRule.setContent {
                val session by controller.state.collectAsStateWithLifecycle()
                val position by controller.position.collectAsStateWithLifecycle()
                MoonglishTheme(darkTheme = true) {
                    LessonPage(
                        lesson = lesson(DETAIL.id),
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(DETAIL),
                        isActive = true,
                        session = override ?: session,
                        actions = actions,
                        positionMs = { position },
                    )
                }
            }
            composeRule.waitForIdle()
        }

        fun advance(millis: Long) {
            scope.testScheduler.advanceTimeBy(millis)
            scope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }

        /** O trecho tocando chega ao ponto [millis]. */
        fun playerAt(millis: Long) {
            player.positionMs = millis
            advance(POSITION_TICK_MS)
        }

        fun endClip() {
            player.emit(ClipPlayerEvent.Ended(DETAIL.clip.id))
            advance(0)
        }

        fun collapse() {
            node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
            composeRule.waitForIdle()
            node(LessonTestTags.EXERCISE).assertDoesNotExist()
        }

        /**
         * Recolhido e fora da contagem (P40a): o círculo Seguir parado, sem anel, abaixo de Legenda e na
         * mesma coluna, com "Exercício" e o nome "Voltar ao exercício"; sem o botão antigo.
         */
        fun assertCollapsedWithTheFollowCircle() {
            node(LessonTestTags.EXERCISE).assertDoesNotExist()
            val caption = bounds(LessonTestTags.CAPTION_TOGGLE)
            val follow = bounds(LessonTestTags.FOLLOW)
            assertTrue("abaixo de Legenda", follow.top > caption.bottom)
            assertEquals("na mesma coluna", caption.center.x, follow.center.x, 1f)
            node(LessonTestTags.FOLLOW)
                .assertIsDisplayed()
                .assert(hasClickAction())
                .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
                .assertWidthIsAtLeast(MoonglishSize.touchMin)
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
            node(LessonTestTags.FOLLOW_WORD).assertIsDisplayed().assert(hasText(text(R.string.lesson_follow_exercise)))
            composeRule.onNodeWithTag(LessonTestTags.FOLLOW_RING, useUnmergedTree = true).assertDoesNotExist()
            assertNoBackButton()
        }

        /**
         * Arranjo de assistir com o vídeo em tela cheia, o círculo Seguir ("Voltar ao exercício") com o
         * foco e o trecho pausado no ponto [positionMs] da etapa [stage]: desde [commandsBefore], só a
         * pausa.
         */
        fun assertWatchingPausedAt(
            positionMs: Long,
            stage: SubtitleStage,
            commandsBefore: Int,
        ) {
            node(LessonTestTags.EXERCISE).assertDoesNotExist()
            val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
            assertEquals(page, bounds(LessonTestTags.CLIP_FRAME))
            node(LessonTestTags.FOLLOW)
                .assertIsDisplayed()
                .assertIsFocused()
                .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
            assertNoBackButton()
            node(LessonTestTags.STAGE_LABEL).assert(hasText(text(stageHint(stage))))
            node(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_play_a11y)))
            assertFalse(state.inExercise)
            assertTrue(state.exerciseCollapsed)
            assertFalse(state.playing)
            assertEquals(stage, state.stage)
            assertEquals(positionMs, state.positionMs)
            assertEquals(positionMs, player.positionMs)
            val since = player.commands.drop(commandsBefore)
            assertTrue("só pausa, sem voltar ao início nem tocar: $since", since.all { it == "pause" })
        }
    }

    /**
     * Ponto no recuo da esquerda da legenda curta (sem letra), para comparar o pixel com e sem a
     * legenda. Mostra a legenda em [shortCaptionAt] só para medir e a tira de novo.
     */
    private fun captionBackgroundProbe(
        shortCaptionAt: Long,
        setPosition: (Long) -> Unit,
    ): Offset {
        setPosition(shortCaptionAt)
        composeRule.waitForIdle()
        val caption = bounds(LessonTestTags.CAPTION)
        setPosition(NO_CUE_MS)
        composeRule.waitForIdle()
        // No meio do recuo da esquerda do fundo, fora da primeira letra.
        val inset = with(composeRule.density) { MoonglishSpacing.sm.toPx() } / 2
        return Offset(caption.left - inset, caption.center.y)
    }

    /** O fundo da legenda: o texto com o recuo `space.sm` dos lados e `space.xs` em cima e embaixo. */
    private fun withBackgroundPadding(text: Rect): Rect =
        with(composeRule.density) {
            val horizontal = MoonglishSpacing.sm.toPx()
            val vertical = MoonglishSpacing.xs.toPx()
            Rect(text.left - horizontal, text.top - vertical, text.right + horizontal, text.bottom + vertical)
        }

    private fun pixelAt(
        x: Float,
        y: Float,
    ): Color = composeRule.onRoot().captureToImage().toPixelMap()[x.toInt(), y.toInt()]

    /** [got] é [overlay] (com a transparência dele) sobre [under]. */
    private fun assertBlended(
        under: Color,
        overlay: Color,
        got: Color,
    ) {
        val a = overlay.alpha
        val want =
            listOf(under.red to overlay.red, under.green to overlay.green, under.blue to overlay.blue).map { (u, o) ->
                o * a +
                    u * (1 - a)
            }
        val have = listOf(got.red, got.green, got.blue)
        assertTrue(
            "pixel $have, quer media-scrim sobre o vídeo $want",
            have.zip(want).all { (h, w) -> abs(h - w) * 255 <= COLOR_TOLERANCE },
        )
        assertTrue(
            "a legenda tem fundo",
            have.zip(listOf(under.red, under.green, under.blue)).any { (h, u) ->
                abs(h - u) * 255 >
                    COLOR_TOLERANCE
            },
        )
    }

    private fun assertUnmoved(
        info: Rect,
        source: Rect,
        panel: Rect,
    ) {
        assertEquals(info, bounds(TodayTestTags.LESSON_INFO))
        assertEquals(source, bounds(LessonTestTags.SOURCE))
        assertEquals(panel, bounds(LessonTestTags.EXERCISE))
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    /**
     * O botão "Voltar ao exercício" saiu (P40a): nenhum texto visível com esse rótulo (o nome do
     * círculo é só `contentDescription`) e nenhuma etiqueta do botão antigo.
     */
    private fun assertNoBackButton() {
        composeRule.onAllNodes(hasText(text(R.string.lesson_back_to_exercise)), useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodes(hasTestTag(OLD_BACK_BUTTON_TAG), useUnmergedTree = true).assertCountEquals(0)
    }

    /** As etiquetas da página na ordem de leitura do leitor de tela (`traversalIndex`, depois a posição). */
    private fun traversalOrder(): List<String> {
        val root = composeRule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val tags = mutableListOf<String>()

        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.TestTag)?.let { tags += it }
            node.children
                .sortedWith(
                    compareBy<SemanticsNode>(
                        { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f },
                        { it.boundsInRoot.top },
                        { it.boundsInRoot.left },
                    ),
                ).forEach(::visit)
        }
        visit(root)
        return tags
    }

    private fun has(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun bounds(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

    private fun text(id: Int): String = context.getString(id)

    private fun lesson(id: String) = TodayLesson(id = id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    private fun stageHint(stage: SubtitleStage): Int =
        when (stage) {
            SubtitleStage.NONE -> R.string.lesson_stage_hint_1
            SubtitleStage.ENGLISH -> R.string.lesson_stage_hint_2
            SubtitleStage.PORTUGUESE -> R.string.lesson_stage_hint_3
        }

    /** "Remover animações" do Android: escala de animação 0. */
    private fun setAnimationScale(scale: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private companion object {
        val DETAIL = lessonDetail()

        const val SHORT_CUE = "I'm gonna grab some coffee."
        const val LONG_CUE = "Want one? I can grab you a large one with milk and sugar on my way back from the coffee shop."
        const val NO_CUE_MS = 1_000L
        const val SHORT_CUE_MS = 1_200L
        const val LONG_CUE_MS = 4_000L
        const val PAUSE_POINT_MS = 2_300L
        const val POSITION_TICK_MS = 60L

        /** Parte de cima do exercício: 45% da página (fonte normal). */
        const val TOP_FRACTION = 0.45f

        const val HALF_SLIDE_MS = 175L
        const val HALF_FADE_MS = 100L

        /** Dica do toque longo: aparece depois da entrada e sai sozinha (as do Material 3). */
        const val TOOLTIP_FADE_IN_MILLIS = 300L
        const val TOOLTIP_GONE_MILLIS = 2_000L

        /** A etiqueta do botão "Voltar ao exercício", que saiu com o P40a. */
        const val OLD_BACK_BUTTON_TAG = "lesson_back_to_exercise"

        const val COLOR_TOLERANCE = 4
    }
}
