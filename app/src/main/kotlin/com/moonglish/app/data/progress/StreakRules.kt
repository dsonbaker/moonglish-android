package com.moonglish.app.data.progress

import com.moonglish.app.data.network.DayProgressDto
import com.moonglish.app.data.network.ProgressNoticeDto
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.network.StreakWeekDayDto
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters

/**
 * Regras da sequência (`streak`) e dos congelamentos (`streak_freeze`) que o app calcula sozinho (spec do
 * Progresso diário, H4, R2.2, R2.3, R4.4, R4.5, L16 e L17). O servidor é a fonte dos números: a última
 * resposta dele ([StoredStreak], com a data a que ela se refere) é a base, e o aparelho só soma o que
 * aconteceu depois dela, sem rede:
 *
 * - A sequência conta hoje só depois da meta de hoje (R4.4): enquanto não, vale a de ontem.
 * - Cada dia fechado (que já passou) com a meta cumprida no aparelho soma 1. Dia sem meta usa um
 *   congelamento sozinho e a sequência continua, sem somar (R4.5); sem congelamento, a sequência volta
 *   a 0 e a maior fica guardada. Com a sequência em 0, o dia sem meta não gasta congelamento (L16).
 * - Toda segunda-feira à meia-noite do fuso do celular o aluno ganha 1 congelamento, até 2 (M4). O dia
 *   de domingo fecha antes do ganho, então um congelamento guardado no limite não se perde.
 * - Sem resposta do servidor nenhuma vez, só os dias cumpridos no aparelho contam, e o aluno tem 1
 *   congelamento (o do aluno novo, L17).
 *
 * Os números que a tela mostra trocam pelos do servidor quando eles chegam; descer não anima
 * ([DailyGoalRules.countChange]).
 */
object StreakRules {
    /** Congelamentos guardados no máximo (M4). */
    const val MAX_FREEZES = 2

    /** Congelamentos do aluno novo (L17). */
    const val FIRST_FREEZES = 1

    /** Por quantos dias um aviso vale depois da última data dele (R4.2, L19). */
    const val NOTICE_DAYS = 7L

    /** Os 7 dias de "Esta semana", de segunda a domingo. */
    const val WEEK_DAYS = 7

    /** A sequência da resposta do servidor, com o dia de hoje dela ([day]). */
    fun stored(
        streak: StreakDto,
        day: DayProgressDto,
    ): StoredStreak =
        StoredStreak(
            date = day.date,
            current = streak.current.coerceAtLeast(0),
            longest = streak.longest.coerceAtLeast(streak.current).coerceAtLeast(0),
            freezes = streak.streakFreezesAvailable.coerceIn(0, MAX_FREEZES),
            todayMet = day.goalMet,
        )

    /** "Esta semana" da resposta (`streak_week`), com o estado como texto. */
    fun storedWeek(week: List<StreakWeekDayDto>): List<StoredWeekDay> = week.map { StoredWeekDay(it.date, it.state) }

    /**
     * Os avisos pendentes que o app conhece. `type` desconhecido, sem `id` ou sem as datas do tipo ficam
     * de fora: o contrato diz que o app ignora tipos novos.
     */
    fun storedNotices(notices: List<ProgressNoticeDto>): List<StoredNotice> =
        notices.mapNotNull { notice ->
            val id = notice.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            when (notice.type) {
                StoredNotice.TYPE_FREEZE_USED -> {
                    val dates =
                        notice.protectedDates
                            .filter { it.isDate() }
                            .distinct()
                            .sorted()
                    if (dates.isEmpty()) null else StoredNotice(id = id, type = StoredNotice.TYPE_FREEZE_USED, dates = dates)
                }
                StoredNotice.TYPE_RESET -> {
                    val missed = notice.missedDate?.takeIf { it.isDate() } ?: return@mapNotNull null
                    StoredNotice(
                        id = id,
                        type = StoredNotice.TYPE_RESET,
                        dates = listOf(missed),
                        longest = notice.longest?.coerceAtLeast(1),
                    )
                }
                else -> null
            }
        }

