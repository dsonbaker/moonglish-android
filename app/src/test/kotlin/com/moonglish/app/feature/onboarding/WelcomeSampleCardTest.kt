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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
 * O cartão da amostra na página 1 da S-02 (onboarding 03a; estados.md, seção 3.2, "Estados da página 1"): com amostra,
 * tocando, depois do fim, sem conexão, áudio com falha, carregando e sem amostra; a leitura de um elemento só, com o
 * inglês marcado, e "Ouvir" com 48 dp.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h800dp")
class WelcomeSampleCardTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private var sample by mutableStateOf<WelcomeSampleUiState>(WelcomeSampleUiState.Shown(SAMPLE))
    private var listens = 0

    private fun show() {
        composeRule.setContent {
            MoonglishTheme {
                WelcomeScreen(
                    state = OnboardingUiState.Welcome(),
                    onStart = {},
                    sample = sample,
                    onSampleListen = { listens++ },
                    reducedMotion = true,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun listenButton() = composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_LISTEN)

    private fun contentDescription(tag: String): String =
        composeRule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .single()

    @Test
    fun withTheSampleTheCardShowsTheThreeFormsAndListen() {
        show()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_CARD).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.welcome_sample_title)).assert(isHeading())
        listenButton().assertIsDisplayed().assert(hasText(text(R.string.welcome_sample_listen)))
        assertEquals(text(R.string.welcome_sample_listen_a11y), contentDescription(WelcomeCarouselTestTags.SAMPLE_LISTEN))
        assertTrue(listenButton().getUnclippedBoundsInRoot().height >= 48.dp)

        // Um elemento só para o leitor de tela, com as frases e a parte que encurta.
        val body = composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_BODY).fetchSemanticsNode()
        val read = body.config[SemanticsProperties.Text].single()
        assertEquals(text(R.string.welcome_sample_card_a11y, SAMPLE.written, SAMPLE.spoken, "gonna", SAMPLE.meaning), read.text)
        val english =
            read.spanStyles.filter {
                it.item.localeList
                    ?.first()
                    ?.language == "en"
            }
        assertEquals("as três partes em inglês marcadas", 3, english.size)
        assertEquals(listOf(SAMPLE.written, SAMPLE.spoken, "gonna"), english.map { read.text.substring(it.start, it.end) })

        listenButton().performClick()
        assertEquals(1, listens)
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_NOTICE).assertDoesNotExist()
    }

    @Test
    fun loadingKeepsTheButtonAndAnnouncesTheClipThenPlayingSaysStopAndAfterTheEndListenAgain() {
        show()
        val height = listenButton().getUnclippedBoundsInRoot().height

        sample = WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.LOADING)
        composeRule.waitForIdle()
        listenButton()
            .assert(hasText(text(R.string.welcome_sample_listen)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.welcome_sample_loading_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertEquals("o botão não muda de tamanho", height, listenButton().getUnclippedBoundsInRoot().height)

        sample = WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.PLAYING)
        composeRule.waitForIdle()
        listenButton().assert(hasText(text(R.string.welcome_sample_stop)))
        assertEquals(text(R.string.welcome_sample_stop_a11y), contentDescription(WelcomeCarouselTestTags.SAMPLE_LISTEN))

        sample = WelcomeSampleUiState.Shown(SAMPLE, audio = SampleAudio.ENDED)
        composeRule.waitForIdle()
        listenButton().assert(hasText(text(R.string.welcome_sample_listen_again)))
    }

    @Test
    fun offlineTheTextStaysListenKeepsWorkingAndTheOfflineLineIsAnnounced() {
        sample = WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.OFFLINE, noticeCount = 1)
        show()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_BODY).assertIsDisplayed()
        listenButton().assert(hasText(text(R.string.welcome_sample_listen)))
        assertEquals(text(R.string.welcome_sample_offline_a11y), contentDescription(WelcomeCarouselTestTags.SAMPLE_LISTEN))
        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_NOTICE)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.welcome_sample_offline)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        listenButton().performClick()
        assertEquals(1, listens)
    }

    @Test
    fun anAudioFailureShowsThePlayErrorLine() {
        sample = WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.PLAY_ERROR, noticeCount = 1)
        show()
        composeRule
            .onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_NOTICE)
            .assert(hasText(text(R.string.welcome_sample_play_error)))
        assertEquals(text(R.string.welcome_sample_listen_a11y), contentDescription(WelcomeCarouselTestTags.SAMPLE_LISTEN))
    }

    @Test
    fun loadingShowsTheSkeletonReadAsLoadingAndWithoutSampleThereIsNoCard() {
        sample = WelcomeSampleUiState.Loading
        show()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_SKELETON).assertIsDisplayed()
        assertEquals(text(R.string.welcome_sample_card_loading_a11y), contentDescription(WelcomeCarouselTestTags.SAMPLE_SKELETON))
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assertIsDisplayed()

        sample = WelcomeSampleUiState.Missing
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_SKELETON).assertDoesNotExist()
        composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_CARD).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_PROBLEM).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.welcome_body)).assertIsDisplayed()
    }

    @Test
    fun withTheDefaultFontThePageWithTheTallestStateFitsWithoutScrolling() {
        sample = WelcomeSampleUiState.Shown(SAMPLE, notice = SampleNotice.OFFLINE, noticeCount = 1)
        show()
        val card = composeRule.onNodeWithTag(WelcomeCarouselTestTags.SAMPLE_CARD).getUnclippedBoundsInRoot()
        val dots = composeRule.onNodeWithTag(WelcomeCarouselTestTags.dot(0)).getUnclippedBoundsInRoot()
        assertTrue("o cartão acima da linha dos pontos: $card, $dots", card.bottom <= dots.top)
    }
}
