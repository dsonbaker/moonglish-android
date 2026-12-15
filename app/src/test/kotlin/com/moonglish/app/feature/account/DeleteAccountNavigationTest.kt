package com.moonglish.app.feature.account

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppRestarter
import com.moonglish.app.R
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.account.LocalDataWiper
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.setStoreApp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A Conta leva à S-27 (telas-da-loja/estados.md, seção 4): "Excluir conta e dados" é a última linha, num grupo só dela,
 * com título e apoio lidos juntos e alvo de 48 dp. Na S-27, o voltar do sistema fica travado enquanto exclui; depois
 * de um erro, sair e voltar pede a confirmação de novo.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class DeleteAccountNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private val results = ArrayDeque<AccountDeletionResult>()
    private var gate: CompletableDeferred<Unit>? = null
    private var requests = 0

    private val viewModel =
        DeleteAccountViewModel(
            deletion =
                AccountDeletion {
                    requests++
                    gate?.await()
                    results.removeFirstOrNull() ?: AccountDeletionResult.Failed(offline = false)
                },
            wipe = LocalDataWiper {},
            restarter = AppRestarter {},
        )

    private fun openDeleteAccount() {
        composeRule.setStoreApp(linkOpener = { LinkOpenResult.CUSTOM_TAB }, deleteAccountViewModel = viewModel)
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.DELETE).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN).assertIsDisplayed()
    }

    private fun systemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun confirm() {
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.CONFIRM).performClick()
    }

    @Test
    fun theDeleteRowIsLastInItsOwnGroupReadAsOneButtonOf48dp() {
        composeRule.setStoreApp(linkOpener = { LinkOpenResult.CUSTOM_TAB }, deleteAccountViewModel = viewModel)
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()

        val row = composeRule.onNodeWithTag(AccountTestTags.DELETE).performScrollTo()
        row.assertHeightIsAtLeast(MoonglishSize.touchMin)
        val node = row.fetchSemanticsNode()
        assertEquals(
            listOf(text(R.string.account_delete_title), text(R.string.account_delete_body)),
            node.config.getOrNull(SemanticsProperties.Text)?.map { it.text },
        )
        val about = composeRule.onNodeWithTag(AccountTestTags.ABOUT).fetchSemanticsNode()
        assertTrue("depois de Sobre", node.boundsInRoot.top > about.boundsInRoot.bottom)
        // Grupo próprio, sem cabeçalho: o respiro entre grupos da Conta (space.sm), não a divisória de dentro de um grupo.
        val gapDp = (node.boundsInRoot.top - about.boundsInRoot.bottom) / context.resources.displayMetrics.density
        assertTrue("grupo separado: $gapDp dp", gapDp >= MoonglishSpacing.sm.value)
    }

    @Test
    fun theRowOpensS27AndBackReturnsToTheAccount() {
        openDeleteAccount()

        composeRule.onNodeWithTag(DeleteAccountTestTags.BACK).performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.DELETE).assertExists()
        assertEquals(0, requests)
    }

    @Test
    fun systemBackIsLockedWhileDeleting() {
        gate = CompletableDeferred()
        openDeleteAccount()
        confirm()

        systemBack()

        composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN).assertIsDisplayed()
        gate?.complete(Unit)
    }

    @Test
    fun leavingAfterAnErrorAndComingBackAsksForTheConfirmationAgain() {
        openDeleteAccount()
        confirm()
        composeRule.onNodeWithTag(DeleteAccountTestTags.ERROR).assertExists()

        systemBack()
        composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.DELETE).performScrollTo().performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.ERROR).assertDoesNotExist()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.DIALOG).assertIsDisplayed()
        assertEquals(1, requests)
    }
}
