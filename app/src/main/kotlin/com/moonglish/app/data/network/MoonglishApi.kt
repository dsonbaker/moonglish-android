package com.moonglish.app.data.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * As operações do contrato usadas pelo app: aluno anônimo, lições, reprodução do trecho, tentativas,
 * conclusões, o Reporte, o progresso (meta diária, fuso, nível e primeira abertura), o teste de nível e o
 * "Sou iniciante", a configuração do app, a exclusão do aluno e a mensagem de suporte.
 */
interface MoonglishApi {
    /**
     * Configuração do app (`getAppConfig`, telas da loja): versão mínima, endereços das páginas web e e-mail de
     * suporte. Sem token: vale antes de o aluno existir.
     */
    @GET("v1/app-config")
    suspend fun getAppConfig(): AppConfigDto

    /**
     * Cria (201) ou recupera (200) o aluno anônimo do aparelho. Sem autenticação. Vem com a resposta inteira
     * porque o status conta: 201 é o aluno que acabou de nascer, e a abertura vai direto à S-02 (L7). Quem
     * chama trata o status de erro.
     */
    @POST("v1/learners/anonymous")
    suspend fun createAnonymousLearner(
        @Body request: AnonymousLearnerRequest,
    ): Response<AnonymousLearnerSessionDto>

    /**
     * Exclui o aluno do token e tudo ligado a ele (`deleteCurrentLearner`, S-27), só depois da confirmação do aluno. Sem
     * corpo. [analyticsDistinctId] é o id anônimo do PostHog (cabeçalho `Analytics-Distinct-Id`, P-D1 e E4); `null`
     * não manda o cabeçalho. Vem com a resposta inteira porque só o 204 conta como exclusão feita (P9): quem chama
     * trata o resto.
     */
    @DELETE("v1/learners/me")
    suspend fun deleteCurrentLearner(
        @Header("Authorization") authorization: String,
        @Header("Analytics-Distinct-Id") analyticsDistinctId: String?,
    ): Response<Unit>

    /**
     * Envia a mensagem do formulário da S-24 (`createSupportMessage`, spec H2 e H3). Vem com a resposta inteira porque o
     * status escolhe o estado da tela: 201 gravada, 422 com o campo em `errors[].pointer`, 429 com `Retry-After`. Sem
     * `Idempotency-Key` (contrato): um reenvio grava outra mensagem.
     */
    @POST("v1/support-messages")
    suspend fun createSupportMessage(
        @Header("Authorization") authorization: String,
        @Body request: SupportMessageRequestDto,
    ): Response<SupportMessageDto>

    /** Lições em ordem fixa, com o estado para o aluno do token. */
    @GET("v1/lessons")
    suspend fun listLessons(
        @Header("Authorization") authorization: String,
    ): LessonListDto

    /** Detalhe da lição (S-09): trecho com reprodução assinada e legendas com tempos. */
    @GET("v1/lessons/{id}")
    suspend fun getLesson(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
    ): LessonDto

    /** Reprodução assinada nova, quando `expires_at` passou ou o player recebeu 401 ou 403. */
    @POST("v1/clips/{id}/playback")
    suspend fun renewClipPlayback(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
    ): PlaybackDto

    /**
     * Registra uma Tentativa e devolve a correção do servidor: 201 no primeiro envio, 200 no reenvio
     * da fila com o mesmo `Idempotency-Key` (nada é duplicado).
     */
    @POST("v1/lessons/{id}/attempts")
    suspend fun createExerciseAttempt(
        @Header("Authorization") authorization: String,
        @Path("id") lessonId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: ExerciseAttemptRequestDto,
    ): ExerciseAttemptResultDto

    /**
     * Registra a conclusão da lição (`createLessonCompletion`): 201 no primeiro envio, 200 no reenvio
     * da fila com o mesmo `Idempotency-Key`, gerado quando a execução da lição começou (não conta duas
     * vezes). Refazer a lição é outra execução, com outra chave.
     */
    @POST("v1/lessons/{id}/completions")
    suspend fun createLessonCompletion(
        @Header("Authorization") authorization: String,
        @Path("id") lessonId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: LessonCompletionRequestDto,
    ): LessonCompletionDto

    /**
     * Registra o Reporte da S-12 (`createContentReport`): 201 no primeiro envio, 200 no reenvio com o
     * mesmo `Idempotency-Key` ("Tentar de novo" depois de uma resposta perdida), sem duplicar.
     */
    @POST("v1/content-reports")
    suspend fun createContentReport(
        @Header("Authorization") authorization: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: ContentReportRequestDto,
    ): ContentReportDto

    /**
     * Amostra do cartão das Boas-vindas (`getWelcomeSample`, S-02, onboarding H1). 404 quando o servidor não tem
     * amostra: a S-02 fica sem o cartão, sem aviso.
     */
    @GET("v1/welcome-sample")
    suspend fun getWelcomeSample(
        @Header("Authorization") authorization: String,
    ): WelcomeSampleDto

    /** Progresso do aluno (`getProgress`): meta diária, fuso guardado e o dia de hoje. */
    @GET("v1/progress")
    suspend fun getProgress(
        @Header("Authorization") authorization: String,
    ): ProgressDto

    /**
     * Muda a meta diária e o fuso do celular (`updateProgressSettings`); responde o progresso já com a
     * mudança. Repetir o mesmo corpo dá o mesmo resultado.
     */
    @PATCH("v1/progress/settings")
    suspend fun updateProgressSettings(
        @Header("Authorization") authorization: String,
        @Body request: ProgressSettingsRequestDto,
    ): ProgressDto

    /**
     * "Sou iniciante, começar do A1" (`choosePlacementBeginner`, S-03): grava A1 como nível do aluno. Sem
     * corpo. O aluno que já tem nível recebe 409 `learner_has_level` com o nível dele.
     */
    @POST("v1/placement/beginner")
    suspend fun choosePlacementBeginner(
        @Header("Authorization") authorization: String,
    ): LearnerLevelDto

    /**
     * Começa o teste de nível (`createPlacement`, S-03) e devolve o id e o item 1. Sem corpo. Começar de novo
     * descarta o teste em andamento no servidor. O aluno que já tem nível recebe 409 `learner_has_level`.
     */
    @POST("v1/placement")
    suspend fun createPlacement(
        @Header("Authorization") authorization: String,
    ): PlacementDto

    /**
     * Responde o item atual (`createPlacementAnswer`): o próximo item ou o fim, com o nível. Repetir a última
     * resposta (mesmo item e mesma alternativa) devolve a mesma resposta: é o "Tentar de novo".
     */
    @POST("v1/placement/{id}/answers")
    suspend fun createPlacementAnswer(
        @Header("Authorization") authorization: String,
        @Path("id") placementId: String,
        @Body request: PlacementAnswerRequestDto,
    ): PlacementDto
}
