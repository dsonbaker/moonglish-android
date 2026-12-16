package com.moonglish.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DailyProgressSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
 * - a meta diária ou a sequência mudou ([watch]): lição concluída, meta mudada, resposta do servidor, meia-noite
 *   com o app aberto;
 * - a abertura do app e a volta à tela inicial ([com.moonglish.app.AppOpening]);
 * - o sistema ([MoonglishWidgetProvider]): widget adicionado ou redimensionado, hora ou fuso mudados;
 * - a meia-noite no fuso do aluno ([WidgetMidnightReceiver]), pelo alarme que cada redesenho agenda.
 *
 * Pequeno ou médio pelo tamanho que o launcher dá ao widget ([WidgetSizeRules]): no Android 12 ou mais novo
 * ([responsiveLayouts]), os dois desenhos vão juntos e o launcher escolhe; antes dele, um desenho por widget,
 * pelas medidas do launcher (sem elas, o tamanho com que o widget entrou).
 *
 * Os widgets são os dos dois provedores ([WidgetProviders], spec adicionar-widget P5): "Meta de hoje" e "Meta e
 * sequência", com o mesmo desenho. Ids, remoção e o último widget fora da tela contam os dois juntos.
 *
 * Sem widget na tela, não lê nada e tira o alarme da meia-noite. Antes do teste de nível o widget não depende do
 * dia, e também fica sem alarme. Um redesenho por vez; o dia é o do [clock] no fuso [zone] lido a cada vez.
 *
 * Quem chama pode estar na thread principal ([scope] é o do processo): as conversas com o sistema (ids e medidas
 * dos widgets, `updateAppWidget`, o alarme) e a leitura dos dados rodam em [ioDispatcher].
 *
 * Os eventos `widget_added`, `widget_removed` e `widget_opened` saem por [presence], só com o consentimento. O
 * provedor é exportado (o launcher precisa chegar nele) e aceita aviso forjado: a remoção e o último widget fora
 * da tela são conferidos com os widgets que o sistema diz estarem na tela.
 */
