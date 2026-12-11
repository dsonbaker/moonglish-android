package com.moonglish.app.data.progress

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.progress.StreakHarness.base
import com.moonglish.app.data.progress.StreakHarness.progress
import com.moonglish.app.feature.today.goalCountTransition
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Ticket 03 do Progresso diário, C1: as regras locais da sequência ([StreakRules]). O app lê `streak`,
 * `streak_week` e `pending_notices` do progresso; sem rede, a sequência sobe no dia em que a meta é
 * cumprida no aparelho e os dias fechados usam congelamento ou recomeçam (L16, L17, a segunda-feira);
 * os números ajustam ao servidor sem animação de perda; "hoje" vem do relógio e do fuso injetados.
 */
class StreakRulesTest {
    private val today = StreakHarness.today

    private fun date(text: String) = LocalDate.parse(text)

    /** Um aparelho com a base do servidor e os dias cumpridos no aparelho ([met]). */
    private fun snapshot(
        streak: StoredStreak?,
        vararg met: String,
        week: List<StoredWeekDay> = emptyList(),
    ) = DailyProgressSnapshot(dailyGoal = 1, streak = streak, metDates = met.toSet(), streakWeek = week)

    // Contrato

    @Test
    fun theProgressContractExamplesDecodeWithStreakWeekAndNotices() {
        val progress =
            NetworkModule.json.decodeFromString(
                ProgressDto.serializer(),
                """{"daily_goal":3,"timezone":"America/Sao_Paulo","today":{"date":"2026-12-10","lessons_completed":2,"goal_met":false},""" +
                    """"streak":{"current":5,"longest":12,"streak_freezes_available":1},""" +
                    """"pending_notices":[{"id":"0197c9e0-ba00-7000-8000-000000000001","type":"streak_freeze_used",""" +
                    """"protected_dates":["2026-12-09"]},""" +
                    """{"id":"0197c9e0-ba00-7000-8000-000000000002","type":"streak_reset","missed_date":"2026-12-08","longest":12},""" +
                    """{"id":"novo","type":"streak_milestone","days":30}],""" +
                    """"streak_week":[{"date":"2026-12-07","state":"met"},{"date":"2026-12-08","state":"none"},""" +
                    """{"date":"2026-12-09","state":"protected"},{"date":"2026-12-10","state":"today"},""" +
                    """{"date":"2026-12-11","state":"none"},""" +
                    """{"date":"2026-12-12","state":"none"},{"date":"2026-12-13","state":"none"}],""" +
                    """"xp":{"week":115,"week_start":"2026-12-07","total":590},"lessons_completed":34,"reductions_understood":27}""",
            )
        assertEquals(StreakDto(current = 5, longest = 12, streakFreezesAvailable = 1), progress.streak)
        assertEquals(7, progress.streakWeek.size)
        assertFalse("datas dos avisos não vão para log", progress.pendingNotices.toString().contains("2026-12-09"))

        val stored = StreakRules.stored(requireNotNull(progress.streak), progress.today)
        assertEquals(StoredStreak("2026-12-10", current = 5, longest = 12, freezes = 1, todayMet = false), stored)
        assertEquals(
            "o tipo desconhecido fica de fora",
            listOf(
                StoredNotice("0197c9e0-ba00-7000-8000-000000000001", StoredNotice.TYPE_FREEZE_USED, listOf("2026-12-09")),
                StoredNotice("0197c9e0-ba00-7000-8000-000000000002", StoredNotice.TYPE_RESET, listOf("2026-12-08"), longest = 12),
            ),
            StreakRules.storedNotices(progress.pendingNotices),
        )

        // Os 4 estados de streak_week na S-16: met, protected, none e today; depois de hoje, futuro.
        val summary =
            StreakRules.compute(snapshot(stored, week = StreakRules.storedWeek(progress.streakWeek)).copy(dailyGoal = 3), today).summary
        assertEquals(5, summary.current)
        assertEquals(12, summary.longest)
        assertEquals(1, summary.freezes)
        assertEquals(
            listOf(
                StreakDayState.MET,
                StreakDayState.NONE,
                StreakDayState.PROTECTED,
                StreakDayState.TODAY,
                StreakDayState.FUTURE,
                StreakDayState.FUTURE,
                StreakDayState.FUTURE,
            ),
            summary.week.map { it.state },
        )
        assertEquals(date("2026-12-07"), summary.week.first().date)
    }

    @Test
    fun anOldServerWithoutStreakStillDecodes() {
        val progress =
            NetworkModule.json.decodeFromString(
                ProgressDto.serializer(),
                """{"daily_goal":1,"timezone":"America/Sao_Paulo","today":{"date":"2026-12-10","lessons_completed":0,"goal_met":false}}""",
            )
        assertEquals(null, progress.streak)
        assertTrue(progress.pendingNotices.isEmpty())
        assertTrue(progress.streakWeek.isEmpty())
    }

    // Sem rede

