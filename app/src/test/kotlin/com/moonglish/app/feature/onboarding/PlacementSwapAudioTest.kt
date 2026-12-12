package com.moonglish.app.feature.onboarding

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementDriver
import com.moonglish.app.testing.PlacementServer
import kotlinx.coroutines.test.TestScope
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
 * Ticket 05 do Teste de nível, subtarefa b2, critério C1 (estados.md, seção 9, momento 5 e tabela de tempos): o trecho
 * do item que entra de baixo para cima só toca sozinho 300 ms depois de a troca terminar na tela; com leitor de tela,
 * depois do anúncio. O item 1, que não troca, toca quando fica pronto. Segurado (menu, confirmação, segundo plano),
 * não toca.
 *
 * - [Controller]: o ViewModel no tempo virtual do `runTest` ([PlacementDriver]), com a tela representada pelo aviso
 *   do fim da troca ([OnboardingViewModel.onPlacementItemSettled]).
 * - [Screen]: a S-03 de verdade avisa o fim da troca quando o deslize de 350 ms termina e, com "Remover animações",
 *   quando termina o esmaecimento de 200 ms, nunca antes.
 */
class PlacementSwapAudioTest {
    class Controller {
        @get:Rule
        val mainDispatcherRule = MainDispatcherRule()

        /** Aluno novo que já respondeu à S-40: "Começar" vai direto à S-03. */
        private fun TestScope.newLearner(): PlacementDriver {
            val rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
            PlacementServer(rig.api).install()
            return PlacementDriver(rig, this).also { it.open() }
        }

        private fun PlacementDriver.advance(millis: Long) {
            scope.testScheduler.advanceTimeBy(millis)
            scope.testScheduler.runCurrent()
        }

        private fun PlacementDriver.ready(position: Int) {
            rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
            scope.testScheduler.runCurrent()
        }

        /** O trecho está tocando: o player e o estado da tela dizem o mesmo. */
        private fun PlacementDriver.assertPlaying() {
            assertTrue("o player toca", rig.player.playing)
            assertTrue("a tela mostra Pausar", item.playing)
        }

        /** Nada tocou desde [since] (posição na lista de comandos do player). */
        private fun PlacementDriver.assertSilent(since: Int) {
            assertFalse("o player não toca", rig.player.playing)
            assertFalse("a tela mostra Tocar", item.playing)
            assertFalse("nenhum play: ${rig.player.commands}", "play" in rig.player.commands.drop(since))
        }

        /** Responde o item 1 e o item 2 chega depois da resposta; devolve a posição dos comandos do player nesse ponto. */
        private fun PlacementDriver.reachSecondItem(): Int {
            start()
            answer(correct = true)
            assertEquals(2, item.item.position)
            assertTrue(item.afterAnswer)
            return rig.player.commands.size
        }

        @Test
        fun theFirstItemPlaysAsSoonAsItIsReadyBecauseItDoesNotSwap() =
            runTest {
                val driver = newLearner()
                driver.start()
                val before = testScheduler.currentTime

                driver.ready(1)

                driver.assertPlaying()
                assertEquals("sem espera: o item 1 não entra deslizando", before, testScheduler.currentTime)
            }

        @Test
        fun theNextItemIsSilentUntil300MillisecondsAfterTheSwapEnds() =
            runTest {
                val driver = newLearner()
                val since = driver.reachSecondItem()

                // Pronto, mas a troca ainda não terminou na tela: nada toca, por mais que o tempo passe.
                driver.ready(2)
                assertEquals(PlacementClipStatus.Ready, driver.item.clip)
                driver.advance(SLOW_SCREEN_MILLIS)
                driver.assertSilent(since)

                // O aviso da página que saiu (o item 1) não vale para o item 2.
                driver.vm.onPlacementItemSettled(PlacementServer.itemId(1))
                driver.advance(SLOW_SCREEN_MILLIS)
                driver.assertSilent(since)

                // A troca termina: parado a 299 ms, tocando a 300 ms.
                driver.vm.onPlacementItemSettled(PlacementServer.itemId(2))
                driver.advance(PlacementTestController.SWAP_SETTLE_MILLIS - 1)
                driver.assertSilent(since)
                driver.advance(1)
                driver.assertPlaying()
                assertEquals(
                    listOf("play"),
                    driver.rig.player.commands
                        .drop(since)
                        .filter { it == "play" },
                )
            }

