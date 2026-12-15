package com.moonglish.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.moonglish.app.data.progress.DailyProgressSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** De onde o widget lê os dados do aparelho. Nunca a rede. */
fun interface WidgetInputsSource {
    suspend fun read(): WidgetInputs
}

/**
 * Os dados guardados no aparelho: a primeira abertura concluída ([placementDone], do arquivo da abertura) e a
 * meta diária, da memória quando o app já a leu nesta abertura ([progressInMemory], mais nova que o arquivo,
 * que é gravado depois) e do arquivo nos outros casos ([progressOnDisk], nulo quando ilegível).
 */
class DeviceWidgetInputs(
    private val placementDone: suspend () -> Boolean,
    private val progressInMemory: () -> DailyProgressSnapshot?,
    private val progressOnDisk: suspend () -> DailyProgressSnapshot?,
) : WidgetInputsSource {
    override suspend fun read(): WidgetInputs {
        if (!placementDone()) return WidgetInputs(placementDone = false, progress = null)
        return WidgetInputs(placementDone = true, progress = progressInMemory() ?: progressOnDisk())
    }
}

/** O alarme da meia-noite do widget. */
interface WidgetMidnightAlarm {
    fun schedule(at: Instant)

    fun cancel()
}

/**
 * A meia-noite no `AlarmManager`: `setWindow` com `RTC`, inexato (janela de [WINDOW]) e sem acordar o celular.
 * Com a tela apagada, o sistema entrega o alarme quando o celular acorda, que é quando o aluno pode olhar a tela
 * inicial. Sem permissão nova e sem alarme exato.
 */
class AlarmWidgetMidnight(
    context: Context,
) : WidgetMidnightAlarm {
    private val context = context.applicationContext
    private val alarms: AlarmManager? = ContextCompat.getSystemService(this.context, AlarmManager::class.java)

    override fun schedule(at: Instant) {
        val manager = alarms ?: return
        val operation = pendingIntent(PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            manager.setWindow(AlarmManager.RTC, at.toEpochMilli(), WINDOW.toMillis(), operation)
        } catch (refused: RuntimeException) {
            // Limite de alarmes do sistema: o widget se atualiza na próxima abertura ou lição concluída.
        }
    }

    override fun cancel() {
        val operation = pendingIntent(PendingIntent.FLAG_NO_CREATE) ?: return
        alarms?.cancel(operation)
        operation.cancel()
    }

    private fun pendingIntent(flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, WidgetMidnightReceiver::class.java).setAction(WidgetMidnightReceiver.ACTION_MIDNIGHT),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        /** A janela mínima do Android 12 ou mais novo para alarme inexato. */
        val WINDOW: Duration = Duration.ofMinutes(10)

        private const val REQUEST_CODE = 4_103
    }
}

/**
 * Redesenha o widget da tela inicial (S-41) com os dados do aparelho ([inputs]), sem rede. Quem chama:
 * - a meta diária mudou ([watch]): lição concluída, meta mudada, resposta do servidor, meia-noite com o app aberto;
 * - a abertura do app e a volta à tela inicial ([com.moonglish.app.AppOpening]);
 * - o sistema ([MoonglishWidgetProvider]): widget adicionado, hora ou fuso mudados;
 * - a meia-noite no fuso do aluno ([WidgetMidnightReceiver]), pelo alarme que cada redesenho agenda.
 *
 * Sem widget na tela, não lê nada e tira o alarme da meia-noite. Antes do teste de nível o widget não depende do
 * dia, e também fica sem alarme. Um redesenho por vez; o dia é o do [clock] no fuso [zone] lido a cada vez.
 */
class WidgetUpdater(
    context: Context,
    private val inputs: WidgetInputsSource,
    private val scope: CoroutineScope,
    private val midnight: WidgetMidnightAlarm = AlarmWidgetMidnight(context),
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val timeoutMillis: Long = RECEIVER_TIMEOUT_MILLIS,
) {
    private val context = context.applicationContext
    private val renderer = WidgetRenderer(this.context)
    private val lock = Mutex()

    /**
     * Redesenha os widgets na tela; [done] é chamado sempre, uma vez, também quando passa de [timeoutMillis]
     * (o recebedor com `goAsync` termina dentro do prazo do sistema).
     */
    fun refresh(done: () -> Unit = {}) {
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMillis) { lock.withLock { redraw() } }
            } finally {
                done()
            }
        }
    }

    /** Redesenha a cada mudança de [changes] depois do valor atual (o de agora já está na tela ou vem pela abertura). */
    fun watch(changes: Flow<*>): Job = scope.launch { changes.drop(1).collect { refresh() } }

    /** O último widget saiu da tela: nada mais a redesenhar à meia-noite. */
    fun onAllRemoved() {
        midnight.cancel()
    }

    private suspend fun redraw() {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, MoonglishWidgetProvider::class.java))
        if (ids.isEmpty()) {
            midnight.cancel()
            return
        }
        val read =
            try {
                inputs.read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                WidgetInputs.UNREADABLE
            }
        val now = clock.instant()
        val zone = zone()
        val state = WidgetStateRules.stateOf(read, now, zone)
        manager.updateAppWidget(ids, renderer.render(state))
        if (state is WidgetState.Goal) midnight.schedule(WidgetStateRules.nextMidnight(now, zone)) else midnight.cancel()
    }

    companion object {
        /** Como no lembrete: o recebedor desiste antes dos 10 s do sistema. */
        const val RECEIVER_TIMEOUT_MILLIS: Long = 9_000L
    }
}
