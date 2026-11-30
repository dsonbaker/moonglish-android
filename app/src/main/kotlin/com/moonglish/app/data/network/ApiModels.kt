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

/**
 * `LessonSummary`. `cefr_level` e `status` ficam como texto para valores novos não quebrarem a lista.
 * `poster_blurhash` é o BlurHash do primeiro quadro do trecho (P31), opcional e nulo enquanto o
 * trecho não tem o valor; o formato é conferido só ao decodificar.
 */
@Serializable
data class LessonSummaryDto(
    val id: String,
    val position: Int,
    val title: String,
    @SerialName("work_title") val workTitle: String,
    @SerialName("cefr_level") val cefrLevel: String,
    @SerialName("focus_reduction") val focusReduction: ReductionSummaryDto,
    @SerialName("poster_blurhash") val posterBlurHash: String? = null,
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

/**
 * `Playback`: reprodução assinada do Cloudflare Stream. A URL leva o token assinado e vale pouco
 * tempo; não vai para log nem para telemetria.
 */
@Serializable
data class PlaybackDto(
    @SerialName("clip_id") val clipId: String,
    @SerialName("hls_url") val hlsUrl: String,
    @SerialName("expires_at") val expiresAt: String,
) {
    override fun toString(): String = "PlaybackDto(clipId=$clipId, hlsUrl=<oculto>, expiresAt=$expiresAt)"
}

/** `Credit`: obra, origem e o crédito da licença, exibidos durante todo o trecho (D-07). */
@Serializable
data class CreditDto(
    @SerialName("work_title") val workTitle: String,
    val origin: String,
    val attribution: String? = null,
)

/** `TranscriptCue`. `language` fica como texto: um idioma novo é ignorado, não quebra a lição. */
@Serializable
data class TranscriptCueDto(
    val language: String,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    val text: String,
)

/** `Clip`: trecho de até 15 s com a reprodução assinada e as legendas com tempos. */
@Serializable
data class ClipDto(
    val id: String,
    @SerialName("duration_ms") val durationMs: Long,
    val credit: CreditDto,
    val playback: PlaybackDto,
    @SerialName("transcript_cues") val transcriptCues: List<TranscriptCueDto>,
)

/**
 * `Lesson` (`getLesson`), só com o que a S-09 usa no ticket 04. Exercícios, redução foco e
 * ocorrências chegam com o ticket 05 e ficam de fora por enquanto (campos ignorados).
 */
@Serializable
data class LessonDto(
    val id: String,
    val position: Int,
    val title: String,
    @SerialName("cefr_level") val cefrLevel: String,
    @SerialName("next_lesson_id") val nextLessonId: String? = null,
    val clip: ClipDto,
)
