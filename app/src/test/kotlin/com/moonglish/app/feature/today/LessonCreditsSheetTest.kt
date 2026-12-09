package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.attempts.AttemptRecorder
import com.moonglish.app.data.attempts.PendingAttempt
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonHold
import com.moonglish.app.feature.lesson.LessonStageController
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.CHOICE_EXERCISE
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Créditos do trecho" (P41c, estados.md 2.11 seção 10): item de "Mais opções" entre "Reportar
 * problema" e "Próxima lição", só quando a lição tem crédito de licença (P41-q4); sheet com obra,
 * origem e o crédito inteiro. Abrir o menu pausa o trecho e a contagem; fechar volta ao mesmo ponto,
 * sem Tentativa nem evento, com o foco de volta em "Mais opções". A página de verdade ligada a um
 * [LessonStageController] de verdade, com o player falso e relógio virtual, como no [FollowCircleTest].
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonCreditsSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()
    private var pageDetail by mutableStateOf(DETAIL)
    private var nexts = 0
    private var previouses = 0

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun theMenuHasCreditsBeforeNextLessonOnlyWhenTheLessonHasALicenseCredit() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)

        node(LessonTestTags.MORE_OPTIONS)
            .assert(hasContentDescription(text(R.string.lesson_more_a11y)))
            .assert(hasClickAction())
            .performClick()
        val credits = node(LessonTestTags.MENU_CREDITS).assertIsDisplayed().assert(hasText(text(R.string.lesson_menu_credits)))
        val next = node(LessonTestTags.MENU_NEXT).assertIsDisplayed().assert(hasText(text(R.string.lesson_menu_next)))
        val previous = node(LessonTestTags.MENU_PREVIOUS).assertIsDisplayed().assert(hasText(text(R.string.lesson_menu_previous)))
        // Ordem: "Créditos do trecho", "Próxima lição", "Lição anterior" ("Reportar problema" vem antes
        // de todos, com a S-12, no ticket 07). Itens de menu com 48 dp.
        val creditsTop = credits.fetchSemanticsNode().boundsInRoot
        assertTrue(creditsTop.bottom <= next.fetchSemanticsNode().boundsInRoot.top + 1f)
        assertTrue(next.fetchSemanticsNode().boundsInRoot.bottom <= previous.fetchSemanticsNode().boundsInRoot.top + 1f)
        assertTrue(creditsTop.height >= px(MoonglishSize.touchMin.value) - 1f)
        // "Próxima lição" troca de lição sem o gesto (seção 4.4) e fecha o menu.
        next.performClick()
        composeRule.waitForIdle()
        assertEquals(1, nexts)
        node(LessonTestTags.MENU_CREDITS).assertDoesNotExist()

        // Obra sem crédito de licença (gravação própria): o item não aparece (P41-q4).
        pageDetail = DETAIL.withoutAttribution()
        composeRule.waitForIdle()
        node(LessonTestTags.MORE_OPTIONS).performClick()
        node(LessonTestTags.MENU_NEXT).assertIsDisplayed()
        node(LessonTestTags.MENU_CREDITS).assertDoesNotExist()
        node(LessonTestTags.MENU_PREVIOUS).performClick()
        composeRule.waitForIdle()
        assertEquals(1, previouses)
    }

    @Test
    fun openingPausesTheClipAndClosingKeepsTheSamePointWithoutAttemptOrEvent() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)
        screen.player.positionMs = POSITION_MS
        val eventsBefore = screen.events.names.toList()

        // Abrir o menu já pausa o trecho.
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        assertFalse(screen.state.playing)
        assertEquals(POSITION_MS, screen.state.positionMs)

        // O sheet: título como cabeçalho e nome do sheet, foco nele; obra, origem e o crédito inteiro,
        // cada campo num elemento só; "Fechar".
        node(LessonTestTags.MENU_CREDITS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.CREDITS_SHEET).assertIsDisplayed()
        node(LessonTestTags.MENU_CREDITS).assertDoesNotExist()
        val title = text(R.string.lesson_credits_title)
        node(LessonTestTags.CREDITS_TITLE)
            .assert(hasText(title))
            .assert(isHeading())
            .assertIsFocused()
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
        val credit = DETAIL.clip.credit
        node(LessonTestTags.CREDITS_WORK).assert(hasContentDescription(field(R.string.lesson_credits_work, credit.workTitle)))
        node(LessonTestTags.CREDITS_ORIGIN).assert(hasContentDescription(field(R.string.lesson_credits_origin, credit.origin)))
        node(LessonTestTags.CREDITS_LICENSE)
            .assert(hasContentDescription(field(R.string.lesson_credits_license, checkNotNull(credit.attribution))))
        assertFalse(screen.state.playing)

        // "Fechar": a página volta no mesmo ponto, pausada, sem Tentativa nem evento, com o foco em
        // "Mais opções".
        node(LessonTestTags.CREDITS_CLOSE)
            .assert(hasText(text(R.string.lesson_credits_close)))
            .performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.CREDITS_SHEET).assertDoesNotExist()
        assertFalse(screen.state.playing)
        assertEquals(POSITION_MS, screen.state.positionMs)
        assertEquals(SubtitleStage.NONE, screen.state.stage)
        assertEquals(eventsBefore, screen.events.names)
        assertTrue(screen.attempts.isEmpty())
        node(LessonTestTags.MORE_OPTIONS).assertIsFocused()
    }

    @Test
    fun theFollowCountdownPausesWhileOpenAndResumesWhereItStopped() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)
        screen.endClip()
        assertEquals(CountdownTarget.ENGLISH_STAGE, screen.state.countdown?.target)
        screen.advance(1_000)

        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        val paused = checkNotNull(screen.state.countdown)
        assertTrue(paused.paused)
        node(LessonTestTags.MENU_CREDITS).performClick()
        composeRule.waitForIdle()
        // Sheet aberto: o anel fica parado onde estava.
        screen.advance(10_000)
        assertEquals(paused.remainingMillis, screen.state.countdown?.remainingMillis)
        assertTrue(checkNotNull(screen.state.countdown).paused)
        assertEquals(SubtitleStage.NONE, screen.state.stage)

        // Fechar pela alça (a ação de fechar do sheet, a mesma do arrasto para baixo) também vale; a
        // contagem retoma de onde parou e segue para a etapa 2.
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
        node(LessonTestTags.CREDITS_SHEET).assertDoesNotExist()
        assertFalse(checkNotNull(screen.state.countdown).paused)
        assertEquals(paused.remainingMillis, screen.state.countdown?.remainingMillis)
        screen.advance(paused.remainingMillis)
        assertEquals(SubtitleStage.ENGLISH, screen.state.stage)
        node(LessonTestTags.MORE_OPTIONS).assertIsFocused()
    }

    @Test
    fun inTheExerciseTheAnswerInProgressStaysAsItWas() {
        val screen = Harness()
        screen.startPlaying()
        show(screen)
        screen.controller.follow()
        composeRule.waitForIdle()
        assertTrue(screen.state.inExercise)
        val option = CHOICE_EXERCISE.options[1].id
        screen.controller.selectOption(option)
        composeRule.waitForIdle()
        val before = screen.state
        val eventsBefore = screen.events.names.toList()

        node(LessonTestTags.MORE_OPTIONS).performClick()
        node(LessonTestTags.MENU_CREDITS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.CREDITS_SHEET).assertIsDisplayed()
        node(LessonTestTags.CREDITS_CLOSE).performClick()
        composeRule.waitForIdle()

        assertTrue(screen.state.inExercise)
        assertEquals(option, screen.state.exercise?.selectedOptionId)
        assertEquals(before.exercise, screen.state.exercise)
        assertEquals(before.stage, screen.state.stage)
        assertEquals(eventsBefore, screen.events.names)
        assertTrue(screen.attempts.isEmpty())
        assertNotNull(screen.state.exercise)
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun show(screen: Harness) {
        composeRule.setContent {
            val session by screen.controller.state.collectAsStateWithLifecycle()
            val position by screen.controller.position.collectAsStateWithLifecycle()
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = TodayLesson(id = DETAIL.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
                    onNext = { nexts++ },
                    onPrevious = { previouses++ },
                    detail = LessonDetailState.Loaded(pageDetail),
                    isActive = true,
                    session = session,
                    actions = screen.actions,
                    positionMs = { position },
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun px(dp: Float): Float = dp * composeRule.density.density

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun field(
        labelRes: Int,
        value: String,
    ): String = text(R.string.lesson_credits_field_a11y, text(labelRes), value)

    private fun LessonDetail.withoutAttribution(): LessonDetail = copy(clip = clip.copy(credit = clip.credit.copy(attribution = null)))

    /** A lição ligada a um controlador de verdade, com o player falso e relógio virtual. */
    private inner class Harness {
        val player = FakeClipPlayer()
        val events = RecordingAnalyticsEvents()
        val attempts = mutableListOf<PendingAttempt>()
        val controller =
            LessonStageController(
                lessonId = DETAIL.id,
                clip = DETAIL.clip,
                player = player,
                renewPlayback = FakeLessonsRepository()::renewPlayback,
                events = events,
                scope = scope,
                now = { TEST_NOW },
                isOnline = { true },
                exercises = DETAIL.exercises,
                recordAttempt =
                    AttemptRecorder { attempt ->
                        attempts += attempt
                        null
                    },
            )

        val state: LessonStageState get() = controller.state.value

        val actions =
            object : LessonActions {
                override fun onTogglePlay() = controller.togglePlay()

                override fun onSelectStage(stage: SubtitleStage) = controller.selectStage(stage)

                override fun onFollow() = controller.follow()

                override fun onSelectOption(optionId: String) = controller.selectOption(optionId)

                override fun onOptionsVisibilityChanged(open: Boolean) = controller.setHold(LessonHold.OPTIONS, open)
            }

        /** Página encaixada, trecho pronto e S-40 resolvida: a etapa 1 toca sozinha depois do encaixe. */
        fun startPlaying() {
            controller.start(LessonArrival.OPEN, screenReaderOn = false)
            controller.setAutoPlayAllowed(true)
            scope.testScheduler.runCurrent()
            player.emit(ClipPlayerEvent.Ready(DETAIL.clip.id))
            scope.testScheduler.advanceTimeBy(SETTLE_MS)
            scope.testScheduler.runCurrent()
            assertTrue(state.playing)
        }

        fun advance(millis: Long) {
            scope.testScheduler.advanceTimeBy(millis)
            scope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }

        fun endClip() {
            assertTrue("o fim só conta com o trecho tocando", state.playing)
            player.emit(ClipPlayerEvent.Ended(DETAIL.clip.id))
            scope.testScheduler.runCurrent()
            composeRule.waitForIdle()
        }
    }

    private companion object {
        val DETAIL = lessonDetail()
        const val SETTLE_MS = 301L
        const val POSITION_MS = 2_500L
    }
}
