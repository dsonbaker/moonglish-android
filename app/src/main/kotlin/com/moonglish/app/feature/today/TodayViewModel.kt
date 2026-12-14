package com.moonglish.app.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.DailyProgressSource
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.data.progress.LastShown
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.RedoLessonRules
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.data.reminder.NextLessonReduction
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Uma página de lição do feed: só o que a página parada mostra (quadro, obra, nível). [posterBlurHash]
 * é o BlurHash do primeiro quadro do trecho (P31), nulo sem valor.
 */
data class TodayLesson(
    val id: String,
    val workTitle: String,
    val cefrLevel: String,
    val completed: Boolean,
    val posterBlurHash: String? = null,
)

/** Estados de S-05 Hoje (estados.md, seção 8). */
sealed interface TodayUiState {
    /** Primeira abertura (aluno anônimo e lista) ou volta depois de erro: esqueleto. */
    data object Loading : TodayUiState

    /** A API respondeu lista vazia: "Nenhuma lição ainda". */
    data object Empty : TodayUiState

    /** Falha da API na criação do aluno ou na lista, ou do Keystore ao guardar a sessão. */
    data object Error : TodayUiState

    /** Sem rede na abertura; tenta de novo sozinho quando a rede volta. */
    data object Offline : TodayUiState

    /**
     * Feed vertical: as lições na ordem fixa e, depois delas, o item de fim. [initialPage] é a
     * primeira lição não concluída ou, com todas concluídas, o item de fim (F3).
     *
     * Lições refeitas (Progresso diário H5): [redo] é a fila de refazer, na ordem da API (primeiro as que
     * tiveram erro), e [redoStarted] diz que o aluno tocou em "Refazer lições" (ou em "Mais uma lição" com
     * as novas esgotadas): as refeitas entram no feed depois da página de fim.
     */
    data class Feed(
        val lessons: List<TodayLesson>,
        val initialPage: Int,
        val redo: List<TodayLesson> = emptyList(),
        val redoStarted: Boolean = false,
    ) : TodayUiState {
        val pageCount: Int get() = lessons.size + 1
        val endPage: Int get() = lessons.size
    }
}

/**
 * S-05 Hoje: a lista de lições do servidor na ordem fixa. [completedOnDevice] são as lições concluídas
 * neste aparelho que a lista ainda pode não trazer como concluídas (conclusão na fila sem rede, ou a
 * lista carregada antes da S-11): Hoje as marca como concluídas na hora e passa o destaque para a
 * próxima (ticket 05, "volta a Hoje").
 *
 * Meta do dia (Progresso diário, H3): [dailyGoal] é o "1 de 3" do topo, com os números do aparelho até
 * o servidor responder (também nos estados vazio, erro e offline, com os da última vez), e [goalStop] é a
 * página "Meta do dia cumprida" depois da lição que cumpriu a meta. Abrir Hoje liga a conversa da meta
 * com o servidor ([DailyProgressSource.start]).
 *
 * Sequência (ticket 03): [streak] para a faixa do topo, a S-11 e a S-16; [notice] é o aviso da abertura
 * (congelamento usado ou sequência recomeçada), que aparece uma vez; [syncState] diz à S-16 se os números
 * são da última vez. Abrir a S-16 ([onOpenStreak]) busca o progresso de novo; cada volta do app para a
 * frente, depois da primeira, é uma abertura nova ([onForeground]). [streakSheetShown] é o último número que a S-16
 * mostrou, lido do aparelho (06e).
 *
 * +1 dia (06b, 06e): [dayUp] é o +1 dia da S-11 que fez a sequência subir, como estado daqui ([StreakDayUpState]):
 * a S-11 avisa que ele é devido ([onDayUpEarned]) e o botão dela ([onDayUpButton]); Hoje avisa qual S-11 está na
 * tela ([onS11Changed]) e quando ele fecha ([onDayUpClosed]).
 *
 * Lições refeitas (ticket 05): "Refazer lições" ([onRedoLessons]) põe a fila de refazer depois da página
 * de fim. A ordem é a da API (`lesson_redo`); se a lista guardada foi pedida antes de as lições novas
 * acabarem (sem `lesson_redo`), o app pede a lista de novo antes, com rede.
 */
