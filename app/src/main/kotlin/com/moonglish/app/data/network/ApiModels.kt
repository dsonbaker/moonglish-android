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
 * `LessonRedo` (Progresso diário H5): a lição está na fila de refazer do fim do feed. [position] é a
 * ordem dessa fila (primeiro as que tiveram erro, [hadErrors]), diferente da ordem do catálogo.
 */
@Serializable
data class LessonRedoDto(
    val position: Int,
    @SerialName("had_errors") val hadErrors: Boolean,
)

/**
 * `LessonSummary`. `cefr_level` e `status` ficam como texto para valores novos não quebrarem a lista.
 * `poster_blurhash` é o BlurHash do primeiro quadro do trecho (P31), opcional e nulo enquanto o
 * trecho não tem o valor; o formato é conferido só ao decodificar. `lesson_redo` só vem quando não há
 * lição `next` (as lições novas acabaram), em toda lição concluída; opcional para um servidor antigo.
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
    @SerialName("lesson_redo") val lessonRedo: LessonRedoDto? = null,
)

/** `LessonList`. */
@Serializable
data class LessonListDto(
    val lessons: List<LessonSummaryDto>,
)

/**
 * `Problem` (RFC 9457). `title` e `detail` são para quem desenvolve: nunca aparecem na tela. [cefrLevel] só
 * vem no 409 `learner_has_level` (Teste de nível): o nível que o aluno já tem. [errors] aponta os campos com
 * problema nos erros de validação (400 e 422), como o `#/reply_email` do suporte.
 */
@Serializable
data class ProblemDto(
    val type: String = "about:blank",
    val title: String = "",
    val status: Int = 0,
    val code: String? = null,
    val detail: String? = null,
    @SerialName("cefr_level") val cefrLevel: String? = null,
    val errors: List<FieldErrorDto> = emptyList(),
)

/** `FieldError`: o campo do corpo ([pointer], como `#/body`) ou o cabeçalho ([header]) com problema. */
@Serializable
data class FieldErrorDto(
    val pointer: String? = null,
    val header: String? = null,
    val detail: String = "",
)

