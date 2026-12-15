package com.moonglish.app.feature.account

import com.moonglish.app.AppRestarter
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.account.LocalDataWiper
import com.moonglish.app.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * S-27 pelo estado (spec H1, P1, P6, P9; estados.md seção 9): só exclui depois da confirmação explícita; com o 204,
 * limpa o celular e só então recomeça o app como instalação nova; com erro ou sem rede, nada é apagado e o "Tentar de
 * novo" exclui direto; o voltar fica travado enquanto exclui.
 */
class DeleteAccountViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    /** Tudo o que acontece, na ordem: pedidos ao servidor, limpeza e recomeço. */
    private val calls = mutableListOf<String>()

    private val results = ArrayDeque<AccountDeletionResult>()
    private var gate: CompletableDeferred<Unit>? = null

    private val deletion =
        AccountDeletion {
            calls += "delete"
            gate?.await()
            results.removeFirstOrNull() ?: AccountDeletionResult.Deleted
        }
    private val wipe = LocalDataWiper { calls += "wipe" }
    private val restarter = AppRestarter { calls += "restart" }

    private fun viewModel() = DeleteAccountViewModel(deletion, wipe, restarter)

    @Test
    fun theButtonOnlyOpensTheConfirmationAndNothingIsDeletedBeforeIt() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()

            vm.onDeleteClick()
            runCurrent()

            assertEquals(DeleteAccountUiState(confirming = true), vm.uiState.value)
            assertEquals(emptyList<String>(), calls)
        }

    @Test
    fun cancelClosesTheConfirmationWithoutDeleting() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            vm.onDeleteClick()

            vm.onCancel()
            runCurrent()

            assertEquals(DeleteAccountUiState(), vm.uiState.value)
            assertEquals(emptyList<String>(), calls)
            // "Excluir" sem o diálogo aberto não faz nada.
            vm.onConfirm()
            runCurrent()
            assertEquals(emptyList<String>(), calls)
        }

    @Test
    fun confirmDeletesThenWipesTheDeviceThenRestartsAsANewInstall() =
        runTest(mainRule.testDispatcher) {
            val vm = viewModel()
            gate = CompletableDeferred()
            vm.onDeleteClick()

            vm.onConfirm()
            runCurrent()

            // Excluindo: botão e voltar travados, o diálogo fechado.
            assertEquals(DeleteAccountUiState(step = DeleteAccountStep.DELETING), vm.uiState.value)
            assertTrue(vm.uiState.value.busy)
            assertFalse(vm.onLeave())
            vm.onDeleteClick()
            runCurrent()
            assertEquals(listOf("delete"), calls)

            gate?.complete(Unit)
            runCurrent()

            assertEquals(listOf("delete", "wipe", "restart"), calls)
            assertEquals(DeleteAccountStep.DELETED, vm.uiState.value.step)
            assertFalse(vm.onLeave())
        }

    @Test
    fun serverErrorDeletesNothingAndRetryGoesStraightToTheDeletion() =
        runTest(mainRule.testDispatcher) {
            results += AccountDeletionResult.Failed(offline = false)
            val vm = viewModel()
            vm.onDeleteClick()
            vm.onConfirm()
            runCurrent()

            assertEquals(DeleteAccountUiState(step = DeleteAccountStep.ERROR), vm.uiState.value)
            assertTrue(vm.uiState.value.failed)
            assertEquals(listOf("delete"), calls)

            // "Tentar de novo": sem outro diálogo, a confirmação já foi dada nesta visita.
            vm.onDeleteClick()
            runCurrent()

            assertEquals(listOf("delete", "delete", "wipe", "restart"), calls)
        }

    @Test
    fun withoutNetworkNothingIsDeletedAndTheScreenSaysSo() =
        runTest(mainRule.testDispatcher) {
            results += AccountDeletionResult.Failed(offline = true)
            val vm = viewModel()
            vm.onDeleteClick()
            vm.onConfirm()
            runCurrent()

            assertEquals(DeleteAccountUiState(step = DeleteAccountStep.OFFLINE), vm.uiState.value)
            assertEquals(listOf("delete"), calls)
        }

    @Test
    fun leavingAfterAnErrorAsksForTheConfirmationAgainOnTheNextVisit() =
        runTest(mainRule.testDispatcher) {
            results += AccountDeletionResult.Failed(offline = false)
            val vm = viewModel()
            vm.onDeleteClick()
            vm.onConfirm()
            runCurrent()

            assertTrue(vm.onLeave())
            vm.onDeleteClick()
            runCurrent()

            assertEquals(DeleteAccountUiState(confirming = true), vm.uiState.value)
            assertEquals(listOf("delete"), calls)
        }

    @Test
    fun theAppRestartsEvenIfTheWipeFailsHalfway() =
        runTest(mainRule.testDispatcher) {
            val failingWipe =
                LocalDataWiper {
                    calls += "wipe"
                    error("falha no meio da limpeza")
                }
            val vm = DeleteAccountViewModel(deletion, failingWipe, restarter)
            vm.onDeleteClick()
            vm.onConfirm()

            runCurrent()

            assertEquals(listOf("delete", "wipe", "restart"), calls)
        }
}
