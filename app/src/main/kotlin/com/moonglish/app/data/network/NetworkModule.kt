package com.moonglish.app.data.network

import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP da API. Sem interceptor de log: token, `installation_id` e corpos nunca vão para o
 * logcat, nem no debug.
 */
object NetworkModule {
    val json: Json =
        Json {
            // O contrato pede que o app ignore campos novos nas respostas.
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private const val CONNECT_TIMEOUT_SECONDS = 10L
    private const val READ_TIMEOUT_SECONDS = 15L
    private const val CALL_TIMEOUT_SECONDS = 30L

    fun okHttpClient(mockPrefer: String = ""): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .apply { if (mockPrefer.isNotBlank()) addInterceptor(mockPreferInterceptor(mockPrefer)) }
            .build()

    fun api(
        baseUrl: String,
        client: OkHttpClient,
    ): MoonglishApi =
        Retrofit
            .Builder()
            .baseUrl(normalizedBaseUrl(baseUrl))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MoonglishApi::class.java)

    /** O Retrofit exige a barra no fim da URL base. */
    fun normalizedBaseUrl(baseUrl: String): String = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

    /**
     * Só no debug, contra o mock do contrato: `Prefer: code=500` ou `Prefer: example=lista-vazia`
     * escolhem outra resposta do contrato (README do repo api), para ver os estados de Hoje.
     */
    private fun mockPreferInterceptor(prefer: String) =
        Interceptor { chain ->
            chain.proceed(
                chain
                    .request()
                    .newBuilder()
                    .header("Prefer", prefer)
                    .build(),
            )
        }
}