class TodayViewModel(
    private val lessonsRepository: LessonsRepository,
    private val connectivity: ConnectivityMonitor,
    completedOnDevice: Flow<Set<String>> = emptyFlow(),
    private val progress: DailyProgressSource = DailyProgressSource.None,
    /** A redução da próxima lição do feed, para o texto do lembrete diário (variação 2, ticket 04). */
    private val nextLesson: (NextLessonReduction?) -> Unit = {},
    /** O último número que a S-16 mostrou, guardado no aparelho (06b), lido aqui por Flow (06e). */
    private val shownNumbers: ShownNumbers = ShownNumbers.inMemory(),
) : ViewModel() {
    private val _uiState = MutableStateFlow<TodayUiState>(TodayUiState.Loading)
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()

    /** A meta de hoje para o topo do feed. */
    val dailyGoal: StateFlow<DailyGoalProgress> = progress.today

    /** A página "Meta do dia cumprida" de hoje, quando a meta foi cumprida numa lição. */
    val goalStop: StateFlow<GoalStopPage?> = progress.goalStop

    /** A sequência de hoje. */
    val streak: StateFlow<StreakSummary> = progress.streak

    /** O aviso desta abertura, até ser fechado. */
    val notice: StateFlow<StreakNotice?> = progress.notice

    /** A última conversa com o servidor, para o aviso de números antigos da S-16. */
    val syncState: StateFlow<ProgressSyncState> = progress.syncState

    /**
     * O último número de sequência que a S-16 mostrou: [LastShown.READING] até a leitura do aparelho terminar. A
     * S-16 que abre antes espera por ela para decidir se anima (06e).
     */
    val streakSheetShown: StateFlow<LastShown> =
        shownNumbers
            .lastShown(ShownNumbers.STREAK_SHEET)
            .stateIn(viewModelScope, SharingStarted.Eagerly, shownNumbers.lastShownNow(ShownNumbers.STREAK_SHEET))

    /** O +1 dia de hoje (06e): estado daqui, que sobrevive à recriação da tela. */
    private val dayUpState = StreakDayUpState()

    /** O +1 dia devido ou na tela, ou nulo. */
    val dayUp: StateFlow<StreakDayUp?> = dayUpState.current

    /** Quantas vezes o app veio para a frente: a primeira é a abertura que [init] já começou. */
    private var foregrounds = 0

    private var loadJob: Job? = null

    /** A última lista do servidor, para aplicar de novo as conclusões do aparelho quando chegam. */
    private var serverLessons: List<LessonSummary>? = null
    private var completedHere: Set<String> = emptySet()

    /** "Refazer lições" já foi tocado: as refeitas ficam no feed até o fim desta tela. */
    private var redoStarted = false
    private var redoJob: Job? = null

    init {
        progress.start()
        load()
        // H1: sem rede na primeira abertura, cria o aluno e carrega quando a rede voltar.
        viewModelScope.launch {
            connectivity.online
                .filter { online -> online && _uiState.value == TodayUiState.Offline }
                .collect { load() }
        }
        // O lembrete diário fala da próxima lição: a primeira não concluída do feed ou, sem lição nova, a
        // primeira refeita. Sem o feed carregado, fica a última conhecida.
        viewModelScope.launch {
            _uiState.collect { state ->
                val lessons = serverLessons
                if (state is TodayUiState.Feed && lessons != null) nextLesson(nextReductionOf(lessons, completedHere))
            }
        }
        viewModelScope.launch {
            completedOnDevice.collect { ids ->
                completedHere = ids
                val lessons = serverLessons
                if (lessons != null && _uiState.value is TodayUiState.Feed) _uiState.value = feedStateOf(lessons, ids, redoStarted)
            }
        }
    }

    /** "Tentar de novo" (erro e offline) e "Atualizar" (vazio). */
    fun retry() {
        load()
    }

    /** "Mais uma lição" na página "Meta do dia cumprida" ou na S-11 que cumpriu a meta: o feed segue (Q2). */
    fun onMoreLesson() {
        progress.releaseGoalStop()
    }

    /**
     * "Refazer lições" na página de fim, ou "Mais uma lição" com as lições novas esgotadas: a fila de
     * refazer entra no feed. Sem a ordem da API na lista guardada, pede a lista de novo (com rede); sem
     * ela, a fila fica com as concluídas na ordem do catálogo. Lista vazia na volta vira o estado vazio; uma
     * lição nova na volta entra no feed no lugar das refeitas.
     */
    fun onRedoLessons() {
        if (redoStarted || redoJob?.isActive == true) return
        val lessons = serverLessons ?: return
        if (RedoLessonRules.hasApiOrder(lessons) || !connectivity.isOnline()) {
            startRedo()
            return
        }
        redoJob =
            viewModelScope.launch {
                val result = lessonsRepository.lessons()
                val fresh = (result as? ApiResult.Success)?.value
                if (fresh != null) serverLessons = fresh
                // Chegou lição nova enquanto isso: ela entra no feed antes da página de fim, sem as refeitas.
                val known = lessons.mapTo(HashSet()) { it.id }
                if (fresh != null && fresh.any { it.id !in known }) {
                    _uiState.value = feedStateOf(fresh, completedHere, redoStarted)
                } else {
                    startRedo()
                }
            }
    }

    private fun startRedo() {
        redoStarted = true
        val lessons = serverLessons ?: return
        if (_uiState.value is TodayUiState.Feed) _uiState.value = feedStateOf(lessons, completedHere, redoStarted = true)
    }

    /**
     * A confirmação curta da Conta (estados.md seção 10, PD-02-02): a sequência nova, quando a meta baixou para
     * um valor já alcançado hoje; nula depois de mostrada ([onGoalMetConfirmShown]).
     */
    private val _goalMetConfirm = MutableStateFlow<Int?>(null)
    val goalMetConfirm: StateFlow<Int?> = _goalMetConfirm.asStateFlow()

    /** "Meta diária" em Conta (S-08): vale na hora, com ou sem rede; cumprindo o dia, pede a confirmação. */
    fun setDailyGoal(goal: Int) {
        progress.setDailyGoal(goal)?.let { streak -> _goalMetConfirm.value = streak }
    }

    /** A confirmação da meta cumprida na Conta apareceu. */
    fun onGoalMetConfirmShown() {
        _goalMetConfirm.value = null
    }

    /**
     * O app veio para a frente: "hoje" pode ter mudado (meia-noite, fuso). Da segunda vez em diante, é uma
     * abertura nova, com o progresso buscado de novo e o aviso dela.
     */
    fun onForeground() {
        if (foregrounds++ == 0) progress.refresh() else progress.reopen()
    }

    /** A S-16 abriu (faixa do topo, "Ver sequência"): os números da última vez e o progresso buscado de novo. */
    fun onOpenStreak() {
        progress.refreshFromServer()
    }

    /** "Tentar de novo" no aviso de erro da S-16. */
    fun onStreakRetry() {
        progress.refreshFromServer()
    }

    /** A S-16 mostrou a sequência [days], depois da leitura do aparelho: é o número guardado agora. */
    fun onStreakSheetShown(days: Int) {
        shownNumbers.markShown(ShownNumbers.STREAK_SHEET, days)
    }

    /** A S-11 da visita [visitId] apareceu com a sequência subindo: o +1 dia fica devido ([StreakDayUpState.earned]). */
    fun onDayUpEarned(
        visitId: String,
        request: StreakDayUpRequest,
    ) {
        dayUpState.earned(visitId, request)
    }

    /** O botão da S-11 da visita [visitId]: devolve se o +1 dia apareceu por cima dela ([StreakDayUpState.fromButton]). */
    fun onDayUpButton(visitId: String): Boolean = dayUpState.fromButton(visitId)

    /** A S-11 na tela, pelo estado da Lição: a visita dela, ou nula sem S-11 ([StreakDayUpState.onS11]). */
    fun onS11Changed(visitId: String?) {
        dayUpState.onS11(visitId)
    }

    /** "Continuar", o toque fora ou o voltar no +1 dia. */
    fun onDayUpClosed() {
        dayUpState.close()
    }

    /** O aviso da abertura apareceu na tela: não volta mais, e o evento dele sai agora. */
    fun onNoticeShown(notice: StreakNotice) {
        progress.onNoticeShown(notice)
    }

    /** O aviso saiu da tela ("Fechar aviso", "Ver sequência" ou outra página). */
    fun onNoticeDismissed() {
        progress.dismissNotice()
    }

    private fun load() {
        if (loadJob?.isActive == true) return
        loadJob =
            viewModelScope.launch {
                _uiState.value = TodayUiState.Loading
                if (!connectivity.isOnline()) {
                    _uiState.value = TodayUiState.Offline
                    return@launch
                }
                _uiState.value =
                    when (val result = lessonsRepository.lessons()) {
                        is ApiResult.Success -> {
                            serverLessons = result.value
                            feedStateOf(result.value, completedHere, redoStarted)
                        }
                        is ApiResult.Failure -> failureStateOf(result.error)
                    }
            }
    }

    private fun failureStateOf(error: ApiError): TodayUiState =
        if (error == ApiError.Network && !connectivity.isOnline()) TodayUiState.Offline else TodayUiState.Error

    companion object {
        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    TodayViewModel(
                        lessonsRepository = app.container.lessonsRepository,
                        connectivity = app.container.connectivity,
                        completedOnDevice = app.container.completionQueue.completedLessonIds,
                        progress = app.dailyProgress,
                        nextLesson = app.reminder::rememberNextLesson,
                        shownNumbers = app.container.shownNumbers,
                    )
                }
            }
    }
}

