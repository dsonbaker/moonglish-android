package com.moonglish.app.data.support

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * O rascunho da S-24 (P7 A): o assunto, a mensagem e o e-mail como o aluno deixou. Texto e e-mail são dado pessoal: ficam
 * só no aparelho (o arquivo está fora do backup, `data_extraction_rules.xml`), nunca vão para log, evento ou `toString`.
 */
data class SupportDraft(
    val subject: SupportSubject,
    val body: String,
    val replyEmail: String,
) {
    /** Sem mensagem e sem e-mail não há o que guardar: o arquivo fica vazio. */
    val isEmpty: Boolean get() = body.isEmpty() && replyEmail.isEmpty()

    override fun toString(): String = "SupportDraft(subject=$subject, body=<oculto>, replyEmail=<oculto>)"
}

/** Onde o rascunho fica no aparelho. `null` em [write] apaga. */
interface SupportDraftStore {
    suspend fun read(): SupportDraft?

    suspend fun write(draft: SupportDraft?)
}

/** O arquivo DataStore `support_draft`, que a exclusão da conta esvazia como os outros (LocalDataWipe). */
class DataStoreSupportDraftStore(
    private val dataStore: DataStore<Preferences>,
) : SupportDraftStore {
    override suspend fun read(): SupportDraft? {
        val preferences = dataStore.data.first()
        val subject = SupportSubject.fromApiValue(preferences[SUBJECT]) ?: return null
        val draft = SupportDraft(subject = subject, body = preferences[BODY].orEmpty(), replyEmail = preferences[EMAIL].orEmpty())
        return draft.takeUnless { it.isEmpty }
    }

    override suspend fun write(draft: SupportDraft?) {
        dataStore.edit { preferences ->
            preferences.clear()
            if (draft != null && !draft.isEmpty) {
                preferences[SUBJECT] = draft.subject.apiValue
                preferences[BODY] = draft.body
                preferences[EMAIL] = draft.replyEmail
            }
        }
    }

    companion object {
        const val FILE_NAME = "support_draft"

        private val SUBJECT = stringPreferencesKey("subject")
        private val BODY = stringPreferencesKey("body")
        private val EMAIL = stringPreferencesKey("reply_email")
    }
}

/** O rascunho para a S-24: guardar não espera o disco, e ler devolve o último guardado. */
interface SupportDraftKeeper {
    suspend fun read(): SupportDraft?

    /** Guarda [draft] (vazio apaga). Não espera: a gravação segue mesmo que a tela saia. */
    fun keep(draft: SupportDraft)

    /** Apaga o rascunho (depois do envio). */
    fun clear()
}

/**
 * O rascunho da S-24 (P7 A, spec H2 "Sair com texto"): cada mudança do aluno é guardada no [store] na hora, sem diálogo,
 * e por isso sobrevive a sair da tela, a fechar o app e ao sistema encerrar o processo em segundo plano. Uma gravação
 * por vez, sempre a mais recente (as do meio são puladas), no [scope] do processo: a saída da tela não corta a última.
 * Uma falha de disco perde só aquele rascunho; o texto continua na tela.
 */
class SupportDrafts(
    private val store: SupportDraftStore,
    scope: CoroutineScope,
) : SupportDraftKeeper {
    /** O que falta gravar; `Pending(null)` é apagar. Nulo enquanto nada mudou neste processo. */
    private data class Pending(
        val draft: SupportDraft?,
    )

    private val latest = MutableStateFlow<Pending?>(null)

    init {
        scope.launch {
            latest.filterNotNull().collect { pending ->
                try {
                    store.write(pending.draft)
                } catch (unwritable: IOException) {
                    // O texto continua na tela; a próxima mudança tenta de novo.
                }
            }
        }
    }

    override suspend fun read(): SupportDraft? {
        latest.value?.let { return it.draft }
        return try {
            store.read()
        } catch (unreadable: IOException) {
            null
        }
    }

    override fun keep(draft: SupportDraft) {
        latest.value = Pending(draft.takeUnless { it.isEmpty })
    }

    override fun clear() {
        latest.value = Pending(null)
    }
}
