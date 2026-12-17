package com.moonglish.app.data.reminder

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Regras do lembrete diário que o app calcula sozinho (spec do Progresso diário, H6; Q5 a Q7; L5, L7, L8,
 * L9 e L11). O lembrete é agendado no próprio celular, sem servidor: o horário nunca sai do aparelho.
 *
 * - Hora sugerida: a hora da conclusão arredondada para a meia hora mais próxima (Q6): 19:12 vira 19:00,
 *   19:15 vira 19:30, 19:46 vira 20:00.
 * - Card "Ativar lembrete" na S-11 da 2ª conclusão contada a partir da atualização do app, lição refeita
 *   inclusive (Q5, L8). Não aparece com o lembrete ligado.
 * - Quem recusou ("Agora não" no card ou a S-21 fechada sem ativar) vê a oferta no máximo mais 1 vez, na
 *   página "Meta do dia cumprida" de outro dia; a permissão do sistema negada encerra as ofertas (Q7).
 * - No máximo 1 notificação por dia, nunca no dia em que a meta já foi cumprida (H6). Na bandeja, ela fica
 *   até a meia-noite do fuso do celular ([untilEndOfDay]) ou até a meta do dia ser cumprida (lembrete novo, H3).
 * - O texto é um dos 18 modelos do lembrete novo (H2), escolhido na hora do alarme por [ReminderChoice]; o
 *   histórico de 7 dias anda só quando uma notificação sai ([sent]) e é podado também na leitura ([withinWindow]).
 */
object ReminderRules {
    /** A conclusão, contada a partir da atualização, em que o card aparece (Q5, L8). */
    const val CARD_COMPLETION = 2

    private const val MINUTES_PER_DAY = 24 * 60
    private const val HALF_HOUR = 30
    private const val HALF_OF_HALF_HOUR = 15

    /** A hora sugerida: [time] arredondada para a meia hora mais próxima (Q6), passando da meia-noite se for o caso. */
    fun suggestedTime(time: LocalTime): LocalTime {
        val minutes = time.hour * 60 + time.minute
        val rounded = ((minutes + HALF_OF_HALF_HOUR) / HALF_HOUR) * HALF_HOUR % MINUTES_PER_DAY
        return LocalTime.of(rounded / 60, rounded % 60)
    }

    /**
     * Uma lição concluída agora ([today], [now]): conta as conclusões até a 2ª. Na 2ª, com o lembrete
     * desligado, o card abre e a hora sugerida fica guardada, com o dia; com o lembrete já ligado, as ofertas
     * acabam.
     */
    fun onCompletion(
        state: ReminderState,
        now: LocalTime,
        today: LocalDate? = null,
    ): ReminderState {
        if (state.offer != OfferStage.WAITING) return state
        val count = (state.completions + 1).coerceAtMost(CARD_COMPLETION)
        if (count < CARD_COMPLETION) return state.copy(completions = count)
        if (state.enabled) return state.copy(completions = count, offer = OfferStage.CLOSED)
        return state.copy(
            completions = count,
            offer = OfferStage.CARD,
            suggested = suggestedTime(now).toStored(),
            cardOn = today?.toString(),
        )
    }

    /** O card da S-11 está aberto (2ª conclusão, ainda sem resposta) e o lembrete está desligado. */
    fun cardVisible(state: ReminderState): Boolean = !state.enabled && state.offer == OfferStage.CARD

    /**
     * A oferta única da página "Meta do dia cumprida" (Q7): depois de uma recusa, em outro dia que não o da
     * recusa; já mostrada, fica na página até o fim desse dia.
     */
    fun reofferVisible(
        state: ReminderState,
        today: LocalDate,
    ): Boolean {
        if (state.enabled) return false
        val day = today.toString()
        return when (state.offer) {
            OfferStage.DECLINED -> state.declinedOn != day
            OfferStage.REOFFER -> state.reofferOn == day
            else -> false
        }
    }