/** `LearnerLevel`: o nível do aluno gravado (`POST /v1/placement/beginner`). Fica como texto, como nas lições. */
@Serializable
data class LearnerLevelDto(
    @SerialName("cefr_level") val cefrLevel: String,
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

/** `Credit`: obra, origem e o crédito da licença (D-07; o crédito fica em "Créditos do trecho", P41c). */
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

/** `PhraseHighlight`: onde a redução está em `phrase.text`, em unidades UTF-16 (índices de `String`). */
@Serializable
data class PhraseHighlightDto(
    val start: Int,
    val length: Int,
)

/** `WelcomeSampleLine`: uma forma da frase da amostra das Boas-vindas, com a parte da redução destacada. */
@Serializable
data class WelcomeSampleLineDto(
    val text: String,
    val highlight: PhraseHighlightDto,
)

/**
 * `WelcomeSample` (`GET /v1/welcome-sample`, S-02, onboarding H1): a frase como se escreve e como se fala, o sentido
 * em pt-BR e a reprodução assinada do trecho, renovada em `POST /v1/clips/{id}/playback` com [clipId]. Igual para
 * todo aluno; nada do aluno.
 */
@Serializable
data class WelcomeSampleDto(
    val written: WelcomeSampleLineDto,
    val spoken: WelcomeSampleLineDto,
    val meaning: String,
    @SerialName("clip_id") val clipId: String,
    val playback: PlaybackDto,
)

/**
 * `FocusReduction.phrase`: a frase do trecho em que a redução aparece. A S-11 mostra só [text]; a S-10
 * mostra também o sentido em pt-BR ([meaning]) e a redução destacada ([highlight]).
 */
@Serializable
data class ReductionPhraseDto(
    val text: String,
    val meaning: String? = null,
    val highlight: PhraseHighlightDto? = null,
)

/**
 * `FocusReduction`: o que a S-11 mostra ("Redução entendida": forma, forma completa e frase) e o que a
 * S-10 mostra (a frase com o destaque, o sentido e a [explanation], "Por que soa assim"). Os campos da
 * S-10 são opcionais aqui para uma resposta sem eles não derrubar a lição: a S-10 só esconde a seção.
 */
@Serializable
data class FocusReductionDto(
    val id: String,
    val form: String,
    @SerialName("full_form") val fullForm: String,
    val explanation: String? = null,
    val phrase: ReductionPhraseDto? = null,
)

/**
 * `Occurrence`: a mesma redução dita em outro trecho do catálogo, para a S-10. O trecho traz obra,
 * origem, crédito, a reprodução assinada e a legenda só em `en`. A renovação da reprodução usa
 * `clip.id`, nunca o [id] da ocorrência (que responde 404 em `POST /v1/clips/{id}/playback`).
 */
@Serializable
data class OccurrenceDto(
    val id: String,
    val position: Int,
    val clip: ClipDto,
)

/**
 * `Lesson` (`getLesson`), com o que a S-09, a S-10 e a S-11 usam: o trecho, os exercícios, a redução
 * foco e as 2 ou 3 ocorrências da S-10 (ticket 06). A redução e as ocorrências são opcionais aqui para
 * uma resposta sem elas não derrubar a lição: a S-11 só esconde a linha e a S-10, a seção.
 */
@Serializable
data class LessonDto(
    val id: String,
    val position: Int,
    val title: String,
    @SerialName("cefr_level") val cefrLevel: String,
    @SerialName("next_lesson_id") val nextLessonId: String? = null,
    val clip: ClipDto,
    @SerialName("focus_reduction") val focusReduction: FocusReductionDto? = null,
    val exercises: List<ExerciseDto> = emptyList(),
    val occurrences: List<OccurrenceDto> = emptyList(),
)

/** `ChoiceOption`. */
@Serializable
data class ChoiceOptionDto(
    val id: String,
    val text: String,
)

/** Modelo da lacuna: a frase exibida é `text_before` + lacuna + `text_after`. */
@Serializable
data class GapDto(
    @SerialName("text_before") val textBefore: String = "",
    @SerialName("text_after") val textAfter: String = "",
)

/**
 * `Exercise`: `MeaningChoiceExercise` ou `ListenGapExercise`, escolhido por `type`. Um modelo só, com
 * os campos dos dois tipos opcionais, para um tipo novo do contrato ser ignorado sem quebrar a lição.
 * Traz a resposta esperada (o app corrige sem rede, D4). `already_correct` (decisão L10) diz se o aluno
 * já acertou o exercício, para o XP sem rede; sem o campo (servidor ou mock antigos), vale `false`.
 */
@Serializable
data class ExerciseDto(
    val id: String,
    val position: Int,
    val type: String,
    val prompt: String = "",
    val options: List<ChoiceOptionDto> = emptyList(),
    @SerialName("correct_option_id") val correctOptionId: String? = null,
    val gap: GapDto? = null,
    @SerialName("expected_answer") val expectedAnswer: String? = null,
    @SerialName("accepted_answers") val acceptedAnswers: List<String> = emptyList(),
    @SerialName("already_correct") val alreadyCorrect: Boolean = false,
)

/**
 * `ExerciseAttemptRequest`. Sem valores padrão: com `encodeDefaults` desligado no [NetworkModule.json],
 * um padrão sumiria do corpo, e o contrato exige todos os campos (`loop_range_used` também vai sempre).
 * [answer] é o id da opção ou o texto digitado: nunca vai para log nem para evento.
 */
@Serializable
data class ExerciseAttemptRequestDto(
    @SerialName("exercise_id") val exerciseId: String,
    val answer: String,
    @SerialName("attempt_number") val attemptNumber: Int,
    @SerialName("subtitle_stage") val subtitleStage: Int,
    @SerialName("subtitle_manually_enabled") val subtitleManuallyEnabled: Boolean,
    @SerialName("slow_playback_used") val slowPlaybackUsed: Boolean,
    @SerialName("loop_range_used") val loopRangeUsed: Boolean,
    @SerialName("replay_count") val replayCount: Int,
    @SerialName("answered_at") val answeredAt: String,
) {
    override fun toString(): String =
        "ExerciseAttemptRequestDto(exerciseId=$exerciseId, answer=<oculto>, attemptNumber=$attemptNumber, " +
            "subtitleStage=$subtitleStage, answeredAt=$answeredAt)"
}

/** `ExerciseAttemptResult`: a correção do servidor, que é a que fica registrada. */
@Serializable
data class ExerciseAttemptResultDto(
    @SerialName("exercise_id") val exerciseId: String,
    @SerialName("attempt_number") val attemptNumber: Int,
    val correct: Boolean,
    @SerialName("expected_answer") val expectedAnswer: String,
    /**
     * XP que a tentativa rendeu pela regra do servidor (Progresso diário H2): 10, 5 ou 0. Opcional para
     * um servidor antigo não derrubar a correção: sem o campo, vale a regra do aparelho.
     */
    @SerialName("xp_earned") val xpEarned: Int? = null,
)

/**
 * `LessonCompletionRequest`. Sem valores padrão: com `encodeDefaults` desligado no [NetworkModule.json],
 * um padrão sumiria do corpo, e o contrato exige os 3 primeiros campos. [localDate] é a data da conclusão
 * no fuso do celular (`local_date`, decisão L3); nula (conclusão gravada por uma versão antiga do app),
 * sai do corpo (`explicitNulls = false`) e o servidor usa o dia de `completed_at` no fuso do aluno.
 */
@Serializable
data class LessonCompletionRequestDto(
    @SerialName("correct_count") val correctCount: Int,
    val total: Int,
    @SerialName("completed_at") val completedAt: String,
    @SerialName("local_date") val localDate: String?,
)

/**
 * `LessonCompletion`: a conclusão registrada (201) ou a mesma de antes, num reenvio com a mesma chave (200).
 * [dailyGoal], [day] e [streak] (Progresso diário H3 e H4) são a meta, o dia da conclusão e a sequência
 * depois dela; opcionais para um servidor antigo.
 */
@Serializable
data class LessonCompletionDto(
    val id: String,
    @SerialName("lesson_id") val lessonId: String,
    @SerialName("correct_count") val correctCount: Int,
    val total: Int,
    @SerialName("completed_at") val completedAt: String,
    @SerialName("daily_goal") val dailyGoal: Int? = null,
    val day: DayProgressDto? = null,
    val streak: StreakDto? = null,
)

/** `DayProgress`: um dia local do aluno, para a meta diária (o "2" de "2 de 3"). */
@Serializable
data class DayProgressDto(
    val date: String,
    @SerialName("lessons_completed") val lessonsCompleted: Int,
    @SerialName("goal_met") val goalMet: Boolean,
)

/**
 * `Streak`: a sequência (dias seguidos com a meta cumprida, contando hoje só depois da meta de hoje), a
 * maior sequência e os congelamentos disponíveis (0 a 2).
 */
@Serializable
data class StreakDto(
    val current: Int,
    val longest: Int,
    @SerialName("streak_freezes_available") val streakFreezesAvailable: Int,
)

/**
 * `ProgressNotice`, achatado: o `type` decide quais campos valem (`streak_freeze_used` com
 * [protectedDates]; `streak_reset` com [missedDate] e [longest]). Tudo é opcional aqui para um `type`
 * novo, com outros campos, não derrubar a resposta: o app ignora o que não conhece (contrato).
 * As datas são dias de prática do aluno: nunca vão para log nem para evento.
 */
@Serializable
data class ProgressNoticeDto(
    val id: String? = null,
    val type: String? = null,
    @SerialName("protected_dates") val protectedDates: List<String> = emptyList(),
    @SerialName("missed_date") val missedDate: String? = null,
    val longest: Int? = null,
) {
    override fun toString(): String = "ProgressNoticeDto(id=$id, type=$type, dias=<ocultos>, longest=$longest)"
}

/** `StreakWeekDay`: um dia de "Esta semana" da S-16; [state] fica como texto para um valor novo não quebrar. */
@Serializable
data class StreakWeekDayDto(
    val date: String,
    val state: String,
)

/**
 * `WeekXp`: o XP da semana (segunda a domingo no fuso do aluno, a partir de [weekStart]) e o de sempre
 * ([total]), para a S-07.
 */
@Serializable
data class WeekXpDto(
    val week: Int,
    @SerialName("week_start") val weekStart: String,
    val total: Int,
)

/**
 * `Progress` (`getProgress` e a resposta de `updateProgressSettings`), só com o que o app usa: a meta
 * diária, o fuso que o servidor tem do aluno, o dia de hoje, a sequência, os avisos pendentes, a semana
 * da S-16 (`streak_week`, fora de `streak`) e os totais da S-07 (ticket 06: [xp], [lessonsCompleted] e
 * [reductionsUnderstood]). Sequência, avisos, semana e totais são opcionais aqui para um servidor antigo.
 * [timezone] é dado pessoal (indica a região): nunca vai para log nem para evento.
 *
 * Abertura do app (Teste de nível, L7): [cefrLevel] é o nível do aluno (nulo sem nível) e
 * [onboardingCompleted] diz se a primeira abertura foi concluída. Os dois são opcionais aqui: um servidor
 * antigo, sem eles, não conhece o teste de nível, e a abertura segue para Hoje como antes.
 */
@Serializable
data class ProgressDto(
    @SerialName("daily_goal") val dailyGoal: Int,
    val timezone: String,
    val today: DayProgressDto,
    val streak: StreakDto? = null,
    @SerialName("pending_notices") val pendingNotices: List<ProgressNoticeDto> = emptyList(),
    @SerialName("streak_week") val streakWeek: List<StreakWeekDayDto> = emptyList(),
    val xp: WeekXpDto? = null,
    @SerialName("lessons_completed") val lessonsCompleted: Int? = null,
    @SerialName("reductions_understood") val reductionsUnderstood: Int? = null,
    @SerialName("cefr_level") val cefrLevel: String? = null,
    @SerialName("onboarding_completed") val onboardingCompleted: Boolean? = null,
    /**
     * Respostas da S-44 (onboarding H5): os objetivos (`LearningGoal`) e o período de treino (`PracticePeriod`).
     * Nulos quando o aluno pulou, ainda não respondeu ou a resposta foi apagada; campo ausente vale nulo.
     */
    @SerialName("learning_goals") val learningGoals: List<String>? = null,
    @SerialName("practice_period") val practicePeriod: String? = null,
) {
    override fun toString(): String =
        "ProgressDto(dailyGoal=$dailyGoal, timezone=<oculto>, cefrLevel=$cefrLevel, onboardingCompleted=$onboardingCompleted, " +
            "learningGoals=${if (learningGoals == null) "null" else "<oculto>"}, " +
            "practicePeriod=${if (practicePeriod == null) "null" else "<oculto>"}, " +
            "today=$today, streak=$streak, " +
            "pendingNotices=${pendingNotices.size}, streakWeek=${streakWeek.size}, xp=$xp, " +
            "lessonsCompleted=$lessonsCompleted, reductionsUnderstood=$reductionsUnderstood)"
}

/**
 * `ProgressSettingsRequest` (`PATCH /v1/progress/settings`). Campo nulo sai do corpo
 * (`explicitNulls = false`) e fica como está no servidor; o corpo leva [dailyGoal] ou [timezone].
 * [changedAt] só vai com a meta que ficou na fila sem rede (R4.1). [timezone] nunca vai para log.
 *
 * [onboardingCompleted] (Teste de nível, L7) só vai como `true`, junto com [dailyGoal], no "Fazer a primeira
 * lição" da S-04 ([onboardingGoal]); nas outras mudanças fica nulo e sai do corpo. O contrato não aceita
 * `false`: o construtor recusa.
 */
@Serializable
data class ProgressSettingsRequestDto(
    @SerialName("daily_goal") val dailyGoal: Int?,
    val timezone: String?,
    @SerialName("changed_at") val changedAt: String?,
    @SerialName("onboarding_completed") val onboardingCompleted: Boolean? = null,
    @SerialName("learning_goals") val learningGoals: List<String>? = null,
    @SerialName("practice_period") val practicePeriod: String? = null,
) {
    init {
        require(onboardingCompleted != false) { "onboarding_completed só vai como true" }
        require(onboardingCompleted == null || dailyGoal != null) { "onboarding_completed só vai junto com daily_goal" }
        require(learningGoals == null || learningGoals.isNotEmpty()) { "learning_goals vazio dá 422: pergunta pulada sai do corpo" }
    }

    override fun toString(): String =
        "ProgressSettingsRequestDto(dailyGoal=$dailyGoal, timezone=${if (timezone == null) "null" else "<oculto>"}, " +
            "changedAt=$changedAt, onboardingCompleted=$onboardingCompleted, " +
            "learningGoals=${if (learningGoals == null) "null" else "<oculto>"}, " +
            "practicePeriod=${if (practicePeriod == null) "null" else "<oculto>"})"

    companion object {
        /**
         * As respostas da S-44 (onboarding H5): só o que o aluno respondeu. Pergunta pulada fica nula e sai do corpo
         * (`explicitNulls = false`), e o servidor mantém o que tinha. Nunca manda lista vazia (422).
         */
        fun aboutYou(
            learningGoals: List<String>?,
            practicePeriod: String?,
        ): ProgressSettingsRequestDto =
            ProgressSettingsRequestDto(
                dailyGoal = null,
                timezone = null,
                changedAt = null,
                learningGoals = learningGoals?.takeIf { it.isNotEmpty() },
                practicePeriod = practicePeriod,
            )

        /** A meta da S-04 com a primeira abertura concluída, no mesmo pedido (L7). */
        fun onboardingGoal(
            dailyGoal: Int,
            timezone: String?,
        ): ProgressSettingsRequestDto =
            ProgressSettingsRequestDto(dailyGoal = dailyGoal, timezone = timezone, changedAt = null, onboardingCompleted = true)
    }
}

/**
 * `ContentReportRequest` (S-12). [exerciseId] e [text] são opcionais: nulos, saem do corpo
 * (`explicitNulls = false` no [NetworkModule.json]), como pede o contrato. [category] é o valor de
 * `ContentReportCategory`. [text] é texto livre e pode ter dado pessoal: nunca vai para log, evento ou
 * relatório de falha.
 */
@Serializable
data class ContentReportRequestDto(
    @SerialName("lesson_id") val lessonId: String,
    @SerialName("clip_id") val clipId: String,
    @SerialName("exercise_id") val exerciseId: String?,
    val category: String,
    val text: String?,
) {
    override fun toString(): String =
        "ContentReportRequestDto(lessonId=$lessonId, clipId=$clipId, exerciseId=$exerciseId, category=$category, text=<oculto>)"
}

/** `ContentReport`: o Reporte registrado (201) ou o mesmo de antes, num reenvio com a mesma chave (200). */
@Serializable
data class ContentReportDto(
    val id: String,
    @SerialName("created_at") val createdAt: String,
)

/**
 * `PlacementClip`: o trecho de um item do teste de nível, sem `transcript_cues` (o teste é sem legenda). O id é o
 * de `POST /v1/clips/{id}/playback`, para renovar a reprodução.
 */
@Serializable
data class PlacementClipDto(
    val id: String,
    @SerialName("duration_ms") val durationMs: Long,
    val credit: CreditDto,
    val playback: PlaybackDto,
)

/** `PlacementItem`: trecho, pergunta e as 3 alternativas. Não traz a alternativa certa (R1.4). */
@Serializable
data class PlacementItemDto(
    val id: String,
    val position: Int,
    @SerialName("max_items") val maxItems: Int,
    val clip: PlacementClipDto,
    val prompt: String,
    val options: List<ChoiceOptionDto>,
)

/** `PlacementResult`: o nível já gravado no aluno e se o teste parou antes do 8º item. */
@Serializable
data class PlacementResultDto(
    @SerialName("cefr_level") val cefrLevel: String,
    @SerialName("stopped_early") val stoppedEarly: Boolean,
)

/**
 * `Placement` (`PlacementInProgress` ou `PlacementFinished`, pelo `status`): `in_progress` traz o [item],
 * `finished` traz o [result]. Nenhum dos dois diz se a resposta estava certa.
 */
@Serializable
data class PlacementDto(
    val id: String,
    val status: String,
    val item: PlacementItemDto? = null,
    val result: PlacementResultDto? = null,
)

/** `PlacementAnswerRequest`: o item respondido e a alternativa escolhida. Nunca vai para log nem para a análise. */
@Serializable
data class PlacementAnswerRequestDto(
    @SerialName("item_id") val itemId: String,
    @SerialName("option_id") val optionId: String,
) {
    override fun toString(): String = "PlacementAnswerRequestDto(<oculto>)"
}

/** `MinAppVersion`: versão mínima por plataforma. O app Android compara [android] com o próprio `versionCode` (ticket 05). */
@Serializable
data class MinAppVersionDto(
    val android: Int,
    val ios: String,
)

/**
 * `AppConfig` (`getAppConfig`, sem token): versão mínima, endereços das páginas web e e-mail de suporte. Cada
 * endereço e o e-mail podem vir `null` (P-D2): o item que depende dele some da tela. Os campos são obrigatórios no
 * contrato, mas chegam como opcionais aqui: um campo ausente vale como `null`, nunca derruba a leitura.
 */
@Serializable
data class AppConfigDto(
    @SerialName("min_app_version") val minAppVersion: MinAppVersionDto,
    @SerialName("privacy_policy_url") val privacyPolicyUrl: String? = null,
    @SerialName("terms_url") val termsUrl: String? = null,
    @SerialName("faq_url") val faqUrl: String? = null,
    @SerialName("content_removal_url") val contentRemovalUrl: String? = null,
    @SerialName("account_deletion_url") val accountDeletionUrl: String? = null,
    @SerialName("support_email") val supportEmail: String? = null,
) {
    override fun toString(): String = "AppConfigDto(minAppVersion=$minAppVersion, <endereços e e-mail ocultos>)"
}

/**
 * `SupportMessageRequest` (S-24, `createSupportMessage`). [subject] é o valor de `SupportMessageSubject`. [replyEmail]
 * nulo sai do corpo (`explicitNulls = false` no [NetworkModule.json]): o contrato pede o campo ausente, nunca `null`
 * nem vazio. [body] e [replyEmail] são dado pessoal: nunca vão para log, evento ou relatório de falha.
 */
@Serializable
data class SupportMessageRequestDto(
    val subject: String,
    val body: String,
    @SerialName("reply_email") val replyEmail: String?,
) {
    override fun toString(): String =
        "SupportMessageRequestDto(subject=$subject, body=<oculto>, replyEmail=${if (replyEmail == null) "null" else "<oculto>"})"
}

/** `SupportMessage`: a mensagem gravada (201). */
@Serializable
data class SupportMessageDto(
    val id: String,
)
