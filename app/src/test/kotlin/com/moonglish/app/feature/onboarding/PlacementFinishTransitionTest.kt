package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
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
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Ticket 03 do Teste de nível, subtarefa f, critério C1 (bug `qa/bugs/2026-12-12-carregando-do-trecho-1-pisca-entre-
 * teste-concluido-e-s04.md` do hub; estados.md, seção 9): depois de "Teste concluído", a S-03 que esmaece na troca
 * para a S-04 continua com "Teste concluído" e a barra cheia, sem voltar a "Trecho 1 de até 8" nem ao carregando do
 * começo. O relógio da tela anda quadro a quadro durante a troca para ver a S-03 que sai.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlacementFinishTransitionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var rig: OnboardingRig
    private lateinit var vm: OnboardingViewModel

    private fun open() {
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        PlacementServer(rig.api).install()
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
    }

    /** O tempo do relógio do app passa (o carregando mínimo depois de "Responder", o "Teste concluído"). */
    private fun pass(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    /** A pausa com "Resposta enviada" depois da resposta aceita (R4.2) passa, no relógio da tela. */
    private fun passAnswerPause() {
        composeRule.mainClock.advanceTimeBy(PlacementMotion.ANSWER_SENT_PAUSE_MILLIS)
        composeRule.waitForIdle()
    }

    private fun clipReady(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    /** O trecho chega ao fim pela primeira vez: a pergunta sobe (formato vertical, ticket 05). */
    private fun clipEnded(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    private fun answer(correct: Boolean) {
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(if (correct) 0 else 1)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
    }

    private fun count(tag: String): Int =
        composeRule
            .onAllNodesWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    /** A S-03 na tela (inclusive a que está saindo) mostra o fim do teste, e nada do começo dele. */
    private fun assertPlacementShowsFinished() {
        val done = context.getString(R.string.placement_progress_done)
        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(done)))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(PlacementServer.MAX_ITEMS.toFloat(), 0f..PlacementServer.MAX_ITEMS.toFloat()),
                ),
            )
        composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_LOADING, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun theLeavingPlacementKeepsTestFinishedUntilTheResultReplacesIt() {
        open()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
        // A1 e A2 com um acerto cada, B1 com os 2 errados: o teste para cedo, no item 6.
        listOf(true, false, true, false, false, false).forEachIndexed { index, correct ->
            clipReady(index + 1)
            if (index > 0) passAnswerPause()
            clipEnded(index + 1)
            answer(correct)
        }
        assertEquals(PlacementTestUiState.Done(PlacementServer.MAX_ITEMS), vm.placementTest.value)
        assertPlacementShowsFinished()
        // O item respondido fica parado como estava no envio (estados.md, seção 9, momento 6).
        val questionWhileDone = count(OnboardingTestTags.PLACEMENT_QUESTION)
        assertEquals(1, questionWhileDone)

        // Daqui em diante a tela só anda quando o teste manda, quadro a quadro.
        composeRule.mainClock.autoAdvance = false
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.FINISH_HOLD_MILLIS))
        assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A2), vm.uiState.value)
        // O controlador já esqueceu o teste (o player foi solto); a S-03 que sai não pode mostrar isso.
        assertEquals(PlacementTestUiState.Starting, vm.placementTest.value)

        var transitionFrames = 0
        var frames = 0
        while (count(OnboardingTestTags.PLACEMENT) > 0 && frames < MAX_FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            frames++
            if (count(OnboardingTestTags.PLACEMENT) == 0) break
            if (count(OnboardingTestTags.RESULT) > 0) transitionFrames++
            assertPlacementShowsFinished()
            assertEquals(questionWhileDone, count(OnboardingTestTags.PLACEMENT_QUESTION))
        }
        assertTrue("a troca para a S-04 tem quadros com a S-03 saindo", transitionFrames > 0)
        assertEquals(0, count(OnboardingTestTags.PLACEMENT))

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_LEVEL).assertIsDisplayed()
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"

        /** Bem mais que o esmaecimento curto da troca de tela, em quadros de 16 ms. */
        const val MAX_FRAMES = 120
    }
}
