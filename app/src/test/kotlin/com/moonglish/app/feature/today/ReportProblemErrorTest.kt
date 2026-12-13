package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.designsystem.component.MoonglishComponentTestTags
import com.moonglish.app.feature.lesson.ReportStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * S-12 Reportar problema (H9, estados.md seção 13), critério C3: durante o envio, botão com indicador e
 * "Enviando", campos desativados e o sheet não fecha (nem por arraste nem pelo voltar); falha da API
 * mostra "Não deu para enviar o reporte. Seu texto continua aqui." com "Tentar de novo", e sem rede, a
 * mensagem de offline; nos dois, categoria e texto continuam, e o erro é anunciado como alerta, com o
 * foco.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReportProblemErrorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun whileSendingTheButtonShowsProgressTheFieldsAreDisabledAndTheSheetStays() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openAndFill(ContentReportCategory.TRANSCRIPT)
        val gate = CompletableDeferred<Unit>()
        screen.sender.gate = gate

        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        assertEquals(ReportStatus.Sending, screen.form?.status)

        // Botão com indicador e "Enviando", sem ação; campos e "Cancelar" desativados.
        composeRule.onNodeWithTag(ReportTestTags.SEND).assert(hasText(text(R.string.report_sending))).assertIsNotEnabled()
        composeRule
            .onNode(
                hasTestTag(MoonglishComponentTestTags.BUTTON_INDICATOR) and hasAnyAncestor(hasTestTag(ReportTestTags.SEND)),
                useUnmergedTree = true,
            ).assertExists()
        ContentReportCategory.entries.forEach { node(ReportTestTags.category(it)).assertIsNotEnabled() }
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).assertIsNotEnabled()
        node(ReportTestTags.CANCEL).assertIsNotEnabled()

        // Nem o arraste (a ação de fechar do sheet) nem o voltar fecham.
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
        pressBack(composeRule)
        node(ReportTestTags.SHEET).assertIsDisplayed()
        assertEquals(ReportStatus.Sending, screen.form?.status)
        assertFalse(screen.base.state.playing)

        // A resposta chega: o sheet fecha.
        gate.complete(Unit)
        screen.base.advance(0)
        assertNull(screen.form)
        node(ReportTestTags.SHEET).assertDoesNotExist()
        assertEquals(1, screen.sender.sent.size)
    }

    @Test
    fun anApiFailureShowsTheErrorWithTryAgainAndKeepsCategoryAndText() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openAndFill(ContentReportCategory.EXPLANATION)
        screen.sender.result = ApiResult.Failure(ApiError.Http(status = 500, code = "internal_error"))

        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        assertEquals(ReportStatus.Failed(offline = false), screen.form?.status)
        node(ReportTestTags.SHEET).assertIsDisplayed()
        assertAlert(R.string.report_error)
        // Categoria e texto mantidos; o botão vira "Tentar de novo", ativo, logo abaixo da mensagem.
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).assertIsSelected()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).assert(hasText(DETAILS)).assertIsEnabled()
        composeRule.onNodeWithTag(ReportTestTags.SEND).assert(hasText(text(R.string.common_retry))).assertIsEnabled()
        assertFalse(
            "mensagem acima do botão",
            node(ReportTestTags.ERROR).fetchSemanticsNode().boundsInRoot.top >
                node(ReportTestTags.SEND).fetchSemanticsNode().boundsInRoot.top,
        )

        // "Tentar de novo" com sucesso fecha e confirma.
        screen.sender.result = ApiResult.Success(Unit)
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        assertNull(screen.form)
        composeRule
            .onNode(
                hasText(text(R.string.report_sent)) and hasAnyAncestor(hasTestTag(ReportTestTags.SENT_SNACKBAR)),
                useUnmergedTree = true,
            ).assertIsDisplayed()
    }

    @Test
    fun withoutNetworkTheOfflineMessageKeepsCategoryAndText() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openAndFill(ContentReportCategory.MEDIA)
        screen.base.connectivity.setOnline(false)
        screen.sender.result = ApiResult.Failure(ApiError.Network)

        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        assertEquals(ReportStatus.Failed(offline = true), screen.form?.status)
        assertAlert(R.string.report_offline)
        node(ReportTestTags.category(ContentReportCategory.MEDIA)).assertIsSelected()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).assert(hasText(DETAILS))
        composeRule.onNodeWithTag(ReportTestTags.SEND).assert(hasText(text(R.string.common_retry))).assertIsEnabled()
        // Nada fica guardado para enviar sozinho: sem fila offline de Reportes.
        screen.base.connectivity.setOnline(true)
        screen.base.advance(10_000)
        assertEquals(1, screen.sender.sent.size)
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun harness() = ReportHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun show(screen: ReportHarness) {
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun text(id: Int) = context.getString(id)

    private fun openAndFill(category: ContentReportCategory) {
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.MENU_REPORT).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.category(category)).performClick()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput(DETAILS)
        composeRule.waitForIdle()
    }

    /** A mensagem acima do botão, com o texto pedido, anunciada como alerta e com o foco. */
    private fun assertAlert(messageRes: Int) {
        composeRule
            .onNodeWithTag(ReportTestTags.ERROR)
            .assertIsDisplayed()
            .assert(hasText(text(messageRes)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
            .assertIsFocused()
    }

    private companion object {
        const val DETAILS = "O áudio corta antes do fim da frase."
    }
}
