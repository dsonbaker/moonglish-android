package com.moonglish.app.data.reminder

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.ReminderEventSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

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

    /**
     * Textos falsos, sem recursos: o id do modelo e os dados que ele usa. Dois modelos nunca dão o mesmo
     * texto, e o mesmo modelo com outros dados dá outro, como no `strings.xml`.
     */
    object KeyTexts : ReminderTextRenderer {
        override fun render(
            template: ReminderTemplate,
            inputs: ReminderInputs,
        ): ReminderText {
            val lesson = inputs.lesson?.let { "${it.form}|${it.fullForm}" }.takeIf { template.withData }
            val progress = inputs.progress?.let { "${it.done}/${it.goal}" }.takeIf { template.number in 8..10 }
            return ReminderText(title = template.id, body = listOfNotNull(template.id, lesson, progress).joinToString(" "))
        }
    }

    /** O sorteio que sempre fica com o primeiro candidato válido, na ordem dos modelos: o teste sabe qual sai. */
    object FirstCandidate : Random() {
        override fun nextBits(bitCount: Int): Int = 0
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

        /** O prazo na bandeja de cada aviso postado, na ordem de [posted]. */
        val timeouts = mutableListOf<Duration>()
        var cancels = 0

        override fun post(
            message: ReminderMessage,
            timeout: Duration,
        ): Boolean {
            posted += message
            timeouts += timeout
            return true
        }

        override fun cancel() {
            cancels++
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

    /**
     * O alarme do lembrete no `AlarmManager` do Robolectric: o pendente (um só, L29), o horário que ele leva,
     * dispará-lo e conferir que é o alarme único, inexato e liberado em Doze, marcado no horário.
     */
    class ReminderAlarms(
        private val context: Context,
        private val inspect: (ShadowAlarmManager.ScheduledAlarm) -> Unit = {},
    ) {
        private val manager: AlarmManager = context.getSystemService(AlarmManager::class.java)
        private val shadow = shadowOf(manager)

        fun pending(): List<ShadowAlarmManager.ScheduledAlarm> =
            shadow.scheduledAlarms.filter { alarm -> intentOf(alarm).action == ReminderAlarmReceiver.ACTION_FIRE }

        /** O único alarme do lembrete pendente. */
        fun only(): ShadowAlarmManager.ScheduledAlarm = pending().single().also(inspect)

        /** O horário que o alarme leva no extra. */
        fun scheduledAt(alarm: ShadowAlarmManager.ScheduledAlarm): Instant =
            Instant.ofEpochMilli(intentOf(alarm).getLongExtra(ReminderAlarmReceiver.EXTRA_SCHEDULED_AT, Long.MIN_VALUE))

        fun fire(alarm: ShadowAlarmManager.ScheduledAlarm) {
            shadow.fireAlarm(alarm)
            shadowOf(Looper.getMainLooper()).idle()
        }

        /** Tira os alarmes pendentes (como o reinício do celular). */
        fun clear() {
            shadow.scheduledAlarms.mapNotNull { it.operation }.forEach { manager.cancel(it) }
        }

        /**
         * O pendente é o alarme único (L29) marcado em [at], o horário do lembrete, com ele no extra:
         * `setAndAllowWhileIdle` com `RTC_WAKEUP`, inexato, sem despertador e sem repetição.
         */
        fun assertSingleAt(at: Instant) {
            val alarm = only()
            assertEquals("marcado no horário", at.toEpochMilli(), alarm.triggerAtMs)
            assertEquals("horário no extra", at, scheduledAt(alarm))
            assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
            assertTrue("allow-while-idle", alarm.isAllowWhileIdle)
            assertTrue("inexato", alarm.windowLengthMs != 0L)
            assertNull(alarm.alarmClockInfo)
            assertEquals(0L, alarm.intervalMs)
        }

        private fun intentOf(alarm: ShadowAlarmManager.ScheduledAlarm): Intent = shadowOf(alarm.operation).savedIntent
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

    /**
     * Espera o lembrete do próprio app terminar a leitura e o reagendamento da abertura, que rodam fora da
     * thread principal e chamam o `AlarmManager` do Robolectric, servido pela thread principal. Por isso a
     * espera roda a fila da thread principal em vez de bloqueá-la; passou do prazo, o teste falha.
     */
    fun awaitAppReminderStarted(app: MoonglishApplication) {
        val done = AtomicBoolean(false)
        CoroutineScope(Dispatchers.Unconfined).launch {
            app.reminder.awaitStarted()
            done.set(true)
        }
        val deadline = System.nanoTime() + START_DEADLINE_NANOS
        while (!done.get()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.nanoTime() < deadline) { "o lembrete do app não terminou de abrir" }
        }
    }

    private const val START_DEADLINE_NANOS = 10_000_000_000L

    fun rig(
        stored: ReminderState = ReminderState(),
        instant: Instant = at(today, "18:00"),
        scheduler: ReminderScheduler = RecordingScheduler(),
        notifier: ReminderNotifier = RecordingNotifier(),
        access: FakeAccess = FakeAccess(),
        events: ReminderEventSink? = null,
        zone: () -> ZoneId = { saoPaulo },
        goalMet: suspend (LocalDate) -> Boolean = { false },
        goalMetToday: Flow<Boolean> = emptyFlow(),
        texts: ReminderTextRenderer = KeyTexts,
        dayProgress: suspend (LocalDate) -> ReminderDayProgress? = { null },
        random: Random = FirstCandidate,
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
                texts = texts,
                scope = CoroutineScope(Dispatchers.Unconfined),
                dayProgress = dayProgress,
                random = random,
                goalMetToday = goalMetToday,
                clock = clock,
                zone = zone,
            )
        repository.start()
        return Rig(repository, clock, store, access, recording, zone)
    }
}
