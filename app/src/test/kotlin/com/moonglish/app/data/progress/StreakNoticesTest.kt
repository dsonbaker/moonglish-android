package com.moonglish.app.data.progress

import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.ProgressEvents
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ProgressNoticeDto
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.progress.StreakHarness.app
import com.moonglish.app.data.progress.StreakHarness.base
import com.moonglish.app.data.progress.StreakHarness.freezeNotice
import com.moonglish.app.data.progress.StreakHarness.progress
import com.moonglish.app.data.progress.StreakHarness.resetNotice
import com.moonglish.app.testing.RecordingAnalyticsEvents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 03 do Progresso diário, C2: o aviso da abertura seguinte ([StreakNotices] e o repositório). Cada
 * aviso (id) aparece uma vez e o id fica guardado no aparelho; `type` desconhecido é ignorado; com vários,
 * vale o mais recente (recomeço sozinho, ou os congelamentos depois dele num aviso só, no plural);
 * `streak_freeze_used` e `streak_reset` saem quando o aviso aparece (L6) e `streak_extended` quando a
 * sequência sobe, só com consentimento e só com números.
 */
class StreakNoticesTest {
    private val today = StreakHarness.today
    private val summary = StreakSummary(current = 5, longest = 12, freezes = 1)

    private fun stored(vararg notices: ProgressNoticeDto) = StreakRules.storedNotices(notices.toList())

    private fun freezeProgress(vararg notices: ProgressNoticeDto) =
        ApiResult.Success(progress(streak = StreakDto(current = 5, longest = 12, streakFreezesAvailable = 1), notices = notices.toList()))

    // Uma vez por id

    @Test
    fun aNoticeAppearsOnceAndItsIdStaysOnTheDevice() =
        runTest {
            val remote = StreakHarness.Remote(freezeProgress(freezeNotice("aviso-1", "2026-12-09")))
            val events = RecordingAnalyticsEvents()
            val app = app(remote = remote, events = events)

            val notice = app.repository.notice.value
            assertEquals(StreakNotice.FreezeUsed(key = "aviso-1", protectedDays = 1, streak = 5, freezesLeft = 1), notice)
            assertTrue("escolher não é aparecer: nada sai ainda", events.events.isEmpty())

            app.repository.onNoticeShown(requireNotNull(notice))
            app.repository.onNoticeShown(notice)
            runCurrent()
            assertEquals("o evento sai uma vez", 1, events.names.count { it == ProgressEvents.STREAK_FREEZE_USED })
            assertEquals(setOf("aviso-1"), app.store.stored.shownNotices.keys)
            assertEquals(setOf("2026-12-09"), app.store.stored.shownNoticeDates)

            // Fechado: não volta ao voltar para o app, mesmo com o servidor mandando o mesmo aviso.
            app.repository.dismissNotice()
            app.repository.reopen()
            runCurrent()
            advanceTimeBy(NOTICE_WAIT_MILLIS + 1)
            assertNull(app.repository.notice.value)

            // Nem na próxima abertura do processo, com o arquivo gravado.
            val next = app(remote = remote, store = StreakHarness.MemoryStore(app.store.stored))
            advanceTimeBy(NOTICE_WAIT_MILLIS + 1)
            assertNull(next.repository.notice.value)
        }

    @Test
    fun aNoticeNotYetShownWaitsForTheNextOpening() =
        runTest {
            val remote = StreakHarness.Remote(freezeProgress(freezeNotice("aviso-1", "2026-12-09")))
            val app = app(remote = remote)
            assertTrue(app.repository.notice.value is StreakNotice.FreezeUsed)

            // O app foi fechado antes de o aviso aparecer (consentimento na frente, por exemplo): nada guardado.
            assertTrue(
                app.store.stored.shownNotices
                    .isEmpty(),
            )
            val next = app(remote = remote, store = StreakHarness.MemoryStore(app.store.stored))
            assertEquals(
                "aviso-1",
                next.repository.notice.value
                    ?.key,
            )
        }

    @Test
    fun anUnknownTypeIsIgnored() =
        runTest {
            val unknown = ProgressNoticeDto(id = "marco", type = "streak_milestone")
            val noId = ProgressNoticeDto(type = StoredNotice.TYPE_FREEZE_USED, protectedDates = listOf("2026-12-09"))
            val app = app(remote = StreakHarness.Remote(freezeProgress(unknown, noId)))
            advanceTimeBy(NOTICE_WAIT_MILLIS + 1)
            assertNull(app.repository.notice.value)
            assertTrue(
                app.store.stored.serverNotices
                    .isEmpty(),
            )
        }

