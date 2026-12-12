package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.httpError
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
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
 * Ticket 03 do Teste de nível, subtarefa i, critério C2 (achado 4 da revisão de padrões Android da 03c): o ciclo de
 * vida do player na S-03. Em segundo plano o trecho para e não volta sozinho; a pausa do sistema (foco de áudio
 * perdido de vez, fone desconectado) chega à tela e só o toque retoma. O [FakeClipPlayer] imita o `stop()` do
 * Media3: nada do que o player contaria chega ao app até o próximo `load()`.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlacementPlayerLifecycleTest {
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

    private fun pass(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    /** O app vai para o segundo plano (a Activity para) e volta. */
    private fun moveTo(state: Lifecycle.State) {
        composeRule.activityRule.scenario.moveToState(state)
        composeRule.waitForIdle()
    }

    /** O sistema pausa o player sem o app pedir: o player para de verdade e conta. */
    private fun pauseBySystem(position: Int) {
        rig.player.playing = false
        rig.player.emit(ClipPlayerEvent.PausedBySystem(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private val item: PlacementTestUiState.Item get() = vm.placementTest.value as PlacementTestUiState.Item

    private fun assertPlayButton(playing: Boolean) {
        val label = context.getString(if (playing) R.string.placement_pause_a11y else R.string.placement_play_a11y)
        node(OnboardingTestTags.PLACEMENT_PLAY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(label)))
    }

    @Test
    fun inTheBackgroundTheClipPausesAndDoesNotComeBackByItself() {
        open()
        clipReady(1)
        assertTrue(rig.player.playing)

        moveTo(Lifecycle.State.CREATED)
        assertFalse(rig.player.playing)
        assertFalse(item.playing)

        moveTo(Lifecycle.State.RESUMED)
        pass(AFTER_RETURN_MILLIS)
        assertFalse(rig.player.playing)
        assertFalse(item.playing)
        assertPlayButton(playing = false)

        // Só o toque do aluno retoma.
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)
    }

    @Test
    fun anItemThatGetsReadyInTheBackgroundDoesNotPlayByItself() {
        open()
        assertTrue(item.loading)

        moveTo(Lifecycle.State.CREATED)
        clipReady(1)
        assertTrue(item.shown)
        assertFalse(rig.player.playing)

        moveTo(Lifecycle.State.RESUMED)
        pass(AFTER_RETURN_MILLIS)
        assertFalse(rig.player.playing)
        assertFalse(item.playing)
        // O item na tela, no modo ouvindo (a pergunta só sobe no fim do trecho, formato vertical).
        node(OnboardingTestTags.PLACEMENT_CLIP).assertIsDisplayed()
        assertPlayButton(playing = false)
    }

    @Test
    fun aPauseBySystemShowsPlayAndOnlyTheLearnerResumes() {
        open()
        clipReady(1)
        assertPlayButton(playing = true)

        pauseBySystem(1)
        assertFalse(item.playing)
        assertPlayButton(playing = false)
        node(OnboardingTestTags.PLACEMENT_CLIP)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(context.getString(R.string.placement_clip_a11y_paused)),
                ),
            )
        pass(AFTER_RETURN_MILLIS)
        assertFalse(rig.player.playing)

        // Um toque retoma; o fim do trecho volta o botão a "Tocar trecho".
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        composeRule.waitForIdle()
        assertPlayButton(playing = false)
    }

    @Test
    fun aPauseBySystemAfterAnAnswerThatWasNotSentStillReachesTheScreen() {
        open()
        clipReady(1)
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        composeRule.waitForIdle()
        server.failNextAnswerBeforeServer = httpError(500)
        node(OnboardingTestTags.placementOption(1)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        node(OnboardingTestTags.PLACEMENT_SEND_NOTICE).assertIsDisplayed()

        node(OnboardingTestTags.PLACEMENT_REPLAY).performClick()
        assertTrue(rig.player.playing)
        assertPlayButton(playing = true)

        pauseBySystem(1)
        assertFalse(item.playing)
        assertPlayButton(playing = false)
    }

    @Test
    fun theFakePlayerLikeMedia3SaysNothingBetweenStopAndTheNextLoad() =
        runTest {
            val player = FakeClipPlayer()
            val received = mutableListOf<ClipPlayerEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { player.events.toList(received) }
            val clipId = PlacementServer.clipId(1)

            player.load(clipId, PlacementServer.hlsUrl(1), 0)
            player.emit(ClipPlayerEvent.Ready(clipId))
            player.stop()
            assertTrue(player.stopped)
            player.emit(ClipPlayerEvent.Ended(clipId))
            player.emit(ClipPlayerEvent.PausedBySystem(clipId))
            player.emit(ClipPlayerEvent.Failed(clipId, httpStatus = 403))
            player.play()
            player.emit(ClipPlayerEvent.Ended(clipId))

            player.load(clipId, PlacementServer.hlsUrl(1), 0)
            assertFalse(player.stopped)
            player.emit(ClipPlayerEvent.Ready(clipId))

            assertEquals(listOf(ClipPlayerEvent.Ready(clipId), ClipPlayerEvent.Ready(clipId)), received)
        }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"

        /** Tempo de sobra depois de voltar: nada toca sozinho, nem com o anúncio do leitor de tela. */
        const val AFTER_RETURN_MILLIS = 5_000L
    }
}
