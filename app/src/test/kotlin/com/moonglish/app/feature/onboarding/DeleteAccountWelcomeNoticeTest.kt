package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.links.LinkOpenResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A volta às Boas-vindas depois da conta excluída (S-27, P6): a S-02 mostra "Conta e dados excluídos." num snackbar,
 * uma vez, anunciado como mensagem de status. Sem a exclusão, nada aparece.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class DeleteAccountWelcomeNoticeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val done get() = context.getString(R.string.delete_done)
    private var shown = 0

    private object NoActions : OnboardingActions {
        override fun onStart() = Unit

        override fun onConsentAccept() = Unit

        override fun onConsentDecline() = Unit

        override fun onConsentDismiss() = Unit

        override fun onPlacementBack() = Unit

        override fun onPlacementSelect(optionId: String) = Unit

        override fun onPlacementAnswer() = Unit

        override fun onPlacementRetry() = Unit

        override fun onPlacementTogglePlay() = Unit

        override fun onPlacementReplay() = Unit

        override fun onPlacementOptionsVisible(visible: Boolean) = Unit

        override fun onPlacementForeground(foreground: Boolean) = Unit

        override fun onPlacementScreenReader(enabled: Boolean) = Unit

        override fun onPlacementItemSettled(itemId: String) = Unit

        override fun onBeginner() = Unit

        override fun onBeginnerCancel() = Unit

        override fun onBeginnerConfirm() = Unit

        override fun onBeginnerRetry() = Unit

        override fun onGoalSelected(goal: Int) = Unit

        override fun onStartLesson() = Unit
    }

    private fun show(
        state: OnboardingUiState,
        notice: Boolean,
    ): (OnboardingUiState) -> Unit {
        var current by mutableStateOf(state)
        var pending by mutableStateOf(notice)
        composeRule.setContent {
            MoonglishTheme {
                OnboardingFlow(
                    state = current,
                    placementTest = PlacementTestUiState.Starting,
                    actions = NoActions,
                    privacyPolicyUrl = "https://example.com/privacidade",
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                    accountDeletedNotice = pending,
                    onAccountDeletedNoticeShown = {
                        shown++
                        pending = false
                    },
                )
            }
        }
        return { current = it }
    }

    @Test
    fun afterTheDeletionTheWelcomeShowsTheNoticeOnceAsAStatusMessage() {
        show(OnboardingUiState.Welcome(), notice = true)

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assertIsDisplayed()
        composeRule
            .onNode(hasText(done))
            .assertIsDisplayed()
        // O snackbar do M3 é região viva educada: o TalkBack lê o aviso sem tirar o foco de onde está.
        val liveNotice =
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and
                (hasText(done) or hasAnyDescendant(hasText(done)))
        assertEquals(1, composeRule.onAllNodes(liveNotice, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, shown)
    }

    @Test
    fun theNoticeWaitsForTheWelcomeWhileTheOpeningDecides() {
        val moveTo = show(OnboardingUiState.Opening, notice = true)
        composeRule.onNodeWithText(done).assertDoesNotExist()
        assertEquals(0, shown)

        moveTo(OnboardingUiState.Welcome())

        composeRule.onNodeWithText(done).assertIsDisplayed()
        assertEquals(1, shown)
    }

    @Test
    fun withoutADeletionThereIsNoNotice() {
        show(OnboardingUiState.Welcome(), notice = false)

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assertIsDisplayed()
        composeRule.onNodeWithText(done).assertDoesNotExist()
        assertEquals(0, shown)
    }
}
