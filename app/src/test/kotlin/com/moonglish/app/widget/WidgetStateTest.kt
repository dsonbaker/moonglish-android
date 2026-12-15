package com.moonglish.app.widget

import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DeviceCompletion
import com.moonglish.app.data.progress.ServerDay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 02 do widget, critério C1 (plano de teste qa/plans/widget.md, `WidgetStateTest`): o estado do widget
 * pequeno a partir dos dados do aparelho, com relógio falso (instantes fixos, sem tempo real).
 * - sem o teste de nível e com dado ilegível: o estado inicial, "Abra o Moonglish para começar";
 * - meta aberta: Lumi neutro; meta cumprida: Lumi feliz; não existe Lumi triste;
 * - na meia-noite do fuso do aluno a meta volta a 0 (São Paulo, fuso de meia hora e dia de horário de verão).
 */
class WidgetStateTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.parse("2026-12-10")

    private fun at(
        date: LocalDate,
        time: String,
        zone: ZoneId = saoPaulo,
    ): Instant = LocalDateTime.of(date, LocalTime.parse(time)).atZone(zone).toInstant()

    private fun done(
        vararg lessons: String,
        date: LocalDate = today,
    ): List<DeviceCompletion> = lessons.map { DeviceCompletion(idempotencyKey = "k-$it-$date", lessonId = it, date = date.toString()) }

    private fun goalOf(
        snapshot: DailyProgressSnapshot,
        now: Instant = at(today, "12:00"),
        zone: ZoneId = saoPaulo,
    ): WidgetState = WidgetStateRules.stateOf(WidgetInputs(placementDone = true, progress = snapshot), now, zone)

    @Test
    fun beforeThePlacementTestTheWidgetShowsTheStartState() {
        val snapshot = DailyProgressSnapshot(completions = done("l1"))
        val state = WidgetStateRules.stateOf(WidgetInputs(placementDone = false, progress = snapshot), at(today, "12:00"), saoPaulo)

        assertEquals(WidgetState.Start, state)
        assertEquals(WidgetLumi.NEUTRAL, state.lumi)
    }

    @Test
    fun unreadableDataShowsTheStartState() {
        assertEquals(WidgetState.Start, WidgetStateRules.stateOf(WidgetInputs.UNREADABLE, at(today, "12:00"), saoPaulo))
        assertEquals(
            WidgetState.Start,
            WidgetStateRules.stateOf(WidgetInputs(placementDone = true, progress = null), at(today, "12:00"), saoPaulo),
        )
    }

    @Test
    fun theDeviceSourceTurnsTheStoredFilesIntoTheInputs() =
        runBlocking {
            val stored = DailyProgressSnapshot(dailyGoal = 2, completions = done("l1"))
            // Sem o teste de nível, a meta nem é lida.
            var progressReads = 0
            val countRead: () -> DailyProgressSnapshot = {
                progressReads++
                stored
            }
            val notPlaced = DeviceWidgetInputs({ false }, countRead, { countRead() })
            assertEquals(WidgetInputs(placementDone = false, progress = null), notPlaced.read())
            assertEquals(0, progressReads)
            // A memória, quando o app já leu o arquivo, vale por cima do arquivo (gravado depois).
            val inMemory = stored.copy(completions = done("l1", "l2"))
            assertEquals(inMemory, DeviceWidgetInputs({ true }, { inMemory }, { stored }).read().progress)
            // Sem a memória, o arquivo; arquivo ilegível (nulo) vira o estado inicial.
            assertEquals(stored, DeviceWidgetInputs({ true }, { null }, { stored }).read().progress)
            val unreadable = DeviceWidgetInputs({ true }, { null }, { null }).read()
            assertEquals(WidgetState.Start, WidgetStateRules.stateOf(unreadable, at(today, "12:00"), saoPaulo))
        }

    @Test
    fun anOpenGoalShowsTheNumbersAndTheNeutralLumi() {
        val state = goalOf(DailyProgressSnapshot(dailyGoal = 3, completions = done("l1")))

        assertEquals(WidgetState.Goal(done = 1, goal = 3, met = false), state)
        assertEquals(WidgetLumi.NEUTRAL, state.lumi)
        // Aluno sem nenhuma lição hoje: "0 de 3", ainda neutro.
        assertEquals(WidgetState.Goal(done = 0, goal = 3, met = false), goalOf(DailyProgressSnapshot()))
    }

    @Test
    fun aMetGoalShowsTheHappyLumi() {
        val state = goalOf(DailyProgressSnapshot(dailyGoal = 2, completions = done("l1", "l2")))

        // A meta cumprida hoje já conta na sequência (só o médio a mostra).
        assertEquals(WidgetState.Goal(done = 2, goal = 2, met = true, streak = 1), state)
        assertEquals(WidgetLumi.HAPPY, state.lumi)
    }

    @Test
    fun theNumbersFollowTheGoalRulesOfToday() {
        // A mesma lição duas vezes conta uma (R3.2); o confirmado pelo servidor soma com o que está na fila.
        val repeated = DailyProgressSnapshot(dailyGoal = 3, completions = done("l1") + done("l1").map { it.copy(idempotencyKey = "outra") })
        assertEquals(WidgetState.Goal(done = 1, goal = 3, met = false), goalOf(repeated))
        val withServer =
            DailyProgressSnapshot(
                dailyGoal = 3,
                serverDays = listOf(ServerDay(today.toString(), lessonsCompleted = 2, goalMet = false)),
                completions = done("l9"),
            )
        assertEquals(WidgetState.Goal(done = 3, goal = 3, met = true, streak = 1), goalOf(withServer))
        // Mais lições que a meta: o número para na meta ("3 de 3").
        val beyond = DailyProgressSnapshot(dailyGoal = 3, completions = done("l1", "l2", "l3", "l4"))
        assertEquals(WidgetState.Goal(done = 3, goal = 3, met = true, streak = 1), goalOf(beyond))
        // Meta aumentada depois de cumprida: o dia continua cumprido (R1.4), o número é o de verdade.
        val raised = DailyProgressSnapshot(dailyGoal = 3, completions = done("l1", "l2"), metDates = setOf(today.toString()))
        assertEquals(WidgetState.Goal(done = 2, goal = 3, met = true, streak = 1), goalOf(raised))
    }

    @Test
    fun thereIsNoSadLumi() {
        assertEquals(listOf(WidgetLumi.NEUTRAL, WidgetLumi.HAPPY), WidgetLumi.entries.toList())
        // Nenhum estado, nem o dia sem lição nem o fim do dia com a meta aberta, muda o Lumi para outro.
        val lateNoLesson = goalOf(DailyProgressSnapshot(), now = at(today, "23:59"))
        assertEquals(WidgetLumi.NEUTRAL, lateNoLesson.lumi)
        val yesterdayMissed = DailyProgressSnapshot(completions = done("l1", date = today.minusDays(1)))
        assertEquals(WidgetLumi.NEUTRAL, goalOf(yesterdayMissed).lumi)
    }

    @Test
    fun atMidnightInTheLearnersZoneTheGoalGoesBackToZero() {
        val snapshot = DailyProgressSnapshot(dailyGoal = 1, completions = done("l1"), metDates = setOf(today.toString()))
        val clock = MovableClock(at(today, "23:59:59"))

        assertEquals(WidgetState.Goal(done = 1, goal = 1, met = true, streak = 1), goalOf(snapshot, now = clock.instant()))
        clock.instant = WidgetStateRules.nextMidnight(clock.instant(), saoPaulo)
        assertEquals(at(today.plusDays(1), "00:00"), clock.instant())

        val after = goalOf(snapshot, now = clock.instant())
        // A sequência segue a de ontem enquanto a meta do dia novo não é cumprida.
        assertEquals(WidgetState.Goal(done = 0, goal = 1, met = false, streak = 1), after)
        assertEquals(WidgetLumi.NEUTRAL, after.lumi)
    }

    @Test
    fun midnightIsTheLearnersOwnEvenInAHalfHourZone() {
        val kolkata = ZoneId.of("Asia/Kolkata")
        // 23:30 em Kolkata é 18:00 UTC; a meia-noite de lá é 18:30 UTC, não a de São Paulo nem a de UTC.
        val now = at(today, "23:30", kolkata)
        assertEquals(Instant.parse("2026-12-10T18:30:00Z"), WidgetStateRules.nextMidnight(now, kolkata))

        val snapshot = DailyProgressSnapshot(completions = done("l1"))
        assertEquals(1, (goalOf(snapshot, now = now, zone = kolkata) as WidgetState.Goal).done)
        assertEquals(0, (goalOf(snapshot, now = Instant.parse("2026-12-10T18:30:00Z"), zone = kolkata) as WidgetState.Goal).done)
    }

    @Test
    fun midnightOnADaylightSavingDayIsTheFirstInstantOfTheNewDay() {
        // Chile: o horário de verão de 2026 começa em 6/9 às 0h, que pula para 1h. Não existe meia-noite nesse dia.
        val santiago = ZoneId.of("America/Santiago")
        val saturday = LocalDate.parse("2026-09-05")
        val midnight = WidgetStateRules.nextMidnight(at(saturday, "22:00", santiago), santiago)

        assertEquals(LocalDateTime.parse("2026-09-06T01:00"), LocalDateTime.ofInstant(midnight, santiago))
        // Um instante antes, ainda é sábado; no instante do alarme, já é domingo e a meta volta a 0.
        val snapshot = DailyProgressSnapshot(completions = done("l1", date = saturday))
        assertEquals(1, (goalOf(snapshot, now = midnight.minusMillis(1), zone = santiago) as WidgetState.Goal).done)
        assertEquals(0, (goalOf(snapshot, now = midnight, zone = santiago) as WidgetState.Goal).done)

        // Nova York: o dia da mudança tem 23 h; a meia-noite seguinte continua sendo a 0h de lá.
        val newYork = ZoneId.of("America/New_York")
        val springForward = LocalDate.parse("2026-03-08")
        val next = WidgetStateRules.nextMidnight(at(springForward, "01:00", newYork), newYork)
        assertEquals(LocalDateTime.parse("2026-03-09T00:00"), LocalDateTime.ofInstant(next, newYork))
        assertTrue(next.isAfter(at(springForward, "23:59", newYork)))
        assertFalse(next.isAfter(at(springForward.plusDays(1), "00:00", newYork)))
    }
}
