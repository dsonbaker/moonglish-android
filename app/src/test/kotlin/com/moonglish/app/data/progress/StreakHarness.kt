package com.moonglish.app.data.progress

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.DayProgressDto
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressNoticeDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.network.StreakDto
import com.moonglish.app.data.network.StreakWeekDayDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** O que os testes da sequência dividem: o arquivo em memória, o servidor falso e o repositório montado. */
internal object StreakHarness {
    val saoPaulo: ZoneId = ZoneId.of("America/Sao_Paulo")

    /** Quinta-feira, 10/12/2026, 12:00 em São Paulo. */
    val now: Instant = Instant.parse("2026-12-10T15:00:00Z")
    val today: LocalDate = LocalDate.parse("2026-12-10")

    class MemoryStore(
        var stored: DailyProgressSnapshot = DailyProgressSnapshot(),
    ) : DailyProgressStore {
        override suspend fun read(): DailyProgressSnapshot = stored

        override suspend fun write(snapshot: DailyProgressSnapshot) {
            stored = snapshot
        }
    }

    /** O `GET /v1/progress`: a resposta que o teste mandar, ou espera [gate] (resposta lenta). */
    class Remote(
        var progress: ApiResult<ProgressDto> = ApiResult.Failure(ApiError.Network),
    ) : ProgressRemote {
        var gate: CompletableDeferred<Unit>? = null
        var progressCalls = 0

        /** Os `PUT /v1/progress/settings` (meta ou fuso). */
        var settingsCalls = 0

        override suspend fun progress(): ApiResult<ProgressDto> {
            progressCalls++
            gate?.await()
            return progress
        }

        override suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> {
            settingsCalls++
            return progress
        }
    }

    /** O SDK de analytics: só guarda o que chega com a captura ligada (consentimento dado). */
    class RecordingSdk : AnalyticsSdk {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()
        private var on = false

        override fun start(): Boolean = true

        override fun optIn() {
            on = true
        }

        override fun optOut() {
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event to properties
        }
    }

    class App(
        val repository: DailyProgressRepository,
        val remote: Remote,
        val store: MemoryStore,
        val online: MutableStateFlow<Boolean>,
    )

    fun TestScope.app(
        stored: DailyProgressSnapshot = DailyProgressSnapshot(),
        remote: Remote = Remote(),
        online: Boolean = true,
        events: AnalyticsEvents = AnalyticsEvents { _, _ -> },
        instant: Instant = now,
        zone: ZoneId = saoPaulo,
        store: MemoryStore = MemoryStore(stored),
        /** Liga na hora, como a abertura do app; `false` deixa para o teste ([DailyProgressRepository.start]). */
        start: Boolean = true,
    ): App {
        val connection = MutableStateFlow(online)
        val repository =
            DailyProgressRepository(
                store = store,
                remote = remote,
                events = events,
                scope = backgroundScope,
                isOnline = { connection.value },
                queuedCompletionKeys = { emptySet() },
                online = connection,
                clock = Clock.fixed(instant, ZoneOffset.UTC),
                zone = { zone },
                watchMidnight = false,
            )
        if (start) repository.start()
        runCurrent()
        return App(repository, remote, store, connection)
    }

    /** Uma resposta do progresso de [day], com a sequência, a semana e os avisos que o teste mandar. */
    fun progress(
        day: LocalDate = today,
        goal: Int = 1,
        lessons: Int = 0,
        met: Boolean = false,
        streak: StreakDto = StreakDto(current = 0, longest = 0, streakFreezesAvailable = 1),
        notices: List<ProgressNoticeDto> = emptyList(),
        week: List<StreakWeekDayDto> = emptyList(),
    ) = ProgressDto(
        dailyGoal = goal,
        timezone = "America/Sao_Paulo",
        today = DayProgressDto(day.toString(), lessons, met),
        streak = streak,
        pendingNotices = notices,
        streakWeek = week,
    )

    fun freezeNotice(
        id: String,
        vararg dates: String,
    ) = ProgressNoticeDto(id = id, type = StoredNotice.TYPE_FREEZE_USED, protectedDates = dates.toList())

    fun resetNotice(
        id: String,
        missed: String,
        longest: Int,
    ) = ProgressNoticeDto(id = id, type = StoredNotice.TYPE_RESET, missedDate = missed, longest = longest)

    /** A sequência do servidor guardada no aparelho, como ficou na última resposta de [date]. */
    fun base(
        date: String,
        current: Int,
        longest: Int = current,
        freezes: Int = 1,
        todayMet: Boolean = false,
    ) = StoredStreak(date = date, current = current, longest = longest, freezes = freezes, todayMet = todayMet)
}
