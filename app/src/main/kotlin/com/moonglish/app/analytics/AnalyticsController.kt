package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Liga e desliga o envio de eventos de análise. */
fun interface AnalyticsController {
    fun setEnabled(enabled: Boolean)
}

/**
 * Por onde o app manda os eventos da lição (estados.md, seção 15). Só valores sem dado pessoal:
 * ids de conteúdo, números de etapa e nomes fixos (ADR-0001). Nada sai sem consentimento.
 */
fun interface AnalyticsEvents {
    fun capture(
        event: String,
        properties: Map<String, Any>,
    )
}

/** O SDK de análise visto pelo app. A implementação real é [PostHogSdk]. */
interface AnalyticsSdk {
    /**
     * Inicia o SDK (no PostHog, isso já busca a configuração remota). Devolve `true` quando
     * iniciou; `false` sem chave configurada ou se o SDK falhou.
     */
    fun start(): Boolean

    /** Liga a captura no SDK já iniciado. */
    fun optIn()

    /** Desliga a captura no SDK já iniciado, na hora. */
    fun optOut()

    /**
     * Descarta os eventos que estão na fila local do SDK e ainda não foram enviados, sem mandar
     * nada (nem `flush()` nem `close()`, que enviam a fila antes de parar).
     */
    fun discardQueue()

    /** Põe um evento na fila do SDK já iniciado e ligado. */
    fun capture(
        event: String,
        properties: Map<String, Any>,
    )

    /**
     * Esquece o aparelho no SDK já iniciado (`reset()` do PostHog: id anônimo, sessão e propriedades guardadas), para a
     * conta excluída (S-27). Padrão: nada, para os SDKs falsos dos testes que não tratam da exclusão.
     */
    fun reset() = Unit
}

/** O que a exclusão da conta pede à análise de uso no aparelho (S-27). */
fun interface AnalyticsForget {
    fun forget()
}

/**
 * O SDK só existe depois do consentimento (H11, estados.md 18.2: "o envio liga só com `granted`").
 *
 * - Escolha `unset` ou `denied`: o SDK nem é iniciado, então não há contato com o PostHog (nem a
 *   busca da configuração remota, que o SDK faz no `setup` mesmo com opt-out; bug da 03e).
 * - `granted` (na abertura, no "Aceitar" ou no interruptor ligado): inicia uma vez por processo e
 *   liga a captura. Se não iniciou (sem chave ou falha), tenta de novo na próxima vez que a
 *   escolha for `granted`, inclusive na próxima abertura (18.5).
 * - Desligar com o SDK já iniciado: `optOut()`, que barra a captura na hora e fica guardado pelo
 *   SDK, e depois descarta a fila local (estados.md 9 e 18.9, P24): os eventos capturados antes de
 *   desligar e ainda não enviados não saem mais. Não usamos `close()` nem `flush()`, porque os dois
 *   mandam a fila logo depois de o aluno desligar. Na próxima abertura com `denied`, o SDK não é
 *   iniciado.
 * - Eventos ([capture]) só vão ao SDK iniciado e com a escolha `granted` em vigor.
 * - Só o vínculo com a escolha guardada ([bindAnalyticsToConsent]) chama [setEnabled]. Quem envia antes de
 *   o vínculo aplicar a escolha pela primeira vez espera por ele ([awaitConsentApplied]).
 */
class ConsentGatedAnalyticsController(
    private val sdk: AnalyticsSdk,
) : AnalyticsController,
    AnalyticsEvents,
    AnalyticsForget {
    private var started = false
    private var enabled = false
    private val applied = CompletableDeferred<Unit>()

    override fun setEnabled(enabled: Boolean) {
        apply(enabled)
        // Fora da trava: quem esperava ([awaitConsentApplied]) pode capturar logo em seguida.
        applied.complete(Unit)
    }

    /** Espera o vínculo aplicar a escolha guardada pela primeira vez neste processo. */
    suspend fun awaitConsentApplied() {
        applied.await()
    }

    @Synchronized
    private fun apply(enabled: Boolean) {
        this.enabled = enabled
        if (enabled) {
            if (!started) started = sdk.start()
            // O SDK guarda o último opt-out no aparelho: ligar depois de iniciar vence esse valor.
            if (started) sdk.optIn()
        } else if (started) {
            sdk.optOut()
            sdk.discardQueue()
        }
    }

    /**
     * A conta foi excluída (S-27): com o SDK iniciado, barra a captura (`optOut()`, que também impede o `reset()` de
     * buscar flags no PostHog), descarta a fila sem enviar e esquece o aparelho (`reset()`). Os arquivos do SDK são
     * apagados depois, com o resto do aparelho. Sem o SDK iniciado (análise nunca aceita neste processo), não há nada
     * na memória e o SDK continua sem contato com o PostHog.
     */
    @Synchronized
    override fun forget() {
        enabled = false
        if (!started) return
        sdk.optOut()
        sdk.discardQueue()
        sdk.reset()
    }

    @Synchronized
    override fun capture(
        event: String,
        properties: Map<String, Any>,
    ) {
        if (started && enabled) sdk.capture(event, properties)
    }
}

/**
 * Mantém a análise igual à escolha guardada (H11): nada antes de `analytics_consent = granted`,
 * seja pela S-40, seja pelo interruptor da Conta. A escolha e a mudança não geram evento.
 */
fun CoroutineScope.bindAnalyticsToConsent(
    consent: ConsentRepository,
    analytics: AnalyticsController,
): Job =
    launch {
        consent.preferences
            .map { it.analyticsEnabled }
            .distinctUntilChanged()
            .collect(analytics::setEnabled)
    }
