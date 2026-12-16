package com.moonglish.app.feature.support

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.support.SupportDraft
import com.moonglish.app.data.support.SupportMessage
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeSupportDrafts
import com.moonglish.app.testing.FakeSupportSender
import com.moonglish.app.testing.setStoreApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O pedido de dados na S-22 (grupo Privacidade e dados da Conta; spec H3; estados.md seções 4, 5 e 7; P3 B): a linha
 * "Pedir cópia ou correção dos meus dados" fica entre a Análise de uso e a Política, lida como um botão de 48 dp, e
 * abre a S-24 com Meus dados escolhido, o prazo de 15 dias e o e-mail obrigatório; a confirmação volta para a Conta.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class DataRequestNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sender = FakeSupportSender()
    private val drafts = FakeSupportDrafts()

    private fun text(id: Int) = context.getString(id)

    private fun showAccount() {
        composeRule.setStoreApp(
            linkOpener = { LinkOpenResult.CUSTOM_TAB },
            supportViewModel = SupportViewModel(sender = sender, drafts = drafts),
        )
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
    }

    private fun openDataRequest() {
        showAccount()
        composeRule.onNodeWithTag(AccountTestTags.DATA_REQUEST).performScrollTo().performClick()
        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun theDataRequestRowIsInThePrivacyGroupBetweenAnalyticsAndThePolicyAsOneButton() {
        showAccount()

        val row = composeRule.onNodeWithTag(AccountTestTags.DATA_REQUEST).performScrollTo()
        row.assertHeightIsAtLeast(MoonglishSize.touchMin)
        val node = row.fetchSemanticsNode()
        assertEquals(
            listOf(text(R.string.account_data_request_title), text(R.string.account_data_request_body)),
            node.config.getOrNull(SemanticsProperties.Text)?.map { it.text },
        )
        assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        // Com o topo da Conta com rosto (componentes 04d), a Política pode ficar fora da janela: posições sem o corte.
        val bounds = row.getUnclippedBoundsInRoot()
        val header = composeRule.onNodeWithText(text(R.string.account_privacy_section)).getUnclippedBoundsInRoot()
        val analytics = composeRule.onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE).getUnclippedBoundsInRoot()
        val policy = composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).getUnclippedBoundsInRoot()
        assertTrue("no grupo Privacidade e dados", bounds.top > header.bottom)
        assertTrue("depois da Análise de uso", bounds.top >= analytics.bottom)
        assertTrue("antes da Política", bounds.bottom <= policy.top)
    }

    @Test
    fun theRowOpensTheFormWithMyDataChosenThe15DayDeadlineAndTheRequiredEmail() {
        openDataRequest()

        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.MY_DATA)).assertIsSelected()
        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.HELP)).assertIsNotSelected()
        composeRule.onNodeWithTag(SupportTestTags.DEADLINE).performScrollTo().assert(hasText(text(R.string.support_deadline_my_data)))
        composeRule.onNodeWithText(text(R.string.support_email_label_required)).assertExists()
        composeRule.onNodeWithText(text(R.string.support_email_helper_my_data)).assertExists()
    }

    @Test
    fun withoutEmailTheRequestAsksForItAndWithItTheConfirmationSays15DaysAndGoesBackToAccount() {
        openDataRequest()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).performTextInput(MESSAGE)
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()

        composeRule
            .onNodeWithTag(SupportTestTags.EMAIL)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, text(R.string.support_field_email_required)))
        assertTrue(sender.sent.isEmpty())

        composeRule.onNodeWithTag(SupportTestTags.EMAIL).performTextInput(EMAIL)
        composeRule.onNodeWithTag(SupportTestTags.SEND).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(SupportMessage(SupportSubject.MY_DATA, MESSAGE, EMAIL), sender.sent.single())
        composeRule.onNodeWithText(context.getString(R.string.support_sent_body_my_data, EMAIL)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(SupportTestTags.SENT_BACK)
            .assert(hasText(text(R.string.support_sent_back_account)))
            .performClick()
        composeRule.onNodeWithTag(SupportTestTags.SCREEN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.DATA_REQUEST).assertExists()
    }

    @Test
    fun aDraftStartedInHelpComesBackWithMyDataChosen() {
        drafts.saved = SupportDraft(SupportSubject.HELP, MESSAGE, "")

        openDataRequest()

        composeRule.onNodeWithTag(SupportTestTags.subject(SupportSubject.MY_DATA)).assertIsSelected()
        composeRule.onNodeWithTag(SupportTestTags.MESSAGE).assert(hasText(MESSAGE))
    }

    private companion object {
        const val MESSAGE = "Quero uma cópia dos meus dados."
        const val EMAIL = "ana.souza@exemplo.com"
    }
}