/**
 * Lista da API para o estado do feed: vazia vira [TodayUiState.Empty]. As lições de [completedOnDevice]
 * contam como concluídas ([withCompletedOnDevice]). A fila de refazer ([TodayUiState.Feed.redo]) segue o
 * `lesson_redo` da API ([RedoLessonRules.redoQueue]); [redoStarted] a põe no feed.
 */
fun feedStateOf(
    serverLessons: List<LessonSummary>,
    completedOnDevice: Set<String> = emptySet(),
    redoStarted: Boolean = false,
): TodayUiState {
    if (serverLessons.isEmpty()) return TodayUiState.Empty
    val lessons = serverLessons.withCompletedOnDevice(completedOnDevice)
    val pages = lessons.map { it.toTodayLesson() }
    val next = lessons.indexOfFirst { it.status == LessonStatus.NEXT }
    val firstUnfinished = if (next >= 0) next else lessons.indexOfFirst { it.status != LessonStatus.COMPLETED }
    return TodayUiState.Feed(
        lessons = pages,
        initialPage = if (firstUnfinished >= 0) firstUnfinished else pages.size,
        redo = RedoLessonRules.redoQueue(lessons).map { it.toTodayLesson() },
        redoStarted = redoStarted,
    )
}

/**
 * A redução foco da próxima lição do feed (lembrete diário, variação 2): a próxima não concluída, com as
 * concluídas no aparelho ([completedOnDevice]); sem lição nova, a primeira da fila de refazer.
 */
