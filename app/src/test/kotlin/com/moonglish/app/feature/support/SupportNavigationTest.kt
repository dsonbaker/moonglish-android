package com.moonglish.app.feature.support

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.support.SupportDraft
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeSupportDrafts
import com.moonglish.app.testing.FakeSupportSender
import com.moonglish.app.testing.setStoreApp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A S-24 na casca (spec H2 "Sair com texto", P7 A; estados.md seção 7): sair com texto guarda o rascunho sem diálogo e
 * ele volta na próxima visita; o voltar do sistema fica travado durante o envio; depois da confirmação, o botão volta
 * à Ajuda e a próxima visita começa vazia.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SupportNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sender = FakeSupportSender()
    private val drafts = FakeSupportDrafts()

    private fun openSupportFromHelp() {
        composeRule.setStoreApp(
            linkOpener = { LinkOpenResult.CUSTOM_TAB },
            supportViewModel = SupportViewModel(sender = sender, drafts = drafts),
        )
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.HELP).performScrollTo().performClick()
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).performClick()
        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertIsDisplayed()
    }

    private fun type() {
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextInput(MESSAGE)
        composeRule.onNodeWithTag(SupportTestTags.EMAIL).performTextInput(EMAIL)
    }

    /** O voltar do sistema, pelo `OnBackPressedDispatcher` da Activity, o mesmo caminho do gesto e do botão do celular. */
    private fun systemBack() {
        composeRule.runOnUiThread(composeRule.activity.onBackPressedDispatcher::onBackPressed)
        composeRule.waitForIdle()
    }

    @Test
    fun leavingWithTextKeepsTheDraftWithoutAnyDialogAndItComesBack() {
        openSupportFromHelp()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.OTHER)).performClick()
        type()

        systemBack()

        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertDoesNotExist()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
        assertEquals(SupportDraft(SupportSubject.OTHER, MESSAGE, EMAIL), drafts.saved)
        assertEquals(0, sender.sent.size)

        // A próxima visita traz o texto e o e-mail; o assunto é o da origem.
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).performClick()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(hasText(MESSAGE))
        composeRule.onNodeWithTag(SupportTestTags.EMAIL).assert(hasText(EMAIL))
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.HELP)).assertIsSelected()
    }

    @Test
    fun theBarBackAlsoKeepsTheDraft() {
        openSupportFromHelp()
        type()

        composeRule.onNodeWithTag(SupportTestTags.BACK).performClick()

        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
        assertEquals(SupportDraft(SupportSubject.HELP, MESSAGE, EMAIL), drafts.saved)
    }

    @Test
    fun systemBackIsLockedWhileTheMessageIsSending() {
        val gate = CompletableDeferred<Unit>()
        sender.gate = gate
        openSupportFromHelp()
        type()
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()

        systemBack()

        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertIsDisplayed()
        gate.complete(Unit)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SupportTestTags.SENT).assertIsDisplayed()
    }

    @Test
    fun afterTheConfirmationTheButtonGoesBackToHelpAndTheNextVisitIsEmpty() {
        openSupportFromHelp()
        type()
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(SupportTestTags.SENT_BACK).performClick()

        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
        assertNull(drafts.saved)
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).performClick()
        composeRule.onNodeWithTag(SupportTestTags.SENT).assertDoesNotExist()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(hasText(""))
    }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
