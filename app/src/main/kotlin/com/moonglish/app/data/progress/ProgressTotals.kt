package com.moonglish.app.data.progress

import com.moonglish.app.data.network.ProgressDto
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters

/**
 * Os totais da S-07 da última resposta do servidor (`xp`, `lessons_completed`, `reductions_understood`),
 * guardados no aparelho para a aba mostrar os números da última vez com erro, sem internet ou enquanto
 * busca. [weekStart] é a segunda-feira da semana de [xpWeek] (`xp.week_start`), em ISO 8601.
 */
@Serializable
data class StoredTotals(
    val xpWeek: Int,
    val weekStart: String,
    val xpTotal: Int,
    val lessonsCompleted: Int,
    val reductionsUnderstood: Int,
)

/** Os totais como a S-07 mostra (spec do Progresso diário, H7). */
data class ProgressTotals(
    /** XP de segunda a domingo da semana de hoje, no fuso do celular. */
    val xpWeek: Int,
    val xpTotal: Int,
    val lessonsCompleted: Int,
    val reductionsUnderstood: Int,
) {
    /** Primeira sessão (estados.md seção 9): a primeira lição feita, ou nenhuma. */
    val firstSession: Boolean get() = lessonsCompleted <= 1

    /** Nenhuma lição concluída: o vazio também leva a Hoje ("Ver lições de hoje"). */
    val noLessons: Boolean get() = lessonsCompleted == 0
}

/** Regras dos totais da S-07, sem rede: o servidor é a fonte, o aparelho só guarda a última resposta. */
object ProgressTotalsRules {
    /**
     * Os totais da resposta, ou `null` quando ela não traz todos (servidor antigo): sem os números, a aba
     * fica com os guardados. Números negativos viram 0 e as reduções nunca passam das lições (contrato).
     */
    fun stored(progress: ProgressDto): StoredTotals? {
        val xp = progress.xp ?: return null
        val lessons = progress.lessonsCompleted ?: return null
        val reductions = progress.reductionsUnderstood ?: return null
        val shownLessons = lessons.coerceAtLeast(0)
        return StoredTotals(
            xpWeek = xp.week.coerceAtLeast(0),
            weekStart = xp.weekStart,
            xpTotal = xp.total.coerceAtLeast(0),
            lessonsCompleted = shownLessons,
            reductionsUnderstood = reductions.coerceIn(0, shownLessons),
        )
    }

    /**
     * O que a S-07 mostra hoje ([today], no fuso do celular): o XP guardado é de outra semana quando a
     * segunda-feira dele não é a desta semana, e aí a semana mostra 0 até o servidor responder (o total não
     * muda).
     */
    fun shown(
        stored: StoredTotals,
        today: LocalDate,
    ): ProgressTotals {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val sameWeek = parseDate(stored.weekStart) == monday
        return ProgressTotals(
            xpWeek = if (sameWeek) stored.xpWeek else 0,
            xpTotal = stored.xpTotal,
            lessonsCompleted = stored.lessonsCompleted,
            reductionsUnderstood = stored.reductionsUnderstood,
        )
    }

    private fun parseDate(text: String): LocalDate? =
        try {
            LocalDate.parse(text)
        } catch (invalid: DateTimeParseException) {
            null
        }
}
