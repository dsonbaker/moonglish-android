package com.moonglish.app.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Modelos fiéis a api/openapi.yaml (repo api), com os nomes do glossário (CONTEXT.md).
// Campos novos nas respostas são ignorados (Json com ignoreUnknownKeys), como pede o contrato.

/** `AnonymousLearnerRequest`: o `installation_id` é pseudônimo; nunca vai para log nem telemetria. */
@Serializable
data class AnonymousLearnerRequest(
    @SerialName("installation_id") val installationId: String,
) {
    override fun toString(): String = "AnonymousLearnerRequest(installationId=<oculto>)"
}

/** `AnonymousLearnerSession`. O token é opaco e não vai para log. */
@Serializable
data class AnonymousLearnerSessionDto(
    @SerialName("learner_id") val learnerId: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_at") val expiresAt: String,
) {
    override fun toString(): String = "AnonymousLearnerSessionDto(learnerId=<oculto>, accessToken=<oculto>, expiresAt=$expiresAt)"
}

/** `ReductionSummary`. */
@Serializable
data class ReductionSummaryDto(
    val id: String,
    val form: String,
    @SerialName("full_form") val fullForm: String,
)

/** `LessonSummary`. `cefr_level` e `status` ficam como texto para valores novos não quebrarem a lista. */
@Serializable
data class LessonSummaryDto(
    val id: String,
    val position: Int,
    val title: String,
    @SerialName("work_title") val workTitle: String,
    @SerialName("cefr_level") val cefrLevel: String,
    @SerialName("focus_reduction") val focusReduction: ReductionSummaryDto,
    val status: String,
)

/** `LessonList`. */
@Serializable
data class LessonListDto(
    val lessons: List<LessonSummaryDto>,
)

/** `Problem` (RFC 9457). `title` e `detail` são para quem desenvolve: nunca aparecem na tela. */
@Serializable
data class ProblemDto(
    val type: String = "about:blank",
    val title: String = "",
    val status: Int = 0,
    val code: String? = null,
    val detail: String? = null,
)
