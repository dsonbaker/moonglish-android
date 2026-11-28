package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentRepository
import com.posthog.PostHog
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
 * PostHog: `optIn()` liga e `optOut()` desliga na hora (Q3). Sem chave configurada o SDK não
 * iniciou e as chamadas não fazem nada.
 */
object PostHogAnalyticsController : AnalyticsController {
    override fun setEnabled(enabled: Boolean) {
        if (enabled) PostHog.optIn() else PostHog.optOut()
    }
}

/**
 * Mantém o PostHog igual à escolha guardada (H11): começa desligado e liga só com
 * `analytics_consent = granted`, seja pela S-40, seja pelo interruptor da Conta. A escolha e a
 * mudança não geram evento.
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
