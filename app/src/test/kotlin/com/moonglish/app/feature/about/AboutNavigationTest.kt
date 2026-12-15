package com.moonglish.app.feature.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.links.CustomTabsLinkOpener
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.links.moonglishCustomTabColors
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeAppConfigSource
import com.moonglish.app.testing.STORE_BUILD_PRIVACY_URL
import com.moonglish.app.testing.setStoreApp
import com.moonglish.app.testing.storeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Conta, Sobre (S-25) e o navegador no app (S-29), na casca: as páginas vêm da configuração do app, abrem no Custom
 * Tabs e, ao fechar, o aluno está de volta em Sobre. Sem navegador ou sem configuração, um aviso e o app segue.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class AboutNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val opened = mutableListOf<String>()

    private fun text(id: Int) = context.getString(id)

    private fun fakeOpener(result: LinkOpenResult = LinkOpenResult.CUSTOM_TAB) =
        LinkOpener { url ->
            opened += url
            result
        }

    private fun openAbout() {
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.ABOUT).performScrollTo().performClick()
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertIsDisplayed()
    }

    @Test
    fun accountOpensAboutWithTheVersionAndBackReturnsToAccount() {
        composeRule.setStoreApp(fakeOpener())

        openAbout()
        composeRule.onNodeWithText("0.1.0 (1)").assertIsDisplayed()

        composeRule.onNodeWithTag(AboutTestTags.ABOUT_BACK).performClick()
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.ABOUT).assertExists()
    }

    @Test
    fun termsPolicyAndTakedownOpenTheServerAddressesAndAboutStaysUnderneath() {
        composeRule.setStoreApp(fakeOpener())
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).performClick()
        composeRule.onNodeWithTag(AboutTestTags.TAKEDOWN).performScrollTo().performClick()

        assertEquals(
            listOf(
                "https://moonglish.example/termos",
                "https://moonglish.example/privacidade",
                "https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo",
            ),
            opened,
        )
        // O Custom Tabs fica por cima da Activity; fechar volta para a mesma tela, Sobre.
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertExists()
    }

    @Test
    fun termsOpenInCustomTabsWithTheThemeToolbar() {
        val started = mutableListOf<Intent>()
        val opener =
            CustomTabsLinkOpener(
                colors = moonglishCustomTabColors(),
                startActivity = { started += it },
                customTabsPackage = { BROWSER },
            )
        composeRule.setStoreApp(opener)
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()

        val intent = started.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://moonglish.example/termos", intent.dataString)
        assertEquals(BROWSER, intent.`package`)
        // Extra de sessão do Custom Tabs: o navegador abre a página dentro do app, com o voltar para Sobre.
        assertTrue(intent.hasExtra(CustomTabsIntent.EXTRA_SESSION))
        assertEquals(CustomTabsIntent.COLOR_SCHEME_SYSTEM, intent.getIntExtra(CustomTabsIntent.EXTRA_COLOR_SCHEME, -1))
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertIsDisplayed()
    }

    @Test
    fun withoutCustomTabsSupportTheRegularBrowserOpensThePage() {
        val started = mutableListOf<Intent>()
        val opener =
            CustomTabsLinkOpener(
                colors = moonglishCustomTabColors(),
                startActivity = { started += it },
                customTabsPackage = { null },
            )
        composeRule.setStoreApp(opener)
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TAKEDOWN).performScrollTo().performClick()

        val intent = started.single()
        assertEquals("https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo", intent.dataString)
        assertNotNull(intent.categories)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
    }

    @Test
    fun withoutAnyBrowserTheAppShowsTheMessageAndStaysOnAbout() {
        val opener =
            CustomTabsLinkOpener(
                colors = moonglishCustomTabColors(),
                startActivity = { throw ActivityNotFoundException("sem navegador") },
                customTabsPackage = { null },
            )
        composeRule.setStoreApp(opener)
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()

        composeRule.onNodeWithText(text(R.string.web_no_browser)).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertIsDisplayed()
    }

    @Test
    fun policyWithoutBrowserKeepsItsOwnMessage() {
        composeRule.setStoreApp(fakeOpener(LinkOpenResult.NO_APP))
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).performClick()

        composeRule.onNodeWithText(text(R.string.account_privacy_no_browser)).assertIsDisplayed()
    }

    @Test
    fun nullAddressFromTheServerHidesOnlyThatItem() {
        composeRule.setStoreApp(fakeOpener(), storeConfig { copy(contentRemovalUrl = null) })
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TAKEDOWN).assertDoesNotExist()
        composeRule.onNodeWithTag(AboutTestTags.TERMS).assertExists()
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).assertExists()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES).assertExists()
    }

    @Test
    fun itemComesBackWhenTheNextConfigBringsTheAddress() {
        val source = storeConfig { copy(termsUrl = null) }
        composeRule.setStoreApp(fakeOpener(), source)
        openAbout()
        composeRule.onNodeWithTag(AboutTestTags.TERMS).assertDoesNotExist()

        source.config.value = source.config.value?.copy(termsUrl = "https://moonglish.example/termos-v2")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()
        assertEquals(listOf("https://moonglish.example/termos-v2"), opened)
    }

    @Test
    fun neverReceivedConfigShowsTheItemsAndTheTapSaysThePageIsUnavailable() {
        val source = FakeAppConfigSource(initial = null)
        composeRule.setStoreApp(fakeOpener(), source)
        openAbout()

        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()

        assertTrue(opened.isEmpty())
        composeRule.onNodeWithText(text(R.string.web_unavailable)).assertIsDisplayed()
        // O toque busca a configuração de novo, sem travar nada.
        assertEquals(1, source.refreshRequests)
        // A Política tem o endereço do build até a configuração chegar.
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).performClick()
        assertEquals(listOf(STORE_BUILD_PRIVACY_URL), opened)
    }

    private companion object {
        const val BROWSER = "com.example.browser"
    }
}
