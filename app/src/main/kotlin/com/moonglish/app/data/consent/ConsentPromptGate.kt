package com.moonglish.app.data.consent

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Decide uma vez por processo se a S-40 aparece (P12: "próxima abertura" é o app aberto a partir
 * de fechado, com processo novo). Recriar a atividade no mesmo processo não mostra o sheet de
 * novo depois de respondido; o sistema matar o processo com o sheet aberto, sem resposta, não
 * grava nada, e a próxima abertura mostra o sheet como na primeira vez.
 *
 * Vive no contêiner do app (um por processo).
 */
class ConsentPromptGate(
    private val repository: ConsentRepository,
) {
    private val mutex = Mutex()
    private var showThisProcess: Boolean? = null

    suspend fun shouldShow(): Boolean =
        mutex.withLock {
            showThisProcess ?: repository.preferences
                .first()
                .shouldAsk
                .also { showThisProcess = it }
        }

    /** Respondido, fechado sem escolha ou mudado na Conta: não aparece mais neste processo. */
    suspend fun markResolved() {
        mutex.withLock { showThisProcess = false }
    }
}
