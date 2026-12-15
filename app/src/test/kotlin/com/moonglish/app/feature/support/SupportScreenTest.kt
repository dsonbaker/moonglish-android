package com.moonglish.app.feature.support

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.support.SupportSendResult
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.testing.FakeSupportDrafts
import com.moonglish.app.testing.FakeSupportSender
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S-24 Fale com o suporte na tela (estados.md seção 7; textos.md; spec H2 e H3; P3 B, P4 A): o assunto em botões de
 * opção, o e-mail opcional em Ajuda e Outro e obrigatório em Meus dados, o prazo de 2 dias úteis ou 15 dias, o erro do
 * campo lido pelo TalkBack e com o foco, o "Enviando" como mensagem de status com o voltar travado, a faixa de erro
 * como alerta com o texto guardado, a confirmação com o e-mail, os alvos de 48 dp e a fonte a 200% sem corte.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SupportScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sender = FakeSupportSender()
    private val drafts = FakeSupportDrafts()
    private var backs = 0

    private fun text(id: Int) = context.getString(id)

    private fun text(
        id: Int,
        arg: String,
    ) = context.getString(id, arg)

    private fun remaining(count: Int) = context.resources.getQuantityString(R.plurals.support_message_remaining, count, count)

    private fun show(
        origin: SupportOrigin = SupportOrigin.HELP,
        fontScale: Float = 1f,
    ): SupportViewModel {
        val vm = SupportViewModel(sender = sender, drafts = drafts)
        vm.open(origin)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    SupportScreen(
                        state = vm.uiState,
                        origin = origin,
                        onBack = { if (vm.onLeave()) backs++ },
                        onSubjectChange = vm::onSubjectChange,
                        onMessageChange = vm::onMessageChange,
                        onEmailChange = vm::onEmailChange,
                        onSend = vm::onSend,
                        onFocusRequestHandled = vm::onFocusRequestHandled,
                    )
                }
            }
        }
        return vm
    }

    private fun type(
        message: String = MESSAGE,
        email: String = EMAIL,
    ) {
        if (message.isNotEmpty()) composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextInput(message)
        if (email.isNotEmpty()) composeRule.onNodeWithTag(SupportTestTags.EMAIL).performTextInput(email)
    }

    private fun send() {
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun hasError(message: String) = SemanticsMatcher.expectValue(SemanticsProperties.Error, message)

    @Test
    fun fromHelpTheFormHasHelpChosenAnOptionalEmailAndThe2BusinessDayDeadline() {
        show(SupportOrigin.HELP)

        composeRule.onNode(isHeading() and hasText(text(R.string.support_title))).assertExists()
        composeRule.onNode(isHeading() and hasText(text(R.string.support_subject_label))).assertExists()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.HELP)).assertIsSelected()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.MY_DATA)).assertIsNotSelected()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.OTHER)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.support_message_label)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_message_helper_help)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_email_label)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_email_helper)).assertExists()
        composeRule.onNodeWithTag(SupportTestTags.DEADLINE).assert(hasText(text(R.string.support_deadline)))
        composeRule.onNodeWithText(text(R.string.support_use_note)).assertExists()
        // O botão nunca fica desativado antes do envio: a validação é no toque.
        composeRule
            .onNodeWithTag(SupportTestTags.SEND)
            .assert(hasText(text(R.string.support_send)))
            .assertIsEnabled()
    }

    @Test
    fun myDataMakesTheEmailRequiredAndShowsThe15DayDeadline() {
        show(SupportOrigin.MY_DATA)

        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.MY_DATA)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.support_email_label_required)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_email_label)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.support_email_helper_my_data)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_message_helper_my_data)).assertExists()
        composeRule.onNodeWithTag(SupportTestTags.DEADLINE).assert(hasText(text(R.string.support_deadline_my_data)))

        // Trocar de assunto troca o prazo, o rótulo e o apoio.
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.OTHER)).performClick()
        composeRule.onNodeWithTag(SupportTestTags.DEADLINE).assert(hasText(text(R.string.support_deadline)))
        composeRule.onNodeWithText(text(R.string.support_email_label)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_message_helper_other)).assertExists()
    }

    @Test
    fun eachSubjectIsOneRadioButtonThatReadsTheNameAndTheSupportTogether() {
        show()

        listOf(
            SupportSubject.HELP to listOf(R.string.support_subject_help, R.string.support_subject_help_body),
            SupportSubject.MY_DATA to listOf(R.string.support_subject_my_data, R.string.support_subject_my_data_body),
            SupportSubject.OTHER to listOf(R.string.support_subject_other, R.string.support_subject_other_body),
        ).forEach { (subject, texts) ->
            val node = composeRule.onNodeWithTag(SupportTestTags.subject(subject)).fetchSemanticsNode()
            assertEquals(Role.RadioButton, node.config.getOrNull(SemanticsProperties.Role))
            assertEquals(
                texts.map(::text),
                node.config
                    .getOrNull(SemanticsProperties.Text)
                    .orEmpty()
                    .map { it.text },
            )
        }
        val group = composeRule.onNodeWithTag(SupportTestTags.SUBJECTS).fetchSemanticsNode()
        assertTrue(SemanticsProperties.SelectableGroup in group.config)
    }

    @Test
    fun emptyMessageIsPointedOutToTalkBackWithTheFocusAndNothingIsSent() {
        show()

        send()

        composeRule
            .onNodeWithTag(SupportTestTags.MESSAGE)
            .assert(hasError(text(R.string.support_field_message_empty)))
            .assertIsFocused()
        composeRule.onNodeWithText(text(R.string.support_field_message_empty)).assertExists()
        assertTrue(sender.sent.isEmpty())

        // O erro some quando o aluno escreve.
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextInput("A")
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
    }

    @Test
    fun invalidEmailIsPointedOutAndNothingIsSent() {
        show()
        type(email = "ana@exemplo")

        send()

        composeRule
            .onNodeWithTag(SupportTestTags.EMAIL)
            .assert(hasError(text(R.string.support_field_email_invalid)))
            .assertIsFocused()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun myDataWithoutEmailAsksForTheEmailAndSendsNothing() {
        show(SupportOrigin.MY_DATA)
        type(email = "")

        send()

        composeRule
            .onNodeWithTag(SupportTestTags.EMAIL)
            .assert(hasError(text(R.string.support_field_email_required)))
            .assertIsFocused()
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun sendingLocksTheFormAndBackAndIsAnnouncedAsStatus() {
        val gate = CompletableDeferred<Unit>()
        sender.gate = gate
        show()
        type()

        send()

        composeRule
            .onNodeWithTag(SupportTestTags.SEND)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.support_sending_a11y))))
            .assert(hasText(text(R.string.support_sending)) or hasAnyDescendant(hasText(text(R.string.support_sending))))
        composeRule.onNodeWithTag(SupportTestTags.BACK).assertIsNotEnabled()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.OTHER)).assertIsNotEnabled()
        // Um segundo toque não manda outra mensagem.
        composeRule.onNodeWithTag(SupportTestTags.SEND).performClick()
        assertEquals(1, sender.sent.size)

        gate.complete(Unit)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(SupportTestTags.SENT).assertIsDisplayed()
    }

    @Test
    fun serverErrorNoNetworkAndRateLimitKeepTheTextAndAreAnnouncedAsAlerts() {
        sender.results +=
            listOf(SupportSendResult.Failed, SupportSendResult.Offline, SupportSendResult.RateLimited)
        show()
        type()

        listOf(R.string.support_error, R.string.support_offline, R.string.support_rate_limited).forEach { message ->
            send()

            alert(text(message))
            composeRule.onNodeWithTag(SupportTestTags.SEND).assert(hasText(text(R.string.common_retry)))
            composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(hasText(MESSAGE))
            composeRule.onNodeWithTag(SupportTestTags.EMAIL).assert(hasText(EMAIL))
            composeRule.onNodeWithTag(SupportTestTags.BACK).assertIsEnabled()
        }
        assertEquals(3, sender.sent.size)
    }

    @Test
    fun theConfirmationShowsTheDeadlineWithTheEmailAndTheFocusGoesToItsTitle() {
        show(SupportOrigin.HELP)
        type()

        send()

        composeRule.onNodeWithTag(SupportTestTags.SENT_TITLE).assert(isHeading()).assertIsFocused()
        composeRule
            .onNodeWithTag(SupportTestTags.SENT_TITLE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.support_sent_title)))
        composeRule.onNodeWithText(text(R.string.support_sent_body, EMAIL)).assertIsDisplayed()
        // O título do formulário sai: a confirmação tem o dela.
        composeRule.onNodeWithText(text(R.string.support_title)).assertDoesNotExist()
        composeRule
            .onNodeWithTag(SupportTestTags.SENT_BACK)
            .assert(hasText(text(R.string.support_sent_back_help)))
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun myDataConfirmationSays15DaysAndGoesBackToAccount() {
        show(SupportOrigin.MY_DATA)
        type()

        send()

        composeRule.onNodeWithText(text(R.string.support_sent_body_my_data, EMAIL)).assertIsDisplayed()
        composeRule.onNodeWithTag(SupportTestTags.SENT_BACK).assert(hasText(text(R.string.support_sent_back_account)))
    }

    @Test
    fun withoutEmailTheConfirmationSaysThereIsNoWayToAnswer() {
        show(SupportOrigin.HELP)
        type(email = "")

        send()

        composeRule.onNodeWithText(text(R.string.support_sent_body_no_email)).assertIsDisplayed()
    }

    @Test
    fun theRemainingCountShowsFrom200AndTheLimitMessageAtTheEnd() {
        val vm = show()

        vm.onMessageChange("a".repeat(1_799))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.support_message_helper_help)).assertExists()

        vm.onMessageChange("a".repeat(1_800))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(remaining(200)).assertExists()

        vm.onMessageChange("a".repeat(1_999))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(remaining(1)).assertExists()

        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextReplacement("b".repeat(2_100))
        composeRule.onNodeWithText(text(R.string.support_message_full)).assertExists()
        assertEquals(2_000, vm.uiState.message.length)
    }

    @Test
    fun backSubjectsAndButtonsAreAtLeast48dp() {
        show()

        composeRule
            .onNodeWithTag(SupportTestTags.BACK)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
        SupportSubject.entries.forEach { subject ->
            composeRule.onNodeWithTag(SupportTestTags.subject(subject)).assertHeightIsAtLeast(MoonglishSize.touchMin)
        }
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assertHeightIsAtLeast(MoonglishSize.touchMin)
        composeRule.onNodeWithTag(SupportTestTags.EMAIL).assertHeightIsAtLeast(MoonglishSize.touchMin)
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin)

        type()
        send()
        composeRule.onNodeWithTag(SupportTestTags.SENT_BACK).assertHeightIsAtLeast(MoonglishSize.touchMin)
    }

    @Test
    fun at200PercentFontTheFormWithErrorsAndTheLongestBannerIsNotCut() {
        sender.results += SupportSendResult.RateLimited
        show(SupportOrigin.MY_DATA, fontScale = 2f)
        type(email = "ana")
        send()
        composeRule.onNodeWithTag(SupportTestTags.EMAIL).performTextReplacement(EMAIL)
        send()
        // A faixa mais longa (429) e o erro do campo vazio na mesma tela.
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextReplacement("")
        alert(text(R.string.support_rate_limited))

        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().assertIsDisplayed()
        assertNothingCut(minTexts = 12)
        val banner = composeRule.onNodeWithTag(SupportTestTags.ERROR).fetchSemanticsNode()
        val button = composeRule.onNodeWithTag(SupportTestTags.SEND).fetchSemanticsNode()
        assertTrue("o botão vem depois da faixa", button.boundsInRoot.top >= banner.boundsInRoot.bottom)
    }

    @Test
    fun at200PercentFontTheConfirmationIsNotCut() {
        show(SupportOrigin.MY_DATA, fontScale = 2f)
        type()
        send()

        composeRule.onNodeWithTag(SupportTestTags.SENT_BACK).performScrollTo().assertIsDisplayed()
        assertNothingCut(minTexts = 3)
    }

    /** Cada texto no nó dele: sem passar da altura, sem reticências e dentro da largura da tela. */
    private fun assertNothingCut(minTexts: Int) {
        val screen = composeRule.onNodeWithTag(SupportTestTags.SCREEN, useUnmergedTree = true).fetchSemanticsNode()
        val texts = screen.descendants().filter { SemanticsActions.GetTextLayoutResult in it.config }
        assertTrue("textos medidos: ${texts.size}", texts.size >= minTexts)
        val screenWidth = screen.boundsInRoot.right
        texts.forEach { node ->
            val label = node.config.getOrNull(SemanticsProperties.Text) ?: node.config.getOrNull(SemanticsProperties.EditableText)
            node.textLayouts().forEach { layout ->
                assertFalse("$label cortado embaixo", layout.didOverflowHeight)
                (0 until layout.lineCount).forEach { line -> assertFalse("$label com reticências", layout.isLineEllipsized(line)) }
            }
            assertTrue("$label passa da largura", node.boundsInRoot.right <= screenWidth)
        }
    }

    /** A faixa com [message] é região viva assertiva: o TalkBack a lê como alerta. */
    private fun alert(message: String) {
        val matcher =
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive) and
                (hasText(message) or hasAnyDescendant(hasText(message)))
        assertEquals(1, composeRule.onAllNodes(matcher).fetchSemanticsNodes().size)
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.textLayouts(): List<TextLayoutResult> {
        val results = mutableListOf<TextLayoutResult>()
        config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results
    }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
