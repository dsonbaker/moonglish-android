package com.moonglish.app.data.progress

import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Regras da meta diária e do XP que o app calcula sozinho, sem rede (spec do Progresso diário, H1 a H3,
 * R1.2 a R1.4, R3.2). O servidor continua sendo a fonte dos números: estas regras cobrem o que o aluno
 * vê na hora e o que fica na fila, e os números do servidor substituem os do aparelho quando chegam.
 *
 * - XP: 10 no acerto de primeira, 5 no acerto na volta, 0 no erro; sem bônus (R1.2).
 * - Dia: a data no fuso do celular no momento ([localDate]); a conclusão sem rede conta no dia em que
 *   foi feita (R1.3).
 * - Cada lição conta uma vez por dia para a meta (R3.2).
 * - Meta mudada vale na hora e nunca tira um dia já cumprido (R1.4).
 */
object DailyGoalRules {
    /** Meta diária do aluno novo (M3). */
    const val DEFAULT_GOAL = 3

    /** Metas que o aluno pode escolher em Conta. */
    val GOAL_OPTIONS: List<Int> = listOf(1, 2, 3)

    const val XP_FIRST_TRY = 10
    const val XP_ON_RETRY = 5

    /** Por quantos dias o aparelho guarda o que sabe de cada dia (conclusões confirmadas, dias cumpridos). */
    const val DAYS_KEPT = 8L

    /** Fuso do celular aceito pelo contrato (`Timezone`): nome da base IANA, até 64 caracteres. */
    private val IANA_ZONE = Regex("^[A-Za-z][A-Za-z0-9_+-]*(/[A-Za-z0-9_+-]+){0,2}$")
    private const val MAX_ZONE_LENGTH = 64

    /** XP de uma resposta: [attemptNumber] 1 é a primeira tentativa; 2, a volta do fim da lição (H2). */
    fun xpFor(
        attemptNumber: Int,
        correct: Boolean,
    ): Int =
        when {
            !correct -> 0
            attemptNumber == 1 -> XP_FIRST_TRY
            else -> XP_ON_RETRY
        }

    /** A data no fuso do celular no instante [instant]: o "dia" da meta (R1.3). */
    fun localDate(
        instant: Instant,
        zone: ZoneId,
    ): LocalDate = instant.atZone(zone).toLocalDate()

    /** Hoje no fuso do celular, pelo relógio [clock]. */
    fun today(
        clock: Clock,
        zone: ZoneId,
    ): LocalDate = localDate(clock.instant(), zone)

    /**
     * O nome do fuso para o contrato, ou `null` quando o celular está num fuso sem nome da base IANA
     * (um deslocamento fixo como `+03:00` ou `GMT+03:00`): nesse caso o app não manda o fuso, e o servidor
     * fica com o que já tinha (422 para nome fora da base).
     */
    fun ianaZoneOrNull(zone: ZoneId): String? {
        if (zone is ZoneOffset) return null
        val id = zone.id
        return id.takeIf { it.length <= MAX_ZONE_LENGTH && IANA_ZONE.matches(it) && it != "Local" }
    }

    /**
     * Os números de [date] a partir do que o aparelho sabe ([snapshot]) e da meta [goal]: o que o servidor
     * já contou naquele dia mais as lições concluídas no aparelho que ele ainda não confirmou, cada lição
     * uma vez (R3.2). O dia fica cumprido quando chega à meta, quando o servidor disse que foi cumprido
     * ou quando o aparelho já o marcou como cumprido: aumentar a meta depois nunca o desfaz (R1.4).
     */
    fun dayProgress(
        snapshot: DailyProgressSnapshot,
        date: LocalDate,
        goal: Int = snapshot.dailyGoal,
    ): DailyGoalProgress {
        val day = date.toString()
        val server = snapshot.serverDays.firstOrNull { it.date == day }
        val onDevice = snapshot.completions.filter { it.date == day }
        val confirmed = onDevice.filter { it.confirmed }.map { it.lessonId }.toSet()
        val waiting = onDevice.filterNot { it.confirmed }.map { it.lessonId }.toSet() - confirmed
        val completed = (server?.lessonsCompleted ?: 0) + waiting.size
        val met = day in snapshot.metDates || server?.goalMet == true || completed >= goal
        return DailyGoalProgress(completed = completed, goal = goal, dayMet = met)
    }

    /**
     * Como o número mostrado muda: subir pode animar; descer (o servidor contou menos que o aparelho)
     * troca na hora, sem animação de perda (H2, R2.1).
     */
    fun countChange(
        from: Int,
        to: Int,
    ): CountChange =
        when {
            to > from -> CountChange.UP
            to < from -> CountChange.DOWN
            else -> CountChange.SAME
        }