    /**
     * A sequência em [today] pelo que o aparelho sabe ([snapshot]): a base do servidor mais os dias
     * fechados depois dela, e o que cada dia fechado deu ([StreakComputation.closedDays]).
     */
    fun compute(
        snapshot: DailyProgressSnapshot,
        today: LocalDate,
    ): StreakComputation {
        val base = snapshot.streak
        val baseDate = base?.date?.toDateOrNull()
        val metOnDevice: (LocalDate) -> Boolean = { DailyGoalRules.dayProgress(snapshot, it).dayMet }
        if (base == null || baseDate == null) return withoutServer(snapshot, today, metOnDevice)

        if (today < baseDate) {
            // Relógio ou fuso para trás: vale o que o servidor disse.
            val summary = StreakSummary(base.current, base.longest, base.freezes, week(snapshot, today, emptyList(), base.todayMet))
            return StreakComputation(summary, emptyList())
        }

        var current = base.current
        var longest = maxOf(base.longest, current)
        var freezes = base.freezes
        val closed = mutableListOf<ClosedDay>()
        var day: LocalDate = baseDate
        while (day < today) {
            val countedByServer = day == baseDate && base.todayMet
            val result =
                when {
                    countedByServer -> DayResult.MET
                    metOnDevice(day) -> {
                        current++
                        DayResult.MET
                    }
                    current == 0 -> DayResult.NONE
                    freezes > 0 -> {
                        freezes--
                        DayResult.PROTECTED
                    }
                    else -> {
                        current = 0
                        DayResult.RESET
                    }
                }
            longest = maxOf(longest, current)
            closed += ClosedDay(day, result, longest)
            day = day.plusDays(1)
            if (day.dayOfWeek == DayOfWeek.MONDAY) freezes = (freezes + 1).coerceAtMost(MAX_FREEZES)
        }
        val todayCountedByServer = today == baseDate && base.todayMet
        val todayMet = todayCountedByServer || metOnDevice(today)
        if (todayMet && !todayCountedByServer) current++
        longest = maxOf(longest, current)
        return StreakComputation(StreakSummary(current, longest, freezes, week(snapshot, today, closed, todayMet)), closed)
    }

    /** Nenhuma resposta do servidor ainda: só os dias seguidos cumpridos no aparelho, até hoje ou ontem. */
    private fun withoutServer(
        snapshot: DailyProgressSnapshot,
        today: LocalDate,
        metOnDevice: (LocalDate) -> Boolean,
    ): StreakComputation {
        val todayMet = metOnDevice(today)
        var current = if (todayMet) 1 else 0
        var day = today.minusDays(1)
        val oldest = today.minusDays(DailyGoalRules.DAYS_KEPT)
        while (day >= oldest && metOnDevice(day)) {
            current++
            day = day.minusDays(1)
        }
        val summary = StreakSummary(current, current, FIRST_FREEZES, week(snapshot, today, emptyList(), todayMet))
        return StreakComputation(summary, emptyList())
    }

    /**
     * "Esta semana" de [today] (L25): o que o servidor mandou, por cima o que o aparelho fechou depois
     * dele ([closed]) e os dias cumpridos no aparelho; hoje pela meta de hoje; os dias depois de hoje, futuros.
     */
    private fun week(
        snapshot: DailyProgressSnapshot,
        today: LocalDate,
        closed: List<ClosedDay>,
        todayMet: Boolean,
    ): List<StreakWeekDay> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val server = snapshot.streakWeek.associateBy { it.date }
        val closedByDate = closed.associateBy { it.date }
        return (0 until WEEK_DAYS).map { offset ->
            val date = monday.plusDays(offset.toLong())
            val state =
                when {
                    date > today -> StreakDayState.FUTURE
                    date == today -> if (todayMet) StreakDayState.MET else StreakDayState.TODAY
                    DailyGoalRules.dayProgress(snapshot, date).dayMet -> StreakDayState.MET
                    else ->
                        closedByDate[date]?.result?.let(::dayStateOf)
                            ?: serverDayState(server[date.toString()]?.state)
                }
            StreakWeekDay(date, state)
        }
    }

    private fun dayStateOf(result: DayResult): StreakDayState =
        when (result) {
            DayResult.MET -> StreakDayState.MET
            DayResult.PROTECTED -> StreakDayState.PROTECTED
            DayResult.RESET, DayResult.NONE -> StreakDayState.NONE
        }

    /** `met`, `protected` e `none` do servidor num dia que já passou; `today` de uma resposta antiga é dia sem meta. */
    private fun serverDayState(state: String?): StreakDayState =
        when (state) {
            StoredWeekDay.STATE_MET -> StreakDayState.MET
            StoredWeekDay.STATE_PROTECTED -> StreakDayState.PROTECTED
            else -> StreakDayState.NONE
        }

    internal fun String.toDateOrNull(): LocalDate? =
        try {
            LocalDate.parse(this)
        } catch (invalid: DateTimeParseException) {
            null
        }

    private fun String.isDate(): Boolean = toDateOrNull() != null
}

