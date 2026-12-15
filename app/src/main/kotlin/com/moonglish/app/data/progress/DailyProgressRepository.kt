package com.moonglish.app.data.progress

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.ProgressEvents
import com.moonglish.app.data.completions.CompletionListener
import com.moonglish.app.data.completions.PendingCompletion
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonCompletionDto
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Onde a lição entrega cada conclusão para a meta do dia (S-11): devolve na hora o "2 de 3" ou a "Meta
 * do dia cumprida", calculados no aparelho, com ou sem rede. Nulo quando não há meta para mostrar
 * (prévias e testes de tela).
 */
fun interface DailyGoalRecorder {
    fun recordCompletion(completion: DayCompletion): DailyGoalOutcome?

    companion object {
        val None: DailyGoalRecorder = DailyGoalRecorder { null }
    }
}

/**
 * A página "Meta do dia cumprida" do feed de Hoje, logo depois da lição [lessonId] que cumpriu a meta
 * (estados.md seção 5). Até [released], é o fim do feed (Q2); "Mais uma lição" libera o resto do dia.
 */
data class GoalStopPage(
    val lessonId: String,
    val released: Boolean = false,
)

/** O que Hoje e Conta leem e mudam da meta diária. */
interface DailyProgressSource {
    /** A meta de hoje no fuso do celular, com os números do aparelho até o servidor responder. */
    val today: StateFlow<DailyGoalProgress>

    /** A página "Meta do dia cumprida" de hoje, quando a meta foi cumprida numa lição neste processo. */
    val goalStop: StateFlow<GoalStopPage?>

    /** Lê o que ficou guardado e começa a conversar com o servidor (uma vez por processo). */
    fun start()

    /** Recalcula "hoje" (a volta ao app pode ter passado da meia-noite ou trocado o fuso). */
    fun refresh()

    /**
     * "Meta diária" em Conta: vale na hora, com ou sem rede (H1). Devolve a sequência nova quando a meta
     * baixou para um valor já alcançado hoje e o dia passou a contar, para a confirmação da Conta (estados.md
     * seção 10, PD-02-02); senão, nula.
     */
    fun setDailyGoal(goal: Int): Int?

    /** "Mais uma lição": o feed segue depois da página "Meta do dia cumprida". */
    fun releaseGoalStop()

    /** A sequência de hoje (S-05, S-11, S-16), com os números do aparelho até o servidor responder. */
    val streak: StateFlow<StreakSummary>

    /** O aviso desta abertura (congelamento usado ou sequência recomeçada), até ser fechado. */
    val notice: StateFlow<StreakNotice?>

    /** Como foi a última conversa com o servidor: a S-16 avisa quando os números são da última vez. */
    val syncState: StateFlow<ProgressSyncState>

    /**
     * Os totais da S-07 (XP da semana e total, lições concluídas, reduções entendidas) da última resposta do
     * servidor, guardados no aparelho; nulos enquanto o aparelho não tem nenhum.
     */
    val totals: StateFlow<ProgressTotals?>

    /** Busca o progresso de novo (S-16 e S-07 abertas e "Tentar de novo"). */
    fun refreshFromServer()

    /** O app voltou para a frente: é uma abertura nova, com o progresso buscado de novo e o aviso dela. */
    fun reopen()

    /** O aviso apareceu: ele não volta, e o evento dele sai agora (L6). */
    fun onNoticeShown(notice: StreakNotice)

    /** "Fechar aviso", "Ver sequência" ou a página trocada: o aviso sai da tela. */
    fun dismissNotice()

    companion object {
        /** Sem meta: prévias e testes de tela que não tratam dela. */
        val None: DailyProgressSource =
            object : DailyProgressSource {
                override val today: StateFlow<DailyGoalProgress> = MutableStateFlow(DailyGoalProgress.NEW_LEARNER)
                override val goalStop: StateFlow<GoalStopPage?> = MutableStateFlow(null)
                override val streak: StateFlow<StreakSummary> = MutableStateFlow(StreakSummary.NEW_LEARNER)
                override val notice: StateFlow<StreakNotice?> = MutableStateFlow(null)
                override val syncState: StateFlow<ProgressSyncState> = MutableStateFlow(ProgressSyncState.FRESH)
                override val totals: StateFlow<ProgressTotals?> = MutableStateFlow(null)

                override fun start() = Unit

                override fun refresh() = Unit

                override fun setDailyGoal(goal: Int): Int? = null

                override fun releaseGoalStop() = Unit

                override fun refreshFromServer() = Unit

                override fun reopen() = Unit

                override fun onNoticeShown(notice: StreakNotice) = Unit

                override fun dismissNotice() = Unit
            }
    }
}

