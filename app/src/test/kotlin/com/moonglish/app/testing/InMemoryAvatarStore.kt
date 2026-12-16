package com.moonglish.app.testing

import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.account.AvatarStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** O avatar só na memória, para os testes de tela que não tratam do arquivo do aparelho. */
class InMemoryAvatarStore(
    initial: AvatarPhase = AvatarPhase.DEFAULT,
) : AvatarStore {
    private val state = MutableStateFlow(initial)
    override val phase: Flow<AvatarPhase> = state

    override suspend fun select(phase: AvatarPhase) {
        state.value = phase
    }
}