    /**
     * Uma conclusão de [lessonId] no dia [date], feita no aparelho agora: o que muda no [snapshot] e se
     * ela cumpriu a meta do dia (a primeira vez que o dia chega à meta).
     */
    fun recordCompletion(
        snapshot: DailyProgressSnapshot,
        completion: DayCompletion,
    ): Pair<DailyProgressSnapshot, DailyGoalOutcome> {
        val date = completion.localDate
        val before = dayProgress(snapshot, date)
        val stored =
            DeviceCompletion(
                idempotencyKey = completion.idempotencyKey,
                lessonId = completion.lessonId,
                date = date.toString(),
            )
        val withCompletion =
            snapshot.copy(
                completions = snapshot.completions.filterNot { it.idempotencyKey == stored.idempotencyKey } + stored,
            )
        val after = dayProgress(withCompletion, date)
        val metNow = !before.dayMet && after.completed >= after.goal
        val next = if (after.dayMet) withCompletion.copy(metDates = withCompletion.metDates + date.toString()) else withCompletion
        return next to
            DailyGoalOutcome(
                completedToday = after.completed,
                goal = after.goal,
                metNow = metNow,
            )
    }

    /**
     * A meta muda para [goal] em [date]: vale na hora (H1). Se o dia já tinha as lições da meta nova, ele
     * fica cumprido; um dia já cumprido continua cumprido com a meta maior (R1.4, Q3). Devolve se a mudança
     * cumpriu o dia agora.
     */
    fun changeGoal(
        snapshot: DailyProgressSnapshot,
        goal: Int,
        date: LocalDate,
    ): Pair<DailyProgressSnapshot, Boolean> {
        val before = dayProgress(snapshot, date)
        val changed = snapshot.copy(dailyGoal = goal)
        val after = dayProgress(changed, date)
        val metNow = !before.dayMet && after.dayMet
        val next = if (after.dayMet) changed.copy(metDates = changed.metDates + date.toString()) else changed
        return next to metNow
    }

    /**
     * O servidor mandou os números de um dia ([day]): eles passam a valer. O dia cumprido no aparelho só
     * sai quando o servidor diz que não foi cumprido e não há nada do aparelho sobre esse dia esperando o
     * envio (conclusão na fila ou meta mudada sem rede): com tudo enviado, o servidor é a fonte.
     */
    fun applyServerDay(
        snapshot: DailyProgressSnapshot,
        day: ServerDay,
    ): DailyProgressSnapshot {
        val others = snapshot.serverDays.filterNot { it.date == day.date }
        val waiting = snapshot.completions.any { it.date == day.date && !it.confirmed } || snapshot.pendingGoal != null
        val metDates =
            when {
                day.goalMet -> snapshot.metDates + day.date
                waiting -> snapshot.metDates
                else -> snapshot.metDates - day.date
            }
        return snapshot.copy(serverDays = others + day, metDates = metDates)
    }

    /** Esquece o que é de antes de [today] menos [DAYS_KEPT] dias; conclusões ainda na fila ficam. */
    fun prune(
        snapshot: DailyProgressSnapshot,
        today: LocalDate,
    ): DailyProgressSnapshot {
        val oldest = today.minusDays(DAYS_KEPT).toString()
        val noticeOldest = today.minusDays(StreakRules.NOTICE_DAYS).toString()
        return snapshot.copy(
            serverDays = snapshot.serverDays.filter { it.date >= oldest },
            completions = snapshot.completions.filter { !it.confirmed || it.date >= oldest },
            metDates = snapshot.metDates.filter { it >= oldest }.toSet(),
            serverNotices = snapshot.serverNotices.filter { it.lastDate >= noticeOldest },
            shownNotices = snapshot.shownNotices.filterValues { it >= oldest },
            shownNoticeDates = snapshot.shownNoticeDates.filter { it >= oldest }.toSet(),
        )
    }
}

/** Como o número da meta mudou entre dois valores mostrados. */
enum class CountChange {
    UP,
    DOWN,
    SAME,
}

/**
 * A meta de um dia como a tela mostra: [completed] lições diferentes de [goal]. [dayMet] diz se o dia
 * está cumprido, o que pode valer com [completed] abaixo de [goal] (meta aumentada depois de cumprida,
 * Q3); a marca de concluído no topo segue o número ([goalReached]).
 */
data class DailyGoalProgress(
    val completed: Int,
    val goal: Int,
    val dayMet: Boolean,
) {
    /** "3 de 3" mesmo com 4 lições: o topo nunca passa da meta. */
    val shownCompleted: Int get() = completed.coerceAtMost(goal)

    /** O número chegou à meta: pontos todos cheios e a marca de concluído. */
    val goalReached: Boolean get() = completed >= goal

    companion object {
        /** Aluno novo: "0 de 3". */
        val NEW_LEARNER = DailyGoalProgress(completed = 0, goal = DailyGoalRules.DEFAULT_GOAL, dayMet = false)
    }
}

