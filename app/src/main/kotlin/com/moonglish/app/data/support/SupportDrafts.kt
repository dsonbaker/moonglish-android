package com.moonglish.app.data.support

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.savedstate.SavedStateRegistry

/**
 * O rascunho da S-24 (P7 A): o assunto, a mensagem e o e-mail como o aluno deixou. Texto e e-mail são dado pessoal: ficam
 * na memória do app e no estado salvo da Activity, nunca em arquivo, log, evento ou `toString`.
 */
data class SupportDraft(
    val subject: SupportSubject,
    val body: String,
    val replyEmail: String,
) {
    /** Sem mensagem e sem e-mail não há o que guardar. */
    val isEmpty: Boolean get() = body.isEmpty() && replyEmail.isEmpty()

    override fun toString(): String = "SupportDraft(subject=$subject, body=<oculto>, replyEmail=<oculto>)"
}

/** O rascunho para a S-24: ler devolve o último guardado. */
interface SupportDraftKeeper {
    fun read(): SupportDraft?

    /** Guarda [draft] (vazio apaga). */
    fun keep(draft: SupportDraft)

    /** Apaga o rascunho (depois do envio e na exclusão da conta). */
    fun clear()
}

/**
 * O rascunho da S-24 enquanto o app está aberto (P7 A e F1 da spec de telas da loja; estados.md, S-24 "Comportamento"):
 * cada mudança do aluno fica aqui, na memória do processo, sem diálogo, e volta quando a S-24 abre de novo.
 *
 * Nada vai para o disco. Para sobreviver ao sistema encerrar o processo em segundo plano, o rascunho entra no estado
 * salvo da Activity ([bindTo]), o mesmo pacote que o sistema guarda para a tela voltar como estava. Por isso:
 * - sair da S-24 e voltar com o app aberto: o rascunho está na memória;
 * - o sistema encerrou o processo em segundo plano: a Activity volta com o estado salvo e o rascunho volta com ela;
 * - o aluno fechou o app (a última Activity viva terminou de verdade, [unbind]): o rascunho some, mesmo com o processo
 *   ainda vivo;
 * - uma segunda Activity empilhada na mesma tarefa (o ícone tocado depois de o app abrir pela notificação, por exemplo)
 *   abre sem estado salvo, mas o app continua aberto: o rascunho fica.
 */
class SupportDrafts : SupportDraftKeeper {
    private var current: SupportDraft? = null

    /** Já houve uma Activity neste processo: o que está na memória é mais novo que qualquer estado salvo. */
    private var bound = false

    /** Quantas Activities ligadas ([bindTo]) ainda não acabaram ([unbind]). */
    private var alive = 0

    override fun read(): SupportDraft? = current

    override fun keep(draft: SupportDraft) {
        current = draft.takeUnless { it.isEmpty }
    }

    override fun clear() {
        current = null
    }

    /**
     * Liga o rascunho ao estado salvo da Activity. Chamado no `onCreate` dela, depois do `super.onCreate` e antes de a
     * tela ler o rascunho:
     * - sem estado salvo e sem outra Activity viva, é uma abertura nova: o rascunho some (de graça quando a última
     *   terminou por [unbind]; necessário se ela acabou sem o aviso);
     * - sem estado salvo, com outra Activity viva (uma instância empilhada por cima da que já estava aberta): o app
     *   continua aberto e o rascunho fica;
     * - com estado salvo, na primeira Activity do processo, o sistema recriou o processo: o rascunho volta do estado;
     * - com estado salvo numa Activity recriada no mesmo processo (rotação, por exemplo), fica o da memória, que pode
     *   ter mudado depois do salvamento (um 201 que chegou no meio).
     */
    fun bindTo(registry: SavedStateRegistry) {
        val restored = registry.consumeRestoredStateForKey(STATE_KEY)
        current =
            when {
                restored == null -> current.takeIf { alive > 0 }
                !bound -> fromState(restored)
                else -> current
            }
        bound = true
        alive++
        registry.registerSavedStateProvider(STATE_KEY) { toState(current) }
    }

    /**
     * A Activity ligada por [bindTo] acabou (`onDestroy`). [finishing] é o fim de verdade (`isFinishing` e não uma
     * mudança de configuração): se era a última viva, o aluno fechou o app e o rascunho some. Numa recriação, fica.
     */
    fun unbind(finishing: Boolean) {
        alive = (alive - 1).coerceAtLeast(0)
        if (finishing && alive == 0) current = null
    }

    private companion object {
        const val STATE_KEY = "com.moonglish.app.SupportDrafts"
        const val SUBJECT = "subject"
        const val BODY = "body"
        const val EMAIL = "reply_email"

        /** Sempre um pacote, também vazio: na volta, ele diz que houve estado salvo (e não uma abertura nova). */
        fun toState(draft: SupportDraft?): Bundle =
            if (draft == null) {
                Bundle()
            } else {
                bundleOf(SUBJECT to draft.subject.apiValue, BODY to draft.body, EMAIL to draft.replyEmail)
            }

        fun fromState(state: Bundle): SupportDraft? {
            val subject = SupportSubject.fromApiValue(state.getString(SUBJECT)) ?: return null
            val draft =
                SupportDraft(subject = subject, body = state.getString(BODY).orEmpty(), replyEmail = state.getString(EMAIL).orEmpty())
            return draft.takeUnless { it.isEmpty }
        }
    }
}
