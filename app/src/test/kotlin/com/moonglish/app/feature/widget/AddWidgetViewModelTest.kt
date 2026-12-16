package com.moonglish.app.feature.widget

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentAwareWidgetEvents
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.WidgetEvents
import com.moonglish.app.analytics.WidgetPinEventSink
import com.moonglish.app.analytics.bindAnalyticsToConsent
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ticket 02 da feature adicionar-widget, critério C2 (H2 e o evento `widget_pin_requested`): o pedido do sistema
 * pelo tamanho certo, a confirmação só com o aviso do sistema, o pedido cancelado sem efeito e o evento só com a
 * origem e o tamanho, só com o consentimento de análise de uso (S-40), como os outros eventos do widget.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AddWidgetViewModelTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    /** O SDK de análise: guarda o que chega com ele ligado, com as propriedades. */
    private class RecordingSdk : AnalyticsSdk {
        var on = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean = true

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

    /** O rig com os eventos pela análise de verdade, ligada à escolha [consent]. */
    private fun consentRig(consent: AnalyticsConsent): Pair<AddWidgetRig, RecordingSdk> {
        val sdk = RecordingSdk()
        val repository = FakeConsentRepository(ConsentPreferences(consent = consent))
        val controller = ConsentGatedAnalyticsController(sdk)
        CoroutineScope(Dispatchers.Unconfined).bindAnalyticsToConsent(repository, controller)
        return AddWidgetRig(events = ConsentAwareWidgetEvents(repository, controller)) to sdk
    }

    @Test
    fun theSheetOpensWithThePreviewOfNowAndWhetherTheLauncherTakesTheRequest() =
        runTest {
            val rig = AddWidgetRig(preview = WidgetState.Start, widgets = FakeHomeWidgets(supported = false, onScreen = true))

            rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)

            val sheet = rig.viewModel.uiState.value.sheet
            assertEquals(AddWidgetSheetState(origin = WidgetOrigin.ACCOUNT, preview = WidgetState.Start, pinSupported = false), sheet)
            assertTrue(rig.viewModel.uiState.value.hasWidget)
        }

    @Test
    fun theConfirmationComesOnlyWithTheSystemNoticeForTheSizeThatEntered() =
        runTest {
            val rig = AddWidgetRig()
            rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)
            rig.viewModel.onAdd(WidgetSize.MEDIUM)
            assertEquals(listOf(WidgetSize.MEDIUM), rig.widgets.requests)
            assertNull(
                "sem aviso do sistema, sem confirmação",
                rig.viewModel.uiState.value.sheet
                    ?.added,
            )

            rig.widgets.onScreen = true
            rig.pinned.emit(WidgetSize.MEDIUM)

            assertEquals(
                WidgetSize.MEDIUM,
                rig.viewModel.uiState.value.sheet
                    ?.added,
            )
            assertTrue(rig.viewModel.uiState.value.hasWidget)
            // Com a confirmação na tela, os botões não pedem mais nada.
            rig.uptime += AddWidgetViewModel.REPEAT_GUARD_MILLIS
            rig.viewModel.onAdd(WidgetSize.SMALL)
            assertEquals(listOf(WidgetSize.MEDIUM), rig.widgets.requests)
        }

    @Test
    fun aNoticeWithTheSheetClosedOnlyUpdatesTheAccountRow() =
        runTest {
            val rig = AddWidgetRig()

            // Quando o sistema avisa, o widget já está na lista dele.
            rig.widgets.onScreen = true
            rig.pinned.emit(WidgetSize.SMALL)

            assertNull(rig.viewModel.uiState.value.sheet)
            assertTrue(rig.viewModel.uiState.value.hasWidget)
        }

    @Test
    fun withoutTheSheetOrWithTheStepsNoRequestLeaves() =
        runTest {
            val rig = AddWidgetRig(widgets = FakeHomeWidgets(supported = false))
            rig.viewModel.onAdd(WidgetSize.SMALL)
            rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)
            rig.viewModel.onAdd(WidgetSize.SMALL)

            assertTrue(rig.widgets.requests.isEmpty())
            assertTrue(rig.captured.isEmpty())
        }

    @Test
    fun withConsentTheEventCarriesOnlyTheOriginAndTheSize() =
        runTest {
            val (rig, sdk) = consentRig(AnalyticsConsent.GRANTED)
            rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)
            rig.viewModel.onAdd(WidgetSize.SMALL)
            rig.viewModel.onSheetDismiss()
            rig.viewModel.onCompletionShown("visita", DailyGoalOutcome(3, 3, metNow = true), firstLesson = false)
            rig.viewModel.onSuggestionOpen()
            rig.uptime += AddWidgetViewModel.REPEAT_GUARD_MILLIS
            rig.viewModel.onAdd(WidgetSize.MEDIUM)

            assertEquals(
                listOf(
                    WidgetEvents.WIDGET_PIN_REQUESTED to mapOf<String, Any>("origem" to "conta", "tamanho" to "pequeno"),
                    WidgetEvents.WIDGET_PIN_REQUESTED to mapOf<String, Any>("origem" to "hoje", "tamanho" to "medio"),
                ),
                sdk.captured,
            )
        }

    @Test
    fun withoutConsentNoEventLeavesButTheRequestStillOpens() =
        runTest {
            listOf(AnalyticsConsent.DENIED, AnalyticsConsent.UNSET).forEach { consent ->
                val (rig, sdk) = consentRig(consent)
                rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)
                rig.viewModel.onAdd(WidgetSize.SMALL)

                assertEquals(listOf(WidgetSize.SMALL), rig.widgets.requests)
                assertTrue("$consent: nenhum evento", sdk.captured.isEmpty())
            }
        }

    @Test
    fun aFailingEventDoesNotChangeTheSheet() =
        runTest {
            val rig = AddWidgetRig(events = WidgetPinEventSink { _, _ -> error("SDK caiu") })
            rig.viewModel.openSheet(WidgetOrigin.ACCOUNT)
            val before = rig.viewModel.uiState.value.sheet

            rig.viewModel.onAdd(WidgetSize.SMALL)

            assertEquals(before, rig.viewModel.uiState.value.sheet)
        }
}
