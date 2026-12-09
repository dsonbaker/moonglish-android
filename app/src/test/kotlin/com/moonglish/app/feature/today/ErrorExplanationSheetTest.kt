package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.feature.lesson.ErrorExplanation
import com.moonglish.app.feature.lesson.ExerciseNextAction
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.GAP_EXERCISE
import com.moonglish.app.testing.GONNA_REDUCTION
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
import org.robolectric.annotation.Config

/**
 * S-10 Explicação do erro (H7, estados.md seção 11): a resposta errada abre o sheet 0,9 s depois, com a
 * linha de abertura, a frase com a redução destacada, o sentido, a explicação, as ocorrências e "Ouvir a
 * 0,75x", nessa ordem, e "Continuar" fixo. O feed trava e o trecho fica pausado; "Continuar", arrastar
 * e o voltar do sistema voltam à página, e a etapa 3 toca 0,5 s depois na primeira resposta. Na
 * repetição do fim, a S-10 mostra a resposta certa e leva ao "Ver resultado" (R2.4). Página e
 * controladores de verdade, players falsos e relógio virtual.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ErrorExplanationSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun harness() = ExplanationHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun show(screen: ExplanationHarness) {
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun exists(tag: String): Boolean = composeRule.onAllNodesWithTagCount(tag) > 0

    private fun top(tag: String): Float = node(tag).fetchSemanticsNode().boundsInRoot.top

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    @Test
    fun aWrongChoiceOpensTheSheet900msLaterWithTheSectionsInOrder() {
        val screen = harness()
        screen.startPlaying()
        show(screen)

        screen.answerChoiceWrong(waitForExplanation = false)
        screen.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS - 1)
        assertFalse("\"Não era essa resposta.\" fica 0,9 s antes", exists(ExplanationTestTags.SHEET))
        screen.advance(2)

        node(ExplanationTestTags.SHEET).assertIsDisplayed()
        // Linha de abertura: a resposta certa (na escolha, o texto da opção), com o foco inicial.
        node(ExplanationTestTags.ANSWER)
            .assert(hasText(text(R.string.explain_answer_was, CHOICE_EXERCISE.correctOption.text)))
            .assertIsFocused()
        assertFalse("\"Você escreveu\" é só da lacuna", exists(ExplanationTestTags.TYPED))
        node(ExplanationTestTags.MEANING).assert(hasText(checkNotNull(GONNA_REDUCTION.meaning)))
        node(ExplanationTestTags.WHY).assert(hasText(checkNotNull(GONNA_REDUCTION.explanation)))
        listOf(
            R.string.explain_section_phrase,
            R.string.explain_section_meaning,
            R.string.explain_section_why,
            R.string.explain_section_occurrences,
            R.string.explain_section_slow,
        ).forEach { composeRule.onNode(hasText(text(it)) and isHeading(), useUnmergedTree = true).assertExists() }

        // Ordem fixa da spec (H7): abertura, frase, sentido, explicação, ocorrências e 0,75x.
        val order =
            listOf(
                ExplanationTestTags.ANSWER,
                ExplanationTestTags.PHRASE,
                ExplanationTestTags.MEANING,
                ExplanationTestTags.WHY,
                ExplanationTestTags.occurrence(0),
                ExplanationTestTags.occurrence(1),
                ExplanationTestTags.occurrence(2),
                ExplanationTestTags.SLOW,
            ).map(::top)
        assertEquals(order.sorted(), order)

        // "Continuar" fixo no rodapé, à vista com o sheet parcialmente expandido, com 48 dp.
        composeRule.onNodeWithTag(ExplanationTestTags.CONTINUE).assertIsDisplayed().assert(hasText(text(R.string.explain_continue)))
        assertTrue(node(ExplanationTestTags.CONTINUE).fetchSemanticsNode().boundsInRoot.height >= 48 * composeRule.density.density - 1)

        // O trecho fica pausado com a S-10 aberta.
        assertFalse(screen.state.playing)
        assertFalse(screen.player.playing)
        assertNotNull(screen.explanation)
    }

    @Test
    fun theGapShowsWhatWasTypedAndThePhraseReadsTheHighlightedReductionInEnglish() {
        val screen = harness()
        screen.startPlaying()
        show(screen)
        screen.answerChoiceCorrect()
        screen.next()
        assertEquals(GAP_EXERCISE.id, screen.state.exercise?.let { screen.detail.exercises[it.index].id })

        screen.typeGap("want")
        screen.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 1)

        node(ExplanationTestTags.ANSWER).assert(hasText(text(R.string.explain_answer_was, GAP_EXERCISE.expectedAnswer)))
        node(ExplanationTestTags.TYPED).assert(hasText(text(R.string.explain_you_typed, "want")))
        // O leitor de tela lê a frase em inglês e depois o rótulo da redução destacada.
        val spoken = checkNotNull(node(ExplanationTestTags.PHRASE).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)).single()
        val phrase = checkNotNull(GONNA_REDUCTION.phrase)
        assertTrue(spoken.text.startsWith(phrase))
        assertTrue(spoken.text.endsWith(text(R.string.explain_highlight_a11y, "gonna", "going to")))
        assertTrue(
            "a frase é marcada como inglês",
            spoken.spanStyles.any {
                it.item.localeList
                    ?.first()
                    ?.toLanguageTag() == "en-US" &&
                    it.start == 0 &&
                    it.end == phrase.length
            },
        )
        // A digitada nunca aparece no texto do estado (log).
        assertFalse(screen.explanation.toString().contains("want"))
    }

    @Test
    fun theHighlightIsBackgroundAndUnderlineNeverOnlyColor() {
        val background = Color.Yellow
        val content = Color.Black
        val phrase = highlightedPhrase("I'm gonna grab some coffee.", 4 until 9, background, content)

        val highlight = phrase.spanStyles.single { it.item.background == background }
        assertEquals(4, highlight.start)
        assertEquals(9, highlight.end)
        assertEquals(TextDecoration.Underline, highlight.item.textDecoration)
        assertEquals(content, highlight.item.color)
        // Fora da frase ou sem destaque, nada destacado (dado fora do contrato não quebra a S-10).
        assertTrue(highlightedPhrase("I'm", 4 until 9, background, content).spanStyles.none { it.item.background == background })
        assertEquals(4 until 9, reductionRangeIn("I'm GONNA grab", "gonna"))
        assertNull("palavra inteira", reductionRangeIn("gonnas", "gonna"))
    }

    @Test
    fun continueClosesTheSheetAndStage3PlaysHalfASecondLater() {
        val screen = harness()
        screen.startPlaying()
        show(screen)
        screen.answerChoiceWrong()
        assertEquals(SubtitleStage.NONE, screen.stage)
        // Com a S-10 aberta, a etapa 3 não toca sozinha.
        screen.advance(10_000)
        assertEquals(SubtitleStage.NONE, screen.stage)
        assertFalse(screen.state.playing)

        node(ExplanationTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        screen.advance(0)

        assertFalse(exists(ExplanationTestTags.SHEET))
        assertNull(screen.explanation)
        assertEquals(ExercisePhase.ANSWERED, screen.state.exercise?.phase)
        assertEquals(SubtitleStage.NONE, screen.stage)
        screen.advance(499)
        assertEquals(SubtitleStage.NONE, screen.stage)
        screen.advance(2)
        assertEquals(SubtitleStage.PORTUGUESE, screen.stage)
        assertTrue("a etapa 3 toca sozinha na primeira resposta", screen.state.playing)
        assertTrue(screen.mediaState.cards.isEmpty())
    }

    @Test
    fun draggingTheSheetDownAlsoReturnsToTheLesson() {
        val screen = harness()
        screen.startPlaying()
        show(screen)
        screen.answerChoiceWrong()
        node(ExplanationTestTags.SHEET).assertIsDisplayed()

        // A ação de fechar do sheet (a do arrasto para baixo, do toque fora e do voltar).
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
        screen.advance(0)

        assertFalse(exists(ExplanationTestTags.SHEET))
        assertNull(screen.explanation)
        screen.advance(501)
        assertEquals(SubtitleStage.PORTUGUESE, screen.stage)
    }

    @Test
    fun aWrongAnswerInTheRepeatShowsTheRightAnswerAndContinueLeadsToSeeResult() {
        val screen = harness()
        screen.startPlaying()
        show(screen)
        screen.answerChoiceCorrect()
        screen.next()
        screen.typeGap("want")
        screen.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 1)
        node(ExplanationTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
        screen.next()
        assertEquals(ExercisePhase.REPEAT_INTRO, screen.state.exercise?.phase)
        screen.controller.startRepeat()
        screen.advance(0)

        screen.typeGap("wanna")
        screen.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 1)

        val explanation = checkNotNull(screen.explanation)
        assertTrue(explanation.finalAttempt)
        node(ExplanationTestTags.ANSWER).assert(hasText(text(R.string.explain_answer_was, GAP_EXERCISE.expectedAnswer)))
        node(ExplanationTestTags.TYPED).assert(hasText(text(R.string.explain_you_typed, "wanna")))
        val stageBefore = screen.stage

        node(ExplanationTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        screen.advance(1_000)

        // Sem outra repetição: o painel mostra a resposta certa e "Ver resultado" (R2.4); nada toca sozinho.
        assertNull(screen.explanation)
        assertEquals(ExerciseNextAction.FINISH, screen.state.exercise?.nextAction)
        assertTrue(checkNotNull(screen.state.exercise).showsExpectedAnswer)
        assertEquals(stageBefore, screen.stage)
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_CONTINUE).assert(hasText(text(R.string.exercise_finish)))
        node(LessonTestTags.EXERCISE_CONTINUE).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
        assertNotNull(screen.state.result)
    }

    @Test
    fun theFeedIsLockedWhileTheSheetIsOpen() {
        val lesson = TodayLesson(id = "l1", workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
        val other = TodayLesson(id = "l2", workTitle = "Curta de exemplo 4", cefrLevel = "B1", completed = false)
        val feed = TodayUiState.Feed(lessons = listOf(lesson, other), initialPage = 0)
        val active = LessonStageState(lessonId = "l1", durationMs = 6_000)
        var state by mutableStateOf(LessonFeedState(activeLessonId = "l1", active = active))
        composeRule.setContent { TodayScreen(state = feed, onRetry = {}, lessonState = state, lessonActions = LessonActions) }
        composeRule.waitForIdle()
        val feedNode = composeRule.onNodeWithTag(TodayTestTags.FEED)
        // Sem a S-10, o feed rola.
        feedNode.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))

        state = state.copy(active = active.copy(explanation = sampleExplanation()))
        composeRule.waitForIdle()
        feedNode.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollBy))
    }

    private fun sampleExplanation() =
        ErrorExplanation(
            exerciseId = CHOICE_EXERCISE.id,
            expectedAnswer = CHOICE_EXERCISE.correctOption.text,
            answerInEnglish = false,
            typedAnswer = null,
            finalAttempt = false,
            count = 1,
        )
}

/** Quantos nós têm a [tag], na árvore sem mesclar. */
internal fun ComposeContentTestRule.onAllNodesWithTagCount(tag: String): Int =
    onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
