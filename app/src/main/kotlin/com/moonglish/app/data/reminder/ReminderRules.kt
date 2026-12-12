package com.moonglish.app.data.reminder

import kotlinx.serialization.Serializable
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
 * - No máximo 1 notificação por dia, nunca no dia em que a meta já foi cumprida (H6).
 * - Variações 1, 2, 3, 4 e de novo 1, avançando só quando uma notificação sai (L7); sem o dado da próxima
 *   lição, a 2 usa a versão `_generic`.
 */
object ReminderRules {
    /** Quantas variações de texto se alternam (marketing/lifecycle/push/lembrete-diario-01 a 04). */
    const val VARIATIONS = 4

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
     * desligado, o card abre e a hora sugerida fica guardada; com o lembrete já ligado, as ofertas acabam.
     */
    fun onCompletion(
        state: ReminderState,
        now: LocalTime,
    ): ReminderState {
        if (state.offer != OfferStage.WAITING) return state
        val count = (state.completions + 1).coerceAtMost(CARD_COMPLETION)
        if (count < CARD_COMPLETION) return state.copy(completions = count)
        if (state.enabled) return state.copy(completions = count, offer = OfferStage.CLOSED)
        return state.copy(completions = count, offer = OfferStage.CARD, suggested = suggestedTime(now).toStored())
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

    /** A notificação saiu hoje: só agora a variação avança (L7), e nenhuma outra sai hoje. */
    fun sent(
        state: ReminderState,
        today: LocalDate,
    ): ReminderState = state.copy(lastSentOn = today.toString(), nextVariation = nextVariation(state.nextVariation))

    /** 1, 2, 3, 4 e de novo 1. */
    fun nextVariation(variation: Int): Int = variation.coerceIn(1, VARIATIONS) % VARIATIONS + 1

    /** O texto desta vez: a variação da vez, com o dado da próxima lição quando ela tem (só a 2 usa). */
    fun message(state: ReminderState): ReminderMessage {
        val variation = state.nextVariation.coerceIn(1, VARIATIONS)
        val reduction = state.nextReduction?.takeIf { it.form.isNotBlank() && it.fullForm.isNotBlank() }
        return ReminderMessage(variation = variation, reduction = if (variation == REDUCTION_VARIATION) reduction else null)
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

    /** A variação que usa o dado da próxima lição (a redução foco). */
    const val REDUCTION_VARIATION = 2

    /**
     * Antecedência máxima do alarme da notificação: marcado no horário com até 20 min de antecedência, a
     * janela do sistema (75%) fica em até 15 min, a promessa da S-20 (04e).
     */
    const val FINAL_LEAD_MILLIS: Long = 20 * 60 * 1_000L

    /** Teto da janela que o sistema dá a um alarme inexato (QA da 04d: `window=+1h0m0s0ms`). */
    const val SYSTEM_WINDOW_CAP_MILLIS: Long = 60 * 60 * 1_000L

    /** Abaixo desta antecedência o sistema não dá janela ao alarme inexato (`MIN_FUZZABLE_INTERVAL` do AOSP). */
    const val SYSTEM_NO_WINDOW_MILLIS: Long = 10 * 1_000L

    /** Teto de alarmes da cadeia de um dia, dentro da cota de allow-while-idle. */
    const val MAX_CHAIN_LINKS = 10

    /**
     * A janela que o sistema dá a um alarme inexato marcado com [leadMillis] de antecedência: 75% dela, com
     * teto de 1 h, e nenhuma abaixo de 10 s (o modelo medido pelo QA da 04d no Galaxy e o do AOSP). O alarme
     * dispara entre o instante marcado e o fim dessa janela, nunca antes.
     */
    fun systemWindowMillis(leadMillis: Long): Long =
        if (leadMillis < SYSTEM_NO_WINDOW_MILLIS) 0L else minOf(leadMillis * 3 / 4, SYSTEM_WINDOW_CAP_MILLIS)

    /**
     * O próximo alarme da cadeia até a notificação de [target], visto de [now] (04e). Com 20 min ou menos
     * até o horário, é o da notificação, marcado no horário. Com mais, é um alarme intermediário, marcado o
     * mais tarde possível para que, mesmo no fim da janela do sistema, ele dispare até 20 min antes do
     * horário: a parte livre `L` (o que passa dos 20 min) vira `L / 1,75` de espera, ou `L - 1 h` quando a
     * janela bate no teto. Com `L` abaixo de 10 s, o intermediário fica em 20 min antes do horário, sem janela.
     */
    fun nextWake(
        now: Instant,
        target: Instant,
    ): ReminderWake {
        val remaining = target.toEpochMilli() - now.toEpochMilli()
        if (remaining <= FINAL_LEAD_MILLIS) return ReminderWake(at = target, target = target, final = true)
        val slack = remaining - FINAL_LEAD_MILLIS
        val delay =
            when {
                slack < SYSTEM_NO_WINDOW_MILLIS -> slack
                // Espera de 80 min ou mais: a janela bate no teto de 1 h.
                slack >= SYSTEM_WINDOW_CAP_MILLIS * 7 / 3 -> slack - SYSTEM_WINDOW_CAP_MILLIS
                // Espera + 75% dela cabe na parte livre; abaixo de 10 s de espera, não há janela.
                else -> maxOf(slack * 4 / 7, SYSTEM_NO_WINDOW_MILLIS - 1)
            }
        return ReminderWake(at = now.plusMillis(delay), target = target, final = false)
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

/**
 * Um alarme da cadeia do lembrete (04e): marcado em [at], para a notificação de [target]. Só o [final] mostra
 * a notificação; o intermediário só agenda o seguinte.
 */
data class ReminderWake(
    val at: Instant,
    val target: Instant,
    val final: Boolean,
)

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

/** A redução foco da próxima lição, para a variação 2 ("Hoje tem gonna"). Conteúdo da lição, não do aluno. */
@Serializable
data class NextLessonReduction(
    val form: String,
    val fullForm: String,
)

/** Que texto a notificação leva: a variação (1 a 4) e, na 2, a redução, ou nula para a versão `_generic`. */
data class ReminderMessage(
    val variation: Int,
    val reduction: NextLessonReduction? = null,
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
    /** O dia da primeira recusa. */
    val declinedOn: String? = null,
    /** O dia em que a oferta única apareceu. */
    val reofferOn: String? = null,
    /** O app já pediu POST_NOTIFICATIONS (Android 13+): daí em diante, negado é bloqueado. */
    val permissionAsked: Boolean = false,
    /** O lembrete desligou porque o celular bloqueou as notificações (S-20 bloqueada, sem evento). */
    val blockedOff: Boolean = false,
    /** A variação da próxima notificação (1 a 4). */
    val nextVariation: Int = 1,
    /** O dia da última notificação que saiu: no máximo 1 por dia. */
    val lastSentOn: String? = null,
    /** A redução foco da próxima lição, a última que o feed de Hoje conheceu. */
    val nextReduction: NextLessonReduction? = null,
) {
    val timeOrNull: LocalTime? get() = time?.let(ReminderRules::parseTime)

    val suggestedOrNull: LocalTime? get() = suggested?.let(ReminderRules::parseTime)
}
