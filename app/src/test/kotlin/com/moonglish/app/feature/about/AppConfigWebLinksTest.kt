package com.moonglish.app.feature.about

import com.moonglish.app.links.WebLink
import com.moonglish.app.links.WebLinks
import com.moonglish.app.testing.FakeAppConfigSource
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.contractAppConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/** A configuração do app vista pelas telas: página pronta, escondida pelo `null` (P-D2) ou ainda não recebida. */
class AppConfigWebLinksTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun loadedConfigOpensEveryPageFromTheServer() {
        val links = WebLinks.from(contractAppConfig(), FALLBACK)

        assertEquals(WebLink.Ready("https://moonglish.example/privacidade"), links.privacyPolicy)
        assertEquals(WebLink.Ready("https://moonglish.example/termos"), links.terms)
        assertEquals(WebLink.Ready("https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo"), links.contentRemoval)
    }

    @Test
    fun nullAddressHidesOnlyThatItem() {
        val links = WebLinks.from(contractAppConfig().copy(termsUrl = null), FALLBACK)

        assertEquals(WebLink.Hidden, links.terms)
        assertEquals(WebLink.Ready("https://moonglish.example/privacidade"), links.privacyPolicy)
        assertEquals(WebLink.Ready("https://moonglish.example/exclusao-e-remocao#remocao-de-conteudo"), links.contentRemoval)
    }

    @Test
    fun nullPrivacyPolicyHidesItEvenWithTheBuildAddress() {
        val links = WebLinks.from(contractAppConfig().copy(privacyPolicyUrl = null), FALLBACK)

        assertEquals(WebLink.Hidden, links.privacyPolicy)
        // O consentimento (S-40) sempre leva o link: sem o do servidor, vale o do build.
        assertEquals(FALLBACK, links.privacyPolicyUrlOr(FALLBACK))
    }

    @Test
    fun neverReceivedConfigShowsTheItemsAndKeepsTheBuildPolicy() {
        val links = WebLinks.from(null, FALLBACK)

        assertEquals(WebLink.Ready(FALLBACK), links.privacyPolicy)
        assertEquals(WebLink.NotLoaded, links.terms)
        assertEquals(WebLink.NotLoaded, links.contentRemoval)
    }

    @Test
    fun buildPolicyThatIsNotHttpsIsNotOpened() {
        assertEquals(WebLink.NotLoaded, WebLinks.from(null, "http://example.com/politica").privacyPolicy)
    }

    @Test
    fun viewModelFollowsTheConfigAndAsksForANewFetch() =
        runTest(mainDispatcher.testDispatcher) {
            val source = FakeAppConfigSource()
            val viewModel = AppConfigViewModel(source)
            assertEquals(WebLink.NotLoaded, WebLinks.from(viewModel.config.value, FALLBACK).terms)

            source.config.value = contractAppConfig().copy(contentRemovalUrl = null)
            val links = WebLinks.from(viewModel.config.value, FALLBACK)
            assertEquals(WebLink.Ready("https://moonglish.example/termos"), links.terms)
            assertEquals(WebLink.Hidden, links.contentRemoval)

            viewModel.refresh()
            assertEquals(1, source.refreshRequests)
        }

    @Test
    fun readyLinkDoesNotPrintTheAddress() {
        assertFalse(WebLink.Ready("https://moonglish.example/termos").toString().contains("moonglish.example"))
    }

    private companion object {
        const val FALLBACK = "https://example.com/teste/privacidade"
    }
}
