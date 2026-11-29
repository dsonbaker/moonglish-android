package com.moonglish.app.data.lessons

import com.moonglish.app.data.network.ClipDto
import com.moonglish.app.data.network.LessonDto
import com.moonglish.app.data.network.PlaybackDto
import com.moonglish.app.data.network.TranscriptCueDto
import java.time.Instant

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

/** Crédito exibido durante todo o trecho (D-07): obra, origem e o crédito da licença, se houver. */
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

/** O que a S-09 precisa do detalhe da lição no ticket 04. */
data class LessonDetail(
    val id: String,
    val title: String,
    val cefrLevel: String,
    val nextLessonId: String?,
    val clip: Clip,
)

fun PlaybackDto.toPlayback(): Playback = Playback(clipId = clipId, hlsUrl = hlsUrl, expiresAt = Instant.parse(expiresAt))

fun LessonDto.toLessonDetail(): LessonDetail =
    LessonDetail(
        id = id,
        title = title,
        cefrLevel = cefrLevel,
        nextLessonId = nextLessonId,
        clip = clip.toClip(),
    )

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