    @Test
    fun withoutNetworkTheStreakGoesUpOnTheDayTheGoalIsMetOnTheDevice() =
        runTest {
            val app =
                app(
                    stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-09", current = 4, todayMet = true)),
                    online = false,
                )
            // Quarta cumprida pelo servidor; quinta ainda sem meta: a sequência é a de ontem.
            assertEquals(4, app.repository.streak.value.current)

            val outcome = app.repository.recordCompletion(DayCompletion("chave-a", "a", today))
            assertTrue(outcome.metNow)
            assertEquals(4, outcome.streakBefore)
            assertEquals(5, outcome.streak)
            assertEquals(5, app.repository.streak.value.current)
            assertEquals(
                StreakDayState.MET,
                app.repository.streak.value.week
                    .single { it.date == today }
                    .state,
            )
        }

    @Test
    fun aNewLearnerStartsAtZeroWithOneFreeze() {
        assertEquals(StreakSummary(0, 0, 1), StreakSummary.NEW_LEARNER)
        val summary = StreakRules.compute(snapshot(null), today).summary
        assertEquals(0, summary.current)
        assertEquals(StreakRules.FIRST_FREEZES, summary.freezes)
        // Sem resposta do servidor: os dias seguidos cumpridos no aparelho.
        assertEquals(2, StreakRules.compute(snapshot(null, "2026-12-09", "2026-12-10"), today).summary.current)
        assertEquals(1, StreakRules.compute(snapshot(null, "2026-12-09"), today).summary.current)
    }

    @Test
    fun aDayMetOnTheDeviceAfterTheServerBaseAddsOne() {
        // Base de terça (cumprida); quarta cumprida no aparelho; quinta sem meta ainda.
        val computation = StreakRules.compute(snapshot(base("2026-12-08", current = 3, todayMet = true), "2026-12-09"), today)
        assertEquals(4, computation.summary.current)
        assertEquals(listOf(DayResult.MET, DayResult.MET), computation.closedDays.map { it.result })
    }

    @Test
    fun aMissedDayUsesAFreezeAndTheStreakContinues() {
        val computation = StreakRules.compute(snapshot(base("2026-12-08", current = 3, freezes = 2, todayMet = true)), today)
        assertEquals(3, computation.summary.current)
        assertEquals(1, computation.summary.freezes)
        assertEquals(DayResult.PROTECTED, computation.closedDays.last().result)
        assertEquals(
            StreakDayState.PROTECTED,
            computation.summary.week
                .single { it.date == date("2026-12-09") }
                .state,
        )
    }

    @Test
    fun withoutFreezesTheStreakRestartsAndTheLongestIsKept() {
        val computation = StreakRules.compute(snapshot(base("2026-12-08", current = 9, longest = 9, freezes = 0, todayMet = true)), today)
        assertEquals(0, computation.summary.current)
        assertEquals(9, computation.summary.longest)
        assertEquals(DayResult.RESET, computation.closedDays.last().result)
        assertEquals(
            "nunca X nem erro: dia sem meta",
            StreakDayState.NONE,
            computation.summary.week
                .single { it.date == date("2026-12-09") }
                .state,
        )

        // A próxima começa no dia em que a meta é cumprida.
        val restarted =
            StreakRules.compute(snapshot(base("2026-12-08", current = 9, longest = 9, freezes = 0, todayMet = true), "2026-12-10"), today)
        assertEquals(1, restarted.summary.current)
        assertEquals(9, restarted.summary.longest)
    }

    @Test
    fun withTheStreakAtZeroAMissedDaySpendsNoFreeze() {
        // L16: sem sequência, nada a proteger.
        val computation = StreakRules.compute(snapshot(base("2026-12-07", current = 0, longest = 4, freezes = 1)), today)
        assertEquals(0, computation.summary.current)
        assertEquals(1, computation.summary.freezes)
        assertTrue(computation.closedDays.all { it.result == DayResult.NONE })
        assertTrue("sem aviso", StreakNotices.localCandidates(computation.closedDays).isEmpty())
    }

    @Test
    fun everyMondayAddsOneFreezeUpToTwoAfterSundayCloses() {
        // Domingo cumprido com 0 congelamentos; segunda sem meta: o de segunda chega antes e protege.
        val monday = date("2026-12-07")
        val tuesday = date("2026-12-08")
        val protectedMonday = StreakRules.compute(snapshot(base("2026-12-06", current = 3, freezes = 0, todayMet = true)), tuesday)
        assertEquals(3, protectedMonday.summary.current)
        assertEquals(0, protectedMonday.summary.freezes)
        assertEquals(DayResult.PROTECTED, protectedMonday.closedDays.single { it.date == monday }.result)

        // Com a segunda cumprida, o congelamento fica guardado.
        val kept = StreakRules.compute(snapshot(base("2026-12-06", current = 3, freezes = 0, todayMet = true), "2026-12-07"), tuesday)
        assertEquals(4, kept.summary.current)
        assertEquals(1, kept.summary.freezes)

        // No máximo 2.
        val full = StreakRules.compute(snapshot(base("2026-12-06", current = 3, freezes = 2, todayMet = true), "2026-12-07"), tuesday)
        assertEquals(StreakRules.MAX_FREEZES, full.summary.freezes)

        // O servidor que respondeu na própria segunda já deu o congelamento dela: o aparelho não dá de novo.
        val sameMonday = StreakRules.compute(snapshot(base("2026-12-07", current = 3, freezes = 1)), monday)
        assertEquals(1, sameMonday.summary.freezes)
    }

