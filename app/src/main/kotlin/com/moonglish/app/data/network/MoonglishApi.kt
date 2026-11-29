package com.moonglish.app.data.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** As operações do contrato usadas pelo app: aluno anônimo, lições e reprodução do trecho. */
interface MoonglishApi {
    /** Cria (201) ou recupera (200) o aluno anônimo do aparelho. Sem autenticação. */
    @POST("v1/learners/anonymous")
    suspend fun createAnonymousLearner(
        @Body request: AnonymousLearnerRequest,
    ): AnonymousLearnerSessionDto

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
}
