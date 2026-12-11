package com.moonglish.app.data.progress

import com.moonglish.app.analytics.ProgressEvents
import java.time.LocalDate

/**
 * O aviso da abertura seguinte (estados.md do Progresso diário, seção 6; spec H4, R4.2, L1, L6, L18 e L23):
 * congelamento usado (Lumi dormindo) ou sequência recomeçada (Lumi encorajando).
 *
 * - Cada aviso aparece uma vez: o `id` e os dias dele ficam guardados no aparelho quando ele aparece, e
 *   não voltam, fechado ou não.
 * - Um aviso vale por [StreakRules.NOTICE_DAYS] dias depois da última data dele.
 * - Vários ao mesmo tempo: vale o mais recente. Se a sequência recomeçou por último, só o aviso de
 *   recomeço aparece, mesmo com congelamentos usados antes dele; se o mais recente é de congelamento,
 *   os congelamentos depois do último recomeço viram um aviso só, no plural. Os outros saem junto com
 *   o que aparece e não voltam.
 * - Sem resposta do servidor, os dias que o aparelho fechou viram avisos com id local; quando o servidor
 *   depois manda o aviso dos mesmos dias, ele não aparece de novo, mesmo que diga outra coisa.
 */
object StreakNotices {
    /**
     * Os avisos dos dias que o aparelho fechou sem rede ([closed]), um por dia protegido e um por dia que
     * recomeçou a sequência, com id local.
     */
    fun localCandidates(closed: List<ClosedDay>): List<StoredNotice> =
        closed.mapNotNull { day ->
            val date = day.date.toString()
            when (day.result) {
                DayResult.PROTECTED ->
                    StoredNotice(
                        id = "${StoredNotice.LOCAL_PREFIX}freeze:$date",
                        type = StoredNotice.TYPE_FREEZE_USED,
                        dates = listOf(date),
                    )
                DayResult.RESET ->
                    StoredNotice(
                        id = "${StoredNotice.LOCAL_PREFIX}reset:$date",
                        type = StoredNotice.TYPE_RESET,
                        dates = listOf(date),
                        longest = day.longest.coerceAtLeast(1),
                    )
                DayResult.MET, DayResult.NONE -> null
            }
        }

    /**
     * Os avisos que podem aparecer: os do servidor e, sem resposta dele nesta abertura ([withLocal]), os do
     * aparelho que não falam de um dia que algum do servidor já cobre.
     */
    fun candidates(
        server: List<StoredNotice>,
        local: List<StoredNotice>,
        withLocal: Boolean,
    ): List<StoredNotice> {
        if (!withLocal) return server
        val serverDates = server.flatMap { it.dates }.toSet()
        return server + local.filter { notice -> notice.dates.none { it in serverDates } }
    }

    /**
     * O aviso desta abertura entre [candidates], ou `null`: sem os já mostrados ([shownIds], [shownDates]),
     * sem os vencidos e com a regra de vários avisos. [summary] traz a sequência e os congelamentos de agora,
     * que entram no texto do congelamento.
     */
    fun choose(
        candidates: List<StoredNotice>,
        shownIds: Set<String>,
        shownDates: Set<String>,
        today: LocalDate,
        summary: StreakSummary,
    ): NoticeChoice? {
        val oldest = today.minusDays(StreakRules.NOTICE_DAYS).toString()
        val fresh =
            candidates
                .asSequence()
                .filter { it.type == StoredNotice.TYPE_FREEZE_USED || it.type == StoredNotice.TYPE_RESET }
                .filter { it.dates.isNotEmpty() && it.lastDate >= oldest }
                .filter { it.id !in shownIds && !shownDates.containsAll(it.dates) }
                .distinctBy { it.id }
                .sortedBy { it.lastDate }
                .toList()
        val newest = fresh.lastOrNull() ?: return null
        val lastReset = fresh.lastOrNull { it.type == StoredNotice.TYPE_RESET }
        val notice =
            if (newest.type == StoredNotice.TYPE_RESET) {
                StreakNotice.Reset(key = newest.id, longest = newest.longest ?: summary.longest.coerceAtLeast(1))
            } else {
                val freezes =
                    fresh.filter {
                        it.type == StoredNotice.TYPE_FREEZE_USED &&
                            (lastReset == null || it.lastDate > lastReset.lastDate)
                    }
                val dates = freezes.flatMap { it.dates }.toSet()
                StreakNotice.FreezeUsed(
                    key = freezes.joinToString(separator = "+") { it.id },
                    protectedDays = dates.size,
                    streak = summary.current,
                    freezesLeft = summary.freezes,
                )
            }
        return NoticeChoice(
            notice = notice,
            ids = fresh.associate { it.id to it.lastDate },
            dates = fresh.flatMap { it.dates }.toSet(),
        )
    }

    /**
     * O evento do aviso, enviado quando ele aparece (L6), só com números: quantos congelamentos foram usados
     * e quantos sobraram, ou a maior sequência guardada. Nada de data, fuso ou identificador.
     */
    fun event(notice: StreakNotice): Pair<String, Map<String, Any>> =
        when (notice) {
            is StreakNotice.FreezeUsed ->
                ProgressEvents.STREAK_FREEZE_USED to
                    mapOf(
                        ProgressEvents.PROP_FREEZES_USED to notice.protectedDays,
                        ProgressEvents.PROP_FREEZES_LEFT to notice.freezesLeft,
                    )
            is StreakNotice.Reset -> ProgressEvents.STREAK_RESET to mapOf(ProgressEvents.PROP_LONGEST_STREAK to notice.longest)
        }
}

/** O aviso que a abertura mostra, com o que ele leva junto: os ids e os dias que ficam como mostrados. */
data class NoticeChoice(
    val notice: StreakNotice,
    /** Id de cada aviso que sai com este, com a última data dele (para esquecer o id depois de vencido). */
    val ids: Map<String, String>,
    val dates: Set<String>,
)

/** O aviso na tela, com os números do texto. */
sealed interface StreakNotice {
    /** Estável enquanto o aviso é o mesmo. */
    val key: String

    /**
     * Congelamento usado: [protectedDays] dias sem meta protegidos, a sequência de agora ([streak]) e os
     * congelamentos que restam agora ([freezesLeft], o `streak_freezes_available` da resposta).
     */
    data class FreezeUsed(
        override val key: String,
        val protectedDays: Int,
        val streak: Int,
        val freezesLeft: Int,
    ) : StreakNotice

    /** Sequência recomeçada, com a maior sequência guardada ([longest]). */
    data class Reset(
        override val key: String,
        val longest: Int,
    ) : StreakNotice
}
