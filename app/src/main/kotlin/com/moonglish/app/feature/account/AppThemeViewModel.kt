package com.moonglish.app.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.AppThemeStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * O item "Tema" da Conta (spec tema-do-app): o tema guardado no aparelho ([themes]) e a troca. A raiz do app lê o mesmo
 * arquivo e muda de tema assim que a troca grava. Nada vai ao servidor nem à análise de uso (R1.5).
 */
class AppThemeViewModel(
    private val themes: AppThemeStore,
) : ViewModel() {
    // Começa já: a Conta abre com a opção guardada, sem trocar o texto do item na frente do aluno.
    val theme: StateFlow<AppTheme> = themes.theme.stateIn(viewModelScope, SharingStarted.Eagerly, AppTheme.DEFAULT)

    /** O aluno escolheu na folha. Se não gravar, o app fica no tema de antes: nada a mostrar além disso. */
    fun select(theme: AppTheme) {
        viewModelScope.launch {
            try {
                themes.select(theme)
            } catch (unwritable: IOException) {
                // O arquivo do aparelho não gravou: o tema não muda.
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    AppThemeViewModel(themes = app.container.appThemeStore)
                }
            }
    }
}
