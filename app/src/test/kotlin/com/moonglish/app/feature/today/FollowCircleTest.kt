package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonExitReason
import com.moonglish.app.feature.lesson.LessonHold
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.LoopHandle
import com.moonglish.app.feature.lesson.SubtitleStage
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

/**
 * Círculo Seguir (P39 do ticket 04, estados.md 2.8 seção 10, "Círculo Seguir (P39)", com as escolhas
 * P39-q1 a q4 do dono: posição B, abaixo de Legenda, com a palavra; e, desde o estados.md 2.9, o P40:
 * com o exercício recolhido, o círculo fica sempre à vista no lugar de "Voltar ao exercício"). A
 * página de verdade ligada a um
 * [LessonStageController] de verdade, com o player falso e relógio virtual para a contagem, como no
 * [LessonLoopTest]; o relógio do Compose anda à parte, para pegar os anúncios e o anel sumindo.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class FollowCircleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    /** A página na tela; trocar de página recompõe tudo (e lê de novo "Remover animações"). */
    private val shown = mutableStateOf<Harness?>(null)
    private val fontScale = mutableStateOf<Float?>(null)
    private var contentSet = false

    @After
    fun tearDown() {
        scope.cancel()
        setAnimationScale(1f)
    }

    // --- C1 ------------------------------------------------------------------------------------

    @Test
    fun followRingRunsFiveSecondsAndTapFollowsNowWhileVideoTapStopsIt() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)

        // Etapa 1 tocando: o círculo parado, sem anel e sem estado de contagem.
        node(LessonTestTags.FOLLOW).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()

        // Fim da etapa 1: o anel corre 5 s, com "A seguir: legenda em inglês" no rótulo da etapa,
        // "Pausar" no botão e o anúncio da contagem (P39b, P39d).
        composeRule.mainClock.autoAdvance = false
        screen.endClipQuietly()
        frames()
        assertAnnounced(screen.countdownAnnouncement(R.string.lesson_next_stage_2, seconds = 5))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(CountdownTarget.ENGLISH_STAGE, screen.state.countdown?.target)
        assertEquals(5_000L, screen.state.countdown?.totalMillis)
        node(LessonTestTags.STAGE_LABEL).assert(hasText(text(R.string.lesson_next_stage_2)))
        node(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_pause_countdown_a11y)))
        node(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_follow_stage_2_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_follow_running_a11y)))
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_stage_2)))
        // O anel fica dentro do disco, com 2 dp de disco por fora: nunca encosta no vídeo (seção 16).
        val disc = bounds(LessonTestTags.FOLLOW)
        val ring = inner(LessonTestTags.FOLLOW_RING).fetchSemanticsNode().boundsInRoot
        val inset = with(composeRule.density) { (MoonglishSpacing.xs / 2).toPx() }
        assertEquals(disc.left + inset, ring.left, 1f)
        assertEquals(disc.top + inset, ring.top, 1f)
        assertEquals(disc.right - inset, ring.right, 1f)
        assertEquals(disc.bottom - inset, ring.bottom, 1f)
        // Abrir o menu de etapas: "Contagem pausada", e a contagem retoma de onde parou.
        screen.controller.setHold(LessonHold.MENU, true)
        screen.advance(3_000)
        node(LessonTestTags.FOLLOW).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_follow_paused_a11y)),
        )
        assertEquals(5_000L, screen.state.countdown?.remainingMillis)
        screen.controller.setHold(LessonHold.MENU, false)
        screen.advance(1_000)
        assertEquals(4_000L, screen.state.countdown?.remainingMillis)

        // Tocar no vídeo para a contagem e não toca o trecho: o anel some em 200 ms, o círculo volta a
        // parado levando ao exercício (P39-q3) e sai o anúncio "Contagem parada".
        val commandsBefore = screen.player.commands.size
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.VIDEO).performClick()
        frames()
        assertNull(screen.state.countdown)
        assertFalse(screen.state.playing)
        assertEquals(emptyList<String>(), screen.player.commands.drop(commandsBefore))
        assertAnnounced(text(R.string.lesson_follow_stopped_a11y))
        assertTrue("o anel ainda sumindo", has(LessonTestTags.FOLLOW_RING))
        composeRule.mainClock.advanceTimeBy(MoonglishMotion.SHORT_MILLIS.toLong() + FRAME_MS)
        inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        node(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
        node(LessonTestTags.STAGE_LABEL).assert(hasText(text(R.string.lesson_stage_hint_1)))
        node(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_play_a11y)))
        screen.advance(10_000)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertFalse(screen.state.inExercise)

        // Tocar no vídeo de novo toca o trecho do início, na mesma etapa; no fim, o anel corre outra
        // vez e, sem toque, a etapa 2 começa depois de 5 s.
        node(LessonTestTags.VIDEO).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.playing)
        assertEquals("seek:0", screen.player.commands.last { it.startsWith("seek") })
        screen.endClip()
        screen.advance(4_900)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        screen.advance(100)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        assertTrue(screen.state.playing)
        assertNull(screen.state.countdown)
        assertEquals("automatic", screen.events.last(LessonEvents.SUBTITLE_STAGE_CHANGED)[LessonEvents.PROP_TRIGGER])

        // Fim da etapa 2: tocar no círculo com o anel correndo abre o exercício na hora.
        screen.endClip()
        assertEquals(CountdownTarget.EXERCISE, screen.state.countdown?.target)
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertNull(screen.state.countdown)
        assertEquals(SubtitleStage.ENGLISH, screen.state.attempt.answeredAfterStage)

        // Exercício recolhido: o fim do trecho leva ao mesmo exercício depois de 5 s (P33d, P39b).
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        screen.endClip()
        assertEquals(CountdownTarget.EXERCISE, screen.state.countdown?.target)
        screen.advance(4_900)
        assertFalse(screen.state.inExercise)
        screen.advance(100)
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
    }

    // --- C2 ------------------------------------------------------------------------------------

    @Test
    fun followRingStaysStillWithLoopOrRangeDoublesWithScreenReaderAndShowsSecondsWithoutAnimations() {
        // Laço ligado (P39c): o fim do trecho volta ao início, o anel não corre e o círculo continua
        // levando ao exercício.
        val looped = Harness()
        looped.startPlaying()
        show(looped)
        assertEquals(true, looped.controller.toggleLoop())
        repeat(2) {
            looped.endClip()
            assertNull(looped.state.countdown)
            assertTrue(looped.state.playing)
            inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        }
        looped.advance(10_000)
        assertEquals(SubtitleStage.NONE, looped.state.stage)
        node(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
            .performClick()
        composeRule.waitForIdle()
        assertTrue(looped.state.inExercise)
        assertTrue("seguir não troca de etapa: o laço continua", looped.state.loopOn)

        // Pedaço escolhido (P39c): o mesmo, com o pedaço repetindo.
        val ranged = Harness()
        ranged.startPlaying()
        show(ranged)
        ranged.controller.startLoopDrag(LoopHandle.END)
        ranged.controller.dragLoopHandle(LoopHandle.END, 3_000)
        ranged.controller.releaseLoopHandle(LoopHandle.END)
        ranged.advance(0)
        repeat(2) {
            ranged.endClip()
            assertNull(ranged.state.countdown)
            assertTrue(ranged.state.playing)
            inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        }
        ranged.advance(10_000)
        assertEquals(SubtitleStage.NONE, ranged.state.stage)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(ranged.state.inExercise)

        // Leitor de tela (P39d): 10 s, contados depois do anúncio "A seguir: ... em 10 segundos".
        val reader = Harness()
        reader.startPlaying(screenReader = true)
        show(reader)
        composeRule.mainClock.autoAdvance = false
        reader.endClipQuietly()
        frames()
        assertAnnounced(reader.countdownAnnouncement(R.string.lesson_next_stage_2, seconds = 10))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(10_000L, reader.state.countdown?.totalMillis)
        assertFalse("espera o anúncio", reader.state.countdown?.running == true)
        reader.advance(2_500)
        assertEquals("nada contado durante o anúncio", 10_000L, reader.state.countdown?.remainingMillis)
        assertTrue(reader.state.countdown?.running == true)
        reader.advance(9_900)
        assertEquals(SubtitleStage.NONE, reader.state.stage)
        reader.advance(100)
        assertEquals(SubtitleStage.ENGLISH, reader.state.stage)
        // "Tempo para agir" maior que os 10 s (P39d): vale o maior.
        reader.controller.setActionTimeout(30_000)
        reader.endClip()
        assertEquals(30_000L, reader.state.countdown?.totalMillis)

        // "Remover animações" (P39d): os segundos no lugar da seta, sem anel; parar tira o número na hora.
        setAnimationScale(0f)
        val still = Harness()
        still.startPlaying()
        show(still)
        still.endClip()
        inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        composeRule
            .onNodeWithTag(LessonTestTags.FOLLOW_SECONDS, useUnmergedTree = true)
            .assertTextEquals(context.getString(R.string.lesson_follow_seconds, 5))
        still.advance(1_000)
        composeRule
            .onNodeWithTag(LessonTestTags.FOLLOW_SECONDS, useUnmergedTree = true)
            .assertTextEquals(context.getString(R.string.lesson_follow_seconds, 4))
        inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = false
        node(LessonTestTags.PLAY).performClick()
        frames()
        inner(LessonTestTags.FOLLOW_SECONDS).assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    // --- C3 ------------------------------------------------------------------------------------

    @Test
    fun followCircleSitsUnderSubtitlesWithTheWordAndReplacesSkipAndCountdownNotice() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)

        // Posição B (P39-q1): o quinto item da coluna, abaixo de Legenda, na mesma coluna; alvo de
        // 48 dp, botão com o nome do destino.
        val caption = bounds(LessonTestTags.CAPTION_TOGGLE)
        val follow = bounds(LessonTestTags.FOLLOW)
        assertTrue("abaixo de Legenda", follow.top > caption.bottom)
        assertEquals("na mesma coluna", caption.center.x, follow.center.x, 1f)
        node(LessonTestTags.FOLLOW)
            .assertIsDisplayed()
            .assert(hasClickAction())
            .assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
        // Com a palavra (P39-q2), embaixo do disco; o leitor de tela não a lê de novo (já está no nome).
        val word = bounds(LessonTestTags.FOLLOW_WORD)
        node(LessonTestTags.FOLLOW_WORD)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.lesson_follow_exercise)))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
        assertTrue("embaixo do disco", word.top >= follow.bottom - 1f)
        assertEquals(follow.center.x, word.center.x, 1f)

        // O botão "Pular para o exercício" e o aviso com "Seguir agora" saíram, e as chaves deles também.
        composeRule.onAllNodesWithText(PULAR).assertCountEquals(0)
        composeRule.onAllNodesWithText(SEGUIR_AGORA).assertCountEquals(0)
        listOf("lesson_skip", "lesson_next_go", "lesson_next_pause", "lesson_next_resume", "lesson_next_in").forEach {
            assertEquals("a chave $it saiu", 0, context.resources.getIdentifier(it, "string", context.packageName))
        }

        // Durante a contagem que leva à etapa 2, "Etapa 2", sem a coluna mudar de lugar; nenhum aviso
        // aparece por cima do vídeo.
        screen.endClip()
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_stage_2)))
        composeRule.onAllNodesWithText(SEGUIR_AGORA).assertCountEquals(0)
        assertEquals(follow, bounds(LessonTestTags.FOLLOW))

        // Etapa 2, parado: leva ao exercício.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))

        // Com o exercício aberto, o círculo não aparece.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        node(LessonTestTags.FOLLOW).assertDoesNotExist()

        // Recolhido (P40a, no lugar do P39-q4): sempre à vista, no mesmo lugar, com a palavra, antes,
        // durante e depois da contagem; o botão "Voltar ao exercício" saiu.
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        assertEquals(follow, bounds(LessonTestTags.FOLLOW))
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
        composeRule.onAllNodesWithText(VOLTAR).assertCountEquals(0)
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        assertEquals(follow, bounds(LessonTestTags.FOLLOW))
        screen.endClip()
        assertEquals(follow, bounds(LessonTestTags.FOLLOW))
        node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
        composeRule.onAllNodesWithText(VOLTAR).assertCountEquals(0)
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        assertEquals(follow, bounds(LessonTestTags.FOLLOW))
        composeRule.onAllNodesWithText(VOLTAR).assertCountEquals(0)

        // Fonte grande: o disco continua com 48 dp e a palavra some como os rótulos da coluna.
        fontScale.value = LARGE_FONT
        val large = Harness()
        large.startPlaying()
        show(large)
        node(LessonTestTags.FOLLOW)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
        node(LessonTestTags.FOLLOW_WORD).assertDoesNotExist()

        // Fonte grande e recolhido (P40c, P40-q1): o disco sozinho, com 48 dp e o nome "Voltar ao
        // exercício", e nenhum botão com texto no lugar.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.FOLLOW)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
        node(LessonTestTags.FOLLOW_WORD).assertDoesNotExist()
        composeRule.onAllNodesWithText(VOLTAR).assertCountEquals(0)
    }

    // --- P40b (subtarefa af) ---------------------------------------------------------------------

    @Test
    fun collapsedCountdownStopKeepsTheFollowCircle() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        val follow = bounds(LessonTestTags.FOLLOW)
        val eventsCollapsed = screen.events.names.size

        // Fim do trecho no recolhido: o anel corre 5 s, levando ao mesmo exercício (P40b).
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        screen.endClip()
        assertEquals(CountdownTarget.EXERCISE, screen.state.countdown?.target)
        assertEquals(5_000L, screen.state.countdown?.totalMillis)
        assertTrue("o anel corre", has(LessonTestTags.FOLLOW_RING))
        node(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_follow_running_a11y)))

        // Tocar no vídeo para a contagem: o anel some e o círculo fica à vista, parado, no mesmo lugar.
        node(LessonTestTags.VIDEO).performClick()
        composeRule.waitForIdle()
        screen.assertStillCollapsedCircle(follow)

        // Tocar no vídeo de novo toca o trecho do início; no fim, o anel corre e Pausar o para: o
        // círculo continua à vista, parado.
        node(LessonTestTags.VIDEO).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.playing)
        screen.endClip()
        assertTrue("o anel corre de novo", has(LessonTestTags.FOLLOW_RING))
        node(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_pause_countdown_a11y))).performClick()
        composeRule.waitForIdle()
        screen.assertStillCollapsedCircle(follow)

        // Parado, tocar no círculo abre o mesmo exercício, sem evento.
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertEquals(SubtitleStage.NONE, screen.state.attempt.answeredAfterStage)
        assertEquals("nenhum evento ao voltar", eventsCollapsed, screen.events.names.size)

        // Sem toque, o mesmo exercício abre de novo depois dos 5 s.
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        screen.endClip()
        screen.advance(4_900)
        assertFalse(screen.state.inExercise)
        node(LessonTestTags.FOLLOW).assertIsDisplayed()
        screen.advance(100)
        assertTrue(screen.state.inExercise)
        assertEquals(SubtitleStage.NONE, screen.state.stage)

        // Laço ligado no recolhido (P39c, P40b): o fim do trecho volta ao início, o anel não corre e o
        // círculo continua tocável, levando ao mesmo exercício.
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        assertEquals(true, screen.controller.toggleLoop())
        node(LessonTestTags.PLAY).performClick()
        composeRule.waitForIdle()
        repeat(2) {
            screen.endClip()
            assertNull(screen.state.countdown)
            assertTrue(screen.state.playing)
            inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        }
        screen.advance(10_000)
        assertFalse(screen.state.inExercise)
        screen.assertStillCollapsedCircle(follow)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        assertTrue("voltar não troca de etapa: o laço continua", screen.state.loopOn)

        // Pedaço escolhido no recolhido: o mesmo, com o pedaço repetindo.
        assertEquals(false, screen.controller.toggleLoop())
        node(LessonTestTags.COLLAPSE_EXERCISE).performClick()
        composeRule.waitForIdle()
        screen.controller.startLoopDrag(LoopHandle.END)
        screen.controller.dragLoopHandle(LoopHandle.END, 3_000)
        screen.controller.releaseLoopHandle(LoopHandle.END)
        screen.advance(0)
        assertTrue(screen.state.playing)
        repeat(2) {
            screen.endClip()
            assertNull(screen.state.countdown)
            assertTrue(screen.state.playing)
            inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
        }
        screen.advance(10_000)
        assertFalse(screen.state.inExercise)
        screen.assertStillCollapsedCircle(follow)
        node(LessonTestTags.FOLLOW).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun show(next: Harness) {
        shown.value?.controller?.exit(LessonExitReason.SWIPE)
        shown.value = next
        if (!contentSet) {
            contentSet = true
            composeRule.setContent {
                val screen = shown.value
                if (screen != null) {
                    key(screen) { Page(screen) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun Page(screen: Harness) {
        val session by screen.controller.state.collectAsStateWithLifecycle()
        val position by screen.controller.position.collectAsStateWithLifecycle()
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.value ?: density.fontScale)) {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = TodayLesson(id = DETAIL.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(DETAIL),
                    isActive = true,
                    session = session,
                    actions = screen.actions,
                    positionMs = { position },
                )
            }
        }
    }

    /** Alguns quadros do Compose, com o relógio parado: o anúncio já saiu e ainda não sumiu. */
    private fun frames() {
        repeat(ANNOUNCEMENT_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
    }

    private fun assertAnnounced(message: String) {
        node(LessonTestTags.FOLLOW_STATUS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasContentDescription(message))
    }

    private fun setAnimationScale(scale: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    /** Partes de dentro do círculo (anel e número), que o botão junta numa coisa só para o leitor de tela. */
    private fun inner(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun has(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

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

        val state: LessonStageState get() = controller.state.value

        val actions =
            object : LessonActions {
                override fun onTogglePlay() = controller.togglePlay()

                override fun onRepeat() = controller.repeat()

                override fun onToggleLoop(): Boolean? = controller.toggleLoop()

                override fun onSelectStage(stage: SubtitleStage) = controller.selectStage(stage)

                override fun onFollow() = controller.follow()

                override fun onCollapseExercise() = controller.collapseExercise()

                override fun onStageMenuVisibilityChanged(open: Boolean) = controller.setHold(LessonHold.MENU, open)
            }

        /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca sozinha depois do encaixe. */
        fun startPlaying(screenReader: Boolean = false) {
            controller.start(LessonArrival.OPEN, screenReaderOn = screenReader)
            controller.setAutoPlayAllowed(true)
            scope.testScheduler.runCurrent()
            player.emit(ClipPlayerEvent.Ready(DETAIL.clip.id))
            scope.testScheduler.advanceTimeBy(if (screenReader) SCREEN_READER_SETTLE_MS else SETTLE_MS)
            scope.testScheduler.runCurrent()
            assertTrue(state.playing)
        }

        fun advance(millis: Long) {
            scope.testScheduler.advanceTimeBy(millis)
            scope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }

        fun endClip() {
            endClipQuietly()
            composeRule.waitForIdle()
        }

        /** O trecho tocando chega ao fim, sem esperar a página (o relógio do Compose pode estar parado). */
        fun endClipQuietly() {
            assertTrue("o fim só conta com o trecho tocando", state.playing)
            player.emit(ClipPlayerEvent.Ended(DETAIL.clip.id))
            scope.testScheduler.runCurrent()
        }

        /**
         * Recolhido, fora da contagem (P40a, P40b): o círculo à vista em [at], parado, sem anel e sem
         * estado de contagem, com "Exercício" e o nome "Voltar ao exercício"; nada abriu sozinho.
         */
        fun assertStillCollapsedCircle(at: Rect) {
            assertNull(state.countdown)
            assertFalse(state.inExercise)
            assertTrue(state.exerciseCollapsed)
            inner(LessonTestTags.FOLLOW_RING).assertDoesNotExist()
            node(LessonTestTags.FOLLOW)
                .assertIsDisplayed()
                .assert(hasClickAction())
                .assert(hasContentDescription(text(R.string.lesson_back_to_exercise)))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
            assertEquals(at, bounds(LessonTestTags.FOLLOW))
            node(LessonTestTags.FOLLOW_WORD).assert(hasText(text(R.string.lesson_follow_exercise)))
            composeRule.onAllNodesWithText(VOLTAR).assertCountEquals(0)
        }

        fun countdownAnnouncement(
            next: Int,
            seconds: Int,
        ): String = context.resources.getQuantityString(R.plurals.lesson_follow_countdown_a11y, seconds, text(next), seconds)
    }

    private companion object {
        val DETAIL = lessonDetail()
        const val SETTLE_MS = 301L
        const val SCREEN_READER_SETTLE_MS = 1_801L
        const val FRAME_MS = 16L
        const val ANNOUNCEMENT_FRAMES = 3
        const val LARGE_FONT = 2f

        /** Os textos que saíram com o P39, para conferir que não estão mais na tela. */
        const val PULAR = "Pular para o exercício"
        const val SEGUIR_AGORA = "Seguir agora"

        /** O texto do botão que saiu com o P40a; o nome fica só no leitor de tela. */
        const val VOLTAR = "Voltar ao exercício"
    }
}
