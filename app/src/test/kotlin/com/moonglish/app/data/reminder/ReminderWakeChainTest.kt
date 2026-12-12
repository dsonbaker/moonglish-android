package com.moonglish.app.data.reminder

import com.moonglish.app.data.reminder.ReminderRules.FINAL_LEAD_MILLIS
import com.moonglish.app.data.reminder.ReminderRules.MAX_CHAIN_LINKS
import com.moonglish.app.data.reminder.ReminderRules.nextWake
import com.moonglish.app.data.reminder.ReminderRules.systemWindowMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Ticket 04 do Progresso diário, subtarefa e, critério C1: a regra da cadeia de alarmes do lembrete, pura e
 * com o relógio explícito. A janela do sistema segue o que o QA mediu no Galaxy (75% da antecedência, teto
 * de 1 h) e o AOSP (nenhuma abaixo de 10 s). Com 20 min ou menos até o horário, o próximo alarme é o da
 * notificação, no horário; com mais, é intermediário e dispara até 20 min antes do horário mesmo no fim da
 * janela; a cadeia de 24 h tem no máximo 10 alarmes no pior caso e no melhor.
 */
class ReminderWakeChainTest {
    private val target: Instant = Instant.parse("2026-12-11T23:00:00Z")

    private fun before(duration: Duration): Instant = target.minus(duration)

    private fun minutes(value: Long): Duration = Duration.ofMinutes(value)

    /** Quando o elo dispara: no começo da janela (melhor caso) ou no fim (pior caso). */
    private fun firesAt(
        wake: ReminderWake,
        from: Instant,
        worst: Boolean,
    ): Instant {
        val lead = wake.at.toEpochMilli() - from.toEpochMilli()
        return wake.at.plusMillis(if (worst) systemWindowMillis(lead) else 0L)
    }

    /** A cadeia inteira a partir de [start], cada elo disparando no começo ou no fim da janela. */
    private fun chain(
        start: Instant,
        worst: Boolean,
    ): List<Pair<Instant, ReminderWake>> {
        val links = mutableListOf<Pair<Instant, ReminderWake>>()
        var now = start
        while (true) {
            val wake = nextWake(now, target)
            links += now to wake
            if (wake.final) return links
            now = firesAt(wake, now, worst)
            check(links.size <= 50) { "a cadeia não termina" }
        }
    }

    @Test
    fun theSystemWindowModelIs75PercentWithA1HourCapAndNoneBelow10Seconds() {
        assertEquals(minutes(7).plusSeconds(30).toMillis(), systemWindowMillis(minutes(10).toMillis()))
        assertEquals(minutes(15).toMillis(), systemWindowMillis(minutes(20).toMillis()))
        assertEquals(minutes(60).toMillis(), systemWindowMillis(minutes(80).toMillis()))
        assertEquals(minutes(60).toMillis(), systemWindowMillis(Duration.ofHours(24).toMillis()))
        assertEquals(0L, systemWindowMillis(9_999L))
        assertEquals(7_500L, systemWindowMillis(10_000L))
    }

    @Test
    fun withUpTo20MinutesTheNextAlarmIsTheNotificationAtTheTime() {
        listOf(minutes(20), minutes(19), minutes(5), Duration.ofSeconds(1), Duration.ZERO).forEach { left ->
            val wake = nextWake(before(left), target)
            assertTrue("$left: é o da notificação", wake.final)
            assertEquals(target, wake.at)
            assertEquals(target, wake.target)
            // Marcado com até 20 min, a janela do sistema fica em até 15 min (a promessa da S-20).
            assertTrue(systemWindowMillis(left.toMillis()) <= minutes(15).toMillis())
        }
    }

