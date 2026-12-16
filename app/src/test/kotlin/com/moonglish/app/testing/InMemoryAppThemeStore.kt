package com.moonglish.app.testing

import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.AppThemeStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** O tema do app só na memória, para os testes de tela que não tratam do arquivo do aparelho. */
class InMemoryAppThemeStore(
    initial: AppTheme = AppTheme.DEFAULT,
) : AppThemeStore {
    private val state = MutableStateFlow(initial)
    override val theme: Flow<AppTheme> = state

    /** O tema guardado agora. */
    val current: AppTheme get() = state.value

    override suspend fun select(theme: AppTheme) {
        state.value = theme
    }
}