/** Se a meta do dia [date] (no fuso do celular) está cumprida ([met]). */
data class GoalDay(
    val date: LocalDate,
    val met: Boolean,
)

/** Uma lição concluída no aparelho, no dia [localDate] do fuso do celular. */
data class DayCompletion(
    /** `Idempotency-Key` da conclusão, o mesmo da fila. */
    val idempotencyKey: String,
    val lessonId: String,
    val localDate: LocalDate,
)

/** O que a S-11 mostra da meta e da sequência, calculado na hora da conclusão e fixo enquanto ela está na tela. */
data class DailyGoalOutcome(
    val completedToday: Int,
    val goal: Int,
    /** Esta conclusão cumpriu a meta do dia: a S-11 vira "Meta do dia cumprida". */
    val metNow: Boolean,
    /** A sequência depois da conclusão (a de ontem, se a meta de hoje ainda não foi cumprida); nula sem sequência. */
    val streak: Int? = null,
    /** A sequência antes da conclusão: na lição que cumpre a meta, o número sobe deste para [streak]. */
    val streakBefore: Int? = null,
    /**
     * Esta conclusão abriu o card "Ativar lembrete" (a 2ª depois da atualização, ticket 04): a hora sugerida
     * que ele mostra. Nula nas outras.
     */
    val reminderOffer: LocalTime? = null,
)

/** O que o aparelho guarda da meta diária, entre aberturas do app (DataStore). Datas em ISO 8601. */
@Serializable
data class DailyProgressSnapshot(
    val dailyGoal: Int = DailyGoalRules.DEFAULT_GOAL,
    /** O fuso que o servidor tem do aluno, da última resposta de progresso. Nunca vai para log. */
    val serverTimezone: String? = null,
    /** Os números que o servidor mandou de cada dia (`DayProgress`). */
    val serverDays: List<ServerDay> = emptyList(),
    /** As conclusões feitas neste aparelho: na fila, ou confirmadas (para contar cada lição uma vez). */
    val completions: List<DeviceCompletion> = emptyList(),
    /** Dias que o aparelho sabe cumpridos; nunca saem por causa de uma meta maior. */
    val metDates: Set<String> = emptySet(),
    /** A meta mudada que o servidor ainda não confirmou. */
    val pendingGoal: PendingGoalChange? = null,
    /** O último dia em que `daily_goal_met` saiu: um por dia. */
    val goalMetEventDate: String? = null,
    /** A última sequência do servidor, com o dia a que ela se refere ([StreakRules]). */
    val streak: StoredStreak? = null,
    /** "Esta semana" da última resposta do servidor (`streak_week`). */
    val streakWeek: List<StoredWeekDay> = emptyList(),
    /** Os avisos pendentes da última resposta do servidor (`pending_notices`), ainda não vencidos. */
    val serverNotices: List<StoredNotice> = emptyList(),
    /** Os avisos que já apareceram: id e a última data de cada um, para esquecer depois de vencido. */
    val shownNotices: Map<String, String> = emptyMap(),
    /** Os dias de que um aviso já falou: o aviso do servidor sobre um dia já avisado sem rede não volta. */
    val shownNoticeDates: Set<String> = emptySet(),
    /** Os totais da S-07 (XP, lições concluídas, reduções entendidas) da última resposta do servidor. */
    val totals: StoredTotals? = null,
) {
    override fun toString(): String =
        "DailyProgressSnapshot(dailyGoal=$dailyGoal, serverTimezone=<oculto>, serverDays=$serverDays, " +
            "completions=${completions.size}, metDates=$metDates, pendingGoal=$pendingGoal, streak=$streak, " +
            "serverNotices=${serverNotices.size}, shownNotices=${shownNotices.size}, totals=$totals)"
}

@Serializable
data class ServerDay(
    val date: String,
    val lessonsCompleted: Int,
    val goalMet: Boolean,
)

@Serializable
data class DeviceCompletion(
    val idempotencyKey: String,
    val lessonId: String,
    val date: String,
    /** O servidor já registrou e contou esta conclusão. */
    val confirmed: Boolean = false,
)

/**
 * Meta mudada no aparelho e ainda não confirmada. [queued] diz se ela ficou na fila (sem rede ou com
 * falha do servidor): só aí o envio leva [changedAt] (R4.1).
 */
@Serializable
data class PendingGoalChange(
    val goal: Int,
    val changedAt: String,
    val queued: Boolean = false,
)