internal fun nextReductionOf(
    serverLessons: List<LessonSummary>,
    completedOnDevice: Set<String>,
): NextLessonReduction? {
    val lessons = serverLessons.withCompletedOnDevice(completedOnDevice)
    val next =
        lessons.firstOrNull { it.status == LessonStatus.NEXT }
            ?: lessons.firstOrNull { it.status != LessonStatus.COMPLETED }
            ?: RedoLessonRules.redoQueue(lessons).firstOrNull()
    return next?.focusReduction?.let { NextLessonReduction(form = it.form, fullForm = it.fullForm) }
}

private fun LessonSummary.toTodayLesson(): TodayLesson =
    TodayLesson(
        id = id,
        workTitle = workTitle,
        cefrLevel = cefrLevel,
        completed = status == LessonStatus.COMPLETED,
        posterBlurHash = posterBlurHash,
    )

/**
 * Marca como concluídas as lições de [ids], concluídas neste aparelho. Se a próxima da lista
 * (`next`) foi uma delas, o destaque passa para a seguinte não concluída na ordem fixa; refazer uma
 * lição já concluída não muda a próxima.
 */
internal fun List<LessonSummary>.withCompletedOnDevice(ids: Set<String>): List<LessonSummary> {
    if (ids.isEmpty() || none { it.id in ids }) return this
    val marked = map { if (it.id in ids) it.copy(status = LessonStatus.COMPLETED) else it }
    val next = indexOfFirst { it.status == LessonStatus.NEXT }
    if (next < 0 || marked[next].status != LessonStatus.COMPLETED) return marked
    val newNext = (next + 1 until marked.size).firstOrNull { marked[it].status != LessonStatus.COMPLETED } ?: return marked
    return marked.mapIndexed { index, lesson -> if (index == newNext) lesson.copy(status = LessonStatus.NEXT) else lesson }
}
