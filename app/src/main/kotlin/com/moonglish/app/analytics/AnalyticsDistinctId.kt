package com.moonglish.app.analytics

import android.content.Context

/**
 * O id anônimo do aparelho na análise de uso, para o pedido de exclusão (P-D1, E4). `null` quando não há nenhum. Lê o
 * disco: chame fora da thread principal. O valor nunca vai para log, evento ou mensagem de erro.
 */
fun interface AnalyticsDistinctIdSource {
    fun read(): String?
}

/**
 * Onde o SDK do PostHog (posthog-android 4.x) guarda as coisas dele no aparelho. Fonte: os nomes no próprio SDK
 * (`PostHogSharedPreferences` e `PostHogAndroid.setAndroidConfig`); o `DeleteAccountDistinctIdTest` falha se uma versão
 * nova mudar o arquivo ou as chaves.
 */
object PostHogLocalFiles {
    /** As preferências do SDK (`shared_prefs/posthog-android-<chave>.xml`), com o id anônimo e a escolha de opt-out. */
    fun preferencesName(projectToken: String): String = "posthog-android-$projectToken"

    /** O `distinct_id` depois de um `identify`. O app nunca chama `identify` (ADR-0001), mas o SDK lê este primeiro. */
    internal const val DISTINCT_ID_KEY = "distinctId"

    /** O id anônimo que o SDK gera no primeiro uso; é o `distinct_id` de quem nunca foi identificado. */
    internal const val ANONYMOUS_ID_KEY = "anonymousId"
}

/**
 * Lê o `distinct_id` que o SDK do PostHog guardou, sem iniciar o SDK. Iniciar o SDK sem o consentimento contataria o
 * PostHog (bug da 03e), e com a análise recusada o `distinctId()` do SDK volta vazio. Mas o aluno pode ter aceitado
 * antes e recusado depois, e esses eventos continuam no PostHog: o id vai no pedido de exclusão sempre que o SDK tiver
 * gerado um, com ou sem consentimento agora (E4).
 *
 * O SDK guarda o id como texto nas preferências dele ([PostHogLocalFiles]): primeiro o `distinctId`, que só existe
 * depois de um `identify`, e então o `anonymousId`, a mesma ordem do `distinctId()` do SDK. O valor vai como está, sem
 * mudar a caixa (o PostHog compara como texto). Sem chave configurada, o SDK nunca iniciou e não há id.
 */
class PostHogStoredDistinctId(
    context: Context,
    private val projectToken: String,
) : AnalyticsDistinctIdSource {
    private val context = context.applicationContext

    override fun read(): String? {
        val token = projectToken.trim()
        if (token.isEmpty()) return null
        val stored = context.getSharedPreferences(PostHogLocalFiles.preferencesName(token), Context.MODE_PRIVATE).all
        return listOf(PostHogLocalFiles.DISTINCT_ID_KEY, PostHogLocalFiles.ANONYMOUS_ID_KEY)
            .firstNotNullOfOrNull { key -> (stored[key] as? String)?.takeIf { it.isNotBlank() } }
    }
}
