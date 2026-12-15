package com.moonglish.app.feature.about

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.testing.STORE_TEST_VERSION
import com.moonglish.app.testing.hasTextLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** S-25 Sobre (telas da loja, estados.md seção 8): itens, `null` que esconde (P-D2), TalkBack e fonte grande. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class AboutScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val taps = mutableListOf<String>()

    private fun text(id: Int) = context.getString(id)

    private fun setContent(
        fontScale: Float = 1f,
        terms: Boolean = true,
        privacy: Boolean = true,
        takedown: Boolean = true,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    AboutScreen(
                        version = STORE_TEST_VERSION,
                        onBack = { taps += "voltar" },
                        onOpenTerms = if (terms) ({ taps += "termos" }) else null,
                        onOpenPrivacyPolicy = if (privacy) ({ taps += "política" }) else null,
                        onOpenContentRemoval = if (takedown) ({ taps += "remoção" }) else null,
                        onOpenLicenses = { taps += "licenças" },
                    )
                }
            }
        }
    }

    @Test
    fun showsTheVersionAndTheLinksInTheDesignOrder() {
        setContent()

        composeRule.onNodeWithText(text(R.string.about_title)).assert(isHeading())
        composeRule
            .onNodeWithTag(AboutTestTags.VERSION)
            .assert(hasTextLabel(text(R.string.about_version_title)))
            .assert(hasTextLabel("0.1.0 (1)"))
        val order =
            listOf(AboutTestTags.VERSION, AboutTestTags.TERMS, AboutTestTags.PRIVACY_POLICY, AboutTestTags.TAKEDOWN, AboutTestTags.LICENSES)
                .map {
                    composeRule
                        .onNodeWithTag(it)
                        .performScrollTo()
                        .getUnclippedBoundsInRoot()
                        .top.value
                }
        assertEquals(order.sorted(), order)
        composeRule.onNodeWithTag(AboutTestTags.TERMS).assert(hasTextLabel(text(R.string.about_terms)))
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).assert(hasTextLabel(text(R.string.account_privacy_link)))
        composeRule.onNodeWithTag(AboutTestTags.LICENSES).assert(hasTextLabel(text(R.string.about_licenses)))
    }

    @Test
    fun eachLinkReportsItsTapAndTheBackHasALabel() {
        setContent()

        listOf(AboutTestTags.TERMS, AboutTestTags.PRIVACY_POLICY, AboutTestTags.TAKEDOWN, AboutTestTags.LICENSES).forEach {
            composeRule.onNodeWithTag(it).performScrollTo().performClick()
        }
        composeRule
            .onNodeWithTag(AboutTestTags.ABOUT_BACK)
            .assert(hasContentDescription(text(R.string.about_back_a11y)))
            .performClick()

        assertEquals(listOf("termos", "política", "remoção", "licenças", "voltar"), taps)
    }

    @Test
    fun nullAddressHidesOnlyItsItem() {
        setContent(terms = false)

        composeRule.onNodeWithTag(AboutTestTags.TERMS).assertDoesNotExist()
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).assertExists()
        composeRule.onNodeWithTag(AboutTestTags.TAKEDOWN).assertExists()
        composeRule.onNodeWithTag(AboutTestTags.VERSION).assertExists()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES).assertExists()
    }

    @Test
    fun withEveryAddressNullTheVersionAndLicensesStay() {
        setContent(terms = false, privacy = false, takedown = false)

        composeRule.onNodeWithTag(AboutTestTags.VERSION).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.TERMS).assertDoesNotExist()
        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).assertDoesNotExist()
        composeRule.onNodeWithTag(AboutTestTags.TAKEDOWN).assertDoesNotExist()
    }

    @Test
    fun talkBackReadsEachRowAsOneButtonWithTitleAndSupportingText() {
        setContent()

        composeRule
            .onNodeWithTag(AboutTestTags.TAKEDOWN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasTextLabel(text(R.string.about_takedown)))
            .assert(hasTextLabel(text(R.string.about_takedown_body)))
        // A versão é só informação: um elemento, sem função de botão.
        val version = composeRule.onNodeWithTag(AboutTestTags.VERSION).fetchSemanticsNode()
        assertFalse(version.config.contains(SemanticsActions.OnClick))
        assertFalse(version.config.contains(SemanticsProperties.Role))
        composeRule.onNode(hasText(text(R.string.about_title)) and isHeading()).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.about_title)),
        )
    }

    @Test
    fun rowsAreAtLeast48dpAndDoNotClipWithLargeFont() {
        setContent(fontScale = 2f)

        mapOf(
            AboutTestTags.VERSION to listOf(R.string.about_version_title),
            AboutTestTags.TERMS to listOf(R.string.about_terms),
            AboutTestTags.PRIVACY_POLICY to listOf(R.string.account_privacy_link),
            AboutTestTags.TAKEDOWN to listOf(R.string.about_takedown, R.string.about_takedown_body),
            AboutTestTags.LICENSES to listOf(R.string.about_licenses),
        ).forEach { (tag, texts) ->
            val row =
                composeRule
                    .onNodeWithTag(tag)
                    .performScrollTo()
                    .assertHeightIsAtLeast(MoonglishSize.touchMin)
                    .getUnclippedBoundsInRoot()
            // Título e apoio quebram linha e cabem inteiros na linha, que cresce com eles.
            texts.forEach { id ->
                val bounds = composeRule.onNodeWithText(text(id), useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("$tag cortou \"${text(id)}\"", bounds.top >= row.top && bounds.bottom <= row.bottom)
            }
        }
        composeRule.onNodeWithTag(AboutTestTags.ABOUT_BACK).assertHeightIsAtLeast(MoonglishSize.touchMin)
        // O título da tela quebra linha em vez de cortar.
        composeRule.onNode(hasText(text(R.string.about_title)) and isHeading()).assertIsDisplayed()
    }
}
