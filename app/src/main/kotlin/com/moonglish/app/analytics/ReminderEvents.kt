package com.moonglish.app.analytics

import com.moonglish.app.data.consent.ConsentRepository
import kotlinx.coroutines.flow.first

/**
 * Eventos do lembrete diário (spec H8, estados.md seção 16, L5, L11 e L27), só com o consentimento de
 * análise (ADR-0001) e sem dado pessoal: nada de fuso, data, hora de uso, texto da notificação ou dado da
 * lição. Só a origem (valor fixo), a faixa de meia hora do horário do lembrete em `reminder_enabled`, o id
 * do modelo de texto (lembrete novo) e os dias ligado.
 */
object ReminderEvents {
    /** O lembrete ligou (S-21 ou S-20). */
    const val REMINDER_ENABLED = "reminder_enabled"

    /** O lembrete foi desligado na S-20. Permissão revogada nos ajustes não conta (L11). */
    const val REMINDER_DISABLED = "reminder_disabled"

    /** O aviso do lembrete foi postado na bandeja (lembrete novo, medição). */
    const val REMINDER_SHOWN = "reminder_shown"

    /** O toque na notificação abriu Hoje. */
    const val REMINDER_OPENED = "reminder_opened"

    /**
     * O toque em "Ativar lembrete" terminou com a permissão negada, com ou sem o pedido do sistema na tela
     * (L5).
     */
    const val REMINDER_PERMISSION_DENIED = "reminder_permission_denied"

    /**
     * De onde: card da S-11, oferta única na página da meta, S-20 ou S-43 do onboarding
     * ([com.moonglish.app.data.reminder.ReminderSource]).
     */
    const val PROP_SOURCE = "source"

    /**
     * A faixa de meia hora do horário escolhido para o lembrete ("19:00", "19:30"), só em `reminder_enabled`
     * (L27). É o horário do lembrete, não a hora em que o aluno usou o app.
     */
    const val PROP_TIME_BAND = "time_band"

    /** Quantos dias o lembrete ficou ligado. */
    const val PROP_DAYS_ENABLED = "days_enabled"

    /**
     * O modelo de texto do aviso, em `reminder_shown` e `reminder_opened`: só o id ("lembrete-novo-07"), nunca
     * o texto montado nem a redução. Substitui o antigo `variation` (1 a 4) do lembrete diário; um aviso da
     * versão anterior ainda na bandeja chega como "lembrete-diario-01" a "-04", os ids daqueles textos.
     */
    const val PROP_TEMPLATE = "template"
}

/** Por onde o lembrete manda os eventos. */
fun interface ReminderEventSink {
    suspend fun capture(
        event: String,
        properties: Map<String, Any>,
    )
}

/**
 * Envia os eventos do lembrete só com a escolha `granted`. Quem liga e desliga a análise é só o vínculo com
 * a escolha guardada ([bindAnalyticsToConsent], 04f). O toque na notificação pode abrir o app do zero,
 * antes de o vínculo aplicar a escolha: com `granted` guardada, o evento espera por ele
 * ([ConsentGatedAnalyticsController.awaitConsentApplied]) e vai ao [analytics], que só o captura com a
 * análise ligada naquele momento. Se a escolha mudou para recusada no meio, ele não sai.
 */
class ConsentAwareReminderEvents(
    private val consent: ConsentRepository,
    private val analytics: ConsentGatedAnalyticsController,
) : ReminderEventSink {
    override suspend fun capture(
        event: String,
        properties: Map<String, Any>,
    ) {
        if (!consent.preferences.first().analyticsEnabled) return
        analytics.awaitConsentApplied()
        analytics.capture(event, properties)
    }
}
