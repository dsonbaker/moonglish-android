package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.feature.lesson.LessonHold
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.testing.GAP_EXERCISE
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A S-12 aberta pela S-10 (estados.md seções 11 e 13): o Reporte enviado de lá confirma dentro da S-10
 * (que continua aberta), lido como mensagem de status, e pelo menu a confirmação continua no pé da
 * página; a S-10 que chega 0,9 s depois do erro espera o menu de etapas, "Mais opções" e a S-12 fecharem;
 * uma S-10 nova na mesma visita começa pela linha de abertura, sem puxar o foco para "Reportar problema"
 * por causa de um reporte anterior. Página e controladores de verdade, envio falso e relógio virtual.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReportFromExplanationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun aReportSentFromTheExplanationConfirmsInsideTheExplanation() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.answerChoiceWrong()
        node(ExplanationTestTags.SHEET).assertIsDisplayed()

        openFromExplanation()
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).performClick()
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        // A S-12 fecha e a S-10 continua aberta, com a confirmação dentro dela.
        node(ReportTestTags.SHEET).assertDoesNotExist()
        assertNull(screen.form)
        assertNotNull(screen.base.explanation)
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
        val insideExplanation = hasTestTag(ExplanationTestTags.REPORT_SENT) and hasAnyAncestor(hasTestTag(ExplanationTestTags.SHEET))
        // `onNode` acha nós em qualquer janela: o host precisa ser descendente do conteúdo da S-10.
        composeRule.onNode(insideExplanation, useUnmergedTree = true).assertExists()
        composeRule
            .onNode(hasText(text(R.string.report_sent)) and hasAnyAncestor(insideExplanation), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and
                    hasAnyAncestor(insideExplanation),
                useUnmergedTree = true,
            ).assertExists()
        // Uma confirmação só: nada no pé da página, escondido atrás do scrim da S-10.
        composeRule
            .onNode(
                hasText(text(R.string.report_sent)) and hasAnyAncestor(hasTestTag(ReportTestTags.SENT_SNACKBAR)),
                useUnmergedTree = true,
            ).assertDoesNotExist()
        assertFalse("consumida ao aparecer", screen.reportState.confirmationPending)
    }

    @Test
    fun aReportSentFromTheMenuStillConfirmsOnThePage() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)

        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.MEDIA)).performClick()
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        composeRule
            .onNode(
                hasText(text(R.string.report_sent)) and hasAnyAncestor(hasTestTag(ReportTestTags.SENT_SNACKBAR)),
                useUnmergedTree = true,
            ).assertIsDisplayed()
        composeRule.onNode(hasTestTag(ExplanationTestTags.REPORT_SENT), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theExplanationWaitsForTheOptionsMenuAndTheReportToClose() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.answerChoiceWrong(waitForExplanation = false)

        // "Mais opções" aberto durante a correção: a S-10 não abre por cima dele.
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        screen.base.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 1)
        assertNull(screen.base.explanation)
        node(ExplanationTestTags.SHEET).assertDoesNotExist()

        // Do menu para a S-12: continua esperando.
        node(LessonTestTags.MENU_REPORT).performClick()
        composeRule.waitForIdle()
        screen.base.advance(1_000)
        node(ReportTestTags.SHEET).assertIsDisplayed()
        assertEquals(ReportSource.MENU, screen.form?.source)
        assertNull(screen.base.explanation)
        node(ExplanationTestTags.SHEET).assertDoesNotExist()

        // A S-12 fecha: a S-10 abre em seguida.
        node(ReportTestTags.CANCEL).performClick()
        composeRule.waitForIdle()
        screen.base.advance(0)
        node(ReportTestTags.SHEET).assertDoesNotExist()
        assertNotNull(screen.base.explanation)
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
    }

    @Test
    fun theExplanationWaitsForTheStageMenuToClose() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.answerChoiceWrong(waitForExplanation = false)

        screen.base.controller.setHold(LessonHold.MENU, true)
        screen.base.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 5_000)
        assertNull(screen.base.explanation)

        screen.base.controller.setHold(LessonHold.MENU, false)
        screen.base.advance(0)
        assertNotNull(screen.base.explanation)
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
    }

    @Test
    fun aNewExplanationInTheSameVisitDoesNotPullFocusToTheReportLink() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.answerChoiceWrong()

        // Primeira S-10: abrir e cancelar a S-12 devolve o foco ao link (comportamento da 07c).
        openFromExplanation()
        node(ReportTestTags.CANCEL).performClick()
        composeRule.waitForIdle()
        node(ExplanationTestTags.REPORT).assertIsFocused()

        // Continua; erra a lacuna: a S-10 nova abre pela linha de abertura, não pelo link.
        node(ExplanationTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        screen.base.advance(0)
        assertNull(screen.base.explanation)
        screen.base.next()
        assertEquals(
            GAP_EXERCISE.id,
            screen.base.state.exercise
                ?.let {
                    screen.base.detail.exercises[it.index]
                        .id
                },
        )
        screen.base.typeGap("want")
        screen.base.advance(ExplanationHarness.WRONG_FEEDBACK_MILLIS + 1)
        assertEquals(2, screen.base.explanation?.count)

        node(ExplanationTestTags.ANSWER).assertIsFocused()
        node(ExplanationTestTags.REPORT).assertIsNotFocused()

        // Nesta S-10, fechar a S-12 volta a devolver o foco ao link.
        openFromExplanation()
        node(ReportTestTags.CANCEL).performClick()
        composeRule.waitForIdle()
        node(ExplanationTestTags.REPORT).assertIsFocused()
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun harness() = ReportHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun show(screen: ReportHarness) {
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun text(id: Int) = context.getString(id)

    /** O link fica no fim da rolagem da S-10, que abre parcialmente expandida: rola e toca. */
    private fun openFromExplanation() {
        node(ExplanationTestTags.REPORT).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
    }

    private fun openFromMenu() {
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.MENU_REPORT).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
    }
}