        @Test
        fun aClipThatIsReadyOnlyAfterTheSwapPlaysWhenItIsReady() =
            runTest {
                val driver = newLearner()
                val since = driver.reachSecondItem()

                // A troca começou pelo teto de 1 s (Q19) e terminou com o trecho ainda carregando.
                driver.vm.onPlacementItemSettled(PlacementServer.itemId(2))
                driver.advance(PlacementTestController.SWAP_SETTLE_MILLIS)
                driver.assertSilent(since)

                driver.ready(2)
                driver.assertPlaying()
            }

        @Test
        fun withTheScreenReaderTheNextItemWaitsForTheAnnouncementAfterTheSwap() =
            runTest {
                val driver = newLearner()
                driver.vm.onPlacementScreenReader(true)
                val since = driver.reachSecondItem()
                driver.ready(2)

                driver.vm.onPlacementItemSettled(PlacementServer.itemId(2))
                val wait = PlacementTestController.SWAP_SETTLE_MILLIS + PlacementTestController.SCREEN_READER_ANNOUNCEMENT_MILLIS
                driver.advance(wait - 1)
                driver.assertSilent(since)
                driver.advance(1)
                driver.assertPlaying()
            }

        @Test
        fun theMenuOpenedDuringTheSwapKeepsTheNextItemSilent() =
            heldDuringTheSwap(
                hold = { vm.onPlacementOptionsVisible(true) },
                release = { vm.onPlacementOptionsVisible(false) },
            )

        @Test
        fun theBeginnerConfirmationOpenedDuringTheSwapKeepsTheNextItemSilent() =
            heldDuringTheSwap(
                hold = { vm.onBeginner() },
                release = { vm.onBeginnerCancel() },
            )

        @Test
        fun goingToTheBackgroundDuringTheSwapKeepsTheNextItemSilent() =
            heldDuringTheSwap(
                hold = { vm.onPlacementForeground(false) },
                release = { vm.onPlacementForeground(true) },
            )

        @Test
        fun anItemHeldBeforeTheSwapEndsStaysSilent() =
            runTest {
                val driver = newLearner()
                val since = driver.reachSecondItem()
                driver.ready(2)

                // O menu abre e fecha com a troca ainda andando; depois ela termina.
                driver.vm.onPlacementOptionsVisible(true)
                driver.vm.onPlacementOptionsVisible(false)
                driver.vm.onPlacementItemSettled(PlacementServer.itemId(2))
                driver.advance(SLOW_SCREEN_MILLIS)

                driver.assertSilent(since)
            }

        /** Segura o item 2 no meio dos 300 ms depois da troca e solta: ele não toca sozinho depois. */
        private fun heldDuringTheSwap(
            hold: PlacementDriver.() -> Unit,
            release: PlacementDriver.() -> Unit,
        ) = runTest {
            val driver = newLearner()
            val since = driver.reachSecondItem()
            driver.ready(2)
            driver.vm.onPlacementItemSettled(PlacementServer.itemId(2))
            driver.advance(PlacementTestController.SWAP_SETTLE_MILLIS / 2)

            driver.hold()
            driver.advance(PlacementTestController.SWAP_SETTLE_MILLIS)
            driver.release()
            driver.advance(SLOW_SCREEN_MILLIS)

            driver.assertSilent(since)
        }
    }

    /** A S-03 de verdade no tamanho do Galaxy A26, com o relógio de quadros nas mãos do teste. */
    @RunWith(AndroidJUnit4::class)
    @Config(qualifiers = "w384dp-h832dp")
    class Screen {
        @get:Rule
        val composeRule = createAndroidComposeRule<ComponentActivity>()

        private lateinit var rig: OnboardingRig
        private lateinit var vm: OnboardingViewModel

        /** Os avisos de fim de troca que a tela mandou, com o momento do relógio de quadros. */
        private val settled = mutableListOf<Pair<String, Long>>()

        /** O último aviso de cada item no relógio do app (o do `delay` do controlador). */
        private val settledAtUptime = mutableMapOf<String, Long>()

        private fun open(reducedMotion: Boolean) {
            rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
            PlacementServer(rig.api).install()
            vm = rig.viewModel()
            val actions =
                object : OnboardingActions by vm {
                    override fun onPlacementItemSettled(itemId: String) {
                        settled += itemId to composeRule.mainClock.currentTime
                        settledAtUptime[itemId] = SystemClock.uptimeMillis()
                        vm.onPlacementItemSettled(itemId)
                    }
                }
            composeRule.setContent {
                val state by vm.uiState.collectAsStateWithLifecycle()
                val test by vm.placementTest.collectAsStateWithLifecycle()
                MoonglishTheme {
                    (state as? OnboardingUiState.Placement)?.let { placement ->
                        PlacementScreen(state = placement, test = test, actions = actions, reducedMotion = reducedMotion)
                    }
                }
            }
            composeRule.waitForIdle()
            vm.onStart()
            composeRule.waitForIdle()
        }

