package com.moonglish.app.data.reports

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ContentReportRequestDto
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.apiCall
import kotlinx.serialization.json.Json

/** Categoria do Reporte (`ContentReportCategory` do contrato), na ordem da S-12 (estados.md seção 13). */
enum class ContentReportCategory(
    val apiValue: String,
) {
    TRANSCRIPT("transcript"),
    MEDIA("media"),
    EXPLANATION("explanation"),
    ANSWER_EVALUATION("answer_evaluation"),
    OTHER("other"),
}

/** Tamanho máximo do texto livre (`ContentReportRequest.text`, `maxLength`). */
const val CONTENT_REPORT_TEXT_MAX_LENGTH = 1_000

/**
 * Um Reporte (`content_report`, CONTEXT.md) da S-12: a lição, o trecho da lição, o exercício que estava
 * na tela (nulo sem exercício) e a categoria. [text] é o texto livre já sem espaços nas pontas, nulo
 * quando vazio; pode ter dado pessoal e nunca vai para log, evento ou relatório de falha.
 */
data class ContentReport(
    val lessonId: String,
    val clipId: String,
    val exerciseId: String?,
    val category: ContentReportCategory,
    val text: String?,
) {
    fun toRequest(): ContentReportRequestDto =
        ContentReportRequestDto(
            lessonId = lessonId,
            clipId = clipId,
            exerciseId = exerciseId,
            category = category.apiValue,
            text = text,
        )

    override fun toString(): String =
        "ContentReport(lessonId=$lessonId, clipId=$clipId, exerciseId=$exerciseId, category=$category, text=<oculto>)"
}

/** Uma chamada a `POST /v1/content-reports`, já convertida em [ApiResult]. */
fun interface ContentReportSender {
    suspend fun send(
        report: ContentReport,
        idempotencyKey: String,
    ): ApiResult<Unit>

    /** Sem envio (prévias e testes que não usam o Reporte): falha como sem rede. */
    companion object None : ContentReportSender {
        override suspend fun send(
            report: ContentReport,
            idempotencyKey: String,
        ): ApiResult<Unit> = ApiResult.Failure(ApiError.Network)
    }
}

/**
 * O envio real, com o token do aluno anônimo (renovado uma vez num 401, como as outras chamadas). Sem
 * fila no aparelho: a S-12 mostra o erro com o texto mantido e o aluno tenta de novo (seção 13).
 */
class NetworkContentReportSender(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : ContentReportSender {
    override suspend fun send(
        report: ContentReport,
        idempotencyKey: String,
    ): ApiResult<Unit> =
        apiCall(json) {
            learner.withAuthorization { authorization ->
                api.createContentReport(authorization, idempotencyKey, report.toRequest())
            }
            Unit
        }
}