    @Test
    fun withMoreThan20MinutesTheIntermediateFiresAtLeast20MinutesBeforeEvenAtTheEndOfTheWindow() {
        val lefts =
            listOf(
                minutes(20).plusMillis(1),
                minutes(20).plusSeconds(5),
                minutes(20).plusMillis(9_999),
                minutes(20).plusSeconds(10),
                minutes(20).plusSeconds(17),
                minutes(21),
                minutes(45),
                minutes(90),
                minutes(159),
                minutes(160),
                minutes(161),
                Duration.ofHours(6),
                Duration.ofHours(24),
                Duration.ofHours(25),
            )
        lefts.forEach { left ->
            val now = before(left)
            val wake = nextWake(now, target)
            assertFalse("$left: é intermediário", wake.final)
            assertEquals(target, wake.target)
            assertTrue("$left: depois de agora", wake.at.isAfter(now))
            val latest = firesAt(wake, now, worst = true)
            assertTrue("$left: dispara até 20 min antes ($latest)", !latest.isAfter(target.minusMillis(FINAL_LEAD_MILLIS)))
        }
    }

    @Test
    fun theIntermediateIsAsLateAsTheWindowAllows() {
        // 90 min antes: parte livre de 70 min, espera de 70 / 1,75 = 40 min, janela de 30 min.
        assertEquals(before(minutes(50)), nextWake(before(minutes(90)), target).at)
        // 24 h antes: a janela bate no teto de 1 h; o intermediário fica 1h20 antes do horário.
        assertEquals(before(minutes(80)), nextWake(before(Duration.ofHours(24)), target).at)
        // A poucos segundos dos 20 min, sem janela: o intermediário fica nos 20 min antes.
        assertEquals(before(minutes(20)), nextWake(before(minutes(20).plusSeconds(5)), target).at)
    }

    @Test
    fun theChainFrom24HoursHasAtMost10AlarmsInTheWorstAndBestCase() {
        val start = before(Duration.ofHours(24))
        val worst = chain(start, worst = true)
        val best = chain(start, worst = false)

        // Pior caso (cada elo no fim da janela): 1 intermediário e o da notificação.
        assertEquals(2, worst.size)
        // Melhor caso (cada elo no começo da janela): o teto exato de 10.
        assertEquals(MAX_CHAIN_LINKS, best.size)
        listOf(worst, best).forEach { links ->
            assertTrue(links.size <= MAX_CHAIN_LINKS)
            val (lastFrom, last) = links.last()
            assertTrue(last.final)
            assertEquals(target, last.at)
            // O último é marcado com até 20 min de antecedência: janela de até 15 min.
            assertTrue(Duration.between(lastFrom, target) <= minutes(20))
            assertTrue(links.dropLast(1).none { it.second.final })
        }
    }

    @Test
    fun noStartingPointUpTo25HoursNeedsMoreThan10Alarms() {
        var left = Duration.ZERO
        while (left <= Duration.ofHours(25)) {
            val start = before(left)
            listOf(true, false).forEach { worst ->
                val links = chain(start, worst)
                assertTrue("$left (pior: $worst): ${links.size} alarmes", links.size <= MAX_CHAIN_LINKS)
                // Todos os elos levam o mesmo horário e só o último mostra a notificação.
                assertTrue(links.all { it.second.target == target })
                assertTrue(links.last().second.final)
                // Nenhum elo é marcado antes do anterior (a cadeia só anda para a frente).
                links.zipWithNext().forEach { (a, b) -> assertTrue(!b.second.at.isBefore(a.second.at)) }
            }
            left = left.plusSeconds(37)
        }
    }

    @Test
    fun theRuleOnlyLooksAtNowAndTheTarget() {
        // Recalcular de qualquer ponto (reabrir, reiniciar, mudar hora ou fuso) dá o mesmo próximo elo.
        val now = before(Duration.ofHours(3))
        assertEquals(nextWake(now, target), nextWake(now, target))
        // Depois do horário (alarme atrasado), o próximo é o da notificação, já devido.
        val late = nextWake(target.plusSeconds(30), target)
        assertTrue(late.final)
        assertEquals(target, late.at)
    }
}
