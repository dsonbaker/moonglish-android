package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.onboarding.WelcomeSampleTest.Companion.SAMPLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O nome do botão "Ouvir" do cartão da S-02 para o leitor de tela (onboarding 05d, M1 do code review, opção A da 05b;
 * textos.md e estados.md, seção 10, item 5). O nome começa pelo texto visível, para quem fala o nome do botão no Acesso
 * por voz achar o botão (WCAG 2.5.3).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class WelcomeSampleLabelTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private var sample by mutableStateOf<WelcomeSampleUiState>(WelcomeSampleUiState.Shown(SAMPLE))

    private fun show() {
        composeRule.setContent {
            MoonglishTheme {
                WelcomeScreen(
                    state = OnboardingUiState.Welcome(),
                    onStart = {},
                    sample = sample,
                    onSampleListen = {},
                    reducedMotion = true,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun showSample(state: WelcomeSampleUiState.Shown) {
        sample = state
        composeRule.waitForIdle()
    }

    private fun text(id: Int): String = context.getString(id)

    private fun listenButton() = composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_LISTEN, useUnmergedTree = true)

    /** O nome que o leitor de tela diz. */
    private fun name(): String = listenButton().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

    /** O texto visível do botão. */
    private fun visible(): String =
        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_LISTEN)
            .fetchSemanticsNode()
            .config
            .getOrElse(SemanticsProperties.Text) { emptyList() }
            .joinToString { it.text }

    private fun assertNameStartsWithVisibleText(message: String) {
        val visible = visible()
        assertTrue("$message: \"${name()}\" começa por \"$visible\"", visible.isNotEmpty() && name().startsWith(visible))
    }

    @Test
    fun listenIsReadAsListenToTheSentence() {
        show()

        assertEquals(text(R.string.welcome_sample_listen), visible())
        assertEquals(text(R.string.welcome_sample_listen_a11y), name())
        assertNameStartsWithVisibleText("Ouvir")
    }

    @Test
    fun afterTheClipEndsListenAgainHasItsOwnNameStartingWithTheVisibleText() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.ENDED))

        assertEquals(text(R.string.welcome_sample_listen_again), visible())
        assertEquals(text(R.string.welcome_sample_listen_again_a11y), name())
        assertNameStartsWithVisibleText("Ouvir de novo")
    }

    @Test
    fun offlineBeforePlayingKeepsTheListenNameWithNeedsInternet() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.OFFLINE, noticeCount = 1))

        assertEquals(text(R.string.welcome_sample_listen), visible())
        assertEquals(text(R.string.welcome_sample_offline_a11y), name())
        assertNameStartsWithVisibleText("Ouvir sem rede")
    }

    @Test
    fun offlineAfterTheClipPlayedUsesTheListenAgainNameWithNeedsInternet() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.ENDED, notice = SampleNotice.OFFLINE, noticeCount = 1))

        assertEquals(text(R.string.welcome_sample_listen_again), visible())
        assertEquals(text(R.string.welcome_sample_offline_again_a11y), name())
        assertNameStartsWithVisibleText("Ouvir de novo sem rede")
    }

    @Test
    fun theNameFollowsTheStateBackAndForth() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.PLAYING))
        assertEquals(text(R.string.welcome_sample_stop_a11y), name())

        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.ENDED))
        assertEquals(text(R.string.welcome_sample_listen_again_a11y), name())

        showSample(WelcomeSampleUiState.Shown(SAMPLE))
        assertEquals(text(R.string.welcome_sample_listen_a11y), name())
    }
}
