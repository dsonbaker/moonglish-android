package com.moonglish.app.data.lessons

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.LessonSummaryDto
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import com.moonglish.app.data.network.map
import kotlinx.serialization.json.Json

/** Estado da Lição para o aluno (`LessonStatus` do contrato). */
enum class LessonStatus {
    COMPLETED,
    NEXT,
    AVAILABLE,
}

/** Redução foco da lição. Não aparece na página antes da resposta: entregaria a lacuna. */
data class FocusReduction(
    val id: String,
    val form: String,
    val fullForm: String,
)

/** Uma Lição da lista de Hoje (`LessonSummary`), na ordem fixa do catálogo. */
data class LessonSummary(
    val id: String,
    val position: Int,
    val title: String,
    val workTitle: String,
    val cefrLevel: String,
    val focusReduction: FocusReduction,
    val status: LessonStatus,
)

interface LessonsRepository {
    /** Garante o aluno anônimo e devolve as lições em ordem fixa (A2 para B1). */
    suspend fun lessons(): ApiResult<List<LessonSummary>>
}

class NetworkLessonsRepository(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : LessonsRepository {
    override suspend fun lessons(): ApiResult<List<LessonSummary>> =
        apiCall(json) {
            learner.withAuthorization { authorization -> api.listLessons(authorization) }
        }.map { list -> list.lessons.map(LessonSummaryDto::toLessonSummary) }
}

fun LessonSummaryDto.toLessonSummary(): LessonSummary =
    LessonSummary(
        id = id,
        position = position,
        title = title,
        workTitle = workTitle,
        cefrLevel = cefrLevel,
        focusReduction = FocusReduction(focusReduction.id, focusReduction.form, focusReduction.fullForm),
        status = lessonStatusOf(status),
    )

/** Estado desconhecido (campo novo do contrato) vira "disponível": a lição continua na lista. */
fun lessonStatusOf(value: String): LessonStatus =
    when (value) {
        "completed" -> LessonStatus.COMPLETED
        "next" -> LessonStatus.NEXT
        else -> LessonStatus.AVAILABLE
    }