/** Como cada dia de "Esta semana" aparece na S-16 (estados.md seção 8), cada um com uma forma própria. */
enum class StreakDayState {
    /** Meta cumprida: círculo cheio com a marca. */
    MET,

    /** Protegido por congelamento: círculo com o floco. */
    PROTECTED,

    /** Hoje, meta ainda não cumprida: anel, com o rótulo em negrito. */
    TODAY,

    /** Dia que passou sem meta e sem proteção: só o rótulo, nunca um "X" nem cor de erro. */
    NONE,

    /** Dia depois de hoje: só o rótulo. */
    FUTURE,
}

data class StreakWeekDay(
    val date: LocalDate,
    val state: StreakDayState,
)

/**
 * A sequência como as telas mostram: [current] dias (a de ontem, enquanto a meta de hoje não foi
 * cumprida), a maior ([longest]), os congelamentos guardados ([freezes], 0 a 2) e "Esta semana" ([week]).
 */
data class StreakSummary(
    val current: Int,
    val longest: Int,
    val freezes: Int,
    val week: List<StreakWeekDay> = emptyList(),
) {
    companion object {
        /** Aluno novo: sequência 0 e 1 congelamento (L17). */
        val NEW_LEARNER = StreakSummary(current = 0, longest = 0, freezes = StreakRules.FIRST_FREEZES)
    }
}

/** O que deu um dia fechado no aparelho. */
enum class DayResult {
    MET,
    PROTECTED,
    RESET,
    NONE,
}

/** Um dia fechado no aparelho depois da última resposta do servidor, com a maior sequência até ele. */
data class ClosedDay(
    val date: LocalDate,
    val result: DayResult,
    val longest: Int,
)

data class StreakComputation(
    val summary: StreakSummary,
    val closedDays: List<ClosedDay>,
)

/**
 * A última sequência do servidor ([StreakDto]) e o dia a que ela se refere ([date], o `today` da mesma
 * resposta), com [todayMet] (a sequência já conta esse dia).
 */
@Serializable
data class StoredStreak(
    val date: String,
    val current: Int,
    val longest: Int,
    val freezes: Int,
    val todayMet: Boolean,
)

/** Um dia de `streak_week` como veio do servidor. */
@Serializable
data class StoredWeekDay(
    val date: String,
    val state: String,
) {
    companion object {
        const val STATE_MET = "met"
        const val STATE_PROTECTED = "protected"
    }
}

/**
 * Um aviso pendente, do servidor (`ProgressNotice`, com o `id` dele) ou calculado no aparelho sem rede
 * (id começando por [LOCAL_PREFIX]). [dates] são os dias protegidos (congelamento) ou o dia que recomeçou
 * a sequência, em ordem; [longest] é a maior sequência do aviso de recomeço.
 */
@Serializable
data class StoredNotice(
    val id: String,
    val type: String,
    val dates: List<String>,
    val longest: Int? = null,
) {
    val lastDate: String get() = dates.max()

    companion object {
        const val TYPE_FREEZE_USED = "streak_freeze_used"
        const val TYPE_RESET = "streak_reset"
        const val LOCAL_PREFIX = "local:"
    }
}
