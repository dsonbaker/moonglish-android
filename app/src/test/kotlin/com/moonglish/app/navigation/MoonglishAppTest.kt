package com.moonglish.app.navigation

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertiesAndroid
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Teste de UI das 4 abas, na JVM com Robolectric (tela de celular, barra inferior). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class MoonglishAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val openedUris = mutableListOf<String>()

    private fun setApp(openResult: LinkOpenResult = LinkOpenResult.CUSTOM_TAB) {
        val linkOpener =
            LinkOpener { url ->
                openedUris += url
                openResult
            }
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(privacyPolicyUrl = PRIVACY_URL, linkOpener = linkOpener)
            }
        }
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun tabLabelsComeFromStrings() {
        assertEquals(
            listOf("Hoje", "Amigos", "Progresso", "Conta"),
            TopLevelDestination.entries.map { text(it.labelRes) },
        )
    }

    @Test
    fun showsFourLabeledTabsWithTodaySelected() {
        setApp()

        TopLevelDestination.entries.forEach { destination ->
            composeRule
                .onNodeWithTag(destination.testTag)
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assert(hasLabel(text(destination.labelRes)))
        }
        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithTag(TopLevelDestination.FRIENDS.testTag).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.today_soon_title)).assertIsDisplayed()
    }

    @Test
    fun selectingTabShowsItsComingSoonNoticeAndTodayActionGoesBack() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.FRIENDS.testTag).performClick()

        composeRule.onNodeWithTag(TopLevelDestination.FRIENDS.testTag).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.friends_soon_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.friends_soon_body)).assertIsDisplayed()

        composeRule.onNodeWithTag(ComingSoonTestTags.TODAY_ACTION).performClick()

        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.today_soon_title)).assertIsDisplayed()
    }

    @Test
    fun progressTabShowsItsNotice() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()

        composeRule.onNodeWithText(text(R.string.progress_soon_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).assertDoesNotExist()
    }

    @Test
    fun accountTabLinksToPrivacyPolicy() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()

        composeRule.onNodeWithText(text(R.string.account_soon_title)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY)
            .assertIsDisplayed()
            .assert(hasLabel(text(R.string.account_privacy_link)))
            .performClick()

        assertEquals(listOf(PRIVACY_URL), openedUris)
        composeRule.onNodeWithText(text(R.string.account_privacy_no_browser)).assertDoesNotExist()
    }

    @Test
    fun privacyPolicyWithoutBrowserKeepsAppOpenAndShowsMessage() {
        setApp(openResult = LinkOpenResult.NO_APP)

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).performClick()

        composeRule.onNodeWithText(text(R.string.account_privacy_no_browser)).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.account_soon_title)).assertIsDisplayed()
    }

    @Test
    fun testTagsBecomeResourceIdsForMaestro() {
        setApp()

        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsPropertiesAndroid.TestTagsAsResourceId), useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsPropertiesAndroid.TestTagsAsResourceId, true))
    }

    private fun hasLabel(label: String) =
        SemanticsMatcher("tem o rótulo \"$label\"") { node ->
            node.config
                .getOrElse(SemanticsProperties.Text) { emptyList() }
                .any { it.text == label }
        }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"
    }
}
