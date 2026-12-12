package com.moonglish.app.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.format.DateTimeParseException

/** Por que uma chamada à API falhou, no formato que a UI precisa para escolher o estado. */
sealed interface ApiError {
    /** Sem resposta do servidor: sem rede, DNS, conexão recusada ou tempo esgotado. */
    data object Network : ApiError

    /**
     * Resposta HTTP de erro, com o `code` estável do Problem Details (RFC 9457) quando veio. [cefrLevel] é o
     * nível que o aluno já tem, só no 409 `learner_has_level` (Teste de nível).
     */
    data class Http(
        val status: Int,
        val code: String?,
        val cefrLevel: String? = null,
    ) : ApiError

    /** Resposta fora do contrato (JSON que não bate com os modelos). */
    data object InvalidResponse : ApiError

    /**
     * O aparelho não conseguiu cifrar ou guardar a sessão: o Keystore ou a cifra falharam ao criar a
     * chave ou ao cifrar (`GeneralSecurityException`, `KeyStoreException`, `ProviderException`). A
     * tela mostra o erro com "Tentar de novo"; a chave é criada de novo na próxima tentativa.
     */
    data object SecureStorage : ApiError
}

sealed interface ApiResult<out T> {
    data class Success<T>(
        val value: T,
    ) : ApiResult<T>

    data class Failure(
        val error: ApiError,
    ) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> =
    when (this) {
        is ApiResult.Success -> ApiResult.Success(transform(value))
        is ApiResult.Failure -> this
    }

/**
 * Converte as exceções do Retrofit e do OkHttp em [ApiResult], num lugar só. As do Keystore e da
 * cifra, que a sessão do aluno usa antes da chamada, viram [ApiError.SecureStorage] em vez de
 * fecharem o app (alguns aparelhos lançam ao criar a chave ou ao cifrar).
 */
suspend inline fun <T> apiCall(
    json: Json,
    crossinline block: suspend () -> T,
): ApiResult<T> =
    try {
        ApiResult.Success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (http: HttpException) {
        ApiResult.Failure(http.toApiError(json))
    } catch (io: IOException) {
        ApiResult.Failure(ApiError.Network)
    } catch (invalid: SerializationException) {
        ApiResult.Failure(ApiError.InvalidResponse)
    } catch (invalid: IllegalArgumentException) {
        ApiResult.Failure(ApiError.InvalidResponse)
    } catch (invalid: DateTimeParseException) {
        ApiResult.Failure(ApiError.InvalidResponse)
    } catch (keystore: GeneralSecurityException) {
        // Inclui KeyStoreException e as falhas de chave inválida ou parâmetro do Keystore.
        ApiResult.Failure(ApiError.SecureStorage)
    } catch (keystore: ProviderException) {
        ApiResult.Failure(ApiError.SecureStorage)
    }

/** Lê o `code` do corpo `application/problem+json`; sem corpo legível, fica só o status. */
fun HttpException.toApiError(json: Json): ApiError.Http {
    val problem =
        try {
            response()
                ?.errorBody()
                ?.string()
                ?.takeIf { it.isNotBlank() }
                ?.let { json.decodeFromString<ProblemDto>(it) }
        } catch (unreadable: IOException) {
            null
        } catch (invalid: SerializationException) {
            null
        } catch (invalid: IllegalArgumentException) {
            null
        }
    return ApiError.Http(status = code(), code = problem?.code, cefrLevel = problem?.cefrLevel)
}
