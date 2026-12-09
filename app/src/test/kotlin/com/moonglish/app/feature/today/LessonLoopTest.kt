package com.moonglish.app.feature.today

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonExitReason
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.LoopHandle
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Laço no Repetir (P38 do ticket 04, estados.md 2.7 seção 10, "Laço (P38)", com as decisões P38-q1 a
 * q3 do dono). A página de verdade ligada a um [LessonStageController] de verdade, com o player falso
 * e relógio virtual, como no [ExerciseCollapseTest]. A janela do toque duplo é a do sistema
 * (`ViewConfiguration.getDoubleTapTimeout()`), medida no relógio do Robolectric.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class LessonLoopTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()
    private val doubleTapWindow = ViewConfiguration.getDoubleTapTimeout().toLong()

    @After
    fun tearDown() {
        scope.cancel()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun loopTogglesOnDoubleTapHoldsTheStageAndEndsOnStageChangeAnswerExitOrChosenRange() {
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()

        // Toque simples: volta ao início na hora e soma uma repetição; o laço não liga.
        screen.playerAt(3_000)
        var before = screen.player.commands.size
        tapRepeat()
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertEquals(1, screen.state.attempt.replayCount)
        assertFalse(screen.state.loopOn)

        // Toques mais espaçados que a janela do sistema são simples, cada um volta ao início.
        waitPastDoubleTapWindow()
        before = screen.player.commands.size
        tapRepeat()
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertEquals(2, screen.state.attempt.replayCount)
        assertFalse(screen.state.loopOn)
        waitPastDoubleTapWindow()

        // Fim da etapa 1: o anel do círculo Seguir corre. O primeiro toque do toque duplo já para a contagem e
        // volta ao início; o segundo só liga o laço, sem voltar ao início de novo nem somar repetição.
        screen.endClip()
        assertEquals(CountdownTarget.ENGLISH_STAGE, screen.state.countdown?.target)
        before = screen.player.commands.size
        tapRepeat()
        tapRepeat()
        assertNull(screen.state.countdown)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertTrue(screen.state.loopOn)
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertEquals(3, screen.state.attempt.replayCount)
        val toggles = mutableListOf(loopEvent(on = true, stage = 1))
        assertEquals(toggles, screen.loopEvents())

        // Laço ligado: o fim do trecho volta na hora ao início, sem aviso nem exercício; a etapa fica
        // e as voltas não somam em repetições.
        repeat(3) {
            screen.playerAt(5_900)
            before = screen.player.commands.size
            screen.endClip()
            assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
            assertNull(screen.state.countdown)
            assertNull(screen.state.countdownAfterClipEnds())
            assertTrue(screen.state.playing)
            assertFalse(screen.state.inExercise)
            assertEquals(SubtitleStage.NONE, screen.state.stage)
        }
        screen.advance(10_000)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertFalse(screen.state.inExercise)
        assertEquals(3, screen.state.attempt.replayCount)

        // Toque simples com o laço ligado: volta ao início e o laço continua.
        waitPastDoubleTapWindow()
        tapRepeat()
        assertTrue(screen.state.loopOn)
        assertEquals(4, screen.state.attempt.replayCount)

        // Outro toque duplo, com o segundo toque já no meio da janela: desliga.
        waitPastDoubleTapWindow()
        tapRepeat()
        ShadowSystemClock.advanceBy(Duration.ofMillis(doubleTapWindow / 2))
        tapRepeat()
        assertFalse(screen.state.loopOn)
        assertEquals(5, screen.state.attempt.replayCount)
        toggles += loopEvent(on = false, stage = 1)
        assertEquals(toggles, screen.loopEvents())
        // Depois de um toque duplo a contagem recomeça: o terceiro toque é simples.
        before = screen.player.commands.size
        tapRepeat()
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertFalse(screen.state.loopOn)
        waitPastDoubleTapWindow()

        // Desligado, o ritmo normal volta: o fim do trecho leva à etapa 2 (o círculo Seguir, com o anel
        // correndo, segue na hora).
        screen.endClip()
        assertEquals(CountdownTarget.ENGLISH_STAGE, screen.state.countdown?.target)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)

        // Trocar de etapa desliga o laço, sem evento.
        doubleTapRepeat()
        assertTrue(screen.state.loopOn)
        toggles += loopEvent(on = true, stage = 2)
        node(LessonTestTags.stageSegment(SubtitleStage.NONE)).performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertFalse(screen.state.loopOn)
        assertEquals(toggles, screen.loopEvents())

        // O círculo Seguir parado leva ao exercício sem trocar de etapa: o laço continua. Recolhido, o
        // fim do trecho volta ao início, o exercício não abre sozinho e o círculo continua à vista,
        // parado, levando de volta ao exercício (P40a).
        doubleTapRepeat()
        toggles += loopEvent(on = true, stage = 1)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertTrue(screen.state.loopOn)
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.PLAY).performClick()
        screen.playerAt(5_900)
        before = screen.player.commands.size
        screen.endClip()
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertNull(screen.state.countdown)
        screen.advance(5_000)
        assertFalse(screen.state.inExercise)
        assertTrue(screen.state.loopOn)
        node(LessonTestTags.FOLLOW)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        composeRule.onNodeWithTag(LessonTestTags.FOLLOW_RING, useUnmergedTree = true).assertDoesNotExist()

        // Responder desliga o laço, sem evento.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        screen.controller.answerExercise()
        composeRule.waitForIdle()
        assertFalse(screen.state.loopOn)
        assertEquals(toggles, screen.loopEvents())

        // Escolher um pedaço com o laço ligado (passo do leitor de tela na bolinha de fim): o pedaço
        // vale e o laço desliga, sem evento (P38-q1).
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        doubleTapRepeat()
        toggles += loopEvent(on = true, stage = 1)
        node(LessonTestTags.LOOP_END).performSemanticsAction(SemanticsActions.SetProgress) { it(5.5f) }
        composeRule.waitForIdle()
        assertNotNull(screen.state.loopRange)
        assertFalse(screen.state.loopOn)
        assertEquals(toggles, screen.loopEvents())

        // Com um pedaço escolhido, o toque duplo não liga o laço: o primeiro toque volta ao início do
        // pedaço e o segundo é ignorado.
        waitPastDoubleTapWindow()
        before = screen.player.commands.size
        val replays = screen.state.attempt.replayCount
        tapRepeat()
        tapRepeat()
        assertFalse(screen.state.loopOn)
        assertEquals(listOf("seek:0", "play"), screen.commandsSince(before))
        assertEquals(replays + 1, screen.state.attempt.replayCount)
        assertNull(screen.controller.toggleLoop())
        assertEquals(toggles, screen.loopEvents())

        // Soltar uma bolinha fora das pontas também desliga; soltar de volta na ponta, não.
        node(LessonTestTags.stageSegment(SubtitleStage.PORTUGUESE)).performClick()
        composeRule.waitForIdle()
        assertNull(screen.state.loopRange)
        doubleTapRepeat()
        toggles += loopEvent(on = true, stage = 3)
        screen.controller.startLoopDrag(LoopHandle.START)
        screen.controller.dragLoopHandle(LoopHandle.START, 100)
        screen.controller.releaseLoopHandle(LoopHandle.START)
        composeRule.waitForIdle()
        assertNull("encaixou na ponta: sem pedaço", screen.state.loopRange)
        assertTrue(screen.state.loopOn)
        screen.controller.startLoopDrag(LoopHandle.START)
        screen.controller.dragLoopHandle(LoopHandle.START, 2_000)
        screen.controller.releaseLoopHandle(LoopHandle.START)
        composeRule.waitForIdle()
        assertEquals(2_000L, screen.state.loopRange?.startMs)
        assertFalse(screen.state.loopOn)
        assertEquals(toggles, screen.loopEvents())

        // Sair da lição desliga o laço, sem evento de laço.
        node(LessonTestTags.stageSegment(SubtitleStage.ENGLISH)).performClick()
        composeRule.waitForIdle()
        doubleTapRepeat()
        toggles += loopEvent(on = true, stage = 2)
        assertTrue(screen.state.loopOn)
        screen.controller.exit(LessonExitReason.TAB)
        assertFalse(screen.state.loopOn)
        assertEquals(toggles, screen.loopEvents())
        assertEquals(LessonEvents.LESSON_EXITED, screen.events.names.last())

        // Sem PII: só o id da lição, o estado e a etapa.
        screen.loopEvents().forEach { properties ->
            assertEquals(setOf(LessonEvents.PROP_LESSON_ID, LessonEvents.PROP_LOOP_STATE, LessonEvents.PROP_STAGE), properties.keys)
        }
    }

    // --- 04ag: janela do toque duplo como a do Android ----------------------------------------

    @Test
    fun heldSecondTapTurnsTheLoopOnWhenItGoesDownWithinTheSystemWindow() {
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()
        val repeat = node(LessonTestTags.REPEAT)
        assertTrue("o intervalo medido cabe na janela do sistema", MAESTRO_GAP_MS <= doubleTapWindow)
        // Os tempos do toque são só os do evento: o relógio do Compose não anda sozinho entre eles.
        composeRule.mainClock.autoAdvance = false

        // O toque duplo do Maestro no Genymotion: primeiro toque de 272 ms, 241 ms até o segundo dedo
        // encostar e o segundo toque segurado cerca de 1 s. A janela conta do primeiro dedo soltar ao
        // segundo encostar (GestureDetector), então o laço liga já ao encostar.
        screen.playerAt(3_000)
        var before = screen.player.commands.size
        repeat.performTouchInput {
            down(center)
            advanceEventTime(MAESTRO_FIRST_TAP_MS)
            up()
        }
        repeat.performTouchInput {
            advanceEventTime(MAESTRO_GAP_MS)
            down(center)
        }
        assertTrue("liga quando o segundo dedo encosta", screen.state.loopOn)
        repeat.performTouchInput {
            advanceEventTime(HELD_SECOND_TAP_MS)
            up()
        }
        assertTrue(screen.state.loopOn)
        assertEquals("o segundo toque não volta ao início de novo", listOf("seek:0", "play"), screen.commandsSince(before))
        assertEquals(1, screen.state.attempt.replayCount)
        assertEquals(listOf(loopEvent(on = true, stage = 1)), screen.loopEvents())
        // A dica do toque longo sai sozinha.
        composeRule.mainClock.advanceTimeBy(TOOLTIP_GONE_MILLIS)

        // O segundo dedo encostando depois da janela: toque simples, volta ao início e o laço continua.
        before = screen.player.commands.size
        repeat.performTouchInput {
            down(center)
            advanceEventTime(MAESTRO_FIRST_TAP_MS)
            up()
            advanceEventTime(doubleTapWindow + 1)
            down(center)
            advanceEventTime(MAESTRO_FIRST_TAP_MS)
            up()
        }
        assertEquals(listOf("seek:0", "play", "seek:0", "play"), screen.commandsSince(before))
        assertEquals(3, screen.state.attempt.replayCount)
        assertTrue(screen.state.loopOn)
        assertEquals(listOf(loopEvent(on = true, stage = 1)), screen.loopEvents())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    // --- C3 ------------------------------------------------------------------------------------

    @Test
    fun repeatExposesTheLoopActionAndShowsTheOnStateLikeSlowAndSubtitles() {
        val screen = Harness()
        screen.startPlaying()
        screen.setContent()
        val repeat = node(LessonTestTags.REPEAT)

        // Desligado: botão "Repetir trecho do início", sem estado, com a ação "Ligar laço".
        repeat
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasContentDescription(text(R.string.lesson_repeat_a11y)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        assertEquals(listOf(text(R.string.lesson_loop_turn_on_a11y)), customActionLabels(repeat))
        val offPixels = capture()
        val offIcon = iconMask(offPixels, bounds(LessonTestTags.REPEAT), screen.onMedia)

        // A ação do leitor de tela liga o laço, sem voltar ao início, com vibração e anúncio educado.
        composeRule.mainClock.autoAdvance = false
        val commandsBefore = screen.player.commands.size
        runCustomAction(repeat, text(R.string.lesson_loop_turn_on_a11y))
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(screen.state.loopOn)
        assertEquals(emptyList<String>(), screen.commandsSince(commandsBefore))
        assertEquals(listOf(loopEvent(on = true, stage = 1)), screen.loopEvents())
        assertEquals(
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ) {
                HapticFeedbackConstants.TOGGLE_ON
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            },
            shadowOf(screen.view).lastHapticFeedbackPerformed(),
        )
        assertAnnounced(text(R.string.lesson_loop_on_status))
        composeRule.mainClock.advanceTimeBy(ANNOUNCEMENT_GONE_MS)
        assertAnnouncementCleared()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Ligado: estado "Laço ligado" e a ação vira "Desligar laço". Os textos vêm do strings.xml.
        repeat
            .assert(hasContentDescription(text(R.string.lesson_repeat_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_loop_on_status)))
        assertEquals(listOf(text(R.string.lesson_loop_turn_off_a11y)), customActionLabels(repeat))

        // Botão inteiro em primary com o ícone repeat em on-primary, como 0,75x ligado (P38-q2).
        node(LessonTestTags.SLOW).performClick()
        composeRule.waitForIdle()
        val onPixels = capture()
        val repeatBounds = bounds(LessonTestTags.REPEAT)
        val slowBounds = bounds(LessonTestTags.SLOW)
        val primary = MoonglishDarkColorScheme.primary
        assertTrue("Repetir em primary", containerAt(onPixels, repeatBounds).isClose(primary))
        assertTrue("0,75x em primary", containerAt(onPixels, slowBounds).isClose(primary))
        val onIcon = iconMask(onPixels, repeatBounds, MoonglishDarkColorScheme.onPrimary)
        assertTrue("ícone em on-primary", onIcon.size > MIN_ICON_PIXELS)
        // O desenho muda (replay para repeat), não só a cor (WCAG 1.4.1).
        val changed = (onIcon - offIcon).size + (offIcon - onIcon).size
        assertTrue("desenho do ícone mudou ($changed px)", changed > MIN_ICON_PIXELS)
        assertFalse("desligado não fica em primary", containerAt(offPixels, repeatBounds).isClose(primary))

        // Tocar e segurar mostra a dica do toque duplo, sem voltar ao início; a dica não entra no
        // que o leitor de tela lê de Repetir.
        assertTooltipOnLongPress(screen, text(R.string.lesson_repeat_hint_loop_on))
        assertNoHintInSemantics(repeat)

        // A ação desliga: anúncio "Laço desligado" e vibração de desligar.
        composeRule.mainClock.autoAdvance = false
        runCustomAction(repeat, text(R.string.lesson_loop_turn_off_a11y))
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse(screen.state.loopOn)
        assertAnnounced(text(R.string.lesson_loop_off_status))
        assertEquals(
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ) {
                HapticFeedbackConstants.TOGGLE_OFF
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            },
            shadowOf(screen.view).lastHapticFeedbackPerformed(),
        )
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        repeat.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        assertTooltipOnLongPress(screen, text(R.string.lesson_repeat_hint))

        // Escolher um pedaço com o laço ligado: anúncio "Laço desligado", sem vibração de laço.
        doubleTapRepeat()
        assertTrue(screen.state.loopOn)
        composeRule.mainClock.autoAdvance = false
        val hapticBefore = shadowOf(screen.view).lastHapticFeedbackPerformed()
        screen.controller.stepLoopHandle(LoopHandle.END, forward = false)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse(screen.state.loopOn)
        assertAnnounced(text(R.string.lesson_loop_off_status))
        assertEquals(hapticBefore, shadowOf(screen.view).lastHapticFeedbackPerformed())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Com um pedaço escolhido: "Repetir pedaço do início", sem a ação do laço e sem a dica.
        repeat
            .assert(hasContentDescription(text(R.string.lesson_loop_repeat_a11y)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
        composeRule.mainClock.autoAdvance = false
        repeat.performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(TOOLTIP_FADE_IN_MILLIS)
        composeRule.onNodeWithText(text(R.string.lesson_repeat_hint)).assertDoesNotExist()
        composeRule.onNodeWithTag(LessonTestTags.REPEAT_HINT).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    @Test
    fun largeFontShowsTheLabelAndTheHintInTheSameTooltipAndReducedMotionSwapsTheIconAtOnce() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val screen = Harness()
        screen.startPlaying()
        screen.setContent(fontScale = 2f)

        assertTooltipOnLongPress(screen, text(R.string.lesson_repeat_hint), label = text(R.string.lesson_repeat))

        // "Remover animações": a troca do ícone e da cor é na hora.
        composeRule.mainClock.autoAdvance = false
        runCustomAction(node(LessonTestTags.REPEAT), text(R.string.lesson_loop_turn_on_a11y))
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(containerAt(capture(), bounds(LessonTestTags.REPEAT)).isClose(MoonglishDarkColorScheme.primary))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTooltipOnLongPress(screen, text(R.string.lesson_repeat_hint_loop_on), label = text(R.string.lesson_repeat))
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun tapRepeat() {
        node(LessonTestTags.REPEAT).performClick()
        composeRule.waitForIdle()
    }

    private fun doubleTapRepeat() {
        waitPastDoubleTapWindow()
        tapRepeat()
        tapRepeat()
        waitPastDoubleTapWindow()
    }

    /**
     * Passa a janela do toque duplo. O toque conta pelo tempo do evento, que segue o relógio do
     * Compose; o teclado e o acesso por botão, pelo relógio do sistema.
     */
    private fun waitPastDoubleTapWindow() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(doubleTapWindow + 1))
        composeRule.mainClock.advanceTimeBy(doubleTapWindow + 1)
    }

    private fun loopEvent(
        on: Boolean,
        stage: Int,
    ): Map<String, Any> =
        mapOf(
            LessonEvents.PROP_LESSON_ID to DETAIL.id,
            LessonEvents.PROP_LOOP_STATE to if (on) LessonEvents.LOOP_ON else LessonEvents.LOOP_OFF,
            LessonEvents.PROP_STAGE to stage,
        )

    private fun customActionLabels(node: SemanticsNodeInteraction): List<String> =
        node
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            .orEmpty()
            .map { it.label }

    private fun runCustomAction(
        node: SemanticsNodeInteraction,
        label: String,
    ) {
        val action =
            node
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .single { it.label == label }
        composeRule.runOnUiThread { assertTrue(action.action()) }
    }

    /** O anúncio educado (live region) com [message], fora do botão. */
    private fun assertAnnounced(message: String) {
        node(LessonTestTags.LOOP_STATUS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasContentDescription(message))
        val status = bounds(LessonTestTags.LOOP_STATUS)
        val button = bounds(LessonTestTags.REPEAT)
        assertTrue("o anúncio fica fora da área do botão", status.top >= button.bottom - 0.5f)
        // Não alarga a coluna de controles: fica na largura do botão.
        assertTrue("anúncio $status na largura do botão $button", status.left >= button.left - 0.5f && status.right <= button.right + 0.5f)
        assertEquals(bounds(LessonTestTags.SLOW).width, bounds(LessonTestTags.REPEAT).width, 0.5f)
    }

    private fun assertAnnouncementCleared() {
        node(LessonTestTags.LOOP_STATUS).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    private fun assertNoHintInSemantics(node: SemanticsNodeInteraction) {
        val config = node.fetchSemanticsNode().config
        val read =
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(config.getOrNull(SemanticsProperties.StateDescription))
        listOf(R.string.lesson_repeat_hint, R.string.lesson_repeat_hint_loop_on).forEach { id ->
            assertFalse("a dica não é lida pelo leitor de tela", read.any { it.contains(text(id)) })
        }
    }

    /** Tocar e segurar em Repetir mostra a dica com [hint] (e [label], com fonte grande) e não repete. */
    private fun assertTooltipOnLongPress(
        screen: Harness,
        hint: String,
        label: String? = null,
    ) {
        val commandsBefore = screen.player.commands.size
        val replays = screen.state.attempt.replayCount
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.REPEAT).performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(TOOLTIP_FADE_IN_MILLIS)
        val tooltip = composeRule.onNodeWithTag(LessonTestTags.REPEAT_HINT, useUnmergedTree = true)
        tooltip.assertIsDisplayed()
        composeRule.onNode(hasText(hint), useUnmergedTree = true).assertIsDisplayed()
        if (label != null) composeRule.onNode(hasText(label), useUnmergedTree = true).assertIsDisplayed()
        assertEquals("soltar depois da dica não aciona Repetir", emptyList<String>(), screen.commandsSince(commandsBefore))
        assertEquals(replays, screen.state.attempt.replayCount)
        // A dica sai sozinha, como as outras dicas da coluna.
        composeRule.mainClock.advanceTimeBy(TOOLTIP_GONE_MILLIS)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LessonTestTags.REPEAT_HINT, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun capture(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    /** Um ponto dentro do círculo do botão, fora do ícone de 24 dp. */
    private fun containerAt(
        pixels: PixelMap,
        button: Rect,
    ): Color {
        val offset = with(composeRule.density) { CONTAINER_PROBE.toPx() }
        return pixels[button.center.x.roundToInt(), (button.center.y + offset).roundToInt()]
    }

    /** Pixels do ícone (24 dp no centro do botão) na cor [ink]. */
    private fun iconMask(
        pixels: PixelMap,
        button: Rect,
        ink: Color,
    ): Set<Pair<Int, Int>> {
        val half = with(composeRule.density) { ICON_HALF.toPx() }
        val cx = button.center.x
        val cy = button.center.y
        return ((cy - half).roundToInt() until (cy + half).roundToInt())
            .flatMap { y ->
                ((cx - half).roundToInt() until (cx + half).roundToInt()).mapNotNull { x ->
                    if (pixels[x, y].isClose(ink, INK_TOLERANCE)) (x - cx.roundToInt()) to (y - cy.roundToInt()) else null
                }
            }.toSet()
    }

    private fun Color.isClose(
        other: Color,
        tolerance: Float = COLOR_TOLERANCE,
    ): Boolean =
        abs(red - other.red) <= tolerance &&
            abs(green - other.green) <= tolerance &&
            abs(blue - other.blue) <= tolerance

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun bounds(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

    private fun text(id: Int): String = context.getString(id)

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
        lateinit var view: View
        var onMedia: Color = Color.Unspecified

        val state: LessonStageState get() = controller.state.value

        private val actions =
            object : LessonActions {
                override fun onTogglePlay() = controller.togglePlay()

                override fun onRepeat() = controller.repeat()

                override fun onToggleLoop(): Boolean? = controller.toggleLoop()

                override fun onToggleSlow() = controller.toggleSlow()

                override fun onSelectStage(stage: SubtitleStage) = controller.selectStage(stage)

                override fun onFollow() = controller.follow()

                override fun onCollapseExercise() = controller.collapseExercise()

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

        /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca sozinha em 300 ms. */
        fun startPlaying() {
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)
            scope.testScheduler.runCurrent()
            player.emit(ClipPlayerEvent.Ready(DETAIL.clip.id))
            advance(301)
            assertTrue(state.playing)
        }

        fun setContent(fontScale: Float? = null) {
            composeRule.setContent {
                val session by controller.state.collectAsStateWithLifecycle()
                val position by controller.position.collectAsStateWithLifecycle()
                view = LocalView.current
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                    MoonglishTheme(darkTheme = true) {
                        onMedia = MoonglishTheme.extendedColors.onMedia
                        LessonPage(
                            lesson = TodayLesson(id = DETAIL.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
                            onNext = {},
                            onPrevious = null,
                            detail = LessonDetailState.Loaded(DETAIL),
                            isActive = true,
                            session = session,
                            actions = actions,
                            positionMs = { position },
                        )
                    }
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

        fun commandsSince(index: Int): List<String> = player.commands.drop(index)

        fun loopEvents(): List<Map<String, Any>> = events.events.filter { it.first == LessonEvents.LESSON_LOOP_TOGGLED }.map { it.second }
    }

    private companion object {
        val DETAIL = lessonDetail()
        const val POSITION_TICK_MS = 60L
        const val TOOLTIP_FADE_IN_MILLIS = 300L

        /** O toque duplo do Maestro medido no Genymotion (subtarefa ad). */
        const val MAESTRO_FIRST_TAP_MS = 272L
        const val MAESTRO_GAP_MS = 241L
        const val HELD_SECOND_TAP_MS = 1_000L

        /** A dica simples do M3 fica 1,5 s e some em seguida. */
        const val TOOLTIP_GONE_MILLIS = 2_000L
        val ANNOUNCEMENT_GONE_MS = 3_000L + MoonglishMotion.SHORT_MILLIS
        val CONTAINER_PROBE = 18.dp
        val ICON_HALF = 12.dp
        const val COLOR_TOLERANCE = 0.03f
        const val INK_TOLERANCE = 0.1f
        const val MIN_ICON_PIXELS = 20
    }
}
