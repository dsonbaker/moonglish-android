package com.moonglish.app.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.junit.rules.ExternalResource

/**
 * Os ViewModels do teste num [ViewModelStore], como numa tela: no fim do teste, [ViewModelStore.clear] cancela o
 * `viewModelScope` de cada um, e as coletas `Eagerly` não passam para o teste seguinte. Use por fora da regra do
 * Compose (`order` menor), para a tela sair antes dos ViewModels.
 */
class ViewModelsRule : ExternalResource() {
    val store = ViewModelStore()
    private var count = 0

    /** Cria o ViewModel com [create] dentro do [store]. */
    inline fun <reified T : ViewModel> add(noinline create: () -> T): T =
        ViewModelProvider.create(store, viewModelFactory { initializer { create() } })[nextKey(), T::class]

    fun nextKey(): String = "test_view_model_${count++}"

    override fun after() {
        store.clear()
    }
}
