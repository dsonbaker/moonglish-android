package com.moonglish.app.testing

import com.moonglish.app.data.support.SupportDraft
import com.moonglish.app.data.support.SupportDraftKeeper
import com.moonglish.app.data.support.SupportMessage
import com.moonglish.app.data.support.SupportMessageSender
import com.moonglish.app.data.support.SupportSendResult
import kotlinx.coroutines.CompletableDeferred

/** Envio da S-24 em memória: guarda cada mensagem e responde o próximo de [results] (sem nenhum, 201). */
class FakeSupportSender : SupportMessageSender {
    val sent = mutableListOf<SupportMessage>()
    val results = ArrayDeque<SupportSendResult>()

    /** Com valor, o envio espera o teste completar: para ver o "Enviando". */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun send(message: SupportMessage): SupportSendResult {
        sent += message
        gate?.await()
        return results.removeFirstOrNull() ?: SupportSendResult.Sent
    }
}

/** O rascunho da S-24 em memória; [saved] é o que está guardado (`null` = vazio) e [clears] conta os apagamentos. */
class FakeSupportDrafts(
    var saved: SupportDraft? = null,
) : SupportDraftKeeper {
    var clears = 0

    override fun read(): SupportDraft? = saved

    override fun keep(draft: SupportDraft) {
        saved = draft.takeUnless { it.isEmpty }
    }

    override fun clear() {
        clears++
        saved = null
    }
}