    /** A oferta única apareceu hoje: ela não volta em outro dia. */
    fun reofferShown(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState =
        if (state.offer == OfferStage.DECLINED && reofferVisible(state, today)) {
            state.copy(offer = OfferStage.REOFFER, reofferOn = today.toString())
        } else {
            state
        }

    /**
     * Recusa: "Agora não" no card ou a S-21 fechada sem ativar (Q7). A primeira guarda o dia, para a oferta
     * única sair em outro; recusar a oferta única encerra as ofertas.
     */
    fun decline(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState =
        when (state.offer) {
            OfferStage.CARD -> state.copy(offer = OfferStage.DECLINED, declinedOn = today.toString())
            OfferStage.DECLINED, OfferStage.REOFFER -> state.copy(offer = OfferStage.CLOSED)
            OfferStage.WAITING, OfferStage.CLOSED -> state
        }

    /**
     * O aluno saiu da S-11 com o card na tela sem responder (deslizou, "Próxima lição", "Mais uma lição" ou
     * outra aba): conta como "Agora não" (L28), pela mesma regra de [decline]. Só vale com o card ainda sem
     * resposta; depois de "Agora não" ou de ativar, não muda nada.
     */
    fun leftCard(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState = if (state.offer == OfferStage.CARD) decline(state, today) else state

    /**
     * O guardado lido numa abertura do app ([today]) ainda diz que o card está na tela: o processo morreu com
     * a S-11 aberta e sem resposta, e nenhum card deste processo está na tela. Conta como recusa (L28), no dia
     * em que o card apareceu (sem o dia guardado, hoje), para a oferta única sair em outro dia (Q7).
     */
    fun orphanCard(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState = leftCard(state, state.cardOn?.let(::parseDate) ?: today)

    /**
     * A faixa de meia hora da hora do lembrete para `reminder_enabled` (L27): "HH:00" ou "HH:30", a faixa que
     * contém [time] (19:12 fica em "19:00", 19:44 em "19:30"). É o horário do lembrete, não um horário de uso.
     */
    fun timeBand(time: LocalTime): String = LocalTime.of(time.hour, if (time.minute < HALF_HOUR) 0 else HALF_HOUR).toStored()

    /** O sistema negou a permissão: nada de card nem de oferta única; o caminho passa a ser Conta, Notificações (Q7). */
    fun permissionDenied(state: ReminderState): ReminderState = state.copy(offer = OfferStage.CLOSED, permissionAsked = true)

    /** O lembrete ligou às [time] em [today]: as ofertas acabam. */
    fun enable(
        state: ReminderState,
        time: LocalTime,
        today: LocalDate,
    ): ReminderState =
        state.copy(
            enabled = true,
            time = time.toStored(),
            enabledOn = today.toString(),
            offer = OfferStage.CLOSED,
            blockedOff = false,
        )

    /** Quantos dias o lembrete ficou ligado até [today] (`reminder_disabled`). */
    fun daysEnabled(
        state: ReminderState,
        today: LocalDate,
    ): Int {
        val since = state.enabledOn?.let(::parseDate) ?: return 0
        return ChronoUnit.DAYS
            .between(since, today)
            .toInt()
            .coerceAtLeast(0)
    }

    /**
     * A hora que a S-21 e a S-20 propõem: a guardada (de um lembrete anterior ou do toque em "Ativar
     * lembrete"), senão a sugerida da 2ª conclusão, senão a hora de agora arredondada (estados.md seção 12).
     */
    fun proposedTime(
        state: ReminderState,
        now: LocalTime,
    ): LocalTime = state.time?.let(::parseTime) ?: state.suggested?.let(::parseTime) ?: suggestedTime(now)

    /**
     * As notificações estão bloqueadas pelo celular (S-20, S-38): o sistema não deixa o aviso sair e não é
     * só o pedido do Android 13+ ainda por fazer. O pedido ainda sai sem [ReminderState.permissionAsked] e,
     * depois de 1 recusa, enquanto o sistema ainda mostra o pedido ([canAskAgain], estados.md seção 12).
     * Permissão revogada com o lembrete ligado também conta como bloqueada ([ReminderState.blockedOff]).
     */
    fun blocked(
        state: ReminderState,
        allowed: Boolean,
        needsRequest: Boolean,
        canAskAgain: Boolean = false,
    ): Boolean = !allowed && (!needsRequest || state.enabled || state.blockedOff || (state.permissionAsked && !canAskAgain))

    /**
     * "Ativar lembrete" chama o pedido do sistema (S-30): no Android 13+ sem a permissão, na primeira vez e
     * depois de 1 recusa. Depois de 2, o sistema não mostra mais o pedido e o app vai direto ao aviso.
     */
    fun asksSystem(
        state: ReminderState,
        needsRequest: Boolean,
        canAskAgain: Boolean,
    ): Boolean = needsRequest && (!state.permissionAsked || canAskAgain)

    /**
     * O celular bloqueou as notificações com o lembrete ligado: ele desliga, sem `reminder_disabled` (L11), e
     * fica marcado como desligado pelo bloqueio. Na volta dos ajustes com a permissão dada, o interruptor
     * aparece desligado, para o aluno ligar (estados.md seção 11).
     */
    fun offByBlock(state: ReminderState): ReminderState = if (state.enabled) state.copy(enabled = false, blockedOff = true) else state

    /** O que fazer quando o alarme do dia [scheduledDate] toca em [today]. */
    fun decide(
        state: ReminderState,
        today: LocalDate,
        scheduledDate: LocalDate,
        goalMet: Boolean,
        allowed: Boolean,
    ): AlarmDecision =
        when {
            !state.enabled -> AlarmDecision.SKIP_DISABLED
            scheduledDate != today -> AlarmDecision.SKIP_OTHER_DAY
            state.lastSentOn == today.toString() -> AlarmDecision.SKIP_ALREADY_SENT
            goalMet -> AlarmDecision.SKIP_GOAL_MET
            !allowed -> AlarmDecision.SKIP_BLOCKED
            else -> AlarmDecision.SEND
        }

    /**
     * A notificação [message] saiu hoje: nenhuma outra sai hoje, e o modelo e o hash do texto entram no
     * histórico de 7 dias (só agora, L7), que deixa de fora o que passou da janela.
     */
    fun sent(
        state: ReminderState,
        today: LocalDate,
        message: ReminderMessage,
    ): ReminderState =
        state.copy(
            lastSentOn = today.toString(),
            history = ReminderChoice.record(state.history, today, message),
        )

    /**
     * O guardado lido em [today], com o histórico só dos últimos 7 dias ([ReminderChoice.recent]): a janela vale
     * também nos dias em que nenhum aviso sai, como com o lembrete desligado (spec, seção 8).
     */
    fun withinWindow(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState {
        val recent = ReminderChoice.recent(state.history, today)
        return if (recent.size == state.history.size) state else state.copy(history = recent)
    }

    /**
     * O próximo horário do lembrete depois de [now]: hoje às [time], se ainda não passou e nenhum saiu hoje;
     * senão amanhã. Com horário de verão, a hora que não existe passa para a seguinte (regras do fuso).
     */
    fun nextTrigger(
        now: Instant,
        zone: ZoneId,
        time: LocalTime,
        lastSentOn: String?,
    ): Instant {
        val today = now.atZone(zone).toLocalDate()
        val todayAt = today.atTime(time).atZone(zone).toInstant()
        val useToday = todayAt.isAfter(now) && lastSentOn != today.toString()
        val day = if (useToday) today else today.plusDays(1)
        return day.atTime(time).atZone(zone).toInstant()
    }

    /**
     * Quanto falta, a partir de [now], para a meia-noite que fecha o dia do aluno no fuso [zone] do celular
     * (o mesmo do "Dia do aluno"): o prazo do aviso na bandeja (H3). Com horário de verão, vale o começo do
     * dia seguinte pelas regras do fuso (quando a meia-noite não existe, a primeira hora que existe).
     */
    fun untilEndOfDay(
        now: Instant,
        zone: ZoneId,
    ): Duration {
        val tomorrow = now.atZone(zone).toLocalDate().plusDays(1)
        val endOfDay = tomorrow.atStartOfDay(zone).toInstant()
        return Duration.between(now, endOfDay)
    }

    fun parseTime(stored: String): LocalTime? =
        try {
            LocalTime.parse(stored)
        } catch (invalid: DateTimeParseException) {
            null
        }

    private fun parseDate(stored: String): LocalDate? =
        try {
            LocalDate.parse(stored)
        } catch (invalid: DateTimeParseException) {
            null
        }
}

/** Hora guardada como "HH:mm". */
fun LocalTime.toStored(): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

/** Em que pé estão as ofertas do lembrete (Q5, Q7). */
@Serializable
enum class OfferStage {
    /** Antes da 2ª conclusão depois da atualização. */
    WAITING,

    /** O card apareceu na S-11 da 2ª conclusão e ainda não teve resposta. */
    CARD,

    /** Uma recusa: a oferta única pode sair na página "Meta do dia cumprida" de outro dia. */
    DECLINED,

    /** A oferta única apareceu (no dia [ReminderState.reofferOn]); ela não volta. */
    REOFFER,

    /** Nada mais é oferecido: lembrete ligado, segunda recusa ou permissão negada. */
    CLOSED,
}

/** De onde o lembrete foi ligado ou a permissão foi negada (`source` dos eventos). */
enum class ReminderSource(
    val event: String,
) {
    /** Card "Ativar lembrete" da S-11. */
    LESSON_CARD("lesson_done_card"),

    /** A oferta única na página "Meta do dia cumprida". */
    GOAL_PAGE("goal_page_reoffer"),

    /** Conta, Notificações (S-20). */
    SETTINGS("notifications_settings"),

    /** O "Ativar lembrete" da S-43 Seu treino à vista, no onboarding, com o horário sugerido pela S-44. */
    ONBOARDING("onboarding_habit"),
}

/** O que o alarme faz ao tocar. */
enum class AlarmDecision {
    SEND,
    SKIP_DISABLED,
    SKIP_OTHER_DAY,
    SKIP_ALREADY_SENT,
    SKIP_GOAL_MET,
    SKIP_BLOCKED,
}

/** A redução foco da próxima lição, para os modelos com dado ("Hoje tem gonna"). Conteúdo da lição, não do aluno. */
@Serializable
data class NextLessonReduction(
    val form: String,
    val fullForm: String,
)

/** A notificação da vez: o modelo escolhido ([ReminderChoice]) e o título e o texto já montados. */
data class ReminderMessage(
    val template: ReminderTemplate,
    val title: String,
    val body: String,
)

/** O que o aparelho guarda do lembrete (DataStore). Horas em "HH:mm" e datas em ISO 8601. Nada disso vai ao servidor. */
@Serializable
data class ReminderState(
    val enabled: Boolean = false,
    /** O horário escolhido (lembrete ligado ou o último "Ativar lembrete"). */
    val time: String? = null,
    /** O dia em que o lembrete foi ligado, para `reminder_disabled`. */
    val enabledOn: String? = null,
    /** Conclusões desde a atualização, até a 2ª (Q5, L8). */
    val completions: Int = 0,
    /** A hora sugerida da 2ª conclusão, arredondada (Q6). */
    val suggested: String? = null,
    val offer: OfferStage = OfferStage.WAITING,
    /** O dia em que o card abriu na S-11, para a recusa de um card que o processo deixou sem resposta. */
    val cardOn: String? = null,
    /** O dia da primeira recusa. */
    val declinedOn: String? = null,
    /** O dia em que a oferta única apareceu. */
    val reofferOn: String? = null,
    /** O app já pediu POST_NOTIFICATIONS (Android 13+): daí em diante, negado é bloqueado. */
    val permissionAsked: Boolean = false,
    /** O lembrete desligou porque o celular bloqueou as notificações (S-20 bloqueada, sem evento). */
    val blockedOff: Boolean = false,
    /** O dia da última notificação que saiu: no máximo 1 por dia. */
    val lastSentOn: String? = null,
    /** A redução foco da próxima lição, a última que o feed de Hoje conheceu. */
    val nextReduction: NextLessonReduction? = null,
    /** Os avisos dos últimos 7 dias: dia, modelo e hash do texto, para não repetir ([ReminderChoice]). */
    val history: List<SentReminder> = emptyList(),
) {
    val timeOrNull: LocalTime? get() = time?.let(ReminderRules::parseTime)

    val suggestedOrNull: LocalTime? get() = suggested?.let(ReminderRules::parseTime)
}
