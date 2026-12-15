package com.moonglish.app.navigation

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertiesAndroid
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.feature.consent.ConsentTestTags
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.progress.ProgressTestTags
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.today.TodayTestTags
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Teste de UI da casca (4 abas, Hoje em feed, S-40 e Conta), na JVM com Robolectric. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class MoonglishAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val openedUris = mutableListOf<String>()
    private val lessons = contractLessons()
    private val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
    private val progress = FakeDailyProgressSource()

    private fun setApp(
        openResult: LinkOpenResult = LinkOpenResult.CUSTOM_TAB,
        consentRepository: FakeConsentRepository = consent,
    ) {
        val linkOpener =
            LinkOpener { url ->
                openedUris += url
                openResult
            }
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(lessons)), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consentRepository, ConsentPromptGate(consentRepository))
        val lessonViewModel = fakeLessonFeedViewModel()
        val progressViewModel = ProgressViewModel(progress)
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = PRIVACY_URL,
                    linkOpener = linkOpener,
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    progressViewModel = progressViewModel,
                )
            }
        }
    }

    private fun text(id: Int) = context.getString(id)

    private fun lessonInfo(page: Int) =
        composeRule.onNode(
            hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(TodayTestTags.lessonPage(page))),
        )

    @Test
    fun tabLabelsComeFromStrings() {
        assertEquals(
            listOf("Hoje", "Amigos", "Progresso", "Conta"),
            TopLevelDestination.entries.map { text(it.labelRes) },
        )
    }

    @Test
    fun showsFourLabeledTabsWithTodayFeedSelected() {
        setApp()

        TopLevelDestination.entries.forEach { destination ->
            composeRule
                .onNodeWithTag(destination.testTag)
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                // Só ícone na barra (P35a): o nome da aba é a descrição do ícone para o leitor de tela.
                .assert(hasContentDescription(text(destination.labelRes)))
        }
        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).assertIsSelected()
        composeRule.onNodeWithTag(TopLevelDestination.FRIENDS.testTag).assertIsNotSelected()
        // O feed abre na primeira lição não concluída, com a barra de abas visível por cima.
        composeRule.onNodeWithTag(TodayTestTags.FEED).assertIsDisplayed()
        lessonInfo(2).assertIsDisplayed()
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
        composeRule.onNodeWithTag(TodayTestTags.FEED).assertIsDisplayed()
    }

    @Test
    fun feedKeepsItsPageAcrossTabsAndTodayTabGoesBackToTheFirstUnfinishedLesson() {
        setApp()

        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput { swipeUp() }
        lessonInfo(3).assertIsDisplayed()

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()
        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).performClick()
        lessonInfo(3).assertIsDisplayed()

        // Toque em Hoje estando em Hoje: volta para a primeira lição não concluída (seção 4.3).
        composeRule.onNodeWithTag(TopLevelDestination.TODAY.testTag).performClick()
        lessonInfo(2).assertIsDisplayed()
    }

    @Test
    fun progressTabShowsTheS07InsteadOfTheNotice() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()

        // Ticket 06 do Progresso diário: a aba saiu da casca e mostra a S-07 (aqui, o erro sem números).
        composeRule.onNodeWithTag(ProgressTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(ComingSoonTestTags.TODAY_ACTION).assertDoesNotExist()
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).assertDoesNotExist()
        composeRule.onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE).assertDoesNotExist()
    }

    @Test
    fun accountTabLinksToPrivacyPolicy() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()

        // Telas da loja, P5 A: o aviso "Conta chega em breve" saiu da Conta.
        composeRule.onNodeWithTag(ComingSoonTestTags.TODAY_ACTION).assertDoesNotExist()
        composeRule
            .onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY)
            .performScrollTo()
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
        composeRule.onNodeWithTag(ComingSoonTestTags.PRIVACY_POLICY).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.account_privacy_no_browser)).assertIsDisplayed()
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).assertIsSelected()
        composeRule.onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE).assertExists()
    }

    @Test
    fun accountAnalyticsSwitchShowsAndChangesTheStoredConsent() {
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithText(text(R.string.account_privacy_section)).performScrollTo().assertIsDisplayed()
        val toggle =
            composeRule
                .onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE)
                .performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
                .assert(hasLabel(text(R.string.account_analytics_title)))
                .assert(hasLabel(text(R.string.account_analytics_body)))
                .assertIsOff()

        toggle.performClick()
        toggle.assertIsOn()
        assertEquals(AnalyticsConsent.GRANTED, consent.current.consent)

        toggle.performClick()
        toggle.assertIsOff()
        assertEquals(AnalyticsConsent.DENIED, consent.current.consent)
    }

    @Test
    fun failedSwitchSaveKeepsItOffAndShowsMessage() {
        consent.failWrites = true
        setApp()

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE).performScrollTo().performClick()

        composeRule
            .onNodeWithTag(AccountTestTags.ANALYTICS_TOGGLE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        composeRule.onNodeWithText(text(R.string.account_analytics_save_error)).assertIsDisplayed()
    }

    @Test
    fun firstOpenShowsConsentSheetOverTodayAndAcceptStoresTheChoice() {
        val firstOpen = FakeConsentRepository()
        setApp(consentRepository = firstOpen)

        composeRule.onNodeWithTag(ConsentTestTags.TITLE).assertIsDisplayed()
        composeRule.onNodeWithTag(ConsentTestTags.ACCEPT).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
        assertEquals(AnalyticsConsent.GRANTED, firstOpen.current.consent)
        lessonInfo(2).assertIsDisplayed()
    }

    @Test
    fun declineOnTheSheetStoresDenied() {
        val firstOpen = FakeConsentRepository()
        setApp(consentRepository = firstOpen)

        composeRule.onNodeWithTag(ConsentTestTags.DECLINE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
        assertEquals(AnalyticsConsent.DENIED, firstOpen.current.consent)
    }

    @Test
    fun answeredConsentDoesNotShowTheSheet() {
        setApp()

        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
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
