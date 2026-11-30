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

/**
 * Uma Lição da lista de Hoje (`LessonSummary`), na ordem fixa do catálogo. [posterBlurHash] é o
 * BlurHash do primeiro quadro do trecho (P31): a imagem borrada da página até o vídeo mostrar esse
 * quadro; nulo quando o trecho ainda não tem o valor.
 */
data class LessonSummary(
    val id: String,
    val position: Int,
    val title: String,
    val workTitle: String,
    val cefrLevel: String,
    val focusReduction: FocusReduction,
    val status: LessonStatus,
    val posterBlurHash: String? = null,
)

interface LessonsRepository {
    /** Garante o aluno anônimo e devolve as lições em ordem fixa (A2 para B1). */
    suspend fun lessons(): ApiResult<List<LessonSummary>>

    /** Detalhe da lição (`getLesson`): trecho com reprodução assinada e legendas com tempos. */
    suspend fun lesson(id: String): ApiResult<LessonDetail>

    /** Reprodução assinada nova do trecho (`renewClipPlayback`). */
    suspend fun renewPlayback(clipId: String): ApiResult<Playback>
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

    // A conversão roda dentro do apiCall: uma data fora do formato vira resposta inválida.
    override suspend fun lesson(id: String): ApiResult<LessonDetail> =
        apiCall(json) {
            learner.withAuthorization { authorization -> api.getLesson(authorization, id) }.toLessonDetail()
        }

    override suspend fun renewPlayback(clipId: String): ApiResult<Playback> =
        apiCall(json) {
            learner.withAuthorization { authorization -> api.renewClipPlayback(authorization, clipId) }.toPlayback()
        }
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
        posterBlurHash = posterBlurHash,
    )

/** Estado desconhecido (campo novo do contrato) vira "disponível": a lição continua na lista. */
fun lessonStatusOf(value: String): LessonStatus =
    when (value) {
        "completed" -> LessonStatus.COMPLETED
        "next" -> LessonStatus.NEXT
        else -> LessonStatus.AVAILABLE
    }
