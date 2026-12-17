package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentRepository

/**
 * Eventos do widget da tela inicial (S-41, spec do widget, seções 2 e 8, R1.8), só com o consentimento de
 * análise de uso (S-40, ADR-0001) e sem nenhuma propriedade: nada do aluno, da meta, da sequência, da lição, do
 * tamanho do widget nem do id que o sistema dá a ele. O evento basta para as métricas da spec (lições iniciadas
 * pelo widget; widget removido em menos de 7 dias).
 */
object WidgetEvents {
    /** Um widget do Moonglish entrou na tela inicial. */
    const val WIDGET_ADDED = "widget_added"

    /** Um widget do Moonglish saiu da tela inicial. */
    const val WIDGET_REMOVED = "widget_removed"

    /** O toque no widget, em qualquer estado, ou no botão "Fazer lição" abriu o app. */
    const val WIDGET_OPENED = "widget_opened"

    /**
     * O aluno tocou em "Adicionar o pequeno" ou "Adicionar o médio" na folha S-42 e o pedido do sistema abriu (spec
     * adicionar-widget, seção 2, R1.5). Só com [PROP_ORIGIN] e [PROP_SIZE]: nada do aluno, da meta nem do widget.
     */
    const val WIDGET_PIN_REQUESTED = "widget_pin_requested"

    /**
     * De onde a folha S-42 abriu: [ORIGIN_ACCOUNT] (Conta), [ORIGIN_TODAY] (a sugestão da S-11, em Hoje) ou
     * [ORIGIN_ONBOARDING] (a S-43 Seu treino à vista, no onboarding).
     */
    const val PROP_ORIGIN = "origem"

    /** O tamanho pedido: [SIZE_SMALL] ou [SIZE_MEDIUM]. */
    const val PROP_SIZE = "tamanho"

    const val ORIGIN_ACCOUNT = "conta"
    const val ORIGIN_TODAY = "hoje"
    const val ORIGIN_ONBOARDING = "onboarding"
    const val SIZE_SMALL = "pequeno"
    const val SIZE_MEDIUM = "medio"
}

/**
 * Por onde sai o `widget_pin_requested` (spec adicionar-widget), o único evento do widget com propriedades: a origem
 * e o tamanho, valores fixos de [WidgetEvents].
 */
fun interface WidgetPinEventSink {
    suspend fun capture(
        event: String,
        properties: Map<String, String>,
    )

    companion object {
        /** Nenhum evento (testes que não tratam deles). */
        val None = WidgetPinEventSink { _, _ -> }
    }
}

/** Por onde o widget manda os eventos: só o nome, sem propriedades. */
fun interface WidgetEventSink {
    suspend fun capture(event: String)

    companion object {
        /** Nenhum evento (testes que não tratam deles). */
        val None = WidgetEventSink { }
    }
}

/**
 * Envia os eventos do widget com a mesma regra dos do lembrete ([ConsentAwareReminderEvents]): só com a escolha
 * `granted` guardada, depois de o vínculo com a escolha aplicá-la (o sistema pode acordar o processo para avisar
 * do widget novo antes disso), e só se a análise estiver ligada no momento do envio. Sem propriedades, menos o
 * `widget_pin_requested`, que leva só a origem e o tamanho ([WidgetPinEventSink]).
 */
class ConsentAwareWidgetEvents(
    consent: ConsentRepository,
    analytics: ConsentGatedAnalyticsController,
) : WidgetEventSink,
    WidgetPinEventSink {
    private val gated = ConsentAwareReminderEvents(consent, analytics)

    override suspend fun capture(event: String) {
        gated.capture(event, emptyMap())
    }

    override suspend fun capture(
        event: String,
        properties: Map<String, String>,
    ) {
        gated.capture(event, properties)
    }
}
