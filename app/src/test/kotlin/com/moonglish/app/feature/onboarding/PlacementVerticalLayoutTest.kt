package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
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
 * Ticket 05 do Teste de nível, subtarefa b, critério C1 (estados.md, seção 9, versão 1.1; spec 13c, V1 a V7): a S-03
 * no formato vertical do feed e da Lição. A abertura é montada como no app ([OnboardingRig]), com o servidor do
 * teste ([PlacementServer]) e o player falso, no tamanho do Galaxy A26 (384 x 832 dp).
 *
 * - Modo ouvindo: o trecho em tela cheia, cortado (Crop), sem pergunta.
 * - Primeiro fim do trecho: a pergunta sobe e o trecho fica inteiro (Fit) nos 40% de cima.
 * - "Ouvir de novo" toca sem esconder a pergunta e mantém a escolha.
 * - Depois de "Responder", o próximo item entra sem gesto, quando o primeiro quadro chega ou em 1 s (Q19), sem
 *   página arrastável nem ação de rolagem para o leitor de tela.
 * - A dica de escuta só no item 1.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
class PlacementVerticalLayoutTest {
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

    /** O player desenhou o primeiro quadro do trecho carregado na página da S-03 (a única, a 0). */
    private fun firstFrame() {
        rig.player.firstFramePages.value = setOf(0)
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
    }

    /** Escolhe a alternativa [index] e responde; o carregando mínimo passa e a API responde. */
    private fun answer(index: Int) {
        node(OnboardingTestTags.placementOption(index)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun item(): PlacementTestUiState.Item = vm.placementTest.value as PlacementTestUiState.Item

    private fun assertGone(tag: String) = composeRule.onAllNodesWithTag(tag).assertCountEquals(0)

    private fun assertProgress(position: Int) {
        node(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assertContentDescriptionEquals(context.getString(R.string.placement_progress, position, PlacementServer.MAX_ITEMS))
    }

    private fun assertClipScale(scale: ContentScale) {
        node(OnboardingTestTags.PLACEMENT_VIDEO).assert(SemanticsMatcher.expectValue(PlacementClipContentScale, scale))
    }

    /** Nada na tela rola nem pagina: nem ação para o leitor de tela, nem eixo de rolagem. */
    private fun assertNoScrollOrPageActions() {
        listOf(
            SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy),
            SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex),
            SemanticsMatcher.keyIsDefined(SemanticsActions.PageUp),
            SemanticsMatcher.keyIsDefined(SemanticsActions.PageDown),
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        ).forEach { matcher -> composeRule.onAllNodes(matcher, useUnmergedTree = true).assertCountEquals(0) }
    }

    @Test
    fun listeningShowsTheClipFullScreenCroppedWithoutTheQuestion() {
        open()
        clipReady(1)

        // O trecho de borda a borda, cortado como no feed.
        assertClipScale(ContentScale.Crop)
        val screen = node(OnboardingTestTags.PLACEMENT).getUnclippedBoundsInRoot()
        val video = node(OnboardingTestTags.PLACEMENT_VIDEO).getUnclippedBoundsInRoot()
        assertEquals(screen, video)

        // Sem pergunta, sem alternativas e sem "Responder" (V3); a camada fixa, a coluna e o pé à vista.
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertGone(OnboardingTestTags.PLACEMENT_OPTIONS)
        assertGone(OnboardingTestTags.PLACEMENT_ANSWER)
        assertGone(OnboardingTestTags.PLACEMENT_PANEL)
        assertProgress(1)
        node(OnboardingTestTags.PLACEMENT_NO_SUBTITLE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_PLAY).assertIsDisplayed().assertIsEnabled()
        node(OnboardingTestTags.PLACEMENT_REPLAY).assertIsDisplayed().assertIsEnabled()
        node(OnboardingTestTags.PLACEMENT_SOURCE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed().assertIsEnabled()
        assertTrue(rig.player.playing)

        // Pausar e "Ouvir de novo" antes do fim não sobem a pergunta: ela espera o fim do trecho.
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertFalse(rig.player.playing)
        node(OnboardingTestTags.PLACEMENT_REPLAY).performClick()
        assertTrue(rig.player.playing)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertClipScale(ContentScale.Crop)
    }

    @Test
    fun theQuestionRisesAtTheFirstEndWithTheClipWholeAndPausedOnTop() {
        open()
        clipReady(1)

        clipEnded(1)

        // A pergunta sobe na metade de baixo, com o trecho parado.
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertIsDisplayed().assert(isHeading())
        repeat(3) { node(OnboardingTestTags.placementOption(it)).assertIsDisplayed().assertIsEnabled() }
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertIsDisplayed().assertIsNotEnabled()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()
        assertFalse(item().playing)
        node(OnboardingTestTags.PLACEMENT_PLAY)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(context.getString(R.string.placement_play_a11y)),
                ),
            )

        // O trecho inteiro (Fit) nos 40% de cima, acima da linha da obra e do painel (60%).
        assertClipScale(ContentScale.Fit)
        val screen = node(OnboardingTestTags.PLACEMENT).getUnclippedBoundsInRoot()
        val top = screen.top + (screen.bottom - screen.top) * 0.4f
        val video = node(OnboardingTestTags.PLACEMENT_VIDEO).getUnclippedBoundsInRoot()
        val source = node(OnboardingTestTags.PLACEMENT_SOURCE).getUnclippedBoundsInRoot()
        val panel = node(OnboardingTestTags.PLACEMENT_PANEL).getUnclippedBoundsInRoot()
        assertTrue("trecho até $top: ${video.bottom}", video.bottom <= top + TOLERANCE)
        assertTrue(source.top >= video.bottom)
        assertTrue(panel.top >= source.bottom - TOLERANCE)

        // A dica de escuta sai; a do painel aparece no item 1.
        assertGone(OnboardingTestTags.PLACEMENT_HINT_LISTEN)
        node(OnboardingTestTags.PLACEMENT_HINT).assertIsDisplayed()
    }

