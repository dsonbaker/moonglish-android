package com.moonglish.app.data.reminder

import com.moonglish.app.analytics.ReminderEventSink
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.progress.GoalDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * O lembrete diário no aparelho (spec do Progresso diário H6 e H8; regras em [ReminderRules]).
 *
 * - Estado guardado em [store] na hora de cada mudança; [state] é o que as telas leem.
 * - Agendamento local ([scheduler]): ligar agenda o próximo horário, mudar o horário reagenda, desligar
 *   cancela. A abertura do app, o celular reiniciado e a hora ou o fuso mudados agendam de novo
 *   ([reschedule]). Nada vai à rede: o lembrete sai sem internet.
 * - O alarme ([onAlarm]) manda no máximo 1 notificação por dia e nenhuma no dia em que a meta já foi
 *   cumprida ([goalMet], o progresso guardado no aparelho); em todo caso agenda o dia seguinte.
 * - O aviso na bandeja perde o sentido (lembrete novo, H3 e R1.5): sai quando a meta de hoje é cumprida, por
 *   qualquer caminho ([goalMetToday]: lição concluída no app, sincronização, meta mudada), e sozinho na
 *   meia-noite do fuso do celular (o prazo vai com ele, [ReminderRules.untilEndOfDay]). Um aviso de outro
 *   dia que ainda esteja lá (hora ou fuso mudados) sai na abertura e no reagendamento.
 * - O texto (lembrete novo, H2) é escolhido na hora do alarme entre os 18 modelos ([ReminderChoice]), com o
 *   que já está no celular: a próxima lição ([rememberNextLesson]) e o andamento do dia ([dayProgress]). O
 *   histórico de 7 dias fica no [store], só no aparelho, e o que passou da janela sai na leitura ([load]), com
 *   o lembrete ligado ou desligado (spec, seção 8). Desligar não apaga o histórico: quem desliga e religa não
 *   recebe de novo o modelo nem o texto de ontem (critério "Variação", R1.4).
 * - Eventos ([events]) só com o consentimento e sem dado pessoal: `reminder_shown` e `reminder_opened` levam
 *   só o id do modelo, nunca o texto montado nem a redução.
 *
 * O dia é a data no fuso do celular ([zone], lido a cada vez, e [clock]). Tudo que grava roda em [scope].
 */
