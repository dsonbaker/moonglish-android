package com.moonglish.app.feature.support

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.links.EmailOpenResult
import com.moonglish.app.links.EmailOpener
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeAppConfigSource
import com.moonglish.app.testing.setStoreApp
import com.moonglish.app.testing.storeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Conta e S-23 Ajuda na casca (spec H2 "Ajuda"; estados.md seções 4 e 6; P-D2): "Ajuda" no grupo "Ajuda e
 * informações", antes de Sobre; a S-23 com Perguntas frequentes (S-29), "Falar com o suporte" (S-24 com Ajuda) e o
 * e-mail do suporte em texto; endereço ou e-mail `null` esconde só o item dele.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class HelpNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val opened = mutableListOf<String>()
    private val emails = mutableListOf<String>()

    private fun text(id: Int) = context.getString(id)

    private fun linkOpener(result: LinkOpenResult = LinkOpenResult.CUSTOM_TAB) =
        LinkOpener { url ->
            opened += url
            result
        }

    private fun emailOpener(result: EmailOpenResult = EmailOpenResult.OPENED) =
        EmailOpener { address ->
            emails += address
            result
        }

    private fun openHelp() {
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.HELP).performScrollTo().performClick()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun helpComesBeforeAboutInTheHelpAndInformationGroup() {
        composeRule.setStoreApp(linkOpener())
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()

        // Com o topo da Conta com rosto (componentes 04d), Sobre pode ficar fora da janela: posições sem o corte.
        val help = composeRule.onNodeWithTag(AccountTestTags.HELP).performScrollTo().getUnclippedBoundsInRoot()
        val about = composeRule.onNodeWithTag(AccountTestTags.ABOUT).getUnclippedBoundsInRoot()
        val header = composeRule.onNodeWithText(text(R.string.account_info_section)).getUnclippedBoundsInRoot()

        assertTrue("Ajuda abaixo do cabeçalho", help.top >= header.bottom)
        assertTrue("Ajuda antes de Sobre", help.bottom <= about.top)
        composeRule.onNodeWithText(text(R.string.account_help_body)).assertIsDisplayed()
    }

    @Test
    fun helpShowsTheFaqTheContactAndTheSupportEmailAndBackReturnsToAccount() {
        composeRule.setStoreApp(linkOpener())

        openHelp()

        composeRule.onNodeWithText(text(R.string.help_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(HelpTestTags.FAQ).assertIsDisplayed()
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.help_contact_body)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.help_email_title)).assertIsDisplayed()
        composeRule.onNodeWithText("suporte@moonglish.example").assertIsDisplayed()

        composeRule.onNodeWithTag(HelpTestTags.BACK).performClick()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.HELP).assertExists()
    }

    @Test
    fun faqOpensTheServerAddressInTheInAppBrowserAndHelpStaysUnderneath() {
        composeRule.setStoreApp(linkOpener())
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.FAQ).performClick()

        assertEquals(listOf("https://moonglish.example/perguntas-frequentes"), opened)
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun faqWithoutBrowserShowsTheMessageAndStaysOnHelp() {
        composeRule.setStoreApp(linkOpener(LinkOpenResult.NO_APP))
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.FAQ).performClick()

        composeRule.onNodeWithText(text(R.string.web_no_browser)).assertIsDisplayed()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun nullFaqAddressHidesOnlyTheFaq() {
        composeRule.setStoreApp(linkOpener(), storeConfig { copy(faqUrl = null) })
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.FAQ).assertDoesNotExist()
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).assertExists()
        composeRule.onNodeWithTag(HelpTestTags.EMAIL).assertExists()
    }

    @Test
    fun nullSupportEmailHidesOnlyTheEmail() {
        composeRule.setStoreApp(linkOpener(), storeConfig { copy(supportEmail = null) })
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.EMAIL).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.help_email_title)).assertDoesNotExist()
        composeRule.onNodeWithTag(HelpTestTags.FAQ).assertExists()
        composeRule.onNodeWithTag(HelpTestTags.CONTACT).assertExists()
    }

    @Test
    fun neverReceivedConfigShowsTheFaqThatSaysItIsUnavailableAndNoEmail() {
        val source = FakeAppConfigSource(initial = null)
        composeRule.setStoreApp(linkOpener(), source)
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.EMAIL).assertDoesNotExist()
        composeRule.onNodeWithTag(HelpTestTags.FAQ).performClick()

        assertTrue(opened.isEmpty())
        composeRule.onNodeWithText(text(R.string.web_unavailable)).assertIsDisplayed()
        assertEquals(1, source.refreshRequests)
    }

    @Test
    fun theSupportEmailOpensTheEmailApp() {
        composeRule.setStoreApp(linkOpener(), emailOpener = emailOpener())
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.EMAIL).performClick()

        assertEquals(listOf("suporte@moonglish.example"), emails)
        composeRule.onNodeWithText(text(R.string.help_email_no_app)).assertDoesNotExist()
    }

    @Test
    fun withoutAnEmailAppTheAddressIsCopiedAndTheScreenSaysSo() {
        composeRule.setStoreApp(linkOpener(), emailOpener = emailOpener(EmailOpenResult.COPIED))
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.EMAIL).performClick()

        composeRule.onNodeWithText(text(R.string.help_email_no_app)).assertIsDisplayed()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun contactOpensTheFormWithHelpChosenAndTheConfirmationGoesBackToHelp() {
        composeRule.setStoreApp(linkOpener())
        openHelp()

        composeRule.onNodeWithTag(HelpTestTags.CONTACT).performClick()

        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.HELP)).assertIsSelected()
        composeRule.onNodeWithTag(SupportTestTags.DEADLINE).performScrollTo()
        composeRule.onNodeWithText(text(R.string.support_deadline)).assertIsDisplayed()

        composeRule.onNodeWithTag(SupportTestTags.BACK).performClick()
        composeRule.onNodeWithTag(HelpTestTags.SCREEN).assertIsDisplayed()
    }
}
