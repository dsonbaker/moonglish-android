package com.moonglish.app.testing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.rules.ExternalResource

/**
 * Um escopo que faz as vezes do escopo do processo (ou do `viewModelScope`) num teste: no `Dispatchers.Main` de teste
 * ([MainDispatcherRule]), para o `advanceUntilIdle` andar com ele, e cancelado no fim do teste, para nenhuma tarefa
 * (como um envio esperando a rede) passar para o teste seguinte. O `backgroundScope` do `runTest` não serve aqui: o
 * `advanceUntilIdle` para quando só sobram tarefas dele.
 */
class AppScopeRule : ExternalResource() {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun after() {
        scope.cancel()
    }
}
