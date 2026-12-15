package com.moonglish.app.feature.support

import com.moonglish.app.data.network.SupportMessageRequestDto
import com.moonglish.app.data.support.SupportDraft
import com.moonglish.app.data.support.SupportField
import com.moonglish.app.data.support.SupportFieldError
import com.moonglish.app.data.support.SupportMessage
import com.moonglish.app.data.support.SupportMessageRules
import com.moonglish.app.data.support.SupportSendResult
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.testing.FakeSupportDrafts
import com.moonglish.app.testing.FakeSupportSender
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * S-24 pelo estado (spec H2 e H3; estados.md seção 7; P3 B, P4 A, P7 A): o assunto da origem, a validação no toque
 * (mensagem vazia, e-mail inválido e, em Meus dados, e-mail vazio) sem enviar, o 201 com a confirmação, o erro, a falta
 * de rede e o 429 guardando o texto, o 422 apontando o campo, os limites contados em pontos de código e o rascunho
 * guardado a cada mudança, sem diálogo, e apagado só depois do envio.
 */
class SupportViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    private val sender = FakeSupportSender()
    private val drafts = FakeSupportDrafts()

    private fun viewModel() = SupportViewModel(sender = sender, drafts = drafts)

    private fun SupportViewModel.fill(
        message: String = MESSAGE,
        email: String = EMAIL,
    ) {
        onMessageChange(message)
        onEmailChange(email)
    }

    @Test
    fun opensWithTheSubjectOfTheOrigin() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            runCurrent()

            vm.open(SupportOrigin.HELP)
            assertEquals(SupportSubject.HELP, vm.uiState.subject)

            vm.open(SupportOrigin.MY_DATA)
            assertEquals(SupportSubject.MY_DATA, vm.uiState.subject)

            // O assunto pode ser trocado.
            vm.onSubjectChange(SupportSubject.OTHER)
            assertEquals(SupportSubject.OTHER, vm.uiState.subject)
        }

    @Test
    fun emptyMessagePointsAtTheMessageAndSendsNothing() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill(message = "   \n ", email = "")

            vm.onSend()
            runCurrent()

            assertEquals(SupportFieldError.MESSAGE_EMPTY, vm.uiState.messageError)
            assertNull(vm.uiState.emailError)
            assertEquals(SupportField.MESSAGE, vm.uiState.focusRequest)
            assertEquals(SupportStatus.Editing, vm.uiState.status)
            assertTrue(sender.sent.isEmpty())
        }

    @Test
    fun invalidEmailPointsAtTheEmailAndSendsNothing() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            listOf("ana", "ana@", "ana@exemplo", "ana souza@exemplo.com", "@exemplo.com", "ana@@exemplo.com").forEach { email ->
                vm.fill(email = email)

                vm.onSend()
                runCurrent()

                assertEquals(email, SupportFieldError.EMAIL_INVALID, vm.uiState.emailError)
                assertEquals(SupportField.EMAIL, vm.uiState.focusRequest)
                vm.onFocusRequestHandled()
            }
            assertTrue(sender.sent.isEmpty())
        }

    @Test
    fun bothFieldsWrongMarkBothAndTheFocusGoesToTheFirst() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill(message = "", email = "ana")

            vm.onSend()

            assertEquals(SupportFieldError.MESSAGE_EMPTY, vm.uiState.messageError)
            assertEquals(SupportFieldError.EMAIL_INVALID, vm.uiState.emailError)
            assertEquals(SupportField.MESSAGE, vm.uiState.focusRequest)
            vm.onFocusRequestHandled()
            assertNull(vm.uiState.focusRequest)
        }

    @Test
    fun emailIsOptionalInHelpAndOtherAndGoesOutWithoutTheField() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.onSubjectChange(SupportSubject.OTHER)
            vm.fill(email = "  ")

            vm.onSend()
            runCurrent()

            assertEquals(SupportMessage(SupportSubject.OTHER, MESSAGE, replyEmail = null), sender.sent.single())
            assertEquals(SupportStatus.Sent(SupportSubject.OTHER, replyEmail = null), vm.uiState.status)
        }

    @Test
    fun myDataWithoutEmailAsksForTheEmailAndSendsNothing() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.MY_DATA)
            vm.fill(email = "")

            vm.onSend()
            runCurrent()

            assertEquals(SupportFieldError.EMAIL_REQUIRED, vm.uiState.emailError)
            assertEquals(SupportField.EMAIL, vm.uiState.focusRequest)
            assertTrue(sender.sent.isEmpty())

            // Trocar para Ajuda tira o pedido de e-mail; o envio sai sem ele.
            vm.onSubjectChange(SupportSubject.HELP)
            assertNull(vm.uiState.emailError)
            vm.onSend()
            runCurrent()
            assertEquals(SupportMessage(SupportSubject.HELP, MESSAGE, replyEmail = null), sender.sent.single())
        }

    @Test
    fun theFieldErrorGoesAwayWhenTheStudentChangesTheField() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill(message = "", email = "ana")
            vm.onSend()

            vm.onMessageChange("A")
            assertNull(vm.uiState.messageError)
            assertEquals(SupportFieldError.EMAIL_INVALID, vm.uiState.emailError)

            vm.onEmailChange("ana@exemplo.com")
            assertNull(vm.uiState.emailError)
        }

    @Test
    fun sendsTheTrimmedTextShowsSendingAndThenTheConfirmationWithTheEmail() =
        runTest(mainRule.testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            sender.gate = gate
            val vm = viewModel()
            vm.open(SupportOrigin.MY_DATA)
            vm.fill(message = "  $MESSAGE \n", email = " $EMAIL ")

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Sending, vm.uiState.status)
            assertTrue(vm.uiState.sending)
            // Enquanto sai: campos e assunto travados, o voltar também, e um segundo toque não envia de novo.
            vm.onMessageChange("outro texto")
            vm.onSubjectChange(SupportSubject.OTHER)
            vm.onSend()
            assertFalse(vm.onLeave())
            assertEquals("  $MESSAGE \n", vm.uiState.message)
            assertEquals(SupportSubject.MY_DATA, vm.uiState.subject)

            gate.complete(Unit)
            runCurrent()

            assertEquals(SupportMessage(SupportSubject.MY_DATA, MESSAGE, EMAIL), sender.sent.single())
            assertEquals(SupportStatus.Sent(SupportSubject.MY_DATA, EMAIL), vm.uiState.status)
            assertEquals("", vm.uiState.message)
            assertEquals("", vm.uiState.email)
        }

    @Test
    fun serverErrorKeepsSubjectTextAndEmailAndTryAgainSendsTheSameMessage() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.Failed
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.onSubjectChange(SupportSubject.OTHER)
            vm.fill()

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Failed(SupportFailure.ERROR), vm.uiState.status)
            assertEquals(SupportSubject.OTHER, vm.uiState.subject)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)
            assertEquals(SupportDraft(SupportSubject.OTHER, MESSAGE, EMAIL), drafts.saved)
            assertEquals(0, drafts.clears)

            vm.onSend()
            runCurrent()

            assertEquals(2, sender.sent.size)
            assertEquals(sender.sent[0], sender.sent[1])
            assertEquals(SupportStatus.Sent(SupportSubject.OTHER, EMAIL), vm.uiState.status)
        }

    @Test
    fun withoutNetworkTheTextStaysAndTheScreenSaysWhatToDo() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.Offline
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill()

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Failed(SupportFailure.OFFLINE), vm.uiState.status)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)
            assertEquals(SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL), drafts.saved)
        }

    @Test
    fun rateLimitKeepsTheTextAndExplainsTheLimit() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.RateLimited
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill()

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Failed(SupportFailure.RATE_LIMITED), vm.uiState.status)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)
        }

    @Test
    fun serverPointerAtTheEmailMarksTheEmailField() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.Invalid(setOf(SupportField.EMAIL))
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill()

            vm.onSend()
            runCurrent()

            assertEquals(SupportStatus.Editing, vm.uiState.status)
            assertEquals(SupportFieldError.EMAIL_INVALID, vm.uiState.emailError)
            assertNull(vm.uiState.messageError)
            assertEquals(SupportField.EMAIL, vm.uiState.focusRequest)
            assertEquals(MESSAGE, vm.uiState.message)
        }

    @Test
    fun serverPointerAtTheBodyMarksTheMessageField() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.Invalid(setOf(SupportField.MESSAGE, SupportField.EMAIL))
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill()

            vm.onSend()
            runCurrent()

            assertEquals(SupportFieldError.MESSAGE_TOO_LONG, vm.uiState.messageError)
            assertEquals(SupportFieldError.EMAIL_INVALID, vm.uiState.emailError)
            assertEquals(SupportField.MESSAGE, vm.uiState.focusRequest)
        }

    @Test
    fun theMessageStopsAt2000CharactersCountingEmojiAsOne() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            val emoji = "🌙" // lua, um ponto de código em dois `Char`
            vm.onMessageChange(emoji.repeat(SupportMessageRules.BODY_MAX_CODE_POINTS + 5))

            val message = vm.uiState.message
            assertEquals(SupportMessageRules.BODY_MAX_CODE_POINTS, message.codePointCount(0, message.length))
            assertEquals(SupportMessageRules.BODY_MAX_CODE_POINTS * 2, message.length)
            assertEquals(0, vm.uiState.remaining)

            vm.onMessageChange("a".repeat(SupportMessageRules.BODY_MAX_CODE_POINTS - 200))
            assertEquals(200, vm.uiState.remaining)
        }

    @Test
    fun theEmailStopsAt254Characters() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.onEmailChange("a".repeat(300) + "@exemplo.com")

            assertEquals(SupportMessageRules.EMAIL_MAX_CODE_POINTS, vm.uiState.email.length)
        }

    @Test
    fun everyChangeIsKeptAsDraftWithoutAnyDialogAndLeavingKeepsIt() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            runCurrent()
            vm.open(SupportOrigin.HELP)

            vm.onMessageChange("O áudio")
            assertEquals(SupportDraft(SupportSubject.HELP, "O áudio", ""), drafts.saved)
            vm.onEmailChange("ana@")
            vm.onSubjectChange(SupportSubject.OTHER)
            assertEquals(SupportDraft(SupportSubject.OTHER, "O áudio", "ana@"), drafts.saved)

            // Sair não pergunta nada e não apaga.
            assertTrue(vm.onLeave())
            assertEquals(SupportDraft(SupportSubject.OTHER, "O áudio", "ana@"), drafts.saved)
            assertEquals("O áudio", vm.uiState.message)
        }

    @Test
    fun afterTheProcessIsKilledTheDraftComesBack() =
        runTest(mainRule.testDispatcher) {
            drafts.saved = SupportDraft(SupportSubject.OTHER, MESSAGE, EMAIL)

            // Um ViewModel novo, como no processo que o sistema recria: a tela restaurada mostra o rascunho.
            val vm = viewModel()
            runCurrent()

            assertEquals(SupportSubject.OTHER, vm.uiState.subject)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)
        }

    @Test
    fun openingFromAnOriginKeepsTheDraftTextWithTheSubjectOfTheOrigin() =
        runTest(mainRule.testDispatcher) {
            drafts.saved = SupportDraft(SupportSubject.OTHER, MESSAGE, EMAIL)
            val vm = viewModel()
            runCurrent()

            vm.open(SupportOrigin.MY_DATA)

            assertEquals(SupportSubject.MY_DATA, vm.uiState.subject)
            assertEquals(MESSAGE, vm.uiState.message)
            assertEquals(EMAIL, vm.uiState.email)
        }

    @Test
    fun textTypedBeforeTheDraftIsReadIsNotReplaced() =
        runTest(mainRule.testDispatcher) {
            drafts.saved = SupportDraft(SupportSubject.OTHER, "antigo", "")
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.onMessageChange("novo")

            runCurrent()

            assertEquals("novo", vm.uiState.message)
            assertEquals(SupportSubject.HELP, vm.uiState.subject)
        }

    @Test
    fun aSuccessfulSendClearsTheDraftAndTheNextVisitStartsEmpty() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill()
            assertEquals(SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL), drafts.saved)

            vm.onSend()
            runCurrent()

            assertNull(drafts.saved)
            assertEquals(1, drafts.clears)
            assertTrue(vm.onLeave())
            vm.open(SupportOrigin.MY_DATA)
            assertEquals(SupportUiState(subject = SupportSubject.MY_DATA), vm.uiState)
            // Um ViewModel novo também não acha rascunho.
            val next = viewModel()
            runCurrent()
            assertEquals("", next.uiState.message)
        }

    @Test
    fun theStudentTextAndEmailNeverShowInToString() =
        runTest(mainRule.testDispatcher) {
            sender.results += SupportSendResult.Failed
            val vm = viewModel()
            vm.open(SupportOrigin.HELP)
            vm.fill(message = SECRET_TEXT, email = SECRET_EMAIL)
            vm.onSend()
            runCurrent()

            val printed =
                listOf(
                    vm.uiState.toString(),
                    sender.sent.single().toString(),
                    sender.sent
                        .single()
                        .toRequest()
                        .toString(),
                    SupportMessageRequestDto("help", SECRET_TEXT, SECRET_EMAIL).toString(),
                    SupportDraft(SupportSubject.HELP, SECRET_TEXT, SECRET_EMAIL).toString(),
                    SupportStatus.Sent(SupportSubject.HELP, SECRET_EMAIL).toString(),
                )
            printed.forEach { text ->
                assertFalse(text, SECRET_TEXT in text)
                assertFalse(text, SECRET_EMAIL in text)
            }
        }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
        const val SECRET_TEXT = "meu texto particular"
        const val SECRET_EMAIL = "segredo@exemplo.com"
    }
}
