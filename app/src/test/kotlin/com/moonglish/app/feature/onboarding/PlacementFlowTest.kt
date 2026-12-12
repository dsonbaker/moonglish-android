package com.moonglish.app.feature.onboarding

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.network.PlacementAnswerRequestDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PLAYBACK_EXPIRES_AT
import com.moonglish.app.testing.PlacementDriver
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.httpError
import com.moonglish.app.testing.problemError
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/**
 * Ticket 03 do Teste de nível, subtarefa c, critério C2 (spec H2, H3 e seções 7 e 13b; estados.md, seção 9;
 * contrato `/v1/placement` e `/answers`): o teste de escuta da S-03 no ViewModel, sobre a API falsa com a regra do
 * servidor ([PlacementServer]) e o player falso no lugar do Media3.
 */
class PlacementFlowTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** Aluno novo que já respondeu à S-40 ("Agora não"): "Começar" vai direto à S-03. */
    private fun TestScope.newLearner(): Pair<PlacementDriver, PlacementServer> {
        val rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        val server = PlacementServer(rig.api).install()
        val driver = PlacementDriver(rig, this)
        driver.open()
        assertEquals(OnboardingUiState.Welcome(), driver.vm.uiState.value)
        return driver to server
    }

    private fun answerCall(
        sequence: Int,
        position: Int,
        optionId: String,
    ) = FakeMoonglishApi.PlacementAnswerCall(
        placementId = PlacementServer.placementId(sequence),
        request = PlacementAnswerRequestDto(itemId = PlacementServer.itemId(position), optionId = optionId),
    )

    @Test
    fun answeringUntilTheTestStopsEarlyOpensTheResultWithTheServerLevel() =
        runTest {
            val (driver, server) = newLearner()
            driver.start()

            // Item 1: o trecho carrega (carregando com a barra vazia), fica pronto e toca sozinho uma vez.
            assertTrue(driver.item.loading)
            assertEquals(0, driver.item.answered)
            assertEquals(
                listOf(PlacementServer.clipId(1)),
                driver.rig.player.loads
                    .map { it.first },
            )
            assertEquals(
                PlacementServer.hlsUrl(1),
                driver.rig.player.loads
                    .single()
                    .second,
            )
            val first = driver.showItem()
            assertTrue(first.playing)
            assertEquals(1, first.shownPosition)

            // A1 e A2 com um acerto cada, B1 com os 2 errados: o teste para no item 6 com A2.
            driver.answerAll(true, false, true, false, false, false)

            assertTrue(driver.vm.uiState.value is OnboardingUiState.Placement)
            // O nível fica guardado já no "Teste concluído": o app fechado agora volta à S-04 (L2).
            assertEquals(StoredOnboarding(level = PlacementLevel.A2), driver.rig.store.stored)
            driver.passDone()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A2), driver.vm.uiState.value)
            assertEquals(6, driver.rig.api.placementAnswerCalls.size)
            assertEquals(1, driver.rig.api.placementCalls)
            assertEquals("A2", server.level)
            // O teste sai da memória e o player é solto.
            assertEquals(PlacementTestUiState.Starting, driver.test)
            assertTrue(driver.rig.player.released)
        }

    @Test
    fun answeringAllEightItemsFinishesWithoutStoppingEarly() =
        runTest {
            val (driver, _) = newLearner()
            driver.start()

            driver.answerAll(true, true, true, true, true, true, false, false)
            driver.passDone()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.B1), driver.vm.uiState.value)
            assertEquals(8, driver.rig.api.placementAnswerCalls.size)
        }

    @Test
    fun theNextItemArrivesWithoutAnyRightOrWrongSignalAndTheBarStaysOnTheAnsweredItem() =
        runTest {
            val (driver, _) = newLearner()
            driver.start()
            driver.showItem()

            driver.vm.onPlacementSelect(PlacementServer.wrongOptionId(1))
            driver.vm.onPlacementAnswer()
            // Enviando: o trecho para e o painel mostra o carregando, com a barra no item respondido.
            assertTrue(driver.item.sending)
            assertTrue(driver.item.loading)
            assertFalse(driver.rig.player.playing)
            assertEquals(1, driver.item.shownPosition)
            driver.passLoading()

            // Próximo item: o mesmo estado de um item novo, sem nada sobre a resposta anterior.
            val next = driver.item
            assertEquals(2, next.item.position)
            assertEquals(1, next.shownPosition)
            assertEquals(PlacementTestUiState.Item(item = next.item, afterAnswer = true), next)
            assertEquals(2, driver.showItem().shownPosition)
            assertNull(driver.item.selectedOptionId)
        }

    @Test
    fun retryAfterAFailedSendResendsTheSameItemAndOptionAndSkipsNoItem() =
        runTest {
            val (driver, server) = newLearner()
            driver.start()
            driver.showItem()

            // A resposta não chega ao servidor: a alternativa continua marcada e o botão vira "Tentar de novo".
            server.failNextAnswerBeforeServer = httpError(500)
            driver.vm.onPlacementSelect(PlacementServer.wrongOptionId(1))
            driver.vm.onPlacementAnswer()
            driver.passLoading()
            val failed = driver.item
            assertEquals(1, failed.item.position)
            assertEquals(PlacementServer.wrongOptionId(1), failed.selectedOptionId)
            assertEquals(FailureNotice.ERROR, failed.sendFailure)
            assertFalse(failed.sending)

            driver.vm.onPlacementAnswer()
            driver.passLoading()
            assertEquals(2, driver.item.item.position)

            // A resposta chega ao servidor e se perde na volta: o reenvio recebe a mesma resposta (item 3), não o 4.
            server.loseNextAnswerResponse = true
            driver.showItem()
            driver.vm.onPlacementSelect(PlacementServer.correctOptionId(2))
            driver.vm.onPlacementAnswer()
            driver.passLoading()
            assertEquals(2, driver.item.item.position)
            assertEquals(PlacementServer.correctOptionId(2), driver.item.selectedOptionId)
            driver.vm.onPlacementAnswer()
            driver.passLoading()
            assertEquals(3, driver.item.item.position)

            assertEquals(
                listOf(
                    answerCall(1, 1, PlacementServer.wrongOptionId(1)),
                    answerCall(1, 1, PlacementServer.wrongOptionId(1)),
                    answerCall(1, 2, PlacementServer.correctOptionId(2)),
                    answerCall(1, 2, PlacementServer.correctOptionId(2)),
                ),
                driver.rig.api.placementAnswerCalls,
            )
        }

    @Test
    fun withoutNetworkTheAnswerIsNotSentAndGoesOnceTheConnectionComesBack() =
        runTest {
            val (driver, _) = newLearner()
            driver.start()
            driver.showItem()

            driver.rig.connectivity.setOnline(false)
            driver.vm.onPlacementSelect(PlacementServer.correctOptionId(1))
            driver.vm.onPlacementAnswer()
            driver.passLoading()
            assertEquals(FailureNotice.OFFLINE, driver.item.sendFailure)
            assertTrue(
                driver.rig.api.placementAnswerCalls
                    .isEmpty(),
            )

            // A conexão volta: tenta sozinho uma vez, com a mesma resposta, sem pular item.
            driver.rig.connectivity.setOnline(true)
            driver.passLoading()
            assertEquals(2, driver.item.item.position)
            assertEquals(listOf(answerCall(1, 1, PlacementServer.correctOptionId(1))), driver.rig.api.placementAnswerCalls)
        }

    @Test
    fun backDiscardsTheTestAndGoesToWelcomeAndStartBeginsANewTest() =
        runTest {
            val (driver, server) = newLearner()
            driver.start()
            driver.answerAll(true, true)
            driver.showItem()

            driver.vm.onPlacementBack()
            driver.scope.testScheduler.runCurrent()

            assertEquals(OnboardingUiState.Welcome(), driver.vm.uiState.value)
            assertEquals(PlacementTestUiState.Starting, driver.test)
            assertTrue(driver.rig.player.released)
            assertFalse(driver.rig.player.playing)
            assertNull(
                driver.rig.store.stored
                    ?.level,
            )

            driver.start()
            assertEquals(2, server.started.size)
            assertEquals(1, driver.showItem().item.position)
        }

    @Test
    fun appClosedInTheMiddleStartsOverFromWelcomeOnTheNextOpening() =
        runTest {
            val (driver, server) = newLearner()
            driver.start()
            driver.answerAll(true, true, true)
            driver.showItem()

            // O processo morre: o próximo processo abre com o mesmo aparelho. Nada do teste foi guardado.
            assertEquals(StoredOnboarding(), driver.rig.store.stored)
            driver.open()
            assertEquals(OnboardingUiState.Welcome(), driver.vm.uiState.value)
            assertEquals(PlacementTestUiState.Starting, driver.test)

            driver.start()
            assertEquals(2, server.started.size)
            assertEquals(1, driver.showItem().item.position)
        }

    @Test
    fun learnerWhoAlreadyHasALevelGoesToTheResultOrToTodayWithTheServerLevel() =
        runTest {
            val (driver, server) = newLearner()
            server.level = "B1"
            driver.start()
            driver.scope.testScheduler.runCurrent()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.B1), driver.vm.uiState.value)
            assertEquals(StoredOnboarding(level = PlacementLevel.B1), driver.rig.store.stored)
            assertEquals(PlacementTestUiState.Starting, driver.test)

            val (done, doneServer) = newLearner()
            doneServer.level = "A2"
            doneServer.onboardingCompleted = true
            done.start()
            done.scope.testScheduler.runCurrent()
            assertEquals(OnboardingUiState.Today, done.vm.uiState.value)
        }

    @Test
    fun answerConflictsStartTheTestOverFromItemOne() =
        runTest {
            listOf("placement_finished", "placement_item_not_current").forEach { code ->
                val (driver, server) = newLearner()
                driver.start()
                driver.answerAll(true, true)
                driver.showItem()

                val serverAnswers = driver.rig.api.placementAnswerResponse
                driver.rig.api.placementAnswerResponse = { throw problemError(409, code) }
                driver.vm.onPlacementSelect(PlacementServer.correctOptionId(3))
                driver.vm.onPlacementAnswer()
                driver.passLoading()
                driver.rig.api.placementAnswerResponse = serverAnswers

                assertTrue(driver.vm.uiState.value is OnboardingUiState.Placement)
                assertEquals(2, server.started.size)
                assertEquals(1, driver.showItem().item.position)
                driver.answer(true)
                assertEquals(2, driver.item.item.position)
            }
        }

    @Test
    fun beginnerInTheMiddleOfTheTestAsksAndThenSavesA1() =
        runTest {
            val (driver, server) = newLearner()
            driver.start()
            driver.answerAll(true, true)
            driver.showItem()
            assertTrue(driver.rig.player.playing)

            // A confirmação para o trecho; "Continuar o teste" deixa o item como estava, pausado.
            driver.vm.onPlacementSelect(PlacementServer.correctOptionId(3))
            driver.vm.onBeginner()
            assertFalse(driver.rig.player.playing)
            driver.vm.onBeginnerCancel()
            assertEquals(PlacementServer.correctOptionId(3), driver.item.selectedOptionId)
            assertFalse(driver.item.playing)

            driver.vm.onBeginner()
            driver.vm.onBeginnerConfirm()
            driver.scope.testScheduler.runCurrent()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A1, beginnerChosen = true), driver.vm.uiState.value)
            assertEquals(1, driver.rig.api.beginnerCalls)
            assertEquals("A1", server.level)
            assertEquals(2, driver.rig.api.placementAnswerCalls.size)
            assertEquals(PlacementTestUiState.Starting, driver.test)
            assertTrue(driver.rig.player.released)
        }

    @Test
    fun expiredOrRefusedPlaybackIsRenewedAndAClipThatFailsShowsRetryOnTheSameItem() =
        runTest {
            val (driver, server) = newLearner()
            val renewed = "https://stream.example.com/renovado/manifest/video.m3u8"
            driver.rig.api.playbackResponse =
                { id -> PlaybackDto(clipId = id, hlsUrl = renewed, expiresAt = PLAYBACK_EXPIRES_AT.toString()) }

            // A reprodução do item já venceu: renova antes de carregar, sem erro na tela.
            server.expiresAt = TEST_NOW.minusSeconds(1).toString()
            driver.start()
            driver.scope.testScheduler.runCurrent()
            assertEquals(listOf(PlacementServer.clipId(1)), driver.rig.api.playbackRequests)
            assertEquals(
                renewed,
                driver.rig.player.loads
                    .last()
                    .second,
            )
            driver.showItem()

            // O Stream recusa a URL (403): renova uma vez e carrega de novo.
            driver.rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = 403))
            driver.scope.testScheduler.runCurrent()
            assertEquals(2, driver.rig.api.playbackRequests.size)
            assertEquals(PlacementClipStatus.Loading, driver.item.clip)
            driver.showItem()

            // Outra falha do trecho: o erro com "Tentar de novo", que carrega o mesmo item; nada é respondível.
            driver.rig.player.emit(ClipPlayerEvent.Failed(PlacementServer.clipId(1), httpStatus = null))
            driver.scope.testScheduler.runCurrent()
            assertEquals(PlacementClipStatus.Failed(offline = false), driver.item.clip)
            assertFalse(driver.item.answerable)
            driver.vm.onPlacementSelect(PlacementServer.correctOptionId(1))
            assertNull(driver.item.selectedOptionId)

            val loads = driver.rig.player.loads.size
            driver.vm.onPlacementRetry()
            driver.scope.testScheduler.runCurrent()
            assertEquals(loads + 1, driver.rig.player.loads.size)
            assertEquals(
                PlacementServer.clipId(1),
                driver.rig.player.loads
                    .last()
                    .first,
            )
            assertEquals(1, driver.showItem().item.position)
        }

    @Test
    fun startFailureShowsRetryThatAsksAgain() =
        runTest {
            val (driver, _) = newLearner()
            val serverStart = driver.rig.api.placementResponse
            driver.rig.api.placementResponse = { throw IOException("sem resposta") }
            driver.start()
            driver.scope.testScheduler.runCurrent()
            assertEquals(PlacementTestUiState.StartFailed(FailureNotice.ERROR), driver.test)

            driver.rig.api.placementResponse = serverStart
            driver.vm.onPlacementRetry()
            driver.scope.testScheduler.runCurrent()
            assertEquals(1, driver.showItem().item.position)
        }
}
