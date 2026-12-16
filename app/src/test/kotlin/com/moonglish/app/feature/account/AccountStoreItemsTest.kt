package com.moonglish.app.feature.account

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import com.moonglish.app.feature.about.AboutTestTags
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.hasTextLabel
import com.moonglish.app.testing.setStoreApp
import com.moonglish.app.testing.storeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * S-08 Conta nas telas da loja (estados.md, seção 4): o grupo "Ajuda e informações" com "Sobre", o grupo "Privacidade
 * e dados" (P2 A), sem o aviso "Conta chega em breve" (P5 A), e a Política escondida pelo `null` (P-D2).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class AccountStoreItemsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var aboutOpened = 0

    private fun text(id: Int) = context.getString(id)

    private fun setAccount(
        fontScale: Float = 1f,
        onOpenPrivacyPolicy: (() -> Unit)? = {},
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    AccountScreen(
                        dailyGoal = 3,
                        onDailyGoalChange = {},
                        analyticsEnabled = false,
                        onAnalyticsToggle = {},
                        onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                        onOpenAbout = { aboutOpened++ },
                    )
                }
            }
        }
    }

    @Test
    fun infoGroupWithAboutComesAfterPrivacyAndData() {
        setAccount()

        composeRule.onNode(hasText(text(R.string.account_privacy_section)) and isHeading()).assertExists()
        composeRule
            .onNode(hasText(text(R.string.account_info_section)) and isHeading())
            .performScrollTo()
            .assertIsDisplayed()
        // Com o topo da Conta com rosto (componentes 04d), a tela rola: as posições são lidas na mesma rolagem.
        val about =
            composeRule
                .onNodeWithTag(AccountTestTags.ABOUT)
                .performScrollTo()
                .getUnclippedBoundsInRoot()
                .top
        val privacyHeader = composeRule.onNodeWithText(text(R.string.account_privacy_section)).getUnclippedBoundsInRoot().top
        val infoHeader = composeRule.onNodeWithText(text(R.string.account_info_section)).getUnclippedBoundsInRoot().top
        assertTrue(privacyHeader < infoHeader)
        assertTrue(infoHeader < about)
    }

    @Test
    fun aboutIsOneButtonReadWithTitleAndSupportingTextAndOpensS25() {
        setAccount()

        composeRule
            .onNodeWithTag(AccountTestTags.ABOUT)
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasTextLabel(text(R.string.account_about_title)))
            .assert(hasTextLabel(text(R.string.account_about_body)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()

        assertEquals(1, aboutOpened)
    }

    @Test
    fun theComingSoonNoticeIsGone() {
        setAccount()

        composeRule.onNodeWithTag(ComingSoonTestTags.TODAY_ACTION).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.soon_action_today)).assertDoesNotExist()
    }

    @Test
    fun nullPrivacyPolicyHidesOnlyItsRow() {
        setAccount(onOpenPrivacyPolicy = null)

        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE).assertExists()
        composeRule.onNodeWithTag(AccountTestTags.ABOUT).assertExists()
    }

    @Test
    fun withLargeFontTheAboutRowGrowsInsteadOfClipping() {
        setAccount(fontScale = 2f)

        val row =
            composeRule
                .onNodeWithTag(AccountTestTags.ABOUT)
                .performScrollTo()
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
                .getUnclippedBoundsInRoot()
        listOf(R.string.account_about_title, R.string.account_about_body).forEach { id ->
            val bounds = composeRule.onNodeWithText(text(id), useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("cortou \"${text(id)}\"", bounds.top >= row.top && bounds.bottom <= row.bottom)
        }
    }

    @Test
    fun inTheAppNullPolicyFromTheServerHidesTheRowInAccountAndAbout() {
        val opened = mutableListOf<String>()
        composeRule.setStoreApp(
            LinkOpener {
                opened += it
                LinkOpenResult.CUSTOM_TAB
            },
            storeConfig { copy(privacyPolicyUrl = null) },
        )

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.ABOUT).performScrollTo().performClick()

        composeRule.onNodeWithTag(AboutTestTags.PRIVACY_POLICY).assertDoesNotExist()
        composeRule.onNodeWithTag(AboutTestTags.TERMS).performClick()
        assertEquals(listOf("https://moonglish.example/termos"), opened)
    }

    @Test
    fun inTheAppThePolicyRowOpensTheServerAddress() {
        val opened = mutableListOf<String>()
        composeRule.setStoreApp(
            LinkOpener {
                opened += it
                LinkOpenResult.CUSTOM_TAB
            },
        )

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).performScrollTo().performClick()

        assertEquals(listOf("https://moonglish.example/privacidade"), opened)
    }
}
