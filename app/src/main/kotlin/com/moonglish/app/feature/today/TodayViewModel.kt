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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class TodayViewModel(
    private val lessonsRepository: LessonsRepository,
    private val connectivity: ConnectivityMonitor,
) : ViewModel() {
    private val _uiState = MutableStateFlow<TodayUiState>(TodayUiState.Loading)
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
        // H1: sem rede na primeira abertura, cria o aluno e carrega quando a rede voltar.
        viewModelScope.launch {
            connectivity.online
                .filter { online -> online && _uiState.value == TodayUiState.Offline }
                .collect { load() }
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
                        is ApiResult.Success -> feedStateOf(result.value)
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
                    TodayViewModel(app.container.lessonsRepository, app.container.connectivity)
                }
            }
    }
}

/** Lista da API para o estado do feed: vazia vira [TodayUiState.Empty]. */
fun feedStateOf(lessons: List<LessonSummary>): TodayUiState {
    if (lessons.isEmpty()) return TodayUiState.Empty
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
