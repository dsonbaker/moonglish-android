package com.moonglish.app.data.lessons

import com.moonglish.app.data.network.ClipDto
import com.moonglish.app.data.network.FocusReductionDto
import com.moonglish.app.data.network.LessonDto
import com.moonglish.app.data.network.OccurrenceDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.network.ReductionPhraseDto
import com.moonglish.app.data.network.TranscriptCueDto
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Reprodução assinada do trecho (`Playback`). A URL leva o token assinado: não vai para log nem
 * para telemetria, e só serve para streaming (sem download).
 */
data class Playback(
    val clipId: String,
    val hlsUrl: String,
    val expiresAt: Instant,
) {
    /** Passou do `expires_at`: renove em `POST /v1/clips/{id}/playback` antes de tocar. */
    fun isExpiredAt(now: Instant): Boolean = !now.isBefore(expiresAt)

    override fun toString(): String = "Playback(clipId=$clipId, hlsUrl=<oculto>, expiresAt=$expiresAt)"
}

/**
 * Crédito do trecho (D-07, revisto pelo P41): obra e origem ficam na linha da obra durante todo o trecho;
 * o crédito da licença, se houver, fica em "Mais opções", item "Créditos do trecho".
 */
data class Credit(
    val workTitle: String,
    val origin: String,
    val attribution: String?,
)

/** Uma linha de legenda com tempo (`transcript_cue`), em milissegundos desde o início do trecho. */
data class TranscriptCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Trecho (`clip`) com as legendas que o app desenha: inglês na etapa 2 e português na etapa 3.
 * Não usamos trilhas de legenda do Stream.
 */
data class Clip(
    val id: String,
    val durationMs: Long,
    val credit: Credit,
    val playback: Playback,
    val englishCues: List<TranscriptCue>,
    val portugueseCues: List<TranscriptCue>,
)

/**
 * Ocorrência (`occurrence`, CONTEXT.md): a mesma redução dita em outro trecho do catálogo, mostrada na
 * S-10 e no player de ocorrência em tela cheia. [clip] traz obra, origem, crédito, a reprodução assinada
 * e a legenda só em inglês. A reprodução vencida é renovada por `clip.id`, nunca pelo [id].
 */
data class Occurrence(
    val id: String,
    val position: Int,
    val clip: Clip,
)

/**
 * O que a S-09, a S-10 e a S-11 precisam do detalhe da lição: o trecho, os exercícios na ordem de
 * apresentação, a redução foco ("Redução entendida" na S-11, frase, sentido e explicação na S-10) e as
 * 2 ou 3 [occurrences] da S-10, na ordem de exibição. [nextLessonId] é a próxima na ordem fixa, nula
 * na última lição ("Próxima lição" não aparece).
 */
data class LessonDetail(
    val id: String,
    val title: String,
    val cefrLevel: String,
    val nextLessonId: String?,
    val clip: Clip,
    val exercises: List<Exercise> = emptyList(),
    val focusReduction: FocusReduction? = null,
    val occurrences: List<Occurrence> = emptyList(),
)

fun PlaybackDto.toPlayback(): Playback = Playback(clipId = clipId, hlsUrl = hlsUrl, expiresAt = Instant.parse(expiresAt))

fun LessonDto.toLessonDetail(): LessonDetail =
    LessonDetail(
        id = id,
        title = title,
        cefrLevel = cefrLevel,
        nextLessonId = nextLessonId,
        clip = clip.toClip(),
        exercises = exercises.toExercises(),
        focusReduction = focusReduction?.toFocusReduction(),
        occurrences = occurrences.toOccurrences(),
    )

private fun FocusReductionDto.toFocusReduction(): FocusReduction {
    val text = phrase?.text?.takeIf { it.isNotBlank() }
    return FocusReduction(
        id = id,
        form = form,
        fullForm = fullForm,
        phrase = text,
        meaning = phrase?.meaning?.takeIf { it.isNotBlank() },
        explanation = explanation?.takeIf { it.isNotBlank() },
        highlight = text?.let { phrase?.highlightIn(it) },
    )
}

/** O destaque só vale dentro da frase; fora dela (dado fora do contrato), a frase aparece sem destaque. */
private fun ReductionPhraseDto.highlightIn(text: String): IntRange? {
    val range = highlight ?: return null
    val end = range.start + range.length
    return if (range.start < 0 || range.length < 1 || end > text.length) null else range.start until end
}

/**
 * As ocorrências na ordem de exibição (`position`). Uma ocorrência fora do contrato (data inválida)
 * fica de fora sozinha: as outras e a lição continuam (H7, "uma ocorrência que falha não derruba o resto").
 */
private fun List<OccurrenceDto>.toOccurrences(): List<Occurrence> =
    mapNotNull { dto ->
        try {
            Occurrence(id = dto.id, position = dto.position, clip = dto.clip.toClip())
        } catch (invalid: DateTimeParseException) {
            null
        }
    }.sortedBy { it.position }

private fun ClipDto.toClip(): Clip =
    Clip(
        id = id,
        durationMs = durationMs,
        credit = Credit(credit.workTitle, credit.origin, credit.attribution?.takeIf { it.isNotBlank() }),
        playback = playback.toPlayback(),
        englishCues = transcriptCues.cuesIn(LANGUAGE_ENGLISH),
        portugueseCues = transcriptCues.cuesIn(LANGUAGE_PORTUGUESE),
    )

/** Cada idioma ordenado por início, como o contrato promete; idioma desconhecido fica de fora. */
private fun List<TranscriptCueDto>.cuesIn(language: String): List<TranscriptCue> =
    filter { it.language == language }
        .sortedBy { it.startMs }
        .map { TranscriptCue(startMs = it.startMs, endMs = it.endMs, text = it.text) }

private const val LANGUAGE_ENGLISH = "en"
private const val LANGUAGE_PORTUGUESE = "pt-BR"
