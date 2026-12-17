package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.onboarding.WelcomeSampleTest.Companion.SAMPLE
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O que o leitor de tela anuncia sozinho no cartão da S-02 (onboarding 05a, I1; estados.md, seção 10, item 5): só o
 * "Carregando o trecho" do "Ouvir". As trocas Ouvir, Parar e Ouvir de novo vêm do toque e não são anunciadas; sem rede,
 * quem avisa é a linha de aviso, numa leitura só.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class WelcomeSampleAnnounceTest {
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

    private fun listenButton() = composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_LISTEN)

    private val politeLiveRegion = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
    private val notLiveRegion = SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)
    private val liveRegionInTheCard =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and
            hasAnyAncestor(hasTestTag(WelcomeCarouselTestTags.SAMPLE_CARD))

    /** As regiões vivas do cartão, com o texto ou o nome de cada uma. */
    private fun liveRegions(): List<String> =
        composeRule
            .onAllNodes(liveRegionInTheCard)
            .fetchSemanticsNodes()
            .map { node ->
                node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString() +
                    node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString()
            }

    private fun text(id: Int): String = context.getString(id)

    @Test
    fun onlyLoadingTheClipIsAnnouncedNotListenStopOrListenAgain() {
        show()
        listenButton().assert(hasText(text(R.string.welcome_sample_listen))).assert(notLiveRegion)
        assertEquals("parado, nada anunciado", emptyList<String>(), liveRegions())

        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.LOADING))
        listenButton()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.welcome_sample_loading_a11y)))
            .assert(politeLiveRegion)
        assertEquals("carregando: só o botão", 1, liveRegions().size)

        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.PLAYING))
        listenButton().assert(hasText(text(R.string.welcome_sample_stop))).assert(notLiveRegion)
        assertEquals("tocando: Parar não é anunciado", emptyList<String>(), liveRegions())

        showSample(WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.ENDED))
        listenButton().assert(hasText(text(R.string.welcome_sample_listen_again))).assert(notLiveRegion)
        assertEquals("no fim: Ouvir de novo não é anunciado", emptyList<String>(), liveRegions())

        showSample(WelcomeSampleUiState.Shown(SAMPLE))
        listenButton().assert(hasText(text(R.string.welcome_sample_listen))).assert(notLiveRegion)
        assertEquals(emptyList<String>(), liveRegions())
    }

    @Test
    fun offlineOnlyTheNoticeLineIsALiveRegionSoItIsReadOnce() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.OFFLINE, noticeCount = 1))

        listenButton().assert(notLiveRegion)
        assertEquals(
            "o botão muda de nome sem anúncio próprio",
            text(R.string.welcome_sample_offline_a11y),
            listenButton().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single(),
        )
        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_NOTICE)
            .assert(hasText(text(R.string.welcome_sample_offline)))
            .assert(politeLiveRegion)
        assertEquals("uma leitura: só a linha de aviso", listOf(text(R.string.welcome_sample_offline)), liveRegions())
    }

    @Test
    fun anAudioFailureIsAnnouncedByTheNoticeLineAndNotByTheButton() {
        show()
        showSample(WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.PLAY_ERROR, noticeCount = 1))

        listenButton().assert(notLiveRegion)
        assertEquals(listOf(text(R.string.welcome_sample_play_error)), liveRegions())
    }
}
