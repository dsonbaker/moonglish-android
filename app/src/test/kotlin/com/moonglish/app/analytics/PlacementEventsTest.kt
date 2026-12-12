package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.feature.onboarding.OnboardingUiState
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementDriver
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.problemError
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/**
 * Ticket 03 do Teste de nível, subtarefa c, critério C3 (spec, seção 8; estados.md, seção 13): `placement_started`
 * quando o item 1 chega e `placement_completed` quando a S-04 abre depois do fim, com o nível e se parou cedo. Só
 * com o consentimento dado na S-40, pela análise de verdade ([ConsentGatedAnalyticsController] ligado à escolha
 * guardada, como no app). Nenhuma resposta, item, alternativa ou id de teste vai para a análise.
 */
class PlacementEventsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** O SDK de análise: guarda o que chega com ele ligado e conta quantas vezes foi iniciado. */
    private class RecordingSdk : AnalyticsSdk {
        var starts = 0
        var on = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean {
            starts++
            return true
        }

        override fun optIn() {
            on = true
        }

        override fun optOut() {
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event to properties
        }
    }

    private class Session(
        val driver: PlacementDriver,
        val server: PlacementServer,
        val sdk: RecordingSdk,
    ) {
        val names: List<String> get() = sdk.captured.map { it.first }
    }

    /** Aluno novo, a S-40 respondida com [answer] no primeiro "Começar", e a S-03 com o teste pedido. */
    private fun TestScope.session(answer: (OnboardingViewModel) -> Unit): Session {
        val sdk = RecordingSdk()
        val analytics = ConsentGatedAnalyticsController(sdk)
        val consent = FakeConsentRepository(ConsentPreferences())
        backgroundScope.bindAnalyticsToConsent(consent, analytics)
        val rig = OnboardingRig(consent = consent, events = analytics)
        val server = PlacementServer(rig.api).install()
        val driver = PlacementDriver(rig, this)
        driver.open()
        driver.start()
        assertEquals(OnboardingUiState.Welcome(consentSheet = true), driver.vm.uiState.value)
        answer(driver.vm)
        testScheduler.runCurrent()
        assertTrue(driver.vm.uiState.value is OnboardingUiState.Placement)
        return Session(driver, server, sdk)
    }

    private fun TestScope.accepted(): Session = session { it.onConsentAccept() }

    /** Todos os ids que o teste pode ter (teste, itens, trechos, alternativas): nenhum vai para a análise. */
    private val testIds: Set<String> =
        buildSet {
            (1..3).forEach { add(PlacementServer.placementId(it)) }
            (1..PlacementServer.MAX_ITEMS).forEach { position ->
                add(PlacementServer.itemId(position))
                add(PlacementServer.clipId(position))
                (0 until PlacementServer.OPTIONS).forEach { add(PlacementServer.optionId(position, it)) }
            }
        }

    private fun Session.assertNoAnswersOrIds() {
        sdk.captured.forEach { (_, properties) ->
            assertTrue(properties.keys.all { it == PlacementEvents.PROP_CEFR_LEVEL || it == PlacementEvents.PROP_STOPPED_EARLY })
            assertTrue(properties.values.none { it.toString() in testIds })
        }
    }

    @Test
    fun startedWhenTheFirstItemArrivesAndCompletedWithTheLevelAndStoppedEarlyWhenTheResultOpens() =
        runTest {
            val session = accepted()
            val driver = session.driver

            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED to emptyMap<String, Any>()), session.sdk.captured)

            // Errou os 2 de B1: para no item 6 com A2. Nada sai a cada resposta.
            driver.answerAll(true, true, true, false, false, false)
            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED), session.names)
            driver.passDone()

            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A2), driver.vm.uiState.value)
            assertEquals(
                listOf(
                    PlacementEvents.PLACEMENT_STARTED to emptyMap(),
                    PlacementEvents.PLACEMENT_COMPLETED to
                        mapOf<String, Any>(PlacementEvents.PROP_CEFR_LEVEL to "A2", PlacementEvents.PROP_STOPPED_EARLY to true),
                ),
                session.sdk.captured,
            )
            session.assertNoAnswersOrIds()
        }

    @Test
    fun completedAfterTheEighthItemSaysItDidNotStopEarly() =
        runTest {
            val session = accepted()

            session.driver.answerAll(true, true, true, true, true, true, true, false)
            session.driver.passDone()

            assertEquals(
                mapOf<String, Any>(PlacementEvents.PROP_CEFR_LEVEL to "B2", PlacementEvents.PROP_STOPPED_EARLY to false),
                session.sdk.captured
                    .last { it.first == PlacementEvents.PLACEMENT_COMPLETED }
                    .second,
            )
            session.assertNoAnswersOrIds()
        }

    @Test
    fun nothingIsSentWithNotNowOrWithTheSheetClosedWithoutChoosing() =
        runTest {
            listOf<(OnboardingViewModel) -> Unit>({ it.onConsentDecline() }, { it.onConsentDismiss() }).forEach { answer ->
                val session = session(answer)
                session.driver.answerAll(false, false)
                session.driver.passDone()

                assertTrue(session.driver.vm.uiState.value is OnboardingUiState.LevelResult)
                // Nem o SDK é iniciado: nenhum contato com o PostHog do "Começar" até a S-04.
                assertEquals(0, session.sdk.starts)
                assertTrue(session.sdk.captured.isEmpty())
            }
        }

    @Test
    fun startedOnlyWhenTheTestReallyStartsAndOncePerVisit() =
        runTest {
            val session = accepted()
            val driver = session.driver
            val serverStart = driver.rig.api.placementResponse

            // O teste não começou: nada. O "Tentar de novo" que começa manda o evento uma vez.
            driver.vm.onPlacementBack()
            testScheduler.runCurrent()
            session.sdk.captured.clear()
            driver.rig.api.placementResponse = { throw IOException("sem resposta") }
            driver.start()
            assertTrue(session.sdk.captured.isEmpty())
            driver.rig.api.placementResponse = serverStart
            driver.vm.onPlacementRetry()
            testScheduler.runCurrent()
            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED), session.names)

            // O teste que recomeça sozinho depois de um 409 não conta como outro começo.
            driver.answer(true)
            val serverAnswers = driver.rig.api.placementAnswerResponse
            driver.rig.api.placementAnswerResponse = { throw problemError(409, "placement_item_not_current") }
            driver.answer(true)
            driver.rig.api.placementAnswerResponse = serverAnswers
            assertEquals(1, driver.showItem().item.position)
            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED), session.names)

            // Voltar e começar de novo é outra visita à S-03.
            driver.vm.onPlacementBack()
            testScheduler.runCurrent()
            driver.start()
            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED, PlacementEvents.PLACEMENT_STARTED), session.names)
            session.assertNoAnswersOrIds()
        }

    @Test
    fun beginnerInTheMiddleAndLearnerWithLevelNeverSendCompleted() =
        runTest {
            val session = accepted()
            session.driver.answerAll(true, true)
            session.driver.showItem()
            session.driver.vm.onBeginner()
            session.driver.vm.onBeginnerConfirm()
            testScheduler.runCurrent()

            assertEquals(listOf(PlacementEvents.PLACEMENT_STARTED, PlacementEvents.PLACEMENT_BEGINNER_CHOSEN), session.names)

            // O aluno que já tem nível não começa teste: nem `placement_started`, nem `placement_completed`.
            val withLevel = session { it.onConsentAccept() }
            assertTrue(withLevel.driver.vm.uiState.value is OnboardingUiState.Placement)
            withLevel.driver.vm.onPlacementBack()
            testScheduler.runCurrent()
            withLevel.sdk.captured.clear()
            withLevel.server.level = "B1"
            withLevel.driver.start()
            assertEquals(OnboardingUiState.LevelResult(PlacementLevel.B1), withLevel.driver.vm.uiState.value)
            assertTrue(withLevel.sdk.captured.isEmpty())
        }
}