    @Test
    fun theWeekMergesTheServerDaysTheClosedDaysAndTheDaysMetOnTheDevice() {
        val serverWeek =
            listOf(
                StoredWeekDay("2026-12-07", StoredWeekDay.STATE_MET),
                StoredWeekDay("2026-12-08", "today"),
            )
        // Base de terça sem meta; terça cumprida no aparelho depois; quarta protegida no aparelho.
        val summary =
            StreakRules
                .compute(
                    snapshot(base("2026-12-08", current = 1, freezes = 1), "2026-12-08", week = serverWeek),
                    today,
                ).summary
        assertEquals(
            listOf(StreakDayState.MET, StreakDayState.MET, StreakDayState.PROTECTED, StreakDayState.TODAY),
            summary.week.take(4).map { it.state },
        )
        assertEquals(2, summary.current)
    }

    // Servidor

    @Test
    fun theServerNumbersWinAndAGoingDownNumberChangesWithoutAnimation() =
        runTest {
            val remote = StreakHarness.Remote()
            val app =
                app(
                    stored =
                        DailyProgressSnapshot(
                            dailyGoal = 1,
                            streak = base("2026-12-09", current = 4, todayMet = true),
                            metDates = setOf("2026-12-10"),
                        ),
                    remote = remote,
                    online = false,
                )
            assertEquals(5, app.repository.streak.value.current)

            // O servidor contou outra coisa: vale o dele, mesmo menor.
            remote.progress =
                ApiResult.Success(
                    progress(met = true, lessons = 1, streak = StreakDto(current = 3, longest = 7, streakFreezesAvailable = 2)),
                )
            app.online.value = true
            runCurrent()
            assertEquals(
                StreakSummary(3, 7, 2),
                app.repository.streak.value
                    .copy(week = emptyList()),
            )
            assertEquals(ProgressSyncState.FRESH, app.repository.syncState.value)

            // Descer troca na hora, sem animação de perda; subir anima.
            val down = goalCountTransition(from = 5, to = 3, reducedMotion = false)
            assertEquals(EnterTransition.None, down.targetContentEnter)
            assertEquals(ExitTransition.None, down.initialContentExit)
            assertTrue(goalCountTransition(from = 3, to = 4, reducedMotion = false).targetContentEnter != EnterTransition.None)
        }

    @Test
    fun theStreakOfACompletionIsTheNewBaseForToday() =
        runTest {
            val app = app(stored = DailyProgressSnapshot(dailyGoal = 1), online = false)
            app.repository.onCompletionSent(
                com.moonglish.app.data.completions.PendingCompletion(
                    lessonId = "a",
                    idempotencyKey = "chave-a",
                    correctCount = 2,
                    total = 2,
                    completedAt = "2026-12-10T15:00:00.000Z",
                    localDate = "2026-12-10",
                ),
                com.moonglish.app.data.network.LessonCompletionDto(
                    id = "conclusao-a",
                    lessonId = "a",
                    correctCount = 2,
                    total = 2,
                    completedAt = "2026-12-10T15:00:00Z",
                    dailyGoal = 1,
                    day =
                        com.moonglish.app.data.network
                            .DayProgressDto("2026-12-10", 1, true),
                    streak = StreakDto(current = 8, longest = 8, streakFreezesAvailable = 2),
                ),
            )
            runCurrent()
            assertEquals(
                StreakSummary(8, 8, 2),
                app.repository.streak.value
                    .copy(week = emptyList()),
            )
            assertEquals(base("2026-12-10", current = 8, freezes = 2, todayMet = true), app.store.stored.streak)
        }

    // Relógio e fuso

    @Test
    fun todayComesFromTheInjectedClockAndTimeZone() =
        runTest {
            // 22:00 de quinta em São Paulo é 01:00 de sexta em UTC.
            val instant = Instant.parse("2026-12-11T01:00:00Z")
            val stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-10", current = 4, freezes = 0))

            val inSaoPaulo = app(stored = stored, online = false, instant = instant)
            assertEquals("quinta ainda não acabou", 4, inSaoPaulo.repository.streak.value.current)

            val inUtc = app(stored = stored, online = false, instant = instant, zone = ZoneOffset.UTC)
            assertEquals("quinta fechou sem meta e sem congelamento", 0, inUtc.repository.streak.value.current)
            assertEquals(4, inUtc.repository.streak.value.longest)
        }

    @Test
    fun theClockGoingBackKeepsTheServerNumbers() {
        val summary =
            StreakRules
                .compute(
                    snapshot(base("2026-12-10", current = 6, longest = 6, freezes = 2, todayMet = true)),
                    date("2026-12-09"),
                ).summary
        assertEquals(6, summary.current)
        assertEquals(2, summary.freezes)
    }
}
