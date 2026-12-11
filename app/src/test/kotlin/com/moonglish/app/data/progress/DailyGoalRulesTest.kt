package com.moonglish.app.data.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Ticket 02 do Progresso diário: as regras que o app calcula sozinho, sem rede (spec H1 a H3, R1.2 a
 * R1.4, R3.2, Q3). Funções puras, sem relógio nem fuso do sistema: as datas e os fusos vêm do teste.
 */
class DailyGoalRulesTest {
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")
    private val today = LocalDate.parse("2026-12-10")

    private fun completion(
        lessonId: String,
        key: String = "chave-$lessonId",
        date: LocalDate = today,
    ) = DayCompletion(idempotencyKey = key, lessonId = lessonId, localDate = date)

    private fun DailyProgressSnapshot.record(vararg lessonIds: String): Pair<DailyProgressSnapshot, List<DailyGoalOutcome>> {
        var snapshot = this
        val outcomes =
            lessonIds.mapIndexed { index, id ->
                val (next, outcome) = DailyGoalRules.recordCompletion(snapshot, completion(id, key = "chave-$index"))
                snapshot = next
                outcome
            }
        return snapshot to outcomes
    }

    @Test
    fun xpIsTenOnTheFirstTryFiveOnTheRetryAndZeroWhenWrong() {
        assertEquals(10, DailyGoalRules.xpFor(attemptNumber = 1, correct = true))
        assertEquals(5, DailyGoalRules.xpFor(attemptNumber = 2, correct = true))
        assertEquals(0, DailyGoalRules.xpFor(attemptNumber = 1, correct = false))
        assertEquals(0, DailyGoalRules.xpFor(attemptNumber = 2, correct = false))
    }

    @Test
    fun theDayIsTheDateInThePhonesTimeZone() {
        // 23:58 de 9/12 em São Paulo é 02:58 de 10/12 em UTC (exemplo `sem-rede-dia-anterior` do contrato).
        val instant = Instant.parse("2026-12-10T02:58:00Z")
        assertEquals(LocalDate.parse("2026-12-09"), DailyGoalRules.localDate(instant, saoPaulo))
        assertEquals(LocalDate.parse("2026-12-10"), DailyGoalRules.localDate(instant, ZoneOffset.UTC))
    }

    @Test
    fun aNewLearnerStartsAtZeroOfThree() {
        val progress = DailyGoalRules.dayProgress(DailyProgressSnapshot(), today)
        assertEquals(DailyGoalProgress(completed = 0, goal = 3, dayMet = false), progress)
        assertEquals(DailyGoalProgress.NEW_LEARNER, progress)
    }

    @Test
    fun eachLessonCountsOncePerDay() {
        val (snapshot, outcomes) = DailyProgressSnapshot().record("a", "a", "b")
        assertEquals(listOf(1, 1, 2), outcomes.map { it.completedToday })
        assertEquals(2, DailyGoalRules.dayProgress(snapshot, today).completed)
    }

    @Test
    fun theLessonThatReachesTheGoalMeetsItOnceAndTheTopNeverPassesTheGoal() {
        val (snapshot, outcomes) = DailyProgressSnapshot(dailyGoal = 2).record("a", "b", "c")
        assertEquals(listOf(false, true, false), outcomes.map { it.metNow })
        val progress = DailyGoalRules.dayProgress(snapshot, today)
        assertEquals(3, progress.completed)
        assertEquals("o topo mostra 2 de 2, nunca 3 de 2", 2, progress.shownCompleted)
        assertTrue(progress.goalReached)
        assertTrue(today.toString() in snapshot.metDates)
    }

    @Test
    fun aCompletionMadeOfflineCountsOnTheDayItWasMade() {
        val yesterday = today.minusDays(1)
        val (snapshot, _) = DailyGoalRules.recordCompletion(DailyProgressSnapshot(), completion("a", date = yesterday))
        assertEquals(1, DailyGoalRules.dayProgress(snapshot, yesterday).completed)
        assertEquals(0, DailyGoalRules.dayProgress(snapshot, today).completed)
    }

    @Test
    fun loweringTheGoalToAReachedValueMeetsTheDayAtOnce() {
        val (twoOfThree, _) = DailyProgressSnapshot().record("a", "b")
        val (changed, metNow) = DailyGoalRules.changeGoal(twoOfThree, goal = 2, date = today)
        assertTrue(metNow)
        assertEquals(DailyGoalProgress(completed = 2, goal = 2, dayMet = true), DailyGoalRules.dayProgress(changed, today))
    }

