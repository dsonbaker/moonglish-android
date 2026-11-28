package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Liga e desliga o envio de eventos de análise. */
fun interface AnalyticsController {
    fun setEnabled(enabled: Boolean)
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
 *   SDK. Não usamos `close()` porque ele faz `flush()` antes de parar, o que mandaria a fila logo
 *   depois de o aluno desligar. Na próxima abertura com `denied`, o SDK não é iniciado.
 */
class ConsentGatedAnalyticsController(
    private val sdk: AnalyticsSdk,
) : AnalyticsController {
    private var started = false

    @Synchronized
    override fun setEnabled(enabled: Boolean) {
        if (enabled) {
            if (!started) started = sdk.start()
            // O SDK guarda o último opt-out no aparelho: ligar depois de iniciar vence esse valor.
            if (started) sdk.optIn()
        } else if (started) {
            sdk.optOut()
        }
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
