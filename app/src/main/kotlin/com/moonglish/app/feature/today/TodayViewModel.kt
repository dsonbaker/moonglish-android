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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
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
     */
    data class Feed(
        val lessons: List<TodayLesson>,
        val initialPage: Int,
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
 */
class TodayViewModel(
    private val lessonsRepository: LessonsRepository,
    private val connectivity: ConnectivityMonitor,
    completedOnDevice: Flow<Set<String>> = emptyFlow(),
) : ViewModel() {
    private val _uiState = MutableStateFlow<TodayUiState>(TodayUiState.Loading)
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** A última lista do servidor, para aplicar de novo as conclusões do aparelho quando chegam. */
    private var serverLessons: List<LessonSummary>? = null
    private var completedHere: Set<String> = emptySet()

    init {
        load()
        // H1: sem rede na primeira abertura, cria o aluno e carrega quando a rede voltar.
        viewModelScope.launch {
            connectivity.online
                .filter { online -> online && _uiState.value == TodayUiState.Offline }
                .collect { load() }
        }
        viewModelScope.launch {
            completedOnDevice.collect { ids ->
                completedHere = ids
                val lessons = serverLessons
                if (lessons != null && _uiState.value is TodayUiState.Feed) _uiState.value = feedStateOf(lessons, ids)
            }
        }
    }

    /** "Tentar de novo" (erro e offline) e "Atualizar" (vazio). */
    fun retry() {
        load()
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
                            feedStateOf(result.value, completedHere)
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
                    )
                }
            }
    }
}

/**
 * Lista da API para o estado do feed: vazia vira [TodayUiState.Empty]. As lições de [completedOnDevice]
 * contam como concluídas ([withCompletedOnDevice]).
 */
fun feedStateOf(
    serverLessons: List<LessonSummary>,
    completedOnDevice: Set<String> = emptySet(),
): TodayUiState {
    if (serverLessons.isEmpty()) return TodayUiState.Empty
    val lessons = serverLessons.withCompletedOnDevice(completedOnDevice)
    val pages =
        lessons.map {
            TodayLesson(
                id = it.id,
                workTitle = it.workTitle,
                cefrLevel = it.cefrLevel,
                completed = it.status == LessonStatus.COMPLETED,
                posterBlurHash = it.posterBlurHash,
            )
        }
    val next = lessons.indexOfFirst { it.status == LessonStatus.NEXT }
    val firstUnfinished = if (next >= 0) next else lessons.indexOfFirst { it.status != LessonStatus.COMPLETED }
    return TodayUiState.Feed(
        lessons = pages,
        initialPage = if (firstUnfinished >= 0) firstUnfinished else pages.size,
    )
}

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