    @Test
    fun raisingTheGoalAfterMeetingItNeverRemovesTheDay() {
        // Q3: meta 1 cumprida, depois 3: o topo mostra o número real ("1 de 3", sem a marca) e o dia fica cumprido.
        val (met, outcomes) = DailyProgressSnapshot(dailyGoal = 1).record("a")
        assertTrue(outcomes.single().metNow)
        val (raised, metNow) = DailyGoalRules.changeGoal(met, goal = 3, date = today)
        assertFalse(metNow)
        val progress = DailyGoalRules.dayProgress(raised, today)
        assertEquals(DailyGoalProgress(completed = 1, goal = 3, dayMet = true), progress)
        assertFalse("sem a marca de concluído com 1 de 3", progress.goalReached)
        // A lição seguinte com a meta maior não cumpre o dia "de novo".
        val (_, next) = DailyGoalRules.recordCompletion(raised, completion("b", key = "outra"))
        assertFalse(next.metNow)
    }

    @Test
    fun theServerNumbersWinWhenNothingIsWaiting() {
        val (local, _) = DailyProgressSnapshot().record("a", "b")
        val confirmed = local.copy(completions = local.completions.map { it.copy(confirmed = true) })
        // O servidor contou 1 (a outra lição já tinha contado hoje noutro aparelho, por exemplo): vale o dele.
        val fromServer = DailyGoalRules.applyServerDay(confirmed, ServerDay(today.toString(), lessonsCompleted = 1, goalMet = false))
        assertEquals(DailyGoalProgress(completed = 1, goal = 3, dayMet = false), DailyGoalRules.dayProgress(fromServer, today))
        assertEquals(CountChange.DOWN, DailyGoalRules.countChange(2, 1))
    }

    @Test
    fun aCompletionStillQueuedAddsToTheServerCountAndKeepsTheDayMet() {
        val (met, _) = DailyProgressSnapshot(dailyGoal = 1).record("a")
        // O servidor ainda não recebeu a conclusão: 0 e não cumprido. O aparelho segue com 1 de 1, cumprido.
        val fromServer = DailyGoalRules.applyServerDay(met, ServerDay(today.toString(), lessonsCompleted = 0, goalMet = false))
        assertEquals(DailyGoalProgress(completed = 1, goal = 1, dayMet = true), DailyGoalRules.dayProgress(fromServer, today))
    }

    @Test
    fun aConfirmedLessonDoneAgainDoesNotCountTwice() {
        val (local, _) = DailyProgressSnapshot().record("a")
        val confirmed = local.copy(completions = local.completions.map { it.copy(confirmed = true) })
        val withServer = DailyGoalRules.applyServerDay(confirmed, ServerDay(today.toString(), lessonsCompleted = 1, goalMet = false))
        val (again, outcome) = DailyGoalRules.recordCompletion(withServer, completion("a", key = "de-novo"))
        assertEquals(1, outcome.completedToday)
        assertEquals(1, DailyGoalRules.dayProgress(again, today).completed)
    }

    @Test
    fun theCountAnimatesOnlyWhenItGoesUp() {
        assertEquals(CountChange.UP, DailyGoalRules.countChange(1, 2))
        assertEquals(CountChange.DOWN, DailyGoalRules.countChange(2, 1))
        assertEquals(CountChange.SAME, DailyGoalRules.countChange(2, 2))
    }

    @Test
    fun onlyNamedIanaZonesAreSentToTheServer() {
        assertEquals("America/Sao_Paulo", DailyGoalRules.ianaZoneOrNull(saoPaulo))
        assertEquals("America/Argentina/Buenos_Aires", DailyGoalRules.ianaZoneOrNull(ZoneId.of("America/Argentina/Buenos_Aires")))
        assertNull(DailyGoalRules.ianaZoneOrNull(ZoneOffset.ofHours(-3)))
        assertNull(DailyGoalRules.ianaZoneOrNull(ZoneId.of("GMT-03:00")))
    }

    @Test
    fun oldDaysAreForgottenButQueuedCompletionsStay() {
        val old = today.minusDays(DailyGoalRules.DAYS_KEPT + 1).toString()
        val snapshot =
            DailyProgressSnapshot(
                serverDays = listOf(ServerDay(old, 1, true), ServerDay(today.toString(), 1, false)),
                completions =
                    listOf(
                        DeviceCompletion("velha-confirmada", "a", old, confirmed = true),
                        DeviceCompletion("velha-na-fila", "b", old, confirmed = false),
                    ),
                metDates = setOf(old),
            )
        val pruned = DailyGoalRules.prune(snapshot, today)
        assertEquals(listOf(today.toString()), pruned.serverDays.map { it.date })
        assertEquals(listOf("velha-na-fila"), pruned.completions.map { it.idempotencyKey })
        assertTrue(pruned.metDates.isEmpty())
    }
}
