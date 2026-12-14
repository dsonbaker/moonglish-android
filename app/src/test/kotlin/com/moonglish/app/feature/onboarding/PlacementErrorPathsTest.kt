package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LessonTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PLAYBACK_EXPIRES_AT
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.httpError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Ticket 03 do Teste de nível, subtarefa i, critério C1: os caminhos de erro da S-03 que a revisão de padrões
 * Android da 03c achou (menores 1, 2 e 3). A abertura é montada como no app ([OnboardingRig]), com o servidor do
 * teste ([PlacementServer]) e o player falso, que como o Media3 não conta mais nada depois de `stop()`.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlacementErrorPathsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var rig: OnboardingRig
    private lateinit var server: PlacementServer
    private lateinit var vm: OnboardingViewModel

    private fun open() {
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        server = PlacementServer(rig.api).install()
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            MoonglishTheme {
                OnboardingFlow(
                    state = state,
                    placementTest = placementTest,
                    actions = vm,
                    privacyPolicyUrl = PRIVACY_URL,
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                )
            }
        }
        composeRule.waitForIdle()
        node(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
    }

    private fun clipReady(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    /** O trecho chega ao fim: na primeira vez, a pergunta sobe (formato vertical, ticket 05). */
    private fun clipEnded(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    private fun pass(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    /** A pausa com "Resposta enviada" depois da resposta aceita (R4.2) passa, no relógio da tela. */
    private fun passAnswerPause() {
        composeRule.mainClock.advanceTimeBy(PlacementMotion.ANSWER_SENT_PAUSE_MILLIS)
        composeRule.waitForIdle()
    }

    /** Escolhe a alternativa [index] e responde; o carregando mínimo passa. */
    private fun answer(index: Int) {
        node(OnboardingTestTags.placementOption(index)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
    }

    /** A URL do último trecho carregado no player. */
    private fun lastLoadedUrl(): String =
        rig.player.loads
            .last()
            .second

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun assertGone(tag: String) = composeRule.onAllNodesWithTag(tag).assertCountEquals(0)

    /** O botão de tocar e pausar diz o que o toque faz: "Pausar trecho" tocando, "Tocar trecho" parado. */
    private fun assertPlayButton(playing: Boolean) {
        val label = context.getString(if (playing) R.string.placement_pause_a11y else R.string.placement_play_a11y)
        node(OnboardingTestTags.PLACEMENT_PLAY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(label)))
    }

    private fun assertProgress(position: Int) {
        node(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assertContentDescriptionEquals(context.getString(R.string.placement_progress, position, PlacementServer.MAX_ITEMS))
    }

    /** Achado 1: o envio que falha não deixa o player do item sem eventos. */
    @Test
    fun afterAnAnswerThatWasNotSentListeningAgainPlaysPausesAndEndsWithTheRightButton() {
        open()
        clipReady(1)
        assertTrue(rig.player.playing)
        clipEnded(1)

        server.failNextAnswerBeforeServer = httpError(500)
        answer(2)
        node(OnboardingTestTags.PLACEMENT_SEND_NOTICE).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
        assertFalse(rig.player.playing)
        assertPlayButton(playing = false)

        // "Ouvir de novo": do começo, tocando.
        rig.player.commands.clear()
        node(OnboardingTestTags.PLACEMENT_REPLAY).performClick()
        assertEquals(listOf("seek:0", "play"), rig.player.commands)
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)

        // Pausar e retomar.
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertFalse(rig.player.playing)
        assertPlayButton(playing = false)
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)

        // O trecho chega ao fim: o botão volta a "Tocar trecho", e tocar recomeça do início.
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        composeRule.waitForIdle()
        assertPlayButton(playing = false)
        rig.player.commands.clear()
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertEquals(listOf("seek:0", "play"), rig.player.commands)
        assertPlayButton(playing = true)

        // O Stream recusa a URL (403): a reprodução é renovada, sem erro na tela.
        rig.api.playbackResponse = { id -> PlaybackDto(clipId = id, hlsUrl = RENEWED_URL, expiresAt = PLAYBACK_EXPIRES_AT.toString()) }
        rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = 403))
        composeRule.waitForIdle()
        assertEquals(listOf(PlacementServer.clipId(1)), rig.api.playbackRequests)
        assertEquals(RENEWED_URL, lastLoadedUrl())
        clipReady(1)
        assertGone(OnboardingTestTags.PLACEMENT_CLIP_ERROR)
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)

        // "Tentar de novo" reenvia a mesma resposta e o teste segue para o item 2.
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertTextEquals(context.getString(R.string.common_retry)).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        clipReady(2)
        passAnswerPause()
        assertProgress(2)
        assertEquals(
            listOf(PlacementServer.optionId(1, 2), PlacementServer.optionId(1, 2)),
            rig.api.placementAnswerCalls.map { it.request.optionId },
        )
    }

    /** Achado 2: "Tentar de novo" do trecho devolve a renovação reservada para uma recusa, como na Lição. */
    @Test
    fun clipRetryAfterARefusalWithAFailedRenewalRenewsAgainOnTheNextRefusal() {
        open()
        clipReady(1)

        // 403 e a renovação também falha: o erro do trecho com "Tentar de novo".
        rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = 403))
        composeRule.waitForIdle()
        assertEquals(1, rig.api.playbackRequests.size)
        node(OnboardingTestTags.PLACEMENT_CLIP_ERROR).assertIsDisplayed()

        rig.api.playbackResponse = { id -> PlaybackDto(clipId = id, hlsUrl = RENEWED_URL, expiresAt = PLAYBACK_EXPIRES_AT.toString()) }
        node(OnboardingTestTags.PLACEMENT_CLIP_RETRY).performClick()
        composeRule.waitForIdle()
        assertEquals(PlacementServer.hlsUrl(1), lastLoadedUrl())
        clipReady(1)
        assertGone(OnboardingTestTags.PLACEMENT_CLIP_ERROR)

        // O Stream recusa de novo: o app renova outra vez e carrega a URL nova, sem erro na tela.
        rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = 403))
        composeRule.waitForIdle()
        assertEquals(2, rig.api.playbackRequests.size)
        assertEquals(RENEWED_URL, lastLoadedUrl())
        assertGone(OnboardingTestTags.PLACEMENT_CLIP_ERROR)
        clipReady(1)
        clipEnded(1)
        node(OnboardingTestTags.placementOption(0)).assertIsEnabled()
        assertGone(OnboardingTestTags.PLACEMENT_CLIP_ERROR)
    }

    /** Achado 3: o menu e o sheet de créditos são do item; o reenvio automático não os abre no item seguinte. */
    @Test
    fun creditsSheetAndMenuOpenedOnAFailedSendDoNotReopenOnTheNextItem() {
        open()
        clipReady(1)

        // Sem internet, o envio falha; o aluno abre os créditos enquanto espera.
        clipEnded(1)
        rig.connectivity.setOnline(false)
        answer(0)
        node(OnboardingTestTags.PLACEMENT_SEND_NOTICE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_MORE).performClick()
        composeRule.waitForIdle()
        node(OnboardingTestTags.PLACEMENT_MENU_CREDITS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.CREDITS_SHEET).assertIsDisplayed()

        // A conexão volta: a resposta sai sozinha e o item 2 chega sem o sheet, tocando sozinho.
        rig.connectivity.setOnline(true)
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        clipReady(2)
        passAnswerPause()
        // O trecho toca 300 ms depois de a troca terminar (estados.md, seção 9).
        pass(PlacementTestController.SWAP_SETTLE_MILLIS)
        assertProgress(2)
        assertGone(LessonTestTags.CREDITS_SHEET)
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)

        // O mesmo com o menu aberto: o item 3 chega sem o menu, tocando sozinho.
        clipEnded(2)
        rig.connectivity.setOnline(false)
        answer(0)
        node(OnboardingTestTags.PLACEMENT_SEND_NOTICE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_MORE).performClick()
        composeRule.waitForIdle()
        node(OnboardingTestTags.PLACEMENT_MENU_CREDITS).assertIsDisplayed()

        rig.connectivity.setOnline(true)
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        clipReady(3)
        passAnswerPause()
        pass(PlacementTestController.SWAP_SETTLE_MILLIS)
        assertProgress(3)
        assertGone(OnboardingTestTags.PLACEMENT_MENU_CREDITS)
        assertGone(LessonTestTags.CREDITS_SHEET)
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"
        const val RENEWED_URL = "https://stream.example.com/renovado/manifest/video.m3u8"
    }
}