class WidgetUpdater(
    context: Context,
    private val inputs: WidgetInputsSource,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val midnight: WidgetMidnightAlarm = AlarmWidgetMidnight(context),
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val timeoutMillis: Long = RECEIVER_TIMEOUT_MILLIS,
    private val presence: WidgetPresence = WidgetPresence(NoWidgetIds, WidgetEventSink.None),
    private val responsiveLayouts: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
) {
    private val context = context.applicationContext
    private val renderer = WidgetRenderer(this.context)
    private val lock = Mutex()

    /**
     * Redesenha os widgets na tela; [done] é chamado sempre, uma vez, também quando passa de [timeoutMillis]
     * (o recebedor com `goAsync` termina dentro do prazo do sistema). Um widget que o app ainda não tinha visto
     * sai como `widget_added`.
     */
    fun refresh(done: () -> Unit = {}) {
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMillis) {
                    val shown = lock.withLock { redraw() }
                    presence.onShown(shown)
                }
            } finally {
                done()
            }
        }
    }

    /**
     * A conta foi excluída (S-27): os widgets na tela mostram o estado de uma instalação nova ("Abra o Moonglish para
     * começar"), sem ler nada do aparelho nem da memória (que ainda tem a meta do aluno excluído), e o alarme da
     * meia-noite sai. Sem eventos e sem gravar os ids: o arquivo `widget` acabou de ser apagado. Espera o redesenho
     * terminar, até [timeoutMillis].
     */
    suspend fun showFreshInstall() {
        withTimeoutOrNull(timeoutMillis) {
            lock.withLock { withContext(ioDispatcher) { draw(fixed = WidgetInputs.FRESH_INSTALL) } }
        }
    }

    /** Redesenha a cada mudança de [changes] depois do valor atual (o de agora já está na tela ou vem pela abertura). */
    fun watch(changes: Flow<*>): Job = scope.launch { changes.drop(1).collect { refresh() } }

    /**
     * Redesenha quando a meta de hoje ou a sequência de [progress] mudam (as mesmas de Hoje e da Sequência): a
     * resposta do servidor pode mudar só a sequência.
     */
    fun watchProgress(progress: DailyProgressSource): Job =
        watch(combine(progress.today, progress.streak) { day, streak -> day to streak.current }.distinctUntilChanged())

    /**
     * O launcher mudou o tamanho do widget. No Android 12 ou mais novo ([responsiveLayouts]) os dois desenhos já
     * estão no widget e o launcher escolhe sozinho: nada a fazer, sem ler nada. Antes dele, redesenha pelas medidas
     * novas. [done] é chamado sempre, uma vez.
     */
    fun onResized(done: () -> Unit = {}) {
        if (responsiveLayouts) {
            done()
            return
        }
        refresh(done)
    }

    /**
     * O aviso de que o último widget saiu da tela (`APPWIDGET_DISABLED`): o alarme da meia-noite sai só se não
     * houver mesmo widget na tela, porque o aviso pode ser forjado. [done] é chamado sempre, uma vez.
     */
    fun onDisabled(done: () -> Unit = {}) {
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMillis) {
                    lock.withLock {
                        withContext(ioDispatcher) { if (widgetIds().isEmpty()) midnight.cancel() }
                    }
                }
            } finally {
                done()
            }
        }
    }

    /**
     * O aviso de que os widgets [ids] saíram da tela: `widget_removed` só para os que o app conhecia e que o
     * sistema já não mostra (um aviso forjado com ids quaisquer não conta). [done] é chamado sempre, uma vez.
     */
    fun onDeleted(
        ids: IntArray,
        done: () -> Unit = {},
    ) {
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMillis) {
                    val onScreen = withContext(ioDispatcher) { widgetIds() }
                    presence.onDeleted(ids, onScreen)
                }
            } finally {
                done()
            }
        }
    }

    /** Widgets restaurados de um backup com ids novos: os mesmos widgets, sem evento. */
    fun onRestored(
        oldIds: IntArray,
        newIds: IntArray,
        done: () -> Unit = {},
    ) {
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMillis) { presence.onRestored(oldIds, newIds) }
            } finally {
                done()
            }
        }
    }

    /**
     * O que o widget mostraria agora, com os mesmos dados do aparelho, o mesmo dia e o mesmo fuso do redesenho: a
     * prévia da folha S-42 (spec adicionar-widget, H1). Dado ilegível vira o estado inicial, como no widget. Lê em
     * [ioDispatcher], como o redesenho.
     */
    suspend fun currentState(): WidgetState = withContext(ioDispatcher) { WidgetStateRules.stateOf(readInputs(), clock.instant(), zone()) }

    /** O toque no widget ou no botão abriu o app ([com.moonglish.app.MainActivity]): `widget_opened`. */
    fun onOpened() {
        scope.launch { presence.onOpened() }
    }

    /**
     * Os ids dos widgets do Moonglish que o sistema mostra agora, dos dois provedores (vazio sem o serviço de
     * widgets). Chamada ao sistema.
     */
    private fun widgetIds(): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return WidgetProviders.ids(context, manager)
    }

    private suspend fun readInputs(): WidgetInputs =
        try {
            inputs.read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            WidgetInputs.UNREADABLE
        }

    /** Redesenha e devolve os ids dos widgets na tela, fora da thread de quem chamou ([ioDispatcher]). */
    private suspend fun redraw(): IntArray = withContext(ioDispatcher) { draw() }

    /** Desenha com [fixed] no lugar dos dados do aparelho quando ele vem. */
    private suspend fun draw(fixed: WidgetInputs? = null): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        val ids = widgetIds()
        if (ids.isEmpty()) {
            midnight.cancel()
            return ids
        }
        val read = fixed ?: readInputs()
        val now = clock.instant()
        val zone = zone()
        val state = WidgetStateRules.stateOf(read, now, zone)
        val largeFont = renderer.isLargeFont()
        if (responsiveLayouts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.updateAppWidget(ids, renderer.renderResponsive(state, largeFont))
        } else {
            // Sem as medidas do launcher, cada widget fica no tamanho com que entrou (o do provedor dele).
            WidgetSize.entries.forEach { entered ->
                WidgetProviders.ids(context, manager, entered).forEach { id ->
                    val size = WidgetSizeRules.sizeFromOptions(manager.getAppWidgetOptions(id), context.resources, unknown = entered)
                    manager.updateAppWidget(id, renderer.renderFor(size, state, largeFont))
                }
            }
        }
        if (state is WidgetState.Goal) midnight.schedule(WidgetStateRules.nextMidnight(now, zone)) else midnight.cancel()
        return ids
    }

    /** Sem eventos: nenhum id guardado (testes que não tratam deles). */
    private object NoWidgetIds : WidgetIdsStore {
        override suspend fun read(): Set<Int>? = emptySet()

        override suspend fun write(ids: Set<Int>) = Unit
    }

    companion object {
        /** Como no lembrete: o recebedor desiste antes dos 10 s do sistema. */
        const val RECEIVER_TIMEOUT_MILLIS: Long = 9_000L
    }
}
