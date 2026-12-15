package com.moonglish.app.feature.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.licenses.OssLibrary
import com.moonglish.app.data.licenses.OssLicensesSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * S-26 Licenças e a tela de cada licença: a lista gerada no build, lida uma vez. [libraries] é `null` só enquanto o
 * arquivo local é lido (sem estado de carregando na tela: é instantâneo e não depende de rede).
 */
class LicensesViewModel(
    source: OssLicensesSource,
) : ViewModel() {
    private val loaded = MutableStateFlow<List<OssLibrary>?>(null)
    val libraries: StateFlow<List<OssLibrary>?> = loaded.asStateFlow()

    init {
        viewModelScope.launch { loaded.value = source.load() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    LicensesViewModel(app.container.ossLicenses)
                }
            }
    }
}