class ReminderRepository(
    private val store: ReminderStore,
    private val scheduler: ReminderScheduler,
    private val notifier: ReminderNotifier,
    private val access: NotificationAccess,
    private val events: ReminderEventSink,
    private val goalMet: suspend (LocalDate) -> Boolean,
    /** Monta título e texto de cada modelo (no app, do `strings.xml`). */
    private val texts: ReminderTextRenderer,
    private val scope: CoroutineScope,
    /** Lições feitas e meta do dia, do que está guardado no aparelho; nulo quando não dá para saber. */
    private val dayProgress: suspend (LocalDate) -> ReminderDayProgress? = { null },
    /** O sorteio entre os modelos válidos (P4: chance igual); injetável para o teste. */
    private val random: Random = Random.Default,
    /**
     * O dia e se a meta dele está cumprida, a cada mudança do progresso do dia (o mesmo que [goalMet] lê).
     * Quando chega um dia cumprido, o aviso do lembrete sai da bandeja. O dia vai junto para a meta de hoje
     * cumprida chegar mesmo depois da de ontem cumprida, num processo que passou da meia-noite: só o `true`
     * seria igual ao anterior e não chegaria.
     */
    private val goalMetToday: Flow<GoalDay> = emptyFlow(),
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /**
     * Quanto o trabalho de um recebedor ([handleAlarm], [handleReschedule]) pode durar: o `goAsync` dá uns
     * 10 s antes de o sistema tratar o app como travado.
     */
    private val receiverTimeoutMillis: Long = RECEIVER_TIMEOUT_MILLIS,
) {
    private val lock = Any()
    private val _state = MutableStateFlow(ReminderState())
    val state: StateFlow<ReminderState> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private val loaded = CompletableDeferred<Unit>()
    private val writeLock = Mutex()

    /** Postar o aviso e tirá-lo da bandeja não se cruzam: a meta cumprida no meio do alarme ainda tira o aviso. */
    private val noticeLock = Mutex()

    /** O que mudou antes de o arquivo ser lido: vale por cima do guardado. */
    private val beforeLoad = mutableListOf<(ReminderState) -> ReminderState>()

    /** Lê o que ficou guardado e agenda o lembrete de novo (uma vez por processo). */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            load()
            dismissOtherDay()
            reschedule()
        }
        scope.launch {
            goalMetToday.distinctUntilChanged().filter { it.met }.collect { dismissIfGoalMet() }
        }
    }

    /** Hoje no fuso do celular. */
    fun today(): LocalDate = clock.instant().atZone(zone()).toLocalDate()

    private fun nowTime(): LocalTime = clock.instant().atZone(zone()).toLocalTime()

    /**
     * A hora que a S-21 e a S-20 propõem: a guardada, senão a sugerida da 2ª conclusão, senão a de agora
     * arredondada ([ReminderRules.proposedTime]).
     */
    fun proposedTime(): LocalTime = ReminderRules.proposedTime(_state.value, nowTime())

    /**
     * Uma lição concluída (S-11): conta para o card da 2ª conclusão. Devolve a hora sugerida quando o card
     * abre nesta conclusão, ou nula.
     */
    fun recordCompletion(): LocalTime? {
        val now = nowTime()
        val today = today()
        val before = _state.value
        val next = update { ReminderRules.onCompletion(it, now, today) }
        return if (before.offer != OfferStage.CARD && next.offer == OfferStage.CARD) next.suggestedOrNull else null
    }

    /** "Agora não" no card ou a S-21 fechada sem ativar, vindo de [source] (só o card e a oferta única contam). */
    fun decline(source: ReminderSource) {
        if (source == ReminderSource.SETTINGS) return
        val today = today()
        update { ReminderRules.decline(it, today) }
    }

    /** O aluno saiu da S-11 com o card sem resposta: recusa, como "Agora não" (L28). */
    fun onCardLeft() {
        if (_state.value.offer != OfferStage.CARD) return
        val today = today()
        update { ReminderRules.leftCard(it, today) }
    }

    /** A oferta única apareceu na página "Meta do dia cumprida" de hoje. */
    fun onReofferShown() {
        val today = today()
        update { ReminderRules.reofferShown(it, today) }
    }

    /** "Ativar lembrete" guardou a hora antes do pedido de permissão (estados.md seção 12). */
    fun saveTime(time: LocalTime) {
        update { it.copy(time = time.toStored()) }
    }

    /** O app vai pedir POST_NOTIFICATIONS: daí em diante, negado é bloqueado. */
    fun onPermissionAsked() {
        update { it.copy(permissionAsked = true) }
    }

    /**
     * O toque em "Ativar lembrete" terminou com a permissão negada, com ou sem o pedido na tela (L5): as
     * ofertas acabam (Q7) e `reminder_permission_denied` sai.
     */
    fun onPermissionDenied(source: ReminderSource) {
        update { ReminderRules.permissionDenied(it) }
        emit(ReminderEvents.REMINDER_PERMISSION_DENIED, mapOf(ReminderEvents.PROP_SOURCE to source.event))
    }

    /**
     * Liga o lembrete às [time] e agenda o próximo horário. `false` se o sistema recusou o agendamento: o
     * lembrete continua desligado e nada é gravado (S-20, estado de erro).
     */
    fun enable(
        time: LocalTime,
        source: ReminderSource,
    ): Boolean {
        val today = today()
        val current = _state.value
        if (!scheduler.schedule(nextAt(time, current.lastSentOn))) return false
        update { ReminderRules.enable(it, time, today) }
        emit(
            ReminderEvents.REMINDER_ENABLED,
            mapOf(ReminderEvents.PROP_SOURCE to source.event, ReminderEvents.PROP_TIME_BAND to ReminderRules.timeBand(time)),
        )
        return true
    }

    /**
     * Desliga na hora, sem confirmação, e cancela o agendamento (S-20). O histórico dos avisos fica: ligado de
     * novo, o lembrete não repete o modelo nem o texto de ontem. Ele não cresce com o lembrete desligado e sai
     * aos poucos, pela janela de 7 dias da leitura ([load]), como pede a seção 8 da spec.
     */
    fun disable() {
        val current = _state.value
        if (!current.enabled) return
        val days = ReminderRules.daysEnabled(current, today())
        scheduler.cancel()
        update { it.copy(enabled = false) }
        emit(ReminderEvents.REMINDER_DISABLED, mapOf(ReminderEvents.PROP_DAYS_ENABLED to days))
    }

    /** Muda o horário e reagenda na hora; `false` se o sistema recusou (o horário antigo continua). */
    fun changeTime(time: LocalTime): Boolean {
        val current = _state.value
        if (!current.enabled) {
            saveTime(time)
            return true
        }
        if (!scheduler.schedule(nextAt(time, current.lastSentOn))) return false
        update { it.copy(time = time.toStored()) }
        return true
    }

    /**
     * O app viu o celular bloqueando as notificações com o lembrete ligado: desliga e cancela o alarme, sem
     * `reminder_disabled` (L11). Na volta com a permissão dada, ele aparece desligado (estados.md seção 11).
     *
     * Na abertura a frio, a tela pode chamar antes de o guardado ser lido (04f): a mudança vale por cima
     * dele quando chegar ([load]), e o alarme é cancelado depois da leitura, se o lembrete ficou desligado.
     */
    fun onBlocked() {
        val wasLoaded = loaded.isCompleted
        if (wasLoaded && !_state.value.enabled) return
        update(ReminderRules::offByBlock)
        if (wasLoaded) {
            scheduler.cancel()
        } else {
            scope.launch {
                loaded.await()
                if (!_state.value.enabled) scheduler.cancel()
            }
        }
    }

    /**
     * O celular voltou a permitir as notificações: o aviso de bloqueado some e o lembrete fica desligado.
     * Antes de o guardado ser lido, vale por cima dele, como em [onBlocked].
     */
    fun onAllowed() {
        if (loaded.isCompleted && !_state.value.blockedOff) return
        update { if (it.blockedOff) it.copy(blockedOff = false) else it }
    }

    /** O toque na notificação abriu o app (`reminder_opened`, com o id do modelo que saiu). */
    fun onNotificationOpened(template: String) {
        emit(ReminderEvents.REMINDER_OPENED, mapOf(ReminderEvents.PROP_TEMPLATE to template))
    }

    /** A redução da próxima lição de Hoje, para os modelos com dado; nula quando o feed não sabe. */
    fun rememberNextLesson(reduction: NextLessonReduction?) {
        if (_state.value.nextReduction == reduction) return
        update { it.copy(nextReduction = reduction) }
    }

    /** O alarme, do recebedor: roda [onAlarm] e avisa [done] no fim, com sucesso, falha ou estouro de [receiverTimeoutMillis]. */
    fun handleAlarm(
        scheduledAt: Instant?,
        done: () -> Unit,
    ) {
        forReceiver(done) { onAlarm(scheduledAt) }
    }

    /** Celular reiniciado, app atualizado, hora ou fuso mudados: agenda de novo e avisa [done], como [handleAlarm]. */
    fun handleReschedule(done: () -> Unit) {
        forReceiver(done) {
            start()
            loaded.await()
            dismissOtherDay()
            reschedule()
        }
    }

    /**
     * Roda [work] para um recebedor com `goAsync`: passou de [receiverTimeoutMillis], desiste (o próximo
     * alarme, a próxima abertura ou o próximo reinício agendam de novo). [done] é chamado sempre, uma vez.
     */
    private fun forReceiver(
        done: () -> Unit,
        work: suspend () -> Unit,
    ) {
        scope.launch {
            try {
                withTimeoutOrNull(receiverTimeoutMillis) { work() }
            } finally {
                done()
            }
        }
    }

    /**
     * O alarme do dia de [scheduledAt] tocou: a notificação sai se o lembrete está ligado, nenhuma saiu hoje,
     * a meta de hoje não foi cumprida e o celular deixa; depois o próximo dia fica agendado, no horário.
     *
     * Um alarme que toca antes de [scheduledAt] não mostra nada e só agenda o alarme único (L29): é um elo
     * intermediário da cadeia da 04e que ficou pendente no celular de quem atualizou (o alarme único nunca
     * toca antes do horário).
     */
    suspend fun onAlarm(scheduledAt: Instant?) {
        start()
        loaded.await()
        val current = _state.value
        if (!current.enabled) return
        if (scheduledAt != null && clock.instant().isBefore(scheduledAt)) {
            reschedule()
            return
        }
        noticeLock.withLock {
            // O relógio e o fuso lidos uma vez, dentro da trava: o dia do aviso e o prazo dele na bandeja saem da
            // mesma leitura. Um alarme exatamente na meia-noite não grava o dia N com o prazo do dia N + 1.
            val now = clock.instant()
            val zone = zone()
            val today = now.atZone(zone).toLocalDate()
            val scheduledDate = scheduledAt?.atZone(zone)?.toLocalDate() ?: today
            // Lido de novo dentro da trava: um aviso que saiu enquanto ela esperava conta para o 1 por dia.
            val state = _state.value
            // Sem saber, o aviso não sai: melhor nenhum do que um no dia já cumprido.
            val met = goalMetOrUnknown(today)
            val decision = ReminderRules.decide(state, today, scheduledDate, met, access.allowed())
            val timeout = ReminderRules.untilEndOfDay(now, zone)
            if (decision == AlarmDecision.SEND) {
                val message = messageFor(state, today)
                if (notifier.post(message, timeout)) {
                    update { ReminderRules.sent(it, today, message) }
                    emit(ReminderEvents.REMINDER_SHOWN, mapOf(ReminderEvents.PROP_TEMPLATE to message.template.id))
                }
            }
        }
        reschedule()
    }

    /** O modelo e o texto de hoje, só com o que está no celular: a próxima lição e o andamento do dia. */
    private suspend fun messageFor(
        state: ReminderState,
        today: LocalDate,
    ): ReminderMessage {
        val inputs = ReminderInputs(lesson = state.nextReduction, progress = dayProgressOrNull(today))
        return ReminderChoice.choose(inputs, state.history, today, texts, random)
    }

    /** O andamento de [date]; nulo quando a leitura falha (os modelos 08 a 10 ficam de fora). */
    private suspend fun dayProgressOrNull(date: LocalDate): ReminderDayProgress? =
        try {
            dayProgress(date)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }

    /** A meta de hoje foi cumprida ([goalMetToday]): o aviso do lembrete sai da bandeja, se estiver lá. */
    private suspend fun dismissIfGoalMet() {
        noticeLock.withLock {
            // Conferido no mesmo progresso que o alarme lê; na dúvida, o aviso sai.
            if (goalMetOrUnknown(today())) cancelNotice()
        }
    }

    /**
     * O aviso que saiu num dia que não é hoje no fuso de agora (hora ou fuso mudados depois dele) já passou
     * da meia-noite do aluno: sai da bandeja. Sem efeito quando o sistema já o tirou.
     */
    private suspend fun dismissOtherDay() {
        noticeLock.withLock {
            val sentOn = _state.value.lastSentOn ?: return
            if (sentOn != today().toString()) cancelNotice()
        }
    }

    /**
     * Tira o aviso da bandeja. Uma falha do sistema ao tirar não vaza: ela encerraria a coleta da meta pelo
     * resto do processo (e, com ela, o escopo) ou pularia o reagendamento da abertura. O aviso fica até a
     * próxima meta cumprida, a próxima abertura ou o prazo dele, na meia-noite. O cancelamento passa.
     */
    private fun cancelNotice() {
        try {
            notifier.cancel()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Sem registro: a falha não traz nada que ajude e o aviso ainda sai sozinho na meia-noite.
        }
    }

    /** A meta de [date] cumprida; `true` quando a leitura falha (o aviso não sai, ou sai da bandeja). */
    private suspend fun goalMetOrUnknown(date: LocalDate): Boolean =
        try {
            goalMet(date)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            true
        }

    /** O horário do próximo lembrete às [time], hoje ou amanhã, a partir de agora: o do alarme único (L29). */
    private fun nextAt(
        time: LocalTime,
        lastSentOn: String?,
    ): Instant = ReminderRules.nextTrigger(clock.instant(), zone(), time, lastSentOn)

    /** Agenda o alarme único do lembrete ligado, no horário, ou cancela o desligado. */
    suspend fun reschedule() {
        loaded.await()
        val current = _state.value
        val time = current.timeOrNull
        if (!current.enabled || time == null) {
            scheduler.cancel()
            return
        }
        scheduler.schedule(nextAt(time, current.lastSentOn))
    }

    /**
     * Lê o guardado, uma vez por processo. Um card ainda sem resposta no arquivo é de um processo que morreu
     * com a S-11 na tela: conta como recusa ([ReminderRules.orphanCard], L28), antes das mudanças deste
     * processo (o card desta abertura vem por cima, em [beforeLoad]).
     */
    private suspend fun load() {
        val read = store.read()
        val today = today()
        // O histórico de 7 dias também fica dentro da janela quando nenhum aviso sai (lembrete desligado ou meta
        // cumprida todo dia): o que passou dela sai aqui, e a gravação abaixo leva a poda ao arquivo.
        val stored = ReminderRules.withinWindow(ReminderRules.orphanCard(read, today), today)
        val pending: List<(ReminderState) -> ReminderState>
        synchronized(lock) {
            pending = beforeLoad.toList()
            beforeLoad.clear()
            _state.value = pending.fold(stored) { state, change -> change(state) }
            loaded.complete(Unit)
        }
        if (pending.isNotEmpty() || stored != read) persist()
    }

    private fun update(change: (ReminderState) -> ReminderState): ReminderState {
        val next =
            synchronized(lock) {
                if (!loaded.isCompleted) beforeLoad += change
                val changed = change(_state.value)
                _state.value = changed
                changed
            }
        persist()
        return next
    }

    private fun persist() {
        scope.launch {
            if (!loaded.isCompleted) return@launch
            writeLock.withLock { store.write(_state.value) }
        }
    }

    private fun emit(
        event: String,
        properties: Map<String, Any>,
    ) {
        scope.launch { events.capture(event, properties) }
    }

    companion object {
        /** Abaixo dos 10 s que o sistema dá a um recebedor com `goAsync`. */
        const val RECEIVER_TIMEOUT_MILLIS: Long = 9_000L
    }
}
