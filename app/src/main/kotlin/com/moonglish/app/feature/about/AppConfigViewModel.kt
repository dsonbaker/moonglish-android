package com.moonglish.app.feature.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.config.AppConfig
import com.moonglish.app.data.config.AppConfigSource
import kotlinx.coroutines.flow.StateFlow

/**
 * A configuração do app para as telas (Conta, Sobre e o consentimento): a última recebida, ou `null` enquanto o app
 * nunca recebeu nenhuma. Quem mostra as páginas monta os [com.moonglish.app.links.WebLinks] com o endereço da Política
 * do build. Não busca nada sozinho: a busca sai na abertura e na volta do segundo plano
 * ([com.moonglish.app.MainActivity]) e no toque num item cuja página ainda não chegou ([refresh]).
 */
class AppConfigViewModel(
    private val source: AppConfigSource,
) : ViewModel() {
    val config: StateFlow<AppConfig?> = source.config

    /** O aluno tocou numa página que ainda não chegou: busca de novo, sem esperar. */
    fun refresh() = source.refreshInBackground()

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    AppConfigViewModel(app.container.appConfig)
                }
            }
    }
}