/** A última conversa com o servidor, para a S-16 (estados.md seção 8). */
enum class ProgressSyncState {
    /** Pedido a caminho (ou ainda não feito): os números da última vez, sem aviso. */
    LOADING,

    /** Os números são os do servidor. */
    FRESH,

    /** O servidor não respondeu: "Não deu para atualizar", com "Tentar de novo". */
    FAILED,

    /** Sem rede: "Sem internet", com os números do aparelho. */
    OFFLINE,
}

/**
 * Meta diária e dia do aluno no aparelho (spec do Progresso diário H1 a H3 e H8; contrato `getProgress`,
 * `updateProgressSettings` e a conclusão com `local_date`).
 *
 * - Cálculo local ([DailyGoalRules]): o dia é a data no fuso do celular ([zone], lido a cada vez, e
 *   [clock]); cada lição conta uma vez por dia; a meta mudada vale na hora e nunca tira um dia cumprido;
 *   a conclusão sem rede conta no dia em que foi feita.
 * - Servidor como fonte: a resposta de cada conclusão ([onCompletionSent]) e do progresso troca os
 *   números do aparelho; descer não anima (a tela decide, [DailyGoalRules.countChange]).
 * - Rede ([start]): na abertura e sempre que a rede volta, envia a meta que ficou na fila (com
 *   `changed_at`) ou busca o progresso; depois, se o fuso do celular for diferente do `timezone` do
 *   servidor, envia o fuso. A meta mudada com rede vai na hora, sem `changed_at`.
 * - `daily_goal_met` sai uma vez por dia, pelo [events] (que só envia com consentimento), sem dado
 *   pessoal: a meta, as lições do dia e a origem.
 * - Conclusão órfã: a lição entra na meta antes de entrar na fila de envio. Se o processo morre entre as
 *   duas gravações, a conclusão guardada aqui nunca seria confirmada. Na abertura ([load]), as não
 *   confirmadas que ficaram de outra abertura e não estão em [queuedCompletionKeys] (a fila de envio)
 *   saem: não somam no dia nem seguram o ajuste ao servidor.
 *
 * - Sequência (ticket 03, [StreakRules]): a última do servidor (do progresso ou da conclusão) mais os dias
 *   fechados no aparelho depois dela. `streak_extended` sai junto com o `daily_goal_met` de hoje.
 * - Aviso da abertura ([StreakNotices]): cada abertura ([start], [reopen]) espera a resposta do progresso
 *   por até [NOTICE_WAIT_MILLIS]; sem ela (sem rede, falha ou demora), vale o cálculo do aparelho. O aviso
 *   escolhido fica em [notice] até ser fechado; quando ele aparece ([onNoticeShown]), os ids e os dias dele
 *   ficam guardados e o evento sai (L6), uma vez.
 * - Totais da S-07 (ticket 06, [ProgressTotalsRules]): o XP da semana e o total, as lições concluídas e as
 *   reduções entendidas da última resposta do progresso ficam guardados e saem em [totals]; o XP de outra
 *   semana aparece como 0 até a resposta seguinte.
 *
 * Tudo roda em [scope], o escopo do processo; o que muda é gravado em [store] na hora.
 */