    @Test
    fun aNoticeOlderThanSevenDaysDoesNotAppear() {
        val old = stored(freezeNotice("velho", "2026-12-02"))
        assertNull(StreakNotices.choose(old, emptySet(), emptySet(), today, summary))
        val lastDay = stored(freezeNotice("no-limite", "2026-12-03"))
        assertEquals("no-limite", StreakNotices.choose(lastDay, emptySet(), emptySet(), today, summary)?.notice?.key)
    }

    // Vários avisos

    @Test
    fun whenTheStreakRestartedLastOnlyTheResetNoticeAppears() {
        val candidates =
            stored(
                freezeNotice("congelamento", "2026-12-07"),
                resetNotice("recomeco", "2026-12-09", longest = 12),
            )
        val choice = requireNotNull(StreakNotices.choose(candidates, emptySet(), emptySet(), today, summary.copy(current = 0)))
        assertEquals(StreakNotice.Reset(key = "recomeco", longest = 12), choice.notice)
        assertEquals("o outro sai junto e não volta", setOf("congelamento", "recomeco"), choice.ids.keys)
    }

    @Test
    fun freezesAfterTheLastResetBecomeOnePluralNotice() {
        val candidates =
            stored(
                resetNotice("recomeco", "2026-12-05", longest = 12),
                freezeNotice("c1", "2026-12-07"),
                freezeNotice("c2", "2026-12-08", "2026-12-09"),
            )
        val choice = requireNotNull(StreakNotices.choose(candidates, emptySet(), emptySet(), today, summary.copy(current = 3, freezes = 0)))
        val notice = choice.notice as StreakNotice.FreezeUsed
        assertEquals(3, notice.protectedDays)
        assertEquals(3, notice.streak)
        assertEquals(0, notice.freezesLeft)
        assertEquals(setOf("recomeco", "c1", "c2"), choice.ids.keys)
        assertEquals(setOf("2026-12-05", "2026-12-07", "2026-12-08", "2026-12-09"), choice.dates)
    }

    @Test
    fun aNoticeAboutDaysAlreadyShownDoesNotAppearAgain() {
        val candidates = stored(freezeNotice("servidor", "2026-12-09"))
        assertNull(StreakNotices.choose(candidates, setOf("local:freeze:2026-12-09"), setOf("2026-12-09"), today, summary))
    }

    // Sem resposta do servidor

    @Test
    fun withoutAnAnswerInTwoSecondsTheDeviceCalculationDecides() =
        runTest {
            // Base de terça cumprida, 1 congelamento; quarta sem meta: o aparelho usa o congelamento.
            val remote = StreakHarness.Remote(ApiResult.Success(progress(notices = listOf(freezeNotice("servidor", "2026-12-09")))))
            remote.gate = CompletableDeferred()
            val app =
                app(
                    stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-08", current = 3, freezes = 1, todayMet = true)),
                    remote = remote,
                )

            advanceTimeBy(NOTICE_WAIT_MILLIS - 1)
            assertNull("espera o progresso", app.repository.notice.value)
            advanceTimeBy(2)
            val local = requireNotNull(app.repository.notice.value)
            assertEquals(StreakNotice.FreezeUsed(key = "local:freeze:2026-12-09", protectedDays = 1, streak = 3, freezesLeft = 0), local)
            app.repository.onNoticeShown(local)
            app.repository.dismissNotice()

            // O servidor responde depois, com o aviso dos mesmos dias e outro id: não aparece de novo.
            remote.gate?.complete(Unit)
            runCurrent()
            app.repository.reopen()
            advanceTimeBy(NOTICE_WAIT_MILLIS + 1)
            assertNull(app.repository.notice.value)
        }

    @Test
    fun offlineTheDeviceNoticeAppearsRightAway() =
        runTest {
            val app =
                app(
                    stored =
                        DailyProgressSnapshot(
                            dailyGoal = 1,
                            streak = base("2026-12-08", current = 9, longest = 9, freezes = 0, todayMet = true),
                        ),
                    online = false,
                )
            assertEquals(StreakNotice.Reset(key = "local:reset:2026-12-09", longest = 9), app.repository.notice.value)
            assertEquals(ProgressSyncState.OFFLINE, app.repository.syncState.value)
        }

