package com.moonglish.app.data.reminder

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.GoalDay
import com.moonglish.app.data.progress.ServerDay
import com.moonglish.app.data.progress.StreakHarness
import com.moonglish.app.data.reminder.ReminderHarness.MovableClock
import com.moonglish.app.data.reminder.ReminderHarness.Tray
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.saoPaulo
import com.moonglish.app.data.reminder.ReminderHarness.today
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Lembrete novo, ticket 03, subtarefa c: as correções do code review de padrões do Android (hub,
 * `docs/specs/lembrete-novo/revisoes/2026-12-14-padroes-android-6504cf1-a7ceeb1.md`).
 *
 * - I1: o sinal da meta leva o dia. A meta de hoje cumprida na sincronização tira o aviso mesmo depois da de
 *   ontem cumprida, no mesmo processo, com os mesmos números.
 * - I2: o histórico de 7 dias é podado na leitura.
 * - I4: o estado de antes da 03a (com `nextVariation`) é lido pelo formato próprio do store.
 * - S1, S3 e S7: um só relógio dentro da trava, a falha ao tirar o aviso não encerra a coleta da meta, o dia
 *   cuja meia-noite não existe e a meta baixada.
 *
 * E o I1 da revisão seguinte (`2026-12-15-padroes-android-a7ceeb1-a8b2a9d.md`): desligar não apaga o histórico,
 * que sai só pela janela de 7 dias, e quem desliga e religa não recebe o modelo nem o texto de ontem.
 *
 * Tudo com relógio falso, sem espera em tempo real.
 */
class ReminderReviewFixesTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Lembrete ligado às 20:00. */
    private val enabled = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01")

    private val yesterday: LocalDate = today.minusDays(1)

    private fun trayRig(
        zone: ZoneId = saoPaulo,
        instant: Instant = at(today, "20:04", zone),
        stored: ReminderState = enabled,
        goalMet: suspend (LocalDate) -> Boolean = { false },
        goalMetToday: Flow<GoalDay> = emptyFlow(),
    ): Pair<ReminderHarness.Rig, Tray> {
        val tray = Tray()
        val rig =
            rig(
                stored = stored,
                instant = instant,
                notifier = tray,
                zone = { zone },
                goalMet = goalMet,
                goalMetToday = goalMetToday,
            )
        tray.now = { rig.clock.instant }
        return rig to tray
    }

    /** O alarme das 20:00 de [date] tocou (no fuso de agora do rig). */
    private fun ReminderHarness.Rig.alarmOf(date: LocalDate) {
        repository.handleAlarm(at(date, "20:00", zone())) {}
    }

    /** A meta diária de verdade, com o relógio que o teste move e sem a virada automática da meia-noite. */
    private class Progress(
        val repository: DailyProgressRepository,
        val remote: StreakHarness.Remote,
        val clock: MovableClock,
    ) {
        /** O que o app passa ao lembrete ([com.moonglish.app.di.AppContainer.createReminder]). */
        val goalMetToday: Flow<GoalDay> get() = repository.todayGoalMet.filterNotNull()

        suspend fun goalMet(date: LocalDate): Boolean = DailyGoalRules.dayProgress(repository.current, date).dayMet
    }

    private fun TestScope.progress(
        instant: Instant,
        stored: DailyProgressSnapshot = DailyProgressSnapshot(dailyGoal = 1),
        remote: StreakHarness.Remote = StreakHarness.Remote(),
        online: Boolean = true,
    ): Progress {
        val clock = MovableClock(instant)
        val connection = MutableStateFlow(online)
        val repository =
            DailyProgressRepository(
                store = StreakHarness.MemoryStore(stored),
                remote = remote,
                events = AnalyticsEvents { _, _ -> },
                scope = backgroundScope,
                isOnline = { connection.value },
                queuedCompletionKeys = { emptySet() },
                online = connection,
                clock = clock,
                zone = { saoPaulo },
                watchMidnight = false,
            )
        repository.start()
        runCurrent()
        return Progress(repository, remote, clock)
    }

    private fun sentOn(date: LocalDate) =
        SentReminder(date = date.toString(), template = ReminderTemplate.entries.first().id, textHash = "hash-$date")

    // I1: o sinal da meta leva o dia

    @Test
    fun todaysGoalMetBySyncTakesTheNoticeOutAfterYesterdaysWasMetInTheSameProcess() =
        runTest {
            // Ontem, meta 1 cumprida: o servidor contou 1 lição.
            val metYesterday = ApiResult.Success(StreakHarness.progress(day = yesterday, goal = 1, lessons = 1, met = true))
            val progress = progress(instant = at(yesterday, "21:00"), remote = StreakHarness.Remote(metYesterday))
            assertEquals(GoalDay(yesterday, true), progress.repository.todayGoalMet.value)
            val numbersYesterday = progress.repository.today.value

            // O processo atravessa a meia-noite sem a meta recalcular o dia (nenhuma abertura): o aviso de hoje sai.
            progress.clock.instant = at(today, "20:04")
            val (rig, tray) = trayRig(goalMet = progress::goalMet, goalMetToday = progress.goalMetToday)
            rig.alarmOf(today)
            assertTrue("o aviso de hoje saiu", tray.showing())

            // A lição de hoje foi concluída em outro aparelho; a sincronização traz hoje cumprido.
            progress.clock.instant = at(today, "20:30")
            rig.moveTo(today, "20:30")
            progress.remote.progress = ApiResult.Success(StreakHarness.progress(day = today, goal = 1, lessons = 1, met = true))
            progress.repository.refreshFromServer()
            runCurrent()

            // Os números de hoje são os de ontem: sem o dia no sinal, nada chegaria ao lembrete.
            assertEquals(numbersYesterday, progress.repository.today.value)
            assertEquals(GoalDay(today, true), progress.repository.todayGoalMet.value)
            assertFalse("a meta de hoje cumprida na sincronização tira o aviso", tray.showing())
        }

    // I2: o histórico fica na janela de 7 dias

    @Test
    fun theHistoryOfAReminderOffForTenDaysIsGoneWhenRead() {
        // Desligado há 10 dias, sem aviso saindo: os avisos de antes ainda estavam no arquivo.
        val stored =
            ReminderState(
                enabled = false,
                time = "20:00",
                enabledOn = "2026-11-20",
                lastSentOn = today.minusDays(11).toString(),
                history = (11L..17L).map { sentOn(today.minusDays(it)) },
            )

        val rig = rig(stored = stored)

        assertTrue(
            "nada fora da janela no arquivo",
            rig.store.stored.history
                .isEmpty(),
        )
        assertTrue(
            rig.repository.state.value.history
                .isEmpty(),
        )
        // O resto do guardado fica como estava.
        assertEquals(stored.copy(history = emptyList()), rig.store.stored)
    }

    @Test
    fun readingKeepsOnlyTheLastSevenDaysOfTheHistory() {
        val rig = rig(stored = enabled.copy(history = (1L..9L).map { sentOn(today.minusDays(it)) }))

        assertEquals(
            (1L..6L).map { today.minusDays(it).toString() },
            rig.store.stored.history
                .map { it.date },
        )
    }

    /** O lembrete ligado tocou às 20:00 de [date] e o aviso foi postado em [notifier]: o que saiu. */
    private fun ReminderHarness.Rig.noticeOf(
        date: LocalDate,
        notifier: ReminderHarness.RecordingNotifier,
    ): ReminderMessage {
        moveTo(date, "20:04")
        val before = notifier.posted.size
        repository.handleAlarm(at(date, "20:00", zone())) {}
        assertEquals("um aviso em $date", before + 1, notifier.posted.size)
        return notifier.posted.last()
    }

    @Test
    fun turningTheReminderOffAndOnAgainDoesNotRepeatYesterdaysTemplateOrText() {
        val notifier = ReminderHarness.RecordingNotifier()
        val rig = rig(stored = enabled, notifier = notifier)
        val yesterdays = rig.noticeOf(yesterday, notifier)

        // Ontem à noite o aluno desliga o lembrete na S-20 e hoje cedo liga de novo.
        rig.moveTo(yesterday, "21:00")
        rig.repository.disable()
        assertFalse(rig.store.stored.enabled)
        assertEquals(
            "o histórico fica no aparelho",
            listOf(yesterday.toString()),
            rig.store.stored.history
                .map { it.date },
        )
        rig.moveTo(today, "08:00")
        assertTrue(rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS))

        val todays = rig.noticeOf(today, notifier)

        assertNotEquals("outro modelo que o de ontem", yesterdays.template, todays.template)
        assertNotEquals(
            "outro texto que o de ontem",
            ReminderChoice.textHash(yesterdays.title, yesterdays.body),
            ReminderChoice.textHash(todays.title, todays.body),
        )
        assertEquals(
            listOf(yesterday.toString(), today.toString()),
            rig.store.stored.history
                .map { it.date },
        )

        // Prova do teste: com os mesmos dados e sem o histórico, o sorteio fixo daria hoje o aviso de ontem.
        val control = ReminderHarness.RecordingNotifier()
        val withoutHistory = rig(stored = enabled, notifier = control).noticeOf(today, control)
        assertEquals(yesterdays, withoutHistory)
    }

    @Test
    fun theHistoryOfAReminderTurnedOffLeavesByTheSevenDayWindow() {
        // Desligado com 3 avisos guardados: eles ficam até saírem da janela de 7 dias, na leitura.
        val rig = rig(stored = enabled.copy(history = (1L..3L).map { sentOn(today.minusDays(it)) }))
        rig.repository.disable()
        assertEquals(3, rig.store.stored.history.size)

        // Cinco dias depois, o app abre de novo (outro processo): só o que está nos últimos 7 dias fica no arquivo.
        val later = rig(stored = rig.store.stored, instant = at(today.plusDays(5), "18:00"))

        assertEquals(
            listOf(today.minusDays(1).toString()),
            later.store.stored.history
                .map { it.date },
        )
        assertFalse(later.store.stored.enabled)
    }

    // I4: o formato próprio do store

    @Test
    fun theStateFromBefore03aIsReadKeepingTheSwitchAndTheTime() =
        runTest {
            val legacy = """{"enabled":true,"time":"20:00","nextVariation":3,"lastSentOn":"2026-12-13"}"""
            val dataStore =
                PreferenceDataStoreFactory.create(scope = backgroundScope) {
                    folder.root.resolve("${DataStoreReminderStore.FILE_NAME}.preferences_pb")
                }
            dataStore.edit { it[stringPreferencesKey("daily_reminder")] = legacy }
            val store = DataStoreReminderStore(dataStore)

            val read = store.read()

            assertTrue("continua ligado", read.enabled)
            assertEquals("20:00", read.time)
            assertEquals("2026-12-13", read.lastSentOn)
            assertTrue(read.history.isEmpty())
            // Um formato sem ignoreUnknownKeys recusaria o arquivo (e o lembrete voltaria desligado).
            assertThrows(SerializationException::class.java) { Json.decodeFromString(ReminderState.serializer(), legacy) }

            // A próxima gravação deixa o campo antigo para trás.
            store.write(read)
            val rewritten = dataStore.data.first()[stringPreferencesKey("daily_reminder")].orEmpty()
            assertFalse(rewritten, rewritten.contains("nextVariation"))
            assertEquals(read, store.read())
        }

    // S1: um só relógio dentro da trava

    @Test
    fun theDayAndTheTimeoutOfTheNoticeComeFromTheSameClockReading() {
        // O alarme começa um instante antes da meia-noite, e a leitura da meta atravessa a virada.
        var crossMidnight: () -> Unit = {}
        val (rig, tray) =
            trayRig(
                instant = at(today, "23:59:59.900"),
                goalMet = {
                    crossMidnight()
                    false
                },
            )
        crossMidnight = { rig.clock.instant = at(today.plusDays(1), "00:00:00.100") }

        rig.alarmOf(today)

        assertEquals(1, tray.posts)
        assertEquals("o aviso conta para o dia 10", today.toString(), rig.store.stored.lastSentOn)
        assertEquals("o prazo é o fim do dia 10, não o do dia 11", Duration.ofMillis(100), tray.timeout)
    }

    // S3: a falha ao tirar o aviso não encerra a coleta da meta

    @Test
    fun aFailureToTakeTheNoticeOutDoesNotStopFollowingTheGoal() {
        val notifier =
            object : ReminderNotifier {
                var cancels = 0

                override fun post(
                    message: ReminderMessage,
                    timeout: Duration,
                ): Boolean = true

                override fun cancel() {
                    cancels++
                    if (cancels == 1) throw IllegalStateException("o sistema recusou")
                }
            }
        val signal = MutableStateFlow(GoalDay(today, false))
        val rig = rig(stored = enabled, notifier = notifier, goalMet = { signal.value.met }, goalMetToday = signal)

        signal.value = GoalDay(today, true)
        assertEquals("a primeira tentativa falhou", 1, notifier.cancels)

        // A meta muda de novo no mesmo dia (baixada e cumprida outra vez): a coleta seguiu viva.
        signal.value = GoalDay(today, false)
        signal.value = GoalDay(today, true)
        assertEquals(2, notifier.cancels)

        // E o escopo do lembrete também: o recebedor ainda termina.
        var done = false
        rig.repository.handleAlarm(at(today, "20:00")) { done = true }
        assertTrue(done)
    }

    // S7: a meia-noite que não existe e a meta baixada

    @Test
    fun onTheDayWhoseMidnightDoesNotExistTheNoticeLeavesAtTheFirstInstantOfTheNextDay() {
        // Em Havana, 14/03/2027 começa às 01:00: o relógio pula de 00:00 para 01:00 (horário de verão).
        val havana = ZoneId.of("America/Havana")
        val day = LocalDate.parse("2027-03-13")
        assertTrue(
            "a meia-noite não existe",
            havana.rules
                .getValidOffsets(LocalDateTime.of(day.plusDays(1), LocalTime.MIDNIGHT))
                .isEmpty(),
        )
        val nextDayStarts = day.plusDays(1).atStartOfDay(havana)
        assertEquals(LocalTime.of(1, 0), nextDayStarts.toLocalTime())

        val (rig, tray) = trayRig(zone = havana, instant = at(day, "20:04", havana))
        rig.alarmOf(day)

        // 20:04 (UTC-5) até 01:00 (UTC-4): 3 h 56 min de relógio de verdade.
        assertEquals(Duration.between(at(day, "20:04", havana), nextDayStarts.toInstant()), tray.timeout)
        assertEquals(Duration.ofHours(3).plusMinutes(56), tray.timeout)
        assertEquals(Duration.ofSeconds(1), ReminderRules.untilEndOfDay(at(day, "23:59:59", havana), havana))

        rig.moveTo(day, "23:59:59")
        assertTrue("ainda é o dia 13", tray.showing())
        rig.clock.instant = nextDayStarts.toInstant()
        assertFalse("01:00 do dia 14 é o primeiro instante do dia novo", tray.showing())
    }

    @Test
    fun loweringTheGoalToWhatIsAlreadyDoneTakesTheNoticeOut() =
        runTest {
            // Meta 3, 1 lição feita hoje: o aviso das 20:00 sai.
            val progress =
                progress(
                    instant = at(today, "20:04"),
                    stored = DailyProgressSnapshot(dailyGoal = 3, serverDays = listOf(ServerDay(today.toString(), 1, false))),
                    online = false,
                )
            val (rig, tray) = trayRig(goalMet = progress::goalMet, goalMetToday = progress.goalMetToday)
            rig.alarmOf(today)
            assertTrue(tray.showing())
            assertEquals(GoalDay(today, false), progress.repository.todayGoalMet.value)

            // Em Conta, a meta baixa para 1, já alcançada hoje (sem rede: vale no aparelho na hora).
            rig.moveTo(today, "20:30")
            progress.clock.instant = at(today, "20:30")
            progress.repository.setDailyGoal(1)
            runCurrent()

            assertEquals(GoalDay(today, true), progress.repository.todayGoalMet.value)
            assertFalse("a meta baixada e cumprida tira o aviso", tray.showing())
        }
}
