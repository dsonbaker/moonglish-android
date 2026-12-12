package com.moonglish.app.data.reminder

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.ReminderEventSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean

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
        val scheduled = mutableListOf<ReminderWake>()
        var cancels = 0
        var refuse = false

        /** O alarme da cadeia pendente agora, ou nulo depois de cancelar. */
        var current: ReminderWake? = null

        override fun schedule(wake: ReminderWake): Boolean {
            if (refuse) return false
            scheduled += wake
            current = wake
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
     * A cadeia de alarmes do lembrete no `AlarmManager` do Robolectric (04e): o pendente, o horário da
     * notificação que ele leva, se é o último, e disparar os elos em sequência com o relógio do teste.
     */
    class AlarmChain(
        private val context: Context,
        private val inspect: (ShadowAlarmManager.ScheduledAlarm) -> Unit = {},
    ) {
        private val manager: AlarmManager = context.getSystemService(AlarmManager::class.java)
        private val shadow = shadowOf(manager)

        fun pending(): List<ShadowAlarmManager.ScheduledAlarm> =
            shadow.scheduledAlarms.filter { alarm -> intentOf(alarm).action == ReminderAlarmReceiver.ACTION_FIRE }

        /** O único alarme do lembrete pendente (um por vez). */
        fun only(): ShadowAlarmManager.ScheduledAlarm = pending().single().also(inspect)

        fun target(alarm: ShadowAlarmManager.ScheduledAlarm): Instant =
            Instant.ofEpochMilli(intentOf(alarm).getLongExtra(ReminderAlarmReceiver.EXTRA_SCHEDULED_AT, Long.MIN_VALUE))

        fun isFinal(alarm: ShadowAlarmManager.ScheduledAlarm): Boolean =
            intentOf(alarm).getBooleanExtra(ReminderAlarmReceiver.EXTRA_FINAL, true)

        fun fire(alarm: ShadowAlarmManager.ScheduledAlarm) {
            shadow.fireAlarm(alarm)
            shadowOf(Looper.getMainLooper()).idle()
        }

        /** Tira os alarmes pendentes (como o reinício do celular). */
        fun clear() {
            shadow.scheduledAlarms.mapNotNull { it.operation }.forEach { manager.cancel(it) }
        }

        /**
         * Confere que o pendente é o primeiro elo da cadeia até a notificação de [target], visto de [now]: o
         * instante que a regra dá ([ReminderRules.nextWake]) e o horário da notificação no extra.
         */
        fun assertFirstLink(
            target: Instant,
            now: Instant,
        ) {
            val alarm = only()
            val wake = ReminderRules.nextWake(now, target)
            assertEquals("horário da notificação", target, target(alarm))
            assertEquals("instante do elo", wake.at.toEpochMilli(), alarm.triggerAtMs)
            assertEquals("último elo", wake.final, isFinal(alarm))
        }

        /**
         * Dispara os elos intermediários em sequência, cada um no começo da janela ([worst] falso) ou no fim
         * dela ([worst] verdadeiro), até sobrar o da notificação. Devolve quantos intermediários dispararam.
         */
        fun runToFinal(
            clock: MovableClock,
            worst: Boolean = false,
        ): Int {
            var links = 0
            while (true) {
                val alarm = only()
                if (isFinal(alarm)) return links
                val lead = alarm.triggerAtMs - clock.instant.toEpochMilli()
                val firesAt = alarm.triggerAtMs + if (worst) ReminderRules.systemWindowMillis(lead) else 0L
                clock.instant = Instant.ofEpochMilli(firesAt)
                fire(alarm)
                links++
                check(links <= ReminderRules.MAX_CHAIN_LINKS) { "cadeia longa demais" }
            }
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
