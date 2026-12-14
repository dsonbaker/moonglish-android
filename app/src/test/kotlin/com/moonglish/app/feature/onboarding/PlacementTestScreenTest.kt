package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LessonTestTags
import com.moonglish.app.feature.today.pressBack
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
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
import java.io.IOException
import java.time.Duration

/**
 * Ticket 03 do Teste de nível, subtarefa c, critério C1: a S-03 de verdade (estados.md, seção 9; textos.md; spec
 * H2 e seção 7). A abertura é montada como no app ([OnboardingRig]), com o servidor do teste ([PlacementServer])
 * na API falsa e o player falso no lugar do Media3. O aluno já respondeu à S-40, então "Começar" abre a S-03.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlacementTestScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private lateinit var rig: OnboardingRig
    private lateinit var server: PlacementServer
    private lateinit var vm: OnboardingViewModel

    private fun open(fontScale: Float? = null) {
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        server = PlacementServer(rig.api).install()
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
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
        }
        composeRule.waitForIdle()
    }

    /** "Começar" na S-02: a S-03 abre e pede o item 1. */
    private fun start() {
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
    }

    /** O trecho do item atual fica pronto e toca. */
    private fun clipReady(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
    }

    /** O trecho chega ao fim: na primeira vez, a pergunta sobe (formato vertical, ticket 05). */
    private fun clipEnded(position: Int) {
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(position)))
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

    private fun answer(
        position: Int,
        correct: Boolean,
    ) {
        val index = if (correct) 0 else 1
        clipEnded(position)
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(index)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        if (position < PlacementServer.MAX_ITEMS && vm.placementTest.value is PlacementTestUiState.Item) {
            clipReady(position + 1)
            passAnswerPause()
        }
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun assertGone(tag: String) = composeRule.onAllNodesWithTag(tag).assertCountEquals(0)

    /** Todos os textos visíveis da tela, também os de dentro dos nós fundidos para o leitor. */
    private fun screenTexts(): Set<String> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            .toSet()

    /**
     * Os textos de um item no modo ouvindo, com o trecho tocando: sem pergunta e sem nada que diga se a resposta
     * anterior estava certa; a dica de escuta só no item 1. A linha da obra fica de fora, como em [itemTexts].
     */
    private fun listeningTexts(position: Int): Set<String> =
        buildSet {
            // R4.1: o progresso não aparece como texto; o leitor o lê na barra (conferido pela descrição).
            add(text(R.string.placement_no_subtitle))
            add(text(R.string.lesson_pause))
            add(text(R.string.placement_replay))
            if (position == 1) add(text(R.string.placement_hint_listen))
            add(text(R.string.placement_beginner))
        }

    /**
     * Os textos de um item com a pergunta à vista (depois do primeiro fim, trecho parado), sem nada que diga se a
     * resposta anterior estava certa. A linha da obra fica de fora: o leitor lê a versão com "Obra:" e "Origem:"
     * (conferida pela descrição).
     */
    private fun itemTexts(position: Int): Set<String> {
        val item = server.item(position)
        return buildSet {
            // R4.1: o progresso não aparece como texto; o leitor o lê na barra (conferido pela descrição).
            add(text(R.string.placement_no_subtitle))
            add(text(R.string.lesson_play))
            add(text(R.string.placement_replay))
            add(item.prompt)
            if (position == 1) add(text(R.string.placement_hint_first))
            item.options.forEach { add(it.text) }
            add(text(R.string.placement_answer))
            add(text(R.string.placement_beginner))
        }
    }

    private fun assertTarget(tag: String) {
        val height = node(tag).getUnclippedBoundsInRoot().height
        assertTrue("$tag com $height", height >= 48.dp)
    }

    @Test
    fun readyItemShowsTheClipWithoutSubtitlesTheQuestionAndThreeRadioOptions() {
        open()
        start()

        // Carregando o item 1: o indicador com o texto, sem pergunta, e nada de "Sou iniciante" (ainda não há teste).
        node(OnboardingTestTags.PLACEMENT_LOADING)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_loading_first))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertGone(OnboardingTestTags.PLACEMENT_BEGINNER)
        assertGone(OnboardingTestTags.PLACEMENT_ANSWER)
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 1, 8))

        clipReady(1)

        // Modo ouvindo (formato vertical): o trecho tocando, sem a pergunta.
        assertGone(OnboardingTestTags.PLACEMENT_LOADING)
        assertEquals(listeningTexts(1), screenTexts())
        node(OnboardingTestTags.PLACEMENT_NO_SUBTITLE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_CLIP)
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_clip_a11y_playing))),
            )
        node(OnboardingTestTags.PLACEMENT_PLAY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_pause_a11y))))
        node(OnboardingTestTags.PLACEMENT_SOURCE)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(
                        text(
                            R.string.placement_source_a11y,
                            server
                                .item(1)
                                .clip.credit.workTitle,
                            server
                                .item(1)
                                .clip.credit.origin,
                        ),
                    ),
                ),
            )

        // O primeiro fim do trecho sobe a pergunta.
        clipEnded(1)
        assertEquals(itemTexts(1), screenTexts())
        node(OnboardingTestTags.PLACEMENT_QUESTION).assert(isHeading())
        node(OnboardingTestTags.PLACEMENT_HINT).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_progress, 1, 8))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0f, 0f..8f)))

        // As 3 alternativas: grupo de escolha única, cada linha um botão de opção, nenhuma marcada.
        node(OnboardingTestTags.PLACEMENT_OPTIONS).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
        repeat(3) { index ->
            node(OnboardingTestTags.placementOption(index))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertIsNotSelected()
                .assert(hasAnyAncestor(hasTestTag(OnboardingTestTags.PLACEMENT_OPTIONS)))
        }
        composeRule.onAllNodesWithTag("placement_option_3").assertCountEquals(0)

        // "Responder" desativado, e o leitor diz por quê; "Sou iniciante" à vista.
        node(OnboardingTestTags.PLACEMENT_ANSWER)
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.placement_answer_disabled_hint)))
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed().assertIsEnabled()

        // Alvos de 48 dp ou mais.
        listOf(
            OnboardingTestTags.PLACEMENT_BACK,
            OnboardingTestTags.PLACEMENT_MORE,
            OnboardingTestTags.PLACEMENT_PLAY,
            OnboardingTestTags.PLACEMENT_REPLAY,
            OnboardingTestTags.placementOption(0),
            OnboardingTestTags.placementOption(1),
            OnboardingTestTags.placementOption(2),
            OnboardingTestTags.PLACEMENT_ANSWER,
            OnboardingTestTags.PLACEMENT_BEGINNER,
        ).forEach(::assertTarget)

        // Escolher marca só aquela e ativa "Responder".
        node(OnboardingTestTags.placementOption(2)).performClick()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
        node(OnboardingTestTags.placementOption(0)).assertIsNotSelected()
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertIsEnabled()
    }

    @Test
    fun playPauseAndReplayControlTheClipFreely() {
        open()
        start()
        clipReady(1)
        assertTrue(rig.player.playing)

        node(OnboardingTestTags.PLACEMENT_PLAY).performClick()
        assertFalse(rig.player.playing)
        node(OnboardingTestTags.PLACEMENT_PLAY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_play_a11y))))
        node(OnboardingTestTags.PLACEMENT_CLIP)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_clip_a11y_paused))))

        // Tocar no trecho também retoma.
        node(OnboardingTestTags.PLACEMENT_CLIP).performClick()
        assertTrue(rig.player.playing)

        // "Ouvir de novo" quantas vezes quiser: do começo, tocando, sem 0,75x.
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
        composeRule.waitForIdle()
        repeat(3) {
            rig.player.commands.clear()
            node(OnboardingTestTags.PLACEMENT_REPLAY).performClick()
            assertEquals(listOf("seek:0", "play"), rig.player.commands)
        }
        assertFalse(rig.player.slowOn)
    }

    @Test
    fun answeringGoesToTheNextItemWithoutRightOrWrongFeedback() {
        open()
        start()
        clipReady(1)
        clipEnded(1)

        node(OnboardingTestTags.placementOption(1)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()

        // Enviando: "Responder" com o carregando do próximo trecho (o nome passa ao texto do estado, anunciado),
        // "Sou iniciante" desativado e o progresso no item 1.
        node(OnboardingTestTags.PLACEMENT_ANSWER)
            .assertIsNotEnabled()
            .assertTextEquals(text(R.string.placement_loading_next))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsNotEnabled()
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 1, 8))
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        // O item 2 chegou: a tela fica no item respondido, com a alternativa marcada e "Resposta enviada" no lugar de
        // "Responder" (R4.2), sem dizer se estava certa; o progresso continua no item 1.
        node(OnboardingTestTags.PLACEMENT_ANSWER_SENT).assertTextEquals(text(R.string.placement_answer_sent))
        assertGone(OnboardingTestTags.PLACEMENT_ANSWER)
        node(OnboardingTestTags.placementOption(1)).assertIsSelected()
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 1, 8))

        clipReady(2)
        passAnswerPause()
        // O trecho toca 300 ms depois de a troca terminar (estados.md, seção 9).
        pass(PlacementTestController.SWAP_SETTLE_MILLIS)

        // O item 2, no modo ouvindo: só os textos de um item novo (sem dica), a barra com 1 respondido.
        assertEquals(listeningTexts(2), screenTexts())
        clipEnded(2)
        assertEquals(itemTexts(2), screenTexts())
        assertGone(OnboardingTestTags.PLACEMENT_HINT)
        repeat(3) { node(OnboardingTestTags.placementOption(it)).assertIsNotSelected() }
        node(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(1f, 0f..8f)))
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertIsNotEnabled()
    }

    @Test
    fun theLastAnswerShowsTestFinishedWithAFullBarAndThenTheResult() {
        open()
        start()
        clipReady(1)
        // A1 e A2 com um acerto cada, B1 com os 2 errados: o teste para cedo, no item 6.
        listOf(true, false, true, false, false).forEachIndexed { index, correct -> answer(index + 1, correct) }
        clipEnded(6)
        node(OnboardingTestTags.placementOption(1)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)

        node(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_progress_done))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(8f, 0f..8f)))
        assertGone(OnboardingTestTags.RESULT)

        pass(PlacementTestController.FINISH_HOLD_MILLIS)

        node(OnboardingTestTags.RESULT).assertIsDisplayed()
        assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A2), vm.uiState.value)
        node(OnboardingTestTags.RESULT_LEVEL).assertIsDisplayed()
    }

    @Test
    fun aFailedSendKeepsTheOptionMarkedAndRetryResendsIt() {
        open()
        start()
        clipReady(1)
        clipEnded(1)
        server.failNextAnswerBeforeServer = httpError(500)

        node(OnboardingTestTags.placementOption(2)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)

        node(OnboardingTestTags.PLACEMENT_SEND_NOTICE).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_send_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_send_body), useUnmergedTree = true).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(2)).assertIsSelected()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertTextEquals(text(R.string.common_retry)).assertIsEnabled()

        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        clipReady(2)
        passAnswerPause()

        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 2, 8))
        assertGone(OnboardingTestTags.PLACEMENT_SEND_NOTICE)
        assertEquals(
            listOf(PlacementServer.optionId(1, 2), PlacementServer.optionId(1, 2)),
            rig.api.placementAnswerCalls.map { it.request.optionId },
        )
    }

    @Test
    fun withoutInternetTheSendShowsNoInternetAndGoesWhenTheConnectionReturns() {
        open()
        start()
        clipReady(1)
        clipEnded(1)
        rig.connectivity.setOnline(false)

        node(OnboardingTestTags.placementOption(0)).performClick()
        node(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)

        composeRule.onNodeWithText(text(R.string.placement_offline_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_offline_send_body), useUnmergedTree = true).assertIsDisplayed()
        node(OnboardingTestTags.placementOption(0)).assertIsSelected()
        assertTrue(rig.api.placementAnswerCalls.isEmpty())

        rig.connectivity.setOnline(true)
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        clipReady(2)
        passAnswerPause()
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 2, 8))
    }

    @Test
    fun aClipThatFailsShowsRetryOnTheSameItemAndKeepsBeginner() {
        open()
        start()
        clipReady(1)

        rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = null))
        composeRule.waitForIdle()

        node(OnboardingTestTags.PLACEMENT_CLIP_ERROR).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_clip_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_clip_body), useUnmergedTree = true).assertIsDisplayed()
        // A pergunta não sobe sem ouvir o trecho: nenhuma alternativa para responder.
        assertGone(OnboardingTestTags.PLACEMENT_OPTIONS)
        assertGone(OnboardingTestTags.PLACEMENT_ANSWER)
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed().assertIsEnabled()
        assertTarget(OnboardingTestTags.PLACEMENT_CLIP_RETRY)

        val loads = rig.player.loads.size
        node(OnboardingTestTags.PLACEMENT_CLIP_RETRY).performClick()
        assertEquals(loads + 1, rig.player.loads.size)
        assertEquals(
            PlacementServer.clipId(1),
            rig.player.loads
                .last()
                .first,
        )
        clipReady(1)
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 1, 8))
        clipEnded(1)
        node(OnboardingTestTags.placementOption(0)).assertIsEnabled()
    }

    @Test
    fun aTestThatCannotStartShowsRetryAndNoInternetRetriesByItselfWhenTheConnectionReturns() {
        open()
        val serverStart = rig.api.placementResponse
        rig.api.placementResponse = { throw IOException("sem resposta") }
        start()

        // A API não respondeu: o erro na área do trecho, sem pergunta, sem "Responder" e sem "Sou iniciante".
        node(OnboardingTestTags.PLACEMENT_START_ERROR).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_start_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_start_body), useUnmergedTree = true).assertIsDisplayed()
        assertGone(OnboardingTestTags.PLACEMENT_BEGINNER)
        assertGone(OnboardingTestTags.PLACEMENT_ANSWER)
        assertGone(OnboardingTestTags.PLACEMENT_QUESTION)
        assertTarget(OnboardingTestTags.PLACEMENT_CLIP_RETRY)

        // A conexão cai no meio do pedido: "Sem internet", e o app tenta sozinho uma vez quando ela volta.
        rig.api.placementResponse = {
            rig.connectivity.setOnline(false)
            throw IOException("sem rede")
        }
        node(OnboardingTestTags.PLACEMENT_CLIP_RETRY).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.placement_offline_title), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_offline_body), useUnmergedTree = true).assertIsDisplayed()

        rig.api.placementResponse = serverStart
        rig.connectivity.setOnline(true)
        composeRule.waitForIdle()
        clipReady(1)
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()
        clipEnded(1)
        node(OnboardingTestTags.PLACEMENT_QUESTION).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()
        assertEquals(3, rig.api.placementCalls)
    }

    @Test
    fun creditsOpenTheLessonSheetAndPauseTheClip() {
        open()
        start()
        clipReady(1)

        node(OnboardingTestTags.PLACEMENT_MORE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.lesson_more_a11y))))
            .performClick()
        composeRule.waitForIdle()
        assertFalse(rig.player.playing)
        node(OnboardingTestTags.PLACEMENT_MENU_CREDITS).performClick()
        composeRule.waitForIdle()

        node(LessonTestTags.CREDITS_SHEET).assertIsDisplayed()
        node(LessonTestTags.CREDITS_WORK).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                checkNotNull(
                    server
                        .item(1)
                        .clip.credit.attribution,
                ),
                substring = true,
                useUnmergedTree = true,
            ).assertIsDisplayed()

        // O voltar fecha o sheet primeiro, sem sair do teste, e o trecho não volta a tocar sozinho.
        pressBack(composeRule)
        assertGone(LessonTestTags.CREDITS_SHEET)
        assertTrue(vm.uiState.value is OnboardingUiState.Placement)
        assertFalse(rig.player.playing)
    }

    @Test
    fun backInTheMiddleDiscardsTheTestAndShowsWelcome() {
        open()
        start()
        clipReady(1)
        answer(1, correct = true)

        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()

        node(OnboardingTestTags.WELCOME).assertIsDisplayed()
        assertEquals(PlacementTestUiState.Starting, vm.placementTest.value)
        assertTrue(rig.player.released)

        // Começar de novo é um teste novo, do item 1.
        start()
        clipReady(1)
        node(OnboardingTestTags.PLACEMENT_PROGRESS).assertContentDescriptionEquals(text(R.string.placement_progress, 1, 8))
        assertEquals(2, server.started.size)
    }

    @Test
    fun largeFontKeepsEverythingReachableWithTheSourceBelowTheClip() {
        open(fontScale = 2f)
        start()
        clipReady(1)
        clipEnded(1)

        // A linha da obra fica na faixa entre o trecho e o painel; "Responder" e "Sou iniciante" seguem fixos e com 48 dp.
        node(OnboardingTestTags.PLACEMENT_SOURCE).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_ANSWER).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()
        node(OnboardingTestTags.PLACEMENT_REPLAY).assertIsDisplayed()
        assertTarget(OnboardingTestTags.PLACEMENT_ANSWER)
        assertTarget(OnboardingTestTags.PLACEMENT_BEGINNER)
        val top = node(OnboardingTestTags.PLACEMENT_REPLAY).getUnclippedBoundsInRoot()
        val source = node(OnboardingTestTags.PLACEMENT_SOURCE).getUnclippedBoundsInRoot()
        assertTrue(source.top >= top.bottom)
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"
    }
}
