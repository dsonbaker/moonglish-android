package com.moonglish.app.feature.consent

import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** S-40 e interruptor "Análise de uso" (estados.md, seções 9 e 18; H11, Q1 a Q3, P12). */
class ConsentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeConsentRepository()

    /** Um gate por processo: criar outro simula abrir o app a partir de fechado (P12). */
    private var gate = ConsentPromptGate(repository)

    private fun viewModel() = ConsentViewModel(repository, gate)

    private fun newProcess() {
        gate = ConsentPromptGate(repository)
    }

    @Test
    fun firstOpenShowsTheSheetAndHoldsPlayback() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.sheetVisible)
            assertFalse(vm.uiState.value.playbackAllowed)
            assertFalse(vm.uiState.value.analyticsEnabled)
        }

    @Test
    fun acceptStoresGrantedEnablesAnalyticsAndPlaysAfter300Ms() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()

            vm.onAccept()
            runCurrent()

            assertFalse(vm.uiState.value.sheetVisible)
            assertEquals(AnalyticsConsent.GRANTED, repository.current.consent)
            assertTrue(vm.uiState.value.analyticsEnabled)
            assertFalse(vm.uiState.value.playbackAllowed)

            advanceTimeBy(ConsentViewModel.PLAYBACK_DELAY_AFTER_SHEET_MILLIS + 1)
            assertTrue(vm.uiState.value.playbackAllowed)
        }

    @Test
    fun declineStoresDeniedAndTheSheetNeverComesBack() =
        runTest {
            viewModel().apply {
                advanceUntilIdle()
                onDecline()
                advanceUntilIdle()
                assertTrue(uiState.value.playbackAllowed)
            }
            assertEquals(AnalyticsConsent.DENIED, repository.current.consent)

            newProcess()
            val reopened = viewModel()
            advanceUntilIdle()

            assertFalse(reopened.uiState.value.sheetVisible)
            assertFalse(reopened.uiState.value.analyticsEnabled)
            assertTrue(reopened.uiState.value.playbackAllowed)
        }

    @Test
    fun dismissCountsAsNotNowAndReturnsOnceOnTheNextOpen() =
        runTest {
            viewModel().apply {
                advanceUntilIdle()
                onDismiss()
                advanceUntilIdle()
                assertFalse(uiState.value.sheetVisible)
                assertFalse(uiState.value.analyticsEnabled)
                assertTrue(uiState.value.playbackAllowed)
            }
            assertEquals(ConsentPreferences(AnalyticsConsent.UNSET, dismissals = 1), repository.current)

            // Mesma sessão (atividade recriada): não volta.
            val sameProcess = viewModel()
            advanceUntilIdle()
            assertFalse(sameProcess.uiState.value.sheetVisible)

            // Próxima abertura: volta uma vez.
            newProcess()
            val second = viewModel()
            advanceUntilIdle()
            assertTrue(second.uiState.value.sheetVisible)
            second.onDismiss()
            advanceUntilIdle()

            // Nenhuma terceira vez, e nada é enviado.
            newProcess()
            val third = viewModel()
            advanceUntilIdle()
            assertFalse(third.uiState.value.sheetVisible)
            assertFalse(third.uiState.value.analyticsEnabled)
            assertEquals(2, repository.current.dismissals)
        }

    @Test
    fun processKilledWithTheSheetOpenShowsItAgainAsTheFirstTime() =
        runTest {
            viewModel()
            advanceUntilIdle()

            // O sistema encerra o processo sem resposta: nada foi gravado.
            newProcess()
            val reopened = viewModel()
            advanceUntilIdle()

            assertTrue(reopened.uiState.value.sheetVisible)
            assertEquals(ConsentPreferences(), repository.current)
        }

    @Test
    fun failedSaveFromTheSheetActsAsNotNowAndAsksAgainWithoutSpendingTheSecondTime() =
        runTest {
            repository.failWrites = true
            viewModel().apply {
                advanceUntilIdle()
                onAccept()
                advanceUntilIdle()
                assertFalse(uiState.value.sheetVisible)
                assertFalse(uiState.value.analyticsEnabled)
                assertTrue(uiState.value.playbackAllowed)
            }
            repository.failWrites = false

            newProcess()
            val reopened = viewModel()
            advanceUntilIdle()

            assertTrue(reopened.uiState.value.sheetVisible)
            assertEquals(0, repository.current.dismissals)
        }

    @Test
    fun accountToggleTurnsAnalyticsOnAndOffAndCountsAsAnAnswer() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()
            vm.onDismiss()
            advanceUntilIdle()

            vm.onAnalyticsToggle(true)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.analyticsEnabled)
            assertEquals(AnalyticsConsent.GRANTED, repository.current.consent)

            vm.onAnalyticsToggle(false)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.analyticsEnabled)
            assertEquals(AnalyticsConsent.DENIED, repository.current.consent)

            // Mudou na Conta antes da segunda vez: a S-40 não aparece mais.
            newProcess()
            val reopened = viewModel()
            advanceUntilIdle()
            assertFalse(reopened.uiState.value.sheetVisible)
        }

    @Test
    fun failedToggleSaveKeepsThePreviousPositionAndReportsTheError() =
        runTest {
            repository.setConsent(AnalyticsConsent.DENIED)
            val vm = viewModel()
            advanceUntilIdle()
            repository.failWrites = true

            vm.onAnalyticsToggle(true)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.analyticsEnabled)
            assertTrue(vm.uiState.value.saveFailed)

            vm.onSaveErrorShown()
            assertFalse(vm.uiState.value.saveFailed)
        }

    @Test
    fun sheetChoiceIsHandledOnlyOnce() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()

            vm.onDecline()
            vm.onDismiss()
            advanceUntilIdle()

            assertEquals(AnalyticsConsent.DENIED, repository.current.consent)
            assertEquals(0, repository.current.dismissals)
        }
}