class DailyProgressRepository(
    private val store: DailyProgressStore,
    private val remote: ProgressRemote,
    private val events: AnalyticsEvents,
    private val scope: CoroutineScope,
    private val isOnline: () -> Boolean,
    /**
     * As chaves das conclusões que esperam o servidor na fila de envio (gravadas no arquivo ou, se o
     * disco falhou, ainda em memória). Lidas uma vez, na abertura, para achar as conclusões órfãs.
     */
    private val queuedCompletionKeys: suspend () -> Set<String>,
    private val online: Flow<Boolean> = emptyFlow(),
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /** Recalcula "hoje" à meia-noite com o app aberto; os testes com relógio fixo desligam. */
    private val watchMidnight: Boolean = true,
) : DailyProgressSource,
    DailyGoalRecorder,
    CompletionListener {
    private val lock = Any()
    private val snapshot = MutableStateFlow(DailyProgressSnapshot())
    private var stop: Pair<LocalDate, GoalStopPage>? = null
    private var mutatedBeforeLoad = false

    @Volatile
    private var loaded = false

    /** Conclusões confirmadas ou recusadas antes de o arquivo ser lido: valem para as guardadas nele. */
    private val settledBeforeLoad = mutableMapOf<String, Boolean>()
    private val started = AtomicBoolean(false)
    private val syncLock = Mutex()
    private val writeLock = Mutex()

    /** Conta as conclusões confirmadas: uma resposta de progresso pedida antes de uma delas é velha para hoje. */
    private val confirmations = AtomicInteger(0)

    /**
     * Conta as metas gravadas fora daqui ([onServerProgress], a S-04): uma resposta de progresso pedida antes de
     * uma delas é velha inteira (a meta e os números), e a resposta da meta gravada já valeu (02g, M3).
     */
    private val goalConfirmations = AtomicInteger(0)

    private val _today = MutableStateFlow(DailyGoalProgress.NEW_LEARNER)
    override val today: StateFlow<DailyGoalProgress> = _today.asStateFlow()

    private val _todayGoalMet = MutableStateFlow<Pair<LocalDate, Boolean>?>(null)

    /**
     * Se a meta de hoje está cumprida, com o dia em que vale (nulo antes da primeira conta). O lembrete tira o
     * aviso da bandeja quando ela passa a cumprida (lembrete novo, H3). O [today] sozinho não serve para isso:
     * num processo que passou da meia-noite com a meta de ontem cumprida, a de hoje cumprida pode ter os mesmos
     * números, e o `StateFlow` não emite um valor igual ao anterior. Com o dia junto, o sinal de hoje é outro.
     */
    val todayGoalMet: StateFlow<Pair<LocalDate, Boolean>?> = _todayGoalMet.asStateFlow()

    private val _goalStop = MutableStateFlow<GoalStopPage?>(null)
    override val goalStop: StateFlow<GoalStopPage?> = _goalStop.asStateFlow()

    private val _streak = MutableStateFlow(StreakSummary.NEW_LEARNER)
    override val streak: StateFlow<StreakSummary> = _streak.asStateFlow()

    private val _notice = MutableStateFlow<StreakNotice?>(null)
    override val notice: StateFlow<StreakNotice?> = _notice.asStateFlow()

    private val _syncState = MutableStateFlow(ProgressSyncState.LOADING)
    override val syncState: StateFlow<ProgressSyncState> = _syncState.asStateFlow()

    private val _totals = MutableStateFlow<ProgressTotals?>(null)
    override val totals: StateFlow<ProgressTotals?> = _totals.asStateFlow()

    /** O aviso desta abertura já foi escolhido (ou nenhum). */
    private var noticeDecided = false

    /** O aviso escolhido e o que ele leva junto, até aparecer. */
    private var pendingNotice: NoticeChoice? = null

    /** O que está guardado agora (para testes e para o envio). */
    val current: DailyProgressSnapshot get() = snapshot.value

    /**
     * O que está na memória, depois de o arquivo ser lido nesta abertura ([start]); nulo antes disso. O widget
     * (S-41) lê daqui, mais novo que o arquivo, que é gravado depois de cada mudança.
     */
    val loadedSnapshot: DailyProgressSnapshot? get() = snapshot.value.takeIf { loaded }

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            load()
            if (watchMidnight) launch { refreshAtMidnight() }
            launch { waitForNotice() }
            online.collect { if (it) sync() else markOffline() }
        }
    }

    override fun refresh() = publish()

    override fun reopen() {
        synchronized(lock) { if (_notice.value == null) noticeDecided = false }
        publish()
        if (!loaded) return
        scope.launch { waitForNotice() }
        refreshFromServer()
    }

    override fun refreshFromServer() {
        if (isOnline()) scope.launch { sync() } else markOffline()
    }

    /**
     * A resposta da meta gravada fora daqui (a S-04 do Teste de nível, com a primeira abertura concluída): a
     * meta escolhida e os números do servidor passam a valer, como numa resposta de [sync]. Um `GET /v1/progress`
     * (ou o envio do fuso) pedido antes desta resposta e chegado depois dela é descartado ([goalConfirmations]).
     */
    fun onServerProgress(progress: ProgressDto) {
        goalConfirmations.incrementAndGet()
        applyProgress(progress, includeToday = true)
    }

    override fun onNoticeShown(notice: StreakNotice) {
        synchronized(lock) {
            val choice = pendingNotice?.takeIf { it.notice == notice } ?: return
            pendingNotice = null
            val current = snapshot.value
            // Antes da gravação, como o daily_goal_met: assim o evento segue o consentimento de agora.
            val (event, properties) = StreakNotices.event(notice)
            events.capture(event, properties)
            set(
                current.copy(
                    shownNotices = current.shownNotices + choice.ids,
                    shownNoticeDates = current.shownNoticeDates + choice.dates,
                ),
            )
        }
        persist()
    }

    override fun dismissNotice() {
        synchronized(lock) {
            _notice.value = null
            pendingNotice = null
        }
    }

    override fun recordCompletion(completion: DayCompletion): DailyGoalOutcome {
        val outcome =
            synchronized(lock) {
                val date = todayDate()
                val before = snapshot.value
                val (next, dayOutcome) = DailyGoalRules.recordCompletion(before, completion)
                val result =
                    dayOutcome.copy(
                        streak = StreakRules.compute(next, date).summary.current,
                        streakBefore = StreakRules.compute(before, date).summary.current,
                    )
                var updated = next
                if (result.metNow) {
                    if (completion.localDate == date) stop = completion.localDate to GoalStopPage(completion.lessonId)
                    updated =
                        goalMetEvent(updated, completion.localDate, result.goal, result.completedToday, ProgressEvents.SOURCE_LESSON)
                }
                set(updated)
                result
            }
        persist()
        return outcome
    }

    override fun setDailyGoal(goal: Int): Int? {
        if (goal !in DailyGoalRules.GOAL_OPTIONS) return null
        val connected = isOnline()
        val streakIfMet =
            synchronized(lock) {
                val current = snapshot.value
                if (goal == current.dailyGoal && current.pendingGoal == null) return null
                val date = todayDate()
                val (changed, metNow) = DailyGoalRules.changeGoal(current, goal, date)
                val changedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS).toString()
                var next = changed.copy(pendingGoal = PendingGoalChange(goal = goal, changedAt = changedAt, queued = !connected))
                if (metNow) {
                    val completed = DailyGoalRules.dayProgress(next, date).completed
                    next = goalMetEvent(next, date, goal, completed, ProgressEvents.SOURCE_GOAL_CHANGE)
                }
                set(next)
                if (metNow) StreakRules.compute(next, date).summary.current else null
            }
        persist()
        if (connected) scope.launch { sync() }
        return streakIfMet
    }

    override fun releaseGoalStop() {
        synchronized(lock) {
            val (date, page) = stop ?: return
            stop = date to page.copy(released = true)
        }
        publish()
    }

    override fun onCompletionSent(
        completion: PendingCompletion,
        result: LessonCompletionDto,
    ) {
        confirmations.incrementAndGet()
        synchronized(lock) {
            if (!loaded) settledBeforeLoad[completion.idempotencyKey] = true
            val current = snapshot.value
            val day = result.day
            val date = day?.date ?: completion.localDate
            var next =
                current.copy(
                    completions =
                        current.completions.map {
                            if (it.idempotencyKey == completion.idempotencyKey) it.copy(confirmed = true, date = date ?: it.date) else it
                        },
                )
            if (day != null) next = DailyGoalRules.applyServerDay(next, ServerDay(day.date, day.lessonsCompleted, day.goalMet))
            // A sequência da conclusão é a de agora no servidor: vale como base quando o dia dela é hoje.
            val streak = result.streak
            if (streak != null && day != null && day.date == todayDate().toString()) {
                next = next.copy(streak = StreakRules.stored(streak, day))
            }
            set(DailyGoalRules.prune(next, todayDate()))
        }
        persist()
    }

    override fun onCompletionDropped(completion: PendingCompletion) {
        synchronized(lock) {
            if (!loaded) settledBeforeLoad[completion.idempotencyKey] = false
            val current = snapshot.value
            set(current.copy(completions = current.completions.filterNot { it.idempotencyKey == completion.idempotencyKey }))
        }
        persist()
    }

    /**
     * Abertura e rede de volta: envia a meta que ficou na fila ou busca o progresso, e depois o fuso, se o
     * do celular for outro. Uma sincronização por vez; falha de rede espera a próxima volta da rede.
     */
    suspend fun sync() {
        syncLock.withLock {
            _syncState.value = ProgressSyncState.LOADING
            val fresh = syncRound()
            _syncState.value =
                when {
                    fresh -> ProgressSyncState.FRESH
                    isOnline() -> ProgressSyncState.FAILED
                    else -> ProgressSyncState.OFFLINE
                }
        }
        decideNotice()
    }

    /** Uma volta de [sync]; `true` quando os números do servidor chegaram. */
    private suspend fun syncRound(): Boolean {
        var fromServer = false
        while (true) {
            val pending = snapshot.value.pendingGoal ?: break
            when (sendGoal(pending)) {
                GoalDelivery.SAVED -> fromServer = true
                // Recusada de vez: a meta do servidor não mudou, e o progresso dele vem nesta mesma volta.
                GoalDelivery.REFUSED -> Unit
                GoalDelivery.FAILED -> return false
            }
        }
        if (!fromServer) {
            val before = confirmations.get()
            val goalsBefore = goalConfirmations.get()
            when (val result = remote.progress()) {
                is ApiResult.Success ->
                    applyProgress(result.value, includeToday = before == confirmations.get(), goalsBefore = goalsBefore)
                is ApiResult.Failure -> return false
            }
        }
        val device = DailyGoalRules.ianaZoneOrNull(zone()) ?: return true
        if (snapshot.value.serverTimezone == device) return true
        val before = confirmations.get()
        val goalsBefore = goalConfirmations.get()
        val result = remote.updateSettings(ProgressSettingsRequestDto(dailyGoal = null, timezone = device, changedAt = null))
        if (result is ApiResult.Success) {
            applyProgress(result.value, includeToday = before == confirmations.get(), goalsBefore = goalsBefore)
        }
        return true
    }

    /** Sem rede: a S-16 mostra os números do aparelho, e o aviso da abertura sai do cálculo do aparelho. */
    private fun markOffline() {
        _syncState.value = ProgressSyncState.OFFLINE
        decideNotice()
    }

    /** O aviso espera o progresso por até [NOTICE_WAIT_MILLIS]; depois, vale o cálculo do aparelho. */
    private suspend fun waitForNotice() {
        delay(NOTICE_WAIT_MILLIS)
        decideNotice()
    }

    /**
     * Escolhe o aviso desta abertura, uma vez: com a resposta do servidor nesta abertura, só os avisos
     * dele; sem ela, também os dos dias que o aparelho fechou ([StreakNotices]).
     */
    private fun decideNotice() {
        synchronized(lock) {
            if (noticeDecided || !loaded) return
            noticeDecided = true
            val date = todayDate()
            val current = snapshot.value
            val computation = StreakRules.compute(current, date)
            val candidates =
                StreakNotices.candidates(
                    server = current.serverNotices,
                    local = StreakNotices.localCandidates(computation.closedDays),
                    withLocal = _syncState.value != ProgressSyncState.FRESH,
                )
            val choice = StreakNotices.choose(candidates, current.shownNotices.keys, current.shownNoticeDates, date, computation.summary)
            pendingNotice = choice
            _notice.value = choice?.notice
        }
    }

    /** Envia [pending]: o servidor gravou, recusou de vez, ou não respondeu (fica na fila). */
    private suspend fun sendGoal(pending: PendingGoalChange): GoalDelivery {
        val request =
            ProgressSettingsRequestDto(
                dailyGoal = pending.goal,
                timezone = null,
                changedAt = pending.changedAt.takeIf { pending.queued },
            )
        val before = confirmations.get()
        return when (val result = remote.updateSettings(request)) {
            is ApiResult.Success -> {
                clearPending(pending)
                applyProgress(result.value, includeToday = before == confirmations.get())
                GoalDelivery.SAVED
            }
            is ApiResult.Failure ->
                if (result.error.isPermanent()) {
                    clearPending(pending)
                    GoalDelivery.REFUSED
                } else {
                    synchronized(lock) {
                        val current = snapshot.value
                        if (current.pendingGoal == pending) set(current.copy(pendingGoal = pending.copy(queued = true)))
                    }
                    persist()
                    GoalDelivery.FAILED
                }
        }
    }

    private enum class GoalDelivery {
        SAVED,
        REFUSED,
        FAILED,
    }

    private fun clearPending(pending: PendingGoalChange) {
        synchronized(lock) {
            val current = snapshot.value
            if (current.pendingGoal == pending) set(current.copy(pendingGoal = null))
        }
        persist()
    }

    /**
     * Os números do servidor passam a valer; a meta dele só quando não há mudança do aparelho na fila. Com
     * [goalsBefore] (o [goalConfirmations] de quando a resposta foi pedida), a resposta pedida antes de uma meta
     * gravada fora daqui é descartada: a meta e os números dela são de antes, e a resposta da meta já valeu.
     */
    private fun applyProgress(
        progress: ProgressDto,
        includeToday: Boolean,
        goalsBefore: Int? = null,
    ) {
        synchronized(lock) {
            if (goalsBefore != null && goalsBefore != goalConfirmations.get()) return
            val date = todayDate()
            var next = snapshot.value.copy(serverTimezone = progress.timezone)
            if (next.pendingGoal == null && progress.dailyGoal in DailyGoalRules.GOAL_OPTIONS) {
                next = next.copy(dailyGoal = progress.dailyGoal)
            }
            if (includeToday) {
                val today = progress.today
                next = DailyGoalRules.applyServerDay(next, ServerDay(today.date, today.lessonsCompleted, today.goalMet))
                // Sequência e semana de uma resposta pedida antes de uma conclusão confirmada seriam velhas.
                progress.streak?.let { next = next.copy(streak = StreakRules.stored(it, today)) }
                if (progress.streakWeek.isNotEmpty()) next = next.copy(streakWeek = StreakRules.storedWeek(progress.streakWeek))
            }
            // Os avisos pendentes trocam inteiros: o que o servidor tirou (L2) não aparece mais.
            next = next.copy(serverNotices = StreakRules.storedNotices(progress.pendingNotices))
            // Os totais da S-07 valem mesmo numa resposta pedida antes de uma conclusão confirmada: são
            // os mais novos que o aparelho tem, e a próxima resposta traz a conclusão.
            ProgressTotalsRules.stored(progress)?.let { next = next.copy(totals = it) }
            if (DailyGoalRules.dayProgress(next, date).dayMet) next = next.copy(metDates = next.metDates + date.toString())
            set(DailyGoalRules.prune(next, date))
        }
        persist()
    }

    private suspend fun load() {
        val stored = store.read()
        // Lida depois do arquivo da meta e antes da trava: uma conclusão que a fila envia agora avisa
        // [onCompletionSent] (que marca [settledBeforeLoad]) antes de sair do arquivo da fila, então ou ela
        // ainda está nas chaves, ou já está em [settledBeforeLoad] quando a trava for pega.
        val queued = if (stored.completions.any { !it.confirmed }) readQueuedKeys() else emptySet()
        var orphansDropped = false
        synchronized(lock) {
            // Só as guardadas de outra abertura: uma conclusão desta abertura pode estar a caminho da fila.
            val kept =
                stored.completions.filter { completion ->
                    val key = completion.idempotencyKey
                    completion.confirmed || queued == null || key in queued || key in settledBeforeLoad
                }
            orphansDropped = kept.size != stored.completions.size
            val withoutOrphans = stored.copy(completions = kept)
            val current = snapshot.value
            val merged = if (mutatedBeforeLoad) merge(withoutOrphans, current) else withoutOrphans
            val settled =
                merged.copy(
                    completions =
                        merged.completions.mapNotNull { completion ->
                            when (settledBeforeLoad[completion.idempotencyKey]) {
                                true -> completion.copy(confirmed = true)
                                false -> null
                                null -> completion
                            }
                        },
                )
            settledBeforeLoad.clear()
            loaded = true
            set(DailyGoalRules.prune(settled, todayDate()))
        }
        if (mutatedBeforeLoad || orphansDropped) persist()
    }

    /** As chaves da fila de envio, ou `null` se a leitura falhou: sem saber, nenhuma conclusão sai. */
    private suspend fun readQueuedKeys(): Set<String>? =
        try {
            queuedCompletionKeys()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }

    /** O que mudou nesta abertura antes de o arquivo ser lido vale por cima do que estava guardado. */
    private fun merge(
        stored: DailyProgressSnapshot,
        current: DailyProgressSnapshot,
    ): DailyProgressSnapshot =
        stored.copy(
            dailyGoal = if (current.pendingGoal != null) current.dailyGoal else stored.dailyGoal,
            pendingGoal = current.pendingGoal ?: stored.pendingGoal,
            serverDays = stored.serverDays.filterNot { day -> current.serverDays.any { it.date == day.date } } + current.serverDays,
            completions =
                stored.completions.filterNot { c -> current.completions.any { it.idempotencyKey == c.idempotencyKey } } +
                    current.completions,
            metDates = stored.metDates + current.metDates,
            goalMetEventDate = listOfNotNull(stored.goalMetEventDate, current.goalMetEventDate).maxOrNull(),
            streak = current.streak ?: stored.streak,
            streakWeek = current.streakWeek.ifEmpty { stored.streakWeek },
            shownNotices = stored.shownNotices + current.shownNotices,
            shownNoticeDates = stored.shownNoticeDates + current.shownNoticeDates,
            totals = current.totals ?: stored.totals,
        )

    private suspend fun refreshAtMidnight() {
        while (scope.isActive) {
            val now = clock.instant()
            val nextDay = todayDate().plusDays(1).atStartOfDay(zone()).toInstant()
            delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(MIN_MIDNIGHT_WAIT_MILLIS))
            publish()
        }
    }

    /**
     * `daily_goal_met` uma vez por dia; sem consentimento, [events] não envia nada.
     *
     * O evento sai antes de [DailyProgressSnapshot.goalMetEventDate] chegar ao disco ([persist] grava
     * depois, fora da trava). Se o processo morrer entre os dois, o evento pode sair de novo no mesmo dia,
     * na próxima vez que a meta for cumprida. Mandar só depois da gravação não é seguro: o envio ficaria
     * para depois de o aluno talvez ter mudado o consentimento, e um evento de quando ele não tinha
     * consentido sairia.
     */
    private fun goalMetEvent(
        snapshot: DailyProgressSnapshot,
        date: LocalDate,
        goal: Int,
        lessonsToday: Int,
        source: String,
    ): DailyProgressSnapshot {
        val day = date.toString()
        if (snapshot.goalMetEventDate == day) return snapshot
        events.capture(
            ProgressEvents.DAILY_GOAL_MET,
            mapOf(
                ProgressEvents.PROP_DAILY_GOAL to goal,
                ProgressEvents.PROP_LESSONS_TODAY to lessonsToday,
                ProgressEvents.PROP_SOURCE to source,
            ),
        )
        // A meta de hoje leva a sequência a ontem + 1 (R4.4): ela subiu.
        val today = todayDate()
        if (date == today) {
            val streak = StreakRules.compute(snapshot.copy(metDates = snapshot.metDates + day), today).summary.current
            events.capture(ProgressEvents.STREAK_EXTENDED, mapOf(ProgressEvents.PROP_STREAK to streak))
        }
        return snapshot.copy(goalMetEventDate = day)
    }

    private fun set(next: DailyProgressSnapshot) {
        if (!loaded) mutatedBeforeLoad = true
        snapshot.value = next
        publish()
    }

    private fun publish() {
        val date = todayDate()
        val current = snapshot.value
        val day = DailyGoalRules.dayProgress(current, date)
        _today.value = day
        _todayGoalMet.value = date to day.dayMet
        _goalStop.value = stop?.takeIf { it.first == date }?.second
        _streak.value = StreakRules.compute(current, date).summary
        _totals.value = current.totals?.let { ProgressTotalsRules.shown(it, date) }
    }

    private fun persist() {
        scope.launch { writeLock.withLock { store.write(snapshot.value) } }
    }

    private fun todayDate(): LocalDate = DailyGoalRules.today(clock, zone())

    /** 4xx que se repetiria igual (422 de meta ou fuso inválido); 401, 408 e 429 passam. */
    private fun ApiError.isPermanent(): Boolean = this is ApiError.Http && status in HTTP_CLIENT_ERRORS && status !in RETRYABLE_STATUSES

    private companion object {
        val HTTP_CLIENT_ERRORS = 400..499
        val RETRYABLE_STATUSES = setOf(401, 408, 429)
        const val MIN_MIDNIGHT_WAIT_MILLIS = 1_000L
    }
}

/** Quanto o aviso da abertura espera a resposta do progresso antes de usar o cálculo do aparelho (seção 6). */
const val NOTICE_WAIT_MILLIS = 2_000L
