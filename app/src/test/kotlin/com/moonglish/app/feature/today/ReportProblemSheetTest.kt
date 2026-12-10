package com.moonglish.app.feature.today

import android.content.Context
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.feature.lesson.ContentReportForm
import com.moonglish.app.feature.lesson.ContentReportState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.testing.CHOICE_EXERCISE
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
import org.robolectric.shadows.ShadowDialog

/**
 * S-12 Reportar problema (H9, estados.md seção 13), critério C1: "Reportar problema" no menu "Mais
 * opções" (antes de "Créditos do trecho") e o link da S-10 abrem o `ModalBottomSheet` com o trecho
 * pausado e o feed travado; as 5 categorias num grupo de seleção única com o rótulo "O que está
 * errado?"; "Enviar reporte" desativado até escolher a categoria (anuncia "Escolha uma categoria");
 * "Cancelar", arrastar e voltar fecham sem enviar e devolvem a lição como estava. Página e controladores
 * de verdade, envio falso e relógio virtual.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReportProblemSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun theMenuHasReportBeforeCreditsAndOpensTheSheetWithTheClipPaused() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        assertTrue(screen.base.state.playing)

        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        val report = node(LessonTestTags.MENU_REPORT).assertIsDisplayed().assert(hasText(text(R.string.lesson_menu_report)))
        val reportBounds = report.fetchSemanticsNode().boundsInRoot
        val creditsBounds = node(LessonTestTags.MENU_CREDITS).fetchSemanticsNode().boundsInRoot
        assertTrue("\"Reportar problema\" vem antes de \"Créditos do trecho\"", reportBounds.bottom <= creditsBounds.top + 1f)
        assertTrue(reportBounds.height >= px(MoonglishSize.touchMin.value) - 1f)

        report.performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
        node(LessonTestTags.MENU_REPORT).assertDoesNotExist()
        // O trecho fica pausado com a S-12 aberta, mesmo depois de o menu fechar.
        assertFalse(screen.base.state.playing)
        assertFalse(screen.base.player.playing)
        screen.base.advance(10_000)
        assertFalse(screen.base.state.playing)

        // Título: cabeçalho, nome do sheet e foco inicial.
        val title = text(R.string.report_title)
        node(ReportTestTags.TITLE).assert(hasText(title)).assert(isHeading()).assertIsFocused()
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
        node(ReportTestTags.CANCEL).assert(hasText(text(R.string.report_cancel)))
        // Sem exercício na tela, o Reporte vai sem exercício.
        assertNull(checkNotNull(screen.form).exerciseId)
    }

    @Test
    fun theCategoriesAreASingleChoiceGroupAndSendWaitsForOne() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openFromMenu()

        // Grupo de seleção única, com a pergunta como rótulo lido antes das opções.
        node(ReportTestTags.CATEGORIES).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
        node(ReportTestTags.QUESTION)
            .assert(hasText(text(R.string.report_question)))
            .assert(isHeading())
            .assert(hasAnyAncestor(hasTestTag(ReportTestTags.CATEGORIES)))
        val labels =
            listOf(
                R.string.report_category_transcript,
                R.string.report_category_media,
                R.string.report_category_explanation,
                R.string.report_category_evaluation,
                R.string.report_category_other,
            )
        val tops =
            ContentReportCategory.entries.mapIndexed { index, category ->
                val row =
                    composeRule
                        .onNodeWithTag(ReportTestTags.category(category))
                        .assert(hasText(text(labels[index])))
                        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                        .assert(hasAnyAncestor(hasTestTag(ReportTestTags.CATEGORIES)))
                        .assertIsNotSelected()
                val bounds = row.fetchSemanticsNode().boundsInRoot
                assertTrue("alvo de 48 dp", bounds.height >= px(MoonglishSize.touchMin.value) - 1f)
                bounds.top
            }
        assertEquals("ordem do estados.md", tops.sorted(), tops)
        assertTrue(top(ReportTestTags.QUESTION) < tops.first())

        // Campo opcional com o rótulo e o aviso; o botão vem depois.
        composeRule
            .onNodeWithTag(ReportTestTags.DETAILS)
            .assert(hasText(text(R.string.report_details_label), substring = true))
        composeRule.onNode(hasText(text(R.string.report_details_helper)), useUnmergedTree = true).assertExists()
        assertTrue(top(ReportTestTags.DETAILS) > tops.last())
        assertTrue(top(ReportTestTags.SEND) > top(ReportTestTags.DETAILS))

        // Sem categoria, "Enviar reporte" desativado e anunciado "Escolha uma categoria".
        composeRule
            .onNodeWithTag(ReportTestTags.SEND)
            .assert(hasText(text(R.string.report_send)))
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.report_send_disabled_a11y)))
        assertTrue(node(ReportTestTags.SEND).fetchSemanticsNode().boundsInRoot.height >= px(MoonglishSize.touchMin.value) - 1f)

        // Escolher uma categoria ativa o botão; escolher outra troca a seleção (uma só).
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).assertIsSelected()
        composeRule
            .onNodeWithTag(ReportTestTags.SEND)
            .assertIsEnabled()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        node(ReportTestTags.category(ContentReportCategory.ANSWER_EVALUATION)).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.category(ContentReportCategory.ANSWER_EVALUATION)).assertIsSelected()
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).assertIsNotSelected()
        assertEquals(ContentReportCategory.ANSWER_EVALUATION, screen.form?.category)
        assertTrue(screen.sender.sent.isEmpty())
    }

    @Test
    fun theExplanationLinkOpensTheSheetOverTheExplanationWithTheWrongExercise() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.answerChoiceWrong()
        node(ExplanationTestTags.SHEET).assertIsDisplayed()

        // O link fica no fim da rolagem da S-10, que abre parcialmente expandida: a ação de toque do leitor
        // de tela, depois de rolar até ele.
        node(ExplanationTestTags.REPORT)
            .assert(hasText(text(R.string.explain_report)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
        assertEquals(ReportSource.EXPLANATION, screen.form?.source)
        assertEquals("da S-10, o exercício errado", CHOICE_EXERCISE.id, screen.form?.exerciseId)
        assertFalse(screen.base.state.playing)

        // "Cancelar" volta à S-10, que continua aberta, com o foco no link.
        node(ReportTestTags.CANCEL).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertDoesNotExist()
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
        assertNotNull(screen.base.explanation)
        node(ExplanationTestTags.REPORT).assertIsFocused()
        assertTrue(screen.sender.sent.isEmpty())
    }

    @Test
    fun cancelDragAndBackCloseWithoutSendingAndKeepTheLessonAsItWas() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.controller.follow()
        screen.base.controller.selectOption(CHOICE_EXERCISE.options[1].id)
        screen.base.advance(0)
        val before = screen.base.state
        val eventsBefore =
            screen.base.events.names
                .toList()

        // Cancelar.
        openFromMenu()
        chooseAndType(ContentReportCategory.MEDIA, "O áudio corta no fim.")
        node(ReportTestTags.CANCEL).assert(hasText(text(R.string.report_cancel))).performClick()
        composeRule.waitForIdle()
        assertClosedAsBefore(screen, before)
        node(LessonTestTags.MORE_OPTIONS).assertIsFocused()

        // Arrastar para baixo (a ação de fechar do sheet, a mesma do arrasto e do toque fora).
        openFromMenu()
        chooseAndType(ContentReportCategory.OTHER, "Outro problema.")
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
        assertClosedAsBefore(screen, before)

        // Voltar do sistema.
        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.TRANSCRIPT)).performClick()
        pressBack(composeRule)
        assertClosedAsBefore(screen, before)

        // Abrir de novo recomeça o formulário vazio.
        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.TRANSCRIPT)).assertIsNotSelected()
        assertEquals("", currentDetails())
        node(ReportTestTags.SEND).assertIsNotEnabled()

        assertTrue(screen.sender.sent.isEmpty())
        assertFalse(LessonEvents.CONTENT_REPORT_SENT in screen.base.events.names)
        assertEquals(eventsBefore, screen.base.events.names)
        assertTrue(screen.base.attempts.isEmpty())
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
        feedNode.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))

        state = state.copy(report = ContentReportState(form = ContentReportForm(source = ReportSource.MENU, exerciseId = null)))
        composeRule.waitForIdle()
        feedNode.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollBy))

        state = state.copy(report = ContentReportState())
        composeRule.waitForIdle()
        feedNode.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun harness() = ReportHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun show(screen: ReportHarness) {
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun px(dp: Float): Float = dp * composeRule.density.density

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun openFromMenu() {
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.MENU_REPORT).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
    }

    private fun chooseAndType(
        category: ContentReportCategory,
        details: String,
    ) {
        node(ReportTestTags.category(category)).performClick()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput(details)
        composeRule.waitForIdle()
    }

    private fun currentDetails(): String =
        composeRule
            .onNodeWithTag(ReportTestTags.DETAILS)
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText]
            .text

    private fun top(tag: String): Float = node(tag).fetchSemanticsNode().boundsInRoot.top

    private fun assertClosedAsBefore(
        screen: ReportHarness,
        before: LessonStageState,
    ) {
        node(ReportTestTags.SHEET).assertDoesNotExist()
        assertNull(screen.form)
        assertFalse(screen.base.state.playing)
        assertEquals(before.positionMs, screen.base.state.positionMs)
        assertEquals(before.stage, screen.base.state.stage)
        assertEquals(before.exercise, screen.base.state.exercise)
        assertEquals(before.inExercise, screen.base.state.inExercise)
        assertEquals(SubtitleStage.NONE, screen.base.state.stage)
    }
}

/** A tecla voltar do sistema na janela do sheet aberto por último (o diálogo do `ModalBottomSheet`). */
internal fun pressBack(composeRule: ComposeContentTestRule) {
    val dialog = checkNotNull(ShadowDialog.getLatestDialog())
    dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
    dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    composeRule.waitForIdle()
}
