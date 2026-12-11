package com.moonglish.app.data.reminder

import com.moonglish.app.analytics.ReminderEventSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** O que os testes do lembrete dividem: relógio falso, arquivo em memória e os falsos do sistema. */
internal object ReminderHarness {
    val saoPaulo: ZoneId = ZoneId.of("America/Sao_Paulo")
    val lisbon: ZoneId = ZoneId.of("Europe/Lisbon")

    /** Quinta-feira, 10/12/2026. */
    val today: LocalDate = LocalDate.parse("2026-12-10")

    /** [date] às [time] no fuso [zone]. */
    fun at(
        date: LocalDate,
        time: String,
        zone: ZoneId = saoPaulo,
    ): Instant = LocalDateTime.of(date, LocalTime.parse(time)).atZone(zone).toInstant()

    /** O relógio que o teste move. */
    class MovableClock(
        var instant: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = instant
    }

    class MemoryStore(
        var stored: ReminderState = ReminderState(),
    ) : ReminderStore {
        override suspend fun read(): ReminderState = stored

        override suspend fun write(state: ReminderState) {
            stored = state
        }
    }

    /** O que o celular deixa: [allowed] e o pedido do Android 13+ ainda não feito ([needsRequest]). */
    class FakeAccess(
        var allowed: Boolean = true,
        var needsRequest: Boolean = false,
    ) : NotificationAccess {
        override fun allowed(): Boolean = allowed

        override fun needsRequest(): Boolean = needsRequest
    }

    class RecordingNotifier : ReminderNotifier {
        val posted = mutableListOf<ReminderMessage>()

        override fun post(message: ReminderMessage): Boolean {
            posted += message
            return true
        }
    }

    class RecordingScheduler : ReminderScheduler {
        val scheduled = mutableListOf<Instant>()
        var cancels = 0
        var refuse = false

        /** O alarme agendado agora, ou nulo depois de cancelar. */
        var current: Instant? = null

        override fun schedule(at: Instant): Boolean {
            if (refuse) return false
            scheduled += at
            current = at
            return true
        }

        override fun cancel() {
            cancels++
            current = null
        }
    }

    class RecordingEvents : ReminderEventSink {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()

        val names: List<String> get() = events.map { it.first }

        override suspend fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            events += event to properties
        }
    }

    /** O repositório montado com os falsos, num escopo que roda na hora. */
    class Rig(
        val repository: ReminderRepository,
        val clock: MovableClock,
        val store: MemoryStore,
        val access: FakeAccess,
        val events: RecordingEvents,
        val zone: () -> ZoneId,
    ) {
        /** Move o relógio para [date] às [time] no fuso atual. */
        fun moveTo(
            date: LocalDate,
            time: String,
        ) {
            clock.instant = at(date, time, zone())
        }
    }

    fun rig(
        stored: ReminderState = ReminderState(),
        instant: Instant = at(today, "18:00"),
        scheduler: ReminderScheduler = RecordingScheduler(),
        notifier: ReminderNotifier = RecordingNotifier(),
        access: FakeAccess = FakeAccess(),
        events: ReminderEventSink? = null,
        zone: () -> ZoneId = { saoPaulo },
        goalMet: suspend (LocalDate) -> Boolean = { false },
    ): Rig {
        val clock = MovableClock(instant)
        val store = MemoryStore(stored)
        val recording = RecordingEvents()
        val repository =
            ReminderRepository(
                store = store,
                scheduler = scheduler,
                notifier = notifier,
                access = access,
                events = events ?: recording,
                goalMet = goalMet,
                scope = CoroutineScope(Dispatchers.Unconfined),
                clock = clock,
                zone = zone,
            )
        repository.start()
        return Rig(repository, clock, store, access, recording, zone)
    }
}