    @Test
    fun withTheServerAnswerTheDeviceNoticesAreNotUsed() =
        runTest {
            // O aparelho acharia um dia sem meta, mas o servidor (com o fuso dele) não tem aviso: vale o servidor.
            val app =
                app(
                    stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-08", current = 3, freezes = 1, todayMet = true)),
                    remote = StreakHarness.Remote(freezeProgress()),
                )
            advanceTimeBy(NOTICE_WAIT_MILLIS + 1)
            assertNull(app.repository.notice.value)
            assertEquals(ProgressSyncState.FRESH, app.repository.syncState.value)
        }

    @Test
    fun aFailedRequestFallsBackToTheDeviceAndShowsTheErrorState() =
        runTest {
            val app =
                app(
                    stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-08", current = 3, freezes = 1, todayMet = true)),
                    remote = StreakHarness.Remote(ApiResult.Failure(ApiError.Http(status = 500, code = null))),
                )
            assertEquals(ProgressSyncState.FAILED, app.repository.syncState.value)
            assertEquals(
                "local:freeze:2026-12-09",
                app.repository.notice.value
                    ?.key,
            )
        }

    // Eventos

    @Test
    fun noticeEventsGoOutWhenTheNoticeAppearsOnlyWithConsentAndOnlyWithNumbers() =
        runTest {
            val sdk = StreakHarness.RecordingSdk()
            val analytics = ConsentGatedAnalyticsController(sdk)
            val remote = StreakHarness.Remote(freezeProgress(freezeNotice("aviso-1", "2026-12-09")))
            val first = app(remote = remote, events = analytics)
            first.repository.onNoticeShown(requireNotNull(first.repository.notice.value))
            assertTrue("sem consentimento, nada sai", sdk.captured.isEmpty())

            analytics.setEnabled(true)
            remote.progress =
                ApiResult.Success(
                    progress(
                        streak = StreakDto(current = 0, longest = 12, streakFreezesAvailable = 0),
                        notices = listOf(resetNotice("aviso-2", "2026-12-09", longest = 12)),
                    ),
                )
            val second = app(remote = remote, events = analytics, store = StreakHarness.MemoryStore(first.store.stored))
            val reset = requireNotNull(second.repository.notice.value)
            assertTrue("o recomeço é outro id e outro tipo", reset is StreakNotice.Reset)
            assertTrue("nada antes de aparecer", sdk.captured.isEmpty())
            second.repository.onNoticeShown(reset)
            assertEquals(listOf(ProgressEvents.STREAK_RESET to mapOf<String, Any>(ProgressEvents.PROP_LONGEST_STREAK to 12)), sdk.captured)

            // O congelamento, com consentimento: quantos foram usados e quantos sobraram, nada mais.
            val (event, properties) = StreakNotices.event(StreakNotice.FreezeUsed("x", protectedDays = 2, streak = 5, freezesLeft = 0))
            assertEquals(ProgressEvents.STREAK_FREEZE_USED, event)
            assertEquals(mapOf<String, Any>(ProgressEvents.PROP_FREEZES_USED to 2, ProgressEvents.PROP_FREEZES_LEFT to 0), properties)
            assertTrue("só números", (sdk.captured.flatMap { it.second.values } + properties.values).all { it is Int })
        }

    @Test
    fun streakExtendedGoesOutWhenTheStreakGoesUpOnlyWithConsent() =
        runTest {
            val sdk = StreakHarness.RecordingSdk()
            val analytics = ConsentGatedAnalyticsController(sdk)
            val stored = DailyProgressSnapshot(dailyGoal = 1, streak = base("2026-12-09", current = 4, todayMet = true))
            val withoutConsent = app(stored = stored, online = false, events = analytics)
            withoutConsent.repository.recordCompletion(DayCompletion("chave-a", "a", today))
            assertTrue("sem consentimento, nada sai", sdk.captured.isEmpty())

            analytics.setEnabled(true)
            val app = app(stored = stored, online = false, events = analytics)
            app.repository.recordCompletion(DayCompletion("chave-b", "b", today))
            assertEquals(
                listOf(ProgressEvents.DAILY_GOAL_MET, ProgressEvents.STREAK_EXTENDED),
                sdk.captured.map { it.first },
            )
            assertEquals(mapOf<String, Any>(ProgressEvents.PROP_STREAK to 5), sdk.captured.last().second)

            // A segunda lição do mesmo dia não sobe a sequência: nada sai de novo.
            app.repository.recordCompletion(DayCompletion("chave-c", "c", today))
            assertEquals(1, sdk.captured.count { it.first == ProgressEvents.STREAK_EXTENDED })
        }
}
