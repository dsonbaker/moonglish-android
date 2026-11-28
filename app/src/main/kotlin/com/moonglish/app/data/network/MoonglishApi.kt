package com.moonglish.app.data.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

/** As operações do contrato usadas no ticket 03 (`createAnonymousLearner` e `listLessons`). */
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
}
