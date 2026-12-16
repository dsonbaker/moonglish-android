package com.moonglish.app.feature.support

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.support.SupportSendResult
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.feature.account.DeleteAccountTestTags
import com.moonglish.app.feature.account.DeleteAccountViewModel
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeSupportDrafts
import com.moonglish.app.testing.FakeSupportSender
import com.moonglish.app.testing.setStoreApp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ajustes do Galaxy, A5 (O10): sem rede, a faixa de erro aparece no fim do formulário de Fale com o suporte (S-24) e de
 * Excluir conta (S-27), acima do botão, que vira "Tentar de novo". Num celular baixo (360 x 640 dp), com a tela já rolada
 * até o botão para tocar nele, a faixa entrava e empurrava o botão para baixo da barra de abas. Agora a tela rola sozinha
 * até a faixa e o botão ficarem inteiros à vista, entre a barra do topo e a barra de abas, sem o aluno rolar.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp")
class FormErrorScrollTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun bounds(node: SemanticsNodeInteraction): DpRect = node.getUnclippedBoundsInRoot()

    /**
     * A faixa [errorTag] e o botão [buttonTag] inteiros na tela [screenTag]: abaixo do voltar [backTag] e acima da barra
     * de abas, sem nada cortado.
     */
    private fun assertErrorAndRetryFullyVisible(
        screenTag: String,
        backTag: String,
        errorTag: String,
        buttonTag: String,
    ) {
        composeRule.waitForIdle()
        val error = bounds(composeRule.onNodeWithTag(errorTag).assertIsDisplayed())
        val button = bounds(composeRule.onNodeWithTag(buttonTag).assertIsDisplayed())
        val back = bounds(composeRule.onNodeWithTag(backTag))
        val screen = bounds(composeRule.onNodeWithTag(screenTag))
        val tab = bounds(composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag))

        assertTrue("a tela acima da barra de abas (${screen.bottom} <= ${tab.top})", screen.bottom <= tab.top)
        assertTrue("a faixa abaixo da barra do topo (${error.top} >= ${back.bottom})", error.top >= back.bottom)
        assertTrue("o botão abaixo da faixa", button.top >= error.bottom)
        assertTrue("o botão inteiro na tela (${button.bottom} <= ${screen.bottom})", button.bottom <= screen.bottom)
        assertTrue("o botão acima da barra de abas (${button.bottom} <= ${tab.top})", button.bottom <= tab.top)
    }

    @Test
    fun supportOfflineScrollsToTheErrorAndTryAgain() {
        val sender = FakeSupportSender().apply { results.addLast(SupportSendResult.Offline) }
        composeRule.setStoreApp(
            linkOpener = { LinkOpenResult.CUSTOM_TAB },
            supportViewModel = SupportViewModel(sender = sender, drafts = FakeSupportDrafts()),
        )
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.HELP).performScrollTo().performClick()
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).performClick()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performScrollTo().performTextInput(MESSAGE)
        composeRule.onNodeWithTag(SupportTestTags.EMAIL).performScrollTo().performTextInput(EMAIL)

        // O aluno rola até "Enviar", no fim, e toca: sem rede, a faixa entra acima do botão.
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()

        assertErrorAndRetryFullyVisible(
            screenTag = SupportTestTags.SCREEN,
            backTag = SupportTestTags.BACK,
            errorTag = SupportTestTags.ERROR,
            buttonTag = SupportTestTags.SEND,
        )
    }

    @Test
    fun deleteAccountOfflineScrollsToTheErrorAndTryAgain() {
        val viewModel =
            DeleteAccountViewModel(
                deletion = { AccountDeletionResult.Failed(offline = true) },
                wipe = {},
                restarter = {},
            )
        composeRule.setStoreApp(linkOpener = { LinkOpenResult.CUSTOM_TAB }, deleteAccountViewModel = viewModel)
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.DELETE).performScrollTo().performClick()

        // O aluno rola até "Excluir conta e dados", no fim do texto, toca e confirma: sem rede, a faixa entra acima do botão.
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.CONFIRM).performClick()

        assertErrorAndRetryFullyVisible(
            screenTag = DeleteAccountTestTags.SCREEN,
            backTag = DeleteAccountTestTags.BACK,
            errorTag = DeleteAccountTestTags.ERROR,
            buttonTag = DeleteAccountTestTags.BUTTON,
        )
    }

    private companion object {
        const val MESSAGE = "O áudio da lição 12 não toca."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
