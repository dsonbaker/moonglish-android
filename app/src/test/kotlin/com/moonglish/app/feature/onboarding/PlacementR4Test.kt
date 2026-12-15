package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.designsystem.component.MoonglishComponentTestTags
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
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
import java.io.IOException
import java.time.Duration
import kotlin.math.abs

/**
 * Identidade nova, ticket 07, subtarefa d (rodada R4, aprovada pelo dono em 2026-12-14), na S-03 de verdade no
 * tamanho do Galaxy A26, com o servidor falso do teste de nível ([PlacementServer]) e o relógio de quadros do Compose
 * (`mainClock`) nas mãos do teste:
 * - C1 (R4.1): a barra do topo fica sem o texto "Trecho X de até 8"; o leitor de tela continua lendo o valor.
 * - C2 (R4.2): com a resposta aceita, a tela fica parada de 800 a 1200 ms no item respondido, com a alternativa
 *   marcada e "Resposta enviada" (anunciado), igual para a certa e a errada, e só então o próximo item entra; com
 *   "Remover animações", a mesma pausa e a troca por esmaecimento de 200 ms.
 * - C3 (R4.3, com a decisão do dono de 2026-12-15, 07e): o Lumi do carregando entre trechos só aparece se o trecho
 *   continuar carregando 500 ms depois da chegada do próximo item (o fim da resposta), não da entrada da página: na
 *   carga lenta ele já está na página quando ela entra; pronto antes de 500 ms, o item entra direto, sem o Lumi.
 *
 * O controlador conta o tempo no relógio do app (o `Looper` do Robolectric, [pass]); a tela, no relógio de quadros.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
class PlacementR4Test {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var rig: OnboardingRig
    private lateinit var server: PlacementServer
    private lateinit var vm: OnboardingViewModel

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    /**
     * Abre a S-03 com [reducedMotion] na tela. Com [systemSetting], liga também o "Remover animações" do sistema, que
     * o Lumi do carregando lê sozinho.
     */
    private fun open(
        reducedMotion: Boolean,
        systemSetting: Boolean = false,
    ) {
        if (systemSetting) Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        LottieCompositionFactory.fromRawResSync(context, R.raw.lumi_neutro_teste)
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        server = PlacementServer(rig.api).install()
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val test by vm.placementTest.collectAsStateWithLifecycle()
            MoonglishTheme {
                (state as? OnboardingUiState.Placement)?.let { placement ->
                    PlacementScreen(state = placement, test = test, actions = vm, reducedMotion = reducedMotion)
                }
            }
        }
        composeRule.waitForIdle()
        vm.onStart()
        composeRule.waitForIdle()
    }

    /** O tempo do relógio do app passa (o carregando mínimo depois de "Responder", o teto de 1 s da troca). */
    private fun pass(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    private fun emit(event: ClipPlayerEvent) {
        rig.player.emit(event)
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
    }

    /** Um quadro do relógio da tela, com o que o app tinha para rodar antes. */
    private fun frame() {
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Avança quadro a quadro até [condition], no máximo [MAX_FRAMES]; devolve o momento no relógio da tela. */
    private fun frameUntil(
        what: String,
        condition: () -> Boolean,
    ): Long {
        var frames = 0
        while (!condition()) {
            assertTrue("esperando: $what", frames < MAX_FRAMES)
            frame()
            frames++
        }
        return composeRule.mainClock.currentTime
    }

    private fun exists(tag: String): Boolean = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun pages(): Int =
        composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun pageKeys(): List<String> =
        composeRule
            .onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.config[PlacementPageKey] }

    private fun item(): PlacementTestUiState.Item = vm.placementTest.value as PlacementTestUiState.Item

    /** Todos os textos visíveis da tela, também os de dentro dos nós fundidos para o leitor. */
    private fun screenTexts(): Set<String> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            .toSet()

    /**
     * O que a tela mostra do item [position] que é igual em qualquer item: sem a pergunta, as alternativas, a obra e a
     * dica que só o item 1 tem.
     */
    private fun commonTexts(position: Int): Set<String> {
        val item = server.item(position)
        val own =
            setOf(item.prompt, text(R.string.placement_hint_first)) + item.options.map { it.text } +
                text(R.string.placement_source, item.clip.credit.workTitle, item.clip.credit.origin)
        return screenTexts() - own
    }

    /** O topo de cada página na tela, sem o corte da janela (a que sai fica acima de 0). */
    private fun pageTops(): List<Float> {
        val pages = composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE, useUnmergedTree = true)
        return List(pages.fetchSemanticsNodes().size) { pages[it].getUnclippedBoundsInRoot().top.value }
    }

    private fun lumiShown(): Boolean = exists(OnboardingLumiTestTags.PLACEMENT_BREATHING) || exists(OnboardingLumiTestTags.PLACEMENT_STILL)

    private fun assertProgressRead(
        description: String,
        answered: Int,
    ) {
        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_PROGRESS)
            .assertContentDescriptionEquals(description)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(answered.toFloat(), 0f..PlacementServer.MAX_ITEMS.toFloat()),
                ),
            )
        // Na tela, nenhum texto de progresso: nem "Trecho N de até 8", nem "Teste concluído".
        val progressTexts =
            (1..PlacementServer.MAX_ITEMS).map { text(R.string.placement_progress, it, PlacementServer.MAX_ITEMS) } +
                text(R.string.placement_progress_done)
        progressTexts.forEach { shown ->
            assertTrue(
                "\"$shown\" não aparece na tela",
                composeRule.onAllNodes(hasText(shown), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
            )
        }
    }

    /** O item [position] fica pronto e o trecho chega ao fim: a pergunta sobe. */
    private fun listen(position: Int) {
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
        emit(ClipPlayerEvent.Ended(PlacementServer.clipId(position)))
    }

    /** O nó de "Responder" no painel, como o leitor de tela o vê. */
    private fun answerNodeId(): Int = composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).fetchSemanticsNode().id

    /** Escolhe a alternativa [index] e toca em "Responder"; o relógio da tela para a partir daqui. */
    private fun answer(index: Int) {
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(index)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        // O carregando mínimo passa e o servidor aceita a resposta.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.MIN_LOADING_MILLIS))
    }

    /** O que a pausa mostrou do item respondido, para comparar a certa com a errada. */
    private class Pause(
        val millis: Long,
        val texts: Set<String>,
    )

    /**
     * Responde o item [position] com a alternativa [index], com o próximo trecho já pronto (o primeiro quadro na hora):
     * mede a pausa, do primeiro quadro com "Resposta enviada" até a troca começar, conferindo cada quadro dela.
     */
    private fun answerAndMeasurePause(
        position: Int,
        index: Int,
    ): Pause {
        rig.player.firstFramePages.value = setOf(0)
        val answerNode = answerNodeId()
        answer(index)
        val start = frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }
        val texts = commonTexts(position)
        var frames = 0
        while (pages() == 1) {
            assertTrue("a pausa acaba", frames < MAX_FRAMES)
            assertEquals("parado no item respondido", listOf(PlacementServer.itemId(position)), pageKeys())
            composeRule.onNodeWithTag(OnboardingTestTags.placementOption(index)).assertIsSelected().assertIsNotEnabled()
            composeRule
                .onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER_SENT)
                .assert(hasText(text(R.string.placement_answer_sent)))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            assertEquals(
                "o nó que tinha \"Responder\" é o que diz \"Resposta enviada\"",
                answerNode,
                composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER_SENT).fetchSemanticsNode().id,
            )
            assertFalse("sem Responder na pausa", exists(OnboardingTestTags.PLACEMENT_ANSWER))
            assertNoVerdict()
            frame()
            frames++
        }
        val swap = composeRule.mainClock.currentTime
        assertEquals(
            "a troca leva do item respondido ao próximo",
            setOf(PlacementServer.itemId(position), PlacementServer.itemId(position + 1)),
            pageKeys().toSet(),
        )
        return Pause(swap - start, texts)
    }

    /** Nada diz se a resposta estava certa: nem a marca da alternativa, nem o Lumi ou o mascote reagindo. */
    private fun assertNoVerdict() {
        assertFalse(exists(MoonglishComponentTestTags.OPTION_CORRECT_ICON))
        assertFalse(exists(MoonglishComponentTestTags.OPTION_WRONG_ICON))
        listOf(MascotExpression.CELEBRATING, MascotExpression.ENCOURAGING, MascotExpression.HAPPY).forEach { expression ->
            assertFalse(exists(MascotTestTags.animation(expression)))
            assertFalse(exists(MascotTestTags.still(expression)))
        }
    }

    /** Termina a troca em andamento e devolve quanto ela durou desde [start], no relógio da tela. */
    private fun finishSwap(start: Long): Long = frameUntil("a troca termina") { pages() == 1 } - start

    // C1 (R4.1)

    @Test
    fun theTopBarShowsOnlyTheBarAndTheScreenReaderStillReadsTheProgress() {
        open(reducedMotion = false)
        assertProgressRead(text(R.string.placement_progress, 1, PlacementServer.MAX_ITEMS), answered = 0)

        listen(1)
        assertProgressRead(text(R.string.placement_progress, 1, PlacementServer.MAX_ITEMS), answered = 0)

        answerAndMeasurePause(position = 1, index = 0)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(listOf(PlacementServer.itemId(2)), pageKeys())
        assertProgressRead(text(R.string.placement_progress, 2, PlacementServer.MAX_ITEMS), answered = 1)
    }

    @Test
    fun atTheEndTheBarIsFullWithoutTextAndTheScreenReaderReadsTestFinished() {
        open(reducedMotion = true)
        // Errar os 2 itens do A1 encerra o teste (regra do servidor): o fim depois do item 2.
        listen(1)
        answerAndMeasurePause(position = 1, index = 1)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        listen(2)
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(1)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)

        assertTrue(vm.placementTest.value is PlacementTestUiState.Done)
        assertProgressRead(text(R.string.placement_progress_done), answered = PlacementServer.MAX_ITEMS)
        // O item respondido fica parado com "Resposta enviada", como nos outros itens.
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER_SENT).assert(hasText(text(R.string.placement_answer_sent)))
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(1)).assertIsSelected()
    }

    // C2 (R4.2)

    @Test
    fun afterAnsweringTheScreenPausesAboutOneSecondTheSameForARightAndAWrongAnswer() {
        open(reducedMotion = false)

        listen(1)
        val right = answerAndMeasurePause(position = 1, index = 0)
        val slide = finishSwap(composeRule.mainClock.currentTime)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        listen(2)
        val wrong = answerAndMeasurePause(position = 2, index = 1)

        assertTrue("a pausa da certa dura de 800 a 1200 ms: ${right.millis}", right.millis in PAUSE_RANGE)
        assertTrue("a pausa da errada dura de 800 a 1200 ms: ${wrong.millis}", wrong.millis in PAUSE_RANGE)
        assertTrue(
            "o mesmo tempo para a certa e a errada: ${right.millis}, ${wrong.millis}",
            abs(right.millis - wrong.millis) <= FRAME_MILLIS,
        )
        assertEquals("a mesma tela para a certa e a errada", right.texts, wrong.texts)
        assertTrue("com \"Resposta enviada\"", text(R.string.placement_answer_sent) in right.texts)
        assertTrue("o deslize segue em 350 ms: $slide", slide <= MoonglishMotion.MEDIUM_MILLIS + SWAP_SLACK_MILLIS)
    }

    @Test
    fun theNodeThatSaidAnswerNowSaysAnswerSentAsAStatusMessage() {
        open(reducedMotion = false)
        listen(1)
        rig.player.firstFramePages.value = setOf(0)
        val before =
            composeRule
                .onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER)
                .assert(hasText(text(R.string.placement_answer)))
                .fetchSemanticsNode()
        answer(0)
        frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }

        // O TalkBack anuncia a troca de texto num nó com liveRegion; um nó novo no lugar do botão ele pode não ler.
        val after =
            composeRule
                .onNode(hasText(text(R.string.placement_answer_sent)))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
                .fetchSemanticsNode()
        assertEquals("o mesmo nó, com outro texto", before.id, after.id)
        assertTrue(
            "\"Responder\" saiu da tela",
            composeRule.onAllNodes(hasText(text(R.string.placement_answer)), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )
        assertFalse("não é alvo de toque", after.config.contains(SemanticsActions.OnClick))
    }

    @Test
    fun theSlideStartsOnlyAfterThePauseAndBothPagesMoveTogether() {
        open(reducedMotion = false)
        listen(1)
        answerAndMeasurePause(position = 1, index = 0)

        // No meio do deslize, a página que sai sobe e a que entra vem de baixo.
        repeat(MID_SWAP_FRAMES) { frame() }
        val bounds = pageTops()
        assertEquals(2, bounds.size)
        assertTrue("a que sai sobe: $bounds", bounds.any { it < 0f })
        assertTrue("a que entra vem de baixo: $bounds", bounds.any { it > 0f })
    }

    @Test
    fun withReducedMotionThePauseIsTheSameAndTheSwapIsA200MillisecondFade() {
        open(reducedMotion = true)

        listen(1)
        val pause = answerAndMeasurePause(position = 1, index = 0)
        val swapStart = composeRule.mainClock.currentTime
        assertTrue("a pausa dura de 800 a 1200 ms: ${pause.millis}", pause.millis in PAUSE_RANGE)

        // Esmaecimento: as duas páginas no lugar, sem deslizar.
        repeat(MID_SWAP_FRAMES / 2) { frame() }
        val tops = pageTops()
        assertEquals(2, tops.size)
        assertTrue("nada desliza: $tops", tops.all { it == 0f })
        val fade = finishSwap(swapStart)
        assertTrue(
            "o esmaecimento dura 200 ms: $fade",
            fade in MoonglishMotion.SHORT_MILLIS..MoonglishMotion.SHORT_MILLIS + SWAP_SLACK_MILLIS,
        )
        assertEquals(listOf(PlacementServer.itemId(2)), pageKeys())
    }

    @Test
    fun aFailedSendShowsNoAnswerSentAndNoPause() {
        open(reducedMotion = false)
        listen(1)
        server.failNextAnswerBeforeServer = IOException("sem rota")
        composeRule.onNodeWithTag(OnboardingTestTags.placementOption(0)).performClick()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)

        // A resposta não foi aceita: nada de "Resposta enviada", a faixa de erro e "Tentar de novo".
        assertFalse(exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT))
        assertTrue(exists(OnboardingTestTags.PLACEMENT_SEND_NOTICE))
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).assert(hasText(text(R.string.common_retry)))
        assertEquals(listOf(PlacementServer.itemId(1)), pageKeys())
    }

    // C3 (R4.3, com a decisão do dono de 2026-12-15: os 500 ms contam da chegada do próximo item)

    /** Quando o próximo item chegou (o fim da resposta) e quando a página dele entrou, no relógio da tela. */
    private data class SlowSwap(
        val arrived: Long,
        val entered: Long,
    )

    /**
     * Responde o item 1 com o próximo trecho ainda sem quadro: a pausa passa e a troca sai pelo teto de 1 s (Q19).
     * Na pausa, a tela fica no item respondido, sem o Lumi.
     */
    private fun swapToASlowSecondItem(): SlowSwap {
        listen(1)
        rig.player.firstFramePages.value = emptySet()
        answer(0)
        // O primeiro quadro com "Resposta enviada" é o da chegada do item 2: a tela vê o item novo ali.
        val arrived = frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }
        assertEquals(PlacementServer.itemId(2), item().item.id)
        assertTrue(item().afterAnswer)
        repeat(((PAUSE_RANGE.last + FRAME_MILLIS) / FRAME_MILLIS).toInt()) { frame() }
        // A pausa passou, mas o trecho ainda não tem quadro: a tela continua no item respondido.
        assertEquals(listOf(PlacementServer.itemId(1)), pageKeys())
        assertFalse(lumiShown())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlacementTestController.SWAP_TIMEOUT_MILLIS))
        val entered = frameUntil("o item 2 entra") { PlacementServer.itemId(2) in pageKeys() }
        assertEquals(PlacementClipStatus.Loading, item().clip)
        return SlowSwap(arrived, entered)
    }

    /** Antes de 500 ms desde [since], nem o Lumi nem o carregando entre trechos. */
    private fun assertNoEarlyLumi(since: Long) {
        val elapsed = composeRule.mainClock.currentTime - since
        if (elapsed < LUMI_DELAY_MILLIS) {
            assertFalse("sem o Lumi antes de 500 ms: $elapsed", lumiShown())
            assertFalse("sem o carregando antes de 500 ms: $elapsed", exists(OnboardingTestTags.PLACEMENT_LOADING))
        }
    }

    @Test
    fun theLumiNeverShowsBefore500MillisecondsFromTheArrivalOfTheNextItem() {
        open(reducedMotion = false)
        listen(1)
        rig.player.firstFramePages.value = emptySet()
        answer(0)
        val arrived = frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }

        // Quadro a quadro desde a chegada, até o item 2 entrar com o trecho ainda carregando: nada antes de 500 ms.
        val shown =
            frameUntil("o Lumi aparece") {
                assertNoEarlyLumi(arrived)
                lumiShown()
            }
        assertTrue("não antes de 500 ms da chegada: ${shown - arrived}", shown - arrived >= LUMI_DELAY_MILLIS)
        assertEquals(PlacementClipStatus.Loading, item().clip)
        assertTrue("na página do item 2", PlacementServer.itemId(2) in pageKeys())
    }

    @Test
    fun onASlowLoadTheLumiIsAlreadyThereWhenTheNextItemEnters() {
        open(reducedMotion = false)
        val swap = swapToASlowSecondItem()

        // A página entra depois da pausa e da troca, bem depois de 500 ms da chegada: o Lumi já está nela, sem
        // nenhum quadro de fundo vazio.
        val enteredAfter = swap.entered - swap.arrived
        assertTrue("a página entra depois de 500 ms da chegada: $enteredAfter", enteredAfter >= LUMI_DELAY_MILLIS)
        assertTrue("o Lumi no primeiro quadro da página que entra", lumiShown())
        assertTrue("o neutro que respira", exists(OnboardingLumiTestTags.PLACEMENT_BREATHING))
        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_LOADING)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_loading_next))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertNoVerdict()

        // Até a troca terminar e depois dela, o Lumi fica enquanto o trecho carrega.
        finishSwap(swap.entered)
        repeat(MID_SWAP_FRAMES) {
            assertTrue("o Lumi continua enquanto carrega", lumiShown())
            frame()
        }

        // O trecho fica pronto: o Lumi sai.
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(2)))
        frame()
        assertFalse(lumiShown())
    }

    @Test
    fun aClipReadyWithin500MillisecondsOfArrivingNeverShowsTheLumi() {
        open(reducedMotion = false)
        listen(1)
        rig.player.firstFramePages.value = emptySet()
        answer(0)
        val arrived = frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }

        // O trecho do item 2 fica pronto 300 ms depois de chegar: o Lumi nunca aparece, nem quando a página entra.
        while (composeRule.mainClock.currentTime - arrived < FAST_CLIP_MILLIS) {
            assertFalse(lumiShown())
            frame()
        }
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(2)))
        frameUntil("o item 2 entra") {
            assertFalse("sem o Lumi na pausa", lumiShown())
            PlacementServer.itemId(2) in pageKeys()
        }
        repeat(LONG_WATCH_FRAMES) {
            assertFalse("sem o Lumi", lumiShown())
            assertFalse(exists(OnboardingTestTags.PLACEMENT_LOADING))
            frame()
        }
        assertEquals(PlacementClipStatus.Ready, item().clip)
        assertEquals(listOf(PlacementServer.itemId(2)), pageKeys())
    }

    @Test
    fun aClipAlreadyReadyEntersDirectlyWithoutTheLumi() {
        open(reducedMotion = false)
        listen(1)
        rig.player.firstFramePages.value = setOf(0)
        answer(0)
        // O trecho do item 2 fica pronto durante a pausa.
        frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }
        emit(ClipPlayerEvent.Ready(PlacementServer.clipId(2)))
        frameUntil("o item 2 entra") { PlacementServer.itemId(2) in pageKeys() }
        repeat(LONG_WATCH_FRAMES) {
            assertFalse("sem o Lumi", lumiShown())
            assertFalse(exists(OnboardingTestTags.PLACEMENT_LOADING))
            frame()
        }
        assertEquals(listOf(PlacementServer.itemId(2)), pageKeys())
    }

    @Test
    fun aRetryAfterTheClipFailsWaits500MillisecondsAgain() {
        open(reducedMotion = false)
        listen(1)
        rig.player.firstFramePages.value = emptySet()
        answer(0)
        frameUntil("Resposta enviada") { exists(OnboardingTestTags.PLACEMENT_ANSWER_SENT) }
        // O trecho do item 2 falha durante a pausa: a página entra com o erro.
        emit(ClipPlayerEvent.Failed(PlacementServer.clipId(2), httpStatus = null))
        frameUntil("o item 2 entra com o erro") {
            PlacementServer.itemId(2) in pageKeys() && exists(OnboardingTestTags.PLACEMENT_CLIP_ERROR)
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        // "Tentar de novo": o carregamento novo conta do toque, não da chegada do item.
        vm.onPlacementRetry()
        assertEquals(PlacementClipStatus.Loading, item().clip)
        // O primeiro quadro sem o erro é o do carregando novo.
        val retried = frameUntil("o carregando volta") { !exists(OnboardingTestTags.PLACEMENT_CLIP_ERROR) }
        assertFalse("sem o Lumi na hora do toque", lumiShown())
        val shown = frameUntil("o Lumi aparece") { lumiShown() }
        assertTrue("não antes de 500 ms do toque: ${shown - retried}", shown - retried >= LUMI_DELAY_MILLIS - FRAME_MILLIS)
        assertTrue("logo depois de 500 ms do toque: ${shown - retried}", shown - retried <= LUMI_DELAY_MILLIS + FRAME_MILLIS * 2)
    }

    @Test
    fun withReducedMotionTheLumiAlsoCountsFromTheArrivalAndIsStill() {
        open(reducedMotion = true, systemSetting = true)
        val swap = swapToASlowSecondItem()
        assertTrue("o Lumi no primeiro quadro da página que entra", lumiShown())
        assertTrue("o neutro parado", exists(OnboardingLumiTestTags.PLACEMENT_STILL))
        assertFalse(exists(OnboardingLumiTestTags.PLACEMENT_BREATHING))
        assertTrue(swap.entered - swap.arrived >= LUMI_DELAY_MILLIS)
    }

    private companion object {
        /** R4.2: a pausa depois da resposta, de 800 a 1200 ms (o pedido do dono, não a constante do app). */
        val PAUSE_RANGE = 800L..1_200L

        /** R4.3: o Lumi só depois de 500 ms de carregando, contados da chegada do item. */
        const val LUMI_DELAY_MILLIS = 500L
        const val FRAME_MILLIS = 16L

        /** Folga de quadros entre o fim da animação e a página sair da árvore. */
        const val SWAP_SLACK_MILLIS = 64

        const val MAX_FRAMES = 300
        const val MID_SWAP_FRAMES = 8
        const val FAST_CLIP_MILLIS = 300L
        const val LONG_WATCH_FRAMES = 120
    }
}