    @Test
    fun listenAgainPlaysWithoutHidingTheQuestionAndKeepsTheChoice() {
        open()
        clipReady(1)
        clipEnded(1)
        node(OnboardingTestTags.placementOption(2)).performClick()

        rig.player.commands.clear()
        node(OnboardingTestTags.PLACEMENT_REPLAY).performClick()

        // Do começo, tocando, na parte de cima; a pergunta e a escolha ficam.
        assertEquals(listOf("seek:0", "play"), rig.player.commands)
        assertTrue(rig.player.playing)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertIsEnabled()
        assertClipScale(ContentScale.Fit)

        // O fim de novo só para o trecho; Tocar depois do fim toca do início, ainda com a pergunta.
        clipEnded(1)
        assertFalse(item().playing)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
        rig.player.commands.clear()
        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertEquals(listOf("seek:0", "play"), rig.player.commands)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
    }

    @Test
    fun theNextItemEntersWithoutAGestureAndWithoutScrollActions() {
        open()
        clipReady(1)

        // Arrastar na vertical, para cima ou para baixo, não faz nada: não há página para puxar.
        assertNoScrollOrPageActions()
        node(OnboardingTestTags.PLACEMENT).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        node(OnboardingTestTags.PLACEMENT).performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        assertProgress(1)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertTrue(rig.api.placementAnswerCalls.isEmpty())

        clipEnded(1)
        answer(0)

        // A API trouxe o item 2: o item respondido fica, com "Resposta enviada" no lugar de "Responder" (R4.2) e,
        // passada a pausa, enquanto o trecho não tem o primeiro quadro (Q19).
        assertProgress(1)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertTextEquals(server.item(1).prompt)
        node(OnboardingTestTags.PLACEMENT_ANSWER_SENT).assertTextEquals(context.getString(R.string.placement_answer_sent))
        passAnswerPause()
        assertProgress(1)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertTextEquals(server.item(1).prompt)

        // O primeiro quadro chega: o item respondido sai pela borda de cima e o item 2 entra de baixo, os dois juntos.
        composeRule.mainClock.autoAdvance = false
        rig.player.firstFramePages.value = setOf(0)
        shadowOf(Looper.getMainLooper()).idle()
        repeat(MID_SLIDE_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        val pageNodes = composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE, useUnmergedTree = true)
        pageNodes.assertCountEquals(2)
        val pages = List(2) { pageNodes[it].getUnclippedBoundsInRoot() }
        val screenBottom = node(OnboardingTestTags.PLACEMENT).getUnclippedBoundsInRoot().bottom
        assertTrue("a que sai sobe: $pages", pages.any { it.top < 0.dp })
        assertTrue("a que entra vem de baixo: $pages", pages.any { it.top > 0.dp && it.top < screenBottom })
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // O item 2 no modo ouvindo, sem gesto e sem ação de rolagem ou de página para o leitor de tela.
        composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE).assertCountEquals(1)
        assertProgress(2)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertClipScale(ContentScale.Crop)
        assertNoScrollOrPageActions()
        clipReady(2)
        // O trecho toca 300 ms depois de a troca terminar (estados.md, seção 9).
        pass(PlacementTestController.SWAP_SETTLE_MILLIS)
        assertTrue(rig.player.playing)

        // Sem o primeiro quadro, a troca começa em 1 s (depois da pausa) e a página nova mostra o carregando do trecho.
        rig.player.firstFramePages.value = emptySet()
        clipEnded(2)
        answer(0)
        assertProgress(2)
        passAnswerPause()
        pass(PlacementTestController.SWAP_TIMEOUT_MILLIS)
        assertProgress(3)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        // 07b: entre um trecho e outro, "Carregando o próximo trecho" com o Lumi neutro, se demorar mais de 500 ms (R4.3).
        composeRule.mainClock.advanceTimeBy(OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS)
        composeRule.waitForIdle()
        node(OnboardingTestTags.PLACEMENT_LOADING)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(context.getString(R.string.placement_loading_next)),
                ),
            )
        node(OnboardingTestTags.PLACEMENT_PLAY).assertIsNotEnabled()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed().assertIsEnabled()
        assertNoScrollOrPageActions()
        clipReady(3)
        assertGone(OnboardingTestTags.PLACEMENT_LOADING)
        assertEquals(3, item().item.position)
        assertEquals(2, rig.api.placementAnswerCalls.size)
    }

    @Test
    fun theListeningHintShowsOnlyOnTheFirstItem() {
        open()
        clipReady(1)

        node(OnboardingTestTags.PLACEMENT_HINT_LISTEN)
            .assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.placement_hint_listen))

        // Some quando a pergunta sobe.
        clipEnded(1)
        assertGone(OnboardingTestTags.PLACEMENT_HINT_LISTEN)

        // O item 2, ouvindo, sem a dica.
        answer(1)
        firstFrame()
        clipReady(2)
        passAnswerPause()
        assertProgress(2)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertGone(OnboardingTestTags.PLACEMENT_HINT_LISTEN)
        assertGone(OnboardingTestTags.PLACEMENT_HINT)
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"

        /** Uns 100 ms dos 350 da troca: as duas páginas na tela, uma subindo e a outra entrando. */
        const val MID_SLIDE_FRAMES = 6

        val TOLERANCE = 1.dp
    }
}