        private fun pass(millis: Long) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
            composeRule.waitForIdle()
        }

        private fun emit(event: ClipPlayerEvent) {
            rig.player.emit(event)
            composeRule.waitForIdle()
        }

        private fun pages(): Int =
            composeRule.onAllNodesWithTag(OnboardingTestTags.PLACEMENT_PAGE, useUnmergedTree = true).fetchSemanticsNodes().size

        private fun settledFor(position: Int) = settled.filter { it.first == PlacementServer.itemId(position) }

        /**
         * Item 1 respondido; o item 2 fica pronto e a troca anda quadro a quadro. Devolve quanto ela durou, do primeiro
         * quadro com as duas páginas até o aviso do fim.
         */
        private fun swapToSecondItem(): Long {
            emit(ClipPlayerEvent.Ready(PlacementServer.clipId(1)))
            emit(ClipPlayerEvent.Ended(PlacementServer.clipId(1)))
            composeRule.onNodeWithTag(OnboardingTestTags.placementOption(0)).performClick()
            composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
            pass(PlacementTestController.MIN_LOADING_MILLIS)

            composeRule.mainClock.autoAdvance = false
            rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(2)))
            shadowOf(Looper.getMainLooper()).idle()
            var frames = 0
            while (pages() < 2 && frames < MAX_FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                frames++
            }
            assertEquals("a troca começou", 2, pages())
            val start = composeRule.mainClock.currentTime
            while (settledFor(2).isEmpty() && frames < MAX_FRAMES) {
                // Enquanto o aviso não sai, nada toca, com as duas páginas ou não.
                assertFalse(rig.player.playing)
                composeRule.mainClock.advanceTimeByFrame()
                frames++
            }
            val notice = settledFor(2).single()
            assertEquals("o aviso sai com a troca terminada, uma página só", 1, pages())
            assertFalse("o trecho ainda não toca no fim da troca", rig.player.playing)
            return notice.second - start
        }

        /** O trecho toca 300 ms depois do aviso, no relógio do app: parado a 299 ms e tocando a 300 ms. */
        private fun assertPlaysAfterSettle() {
            val settledAt = checkNotNull(settledAtUptime[PlacementServer.itemId(2)])
            shadowOf(Looper.getMainLooper()).idleFor(
                Duration.ofMillis(
                    settledAt + PlacementTestController.SWAP_SETTLE_MILLIS - 1 - SystemClock.uptimeMillis(),
                ),
            )
            assertFalse("parado a 299 ms do fim da troca", rig.player.playing)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
            assertTrue("tocando a 300 ms do fim da troca", rig.player.playing)
            composeRule.mainClock.autoAdvance = true
            assertEquals("um aviso só por troca", 1, settledFor(2).size)
        }

        @Test
        fun theScreenSignalsTheEndOfTheSlideAfter350Milliseconds() {
            open(reducedMotion = false)

            val duration = swapToSecondItem()

            assertTrue("o deslize dura 350 ms: $duration", duration in within(MoonglishMotion.MEDIUM_MILLIS))
            assertPlaysAfterSettle()
        }

        @Test
        fun withReducedMotionTheEndOfTheFadeIsTheEndOfTheSwap() {
            open(reducedMotion = true)

            val duration = swapToSecondItem()

            assertTrue("o esmaecimento dura 200 ms: $duration", duration in within(MoonglishMotion.SHORT_MILLIS))
            assertPlaysAfterSettle()
        }
    }

    private companion object {
        /** Bem mais que qualquer troca: a tela que demora a avisar não faz o trecho tocar sozinho. */
        const val SLOW_SCREEN_MILLIS = 5_000L

        /** Até 2 quadros de 16 ms entre o fim da animação e o aviso no relógio de quadros. */
        const val FRAME_SLACK_MILLIS = 40L

        const val MAX_FRAMES = 200

        /** A duração [millis] da animação, com a folga dos quadros. */
        fun within(millis: Int): LongRange = millis.toLong()..millis + FRAME_SLACK_MILLIS
    }
}
