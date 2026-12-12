package com.moonglish.app.testing

import com.moonglish.app.feature.onboarding.OnboardingUiState
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import com.moonglish.app.feature.onboarding.PlacementTestController
import com.moonglish.app.feature.onboarding.PlacementTestUiState
import com.moonglish.app.media.ClipPlayerEvent
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * Condução do teste de nível no ViewModel (sem tela), sobre o [OnboardingRig] e o [PlacementServer]. O tempo é
 * o virtual do `runTest`: o carregando mínimo depois de "Responder" e o "Teste concluído" só passam quando o teste
 * avança o relógio, e o tempo limite do trecho nunca chega sem querer (nada aqui usa `advanceUntilIdle` com um
 * trecho carregando).
 */
class PlacementDriver(
    val rig: OnboardingRig,
    val scope: TestScope,
) {
    lateinit var vm: OnboardingViewModel
        private set

    val test: PlacementTestUiState get() = vm.placementTest.value

    val item: PlacementTestUiState.Item get() = test as PlacementTestUiState.Item

    /** Abre o app (um processo novo) e espera a primeira tela. */
    fun open(): OnboardingViewModel {
        vm = rig.viewModel()
        scope.testScheduler.advanceUntilIdle()
        return vm
    }

    /** "Começar" na S-02 (com a S-40 já respondida): a S-03 e o item 1 pedido. */
    fun start() {
        assertTrue(vm.uiState.value is OnboardingUiState.Welcome)
        vm.onStart()
        scope.testScheduler.runCurrent()
    }

    /**
     * O trecho do item atual fica pronto: o item aparece e toca sozinho. O item que chegou depois de uma resposta
     * entra de baixo para cima: a tela avisa o fim da troca ([settleSwap]) e ele toca 300 ms depois.
     */
    fun showItem(): PlacementTestUiState.Item {
        scope.testScheduler.runCurrent()
        rig.player.emit(ClipPlayerEvent.Ready(item.item.clip.id))
        scope.testScheduler.runCurrent()
        assertTrue(item.shown)
        if (item.afterAnswer) settleSwap()
        return item
    }

    /** A troca de baixo para cima do item atual termina na tela e passam os 300 ms até o trecho tocar sozinho. */
    fun settleSwap() {
        vm.onPlacementItemSettled(item.item.id)
        scope.testScheduler.advanceTimeBy(PlacementTestController.SWAP_SETTLE_MILLIS)
        scope.testScheduler.runCurrent()
    }

    /** Escolhe e responde o item na tela; [correct] diz qual alternativa (só o servidor falso sabe a certa). */
    fun answer(correct: Boolean) {
        val position = showItem().item.position
        vm.onPlacementSelect(if (correct) PlacementServer.correctOptionId(position) else PlacementServer.wrongOptionId(position))
        vm.onPlacementAnswer()
        passLoading()
    }

    /** O carregando mínimo depois de "Responder" passa e a resposta chega. */
    fun passLoading() {
        scope.testScheduler.advanceTimeBy(PlacementTestController.MIN_LOADING_MILLIS)
        scope.testScheduler.runCurrent()
    }

    /** "Teste concluído" fica o tempo dele na tela e a S-04 abre. */
    fun passDone() {
        assertEquals(PlacementTestUiState.Done(PlacementServer.MAX_ITEMS), test)
        scope.testScheduler.advanceTimeBy(PlacementTestController.FINISH_HOLD_MILLIS)
        scope.testScheduler.runCurrent()
    }

    /** Responde em sequência, um item por valor de [answers]. */
    fun answerAll(vararg answers: Boolean) {
        answers.forEach(::answer)
    }
}
