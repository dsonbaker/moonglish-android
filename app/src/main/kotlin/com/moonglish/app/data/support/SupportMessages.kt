package com.moonglish.app.data.support

import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.ProblemDto
import com.moonglish.app.data.network.SupportMessageDto
import com.moonglish.app.data.network.SupportMessageRequestDto
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** Assunto da Mensagem de suporte (`SupportMessageSubject` do contrato), na ordem da S-24 (P4 A). */
enum class SupportSubject(
    val apiValue: String,
) {
    HELP("help"),
    MY_DATA("my_data"),
    OTHER("other"),
    ;

    /** E-mail para resposta obrigatório só em Meus dados (P3 B). */
    val emailRequired: Boolean get() = this == MY_DATA

    companion object {
        fun fromApiValue(value: String?): SupportSubject? = entries.firstOrNull { it.apiValue == value }
    }
}

/** Os campos da S-24 que podem ter erro (o assunto sempre tem um valor escolhido). */
enum class SupportField {
    MESSAGE,
    EMAIL,
}

/** O erro de um campo, com o texto de textos.md (S-24 e "Pendentes", P3 B). */
enum class SupportFieldError {
    /** Mensagem vazia ou só com espaços: `support_field_message_empty`. */
    MESSAGE_EMPTY,

    /** Mensagem acima do limite (o servidor recusou o tamanho): `support_message_full`. */
    MESSAGE_TOO_LONG,

    /** Meus dados sem e-mail: `support_field_email_required`. */
    EMAIL_REQUIRED,

    /** E-mail fora do formato: `support_field_email_invalid`. */
    EMAIL_INVALID,
}

/**
 * As regras do `SupportMessageRequest` (api/openapi.yaml) conferidas no aparelho antes do envio (spec H2): a mensagem
 * tem de 1 a 2000 caracteres contados em pontos de código Unicode (como o servidor conta), com pelo menos um que não
 * seja espaço; o e-mail tem até 254 e é obrigatório só em Meus dados (P3 B).
 */
object SupportMessageRules {
    const val BODY_MAX_CODE_POINTS: Int = 2_000
    const val EMAIL_MAX_CODE_POINTS: Int = 254

    /** A partir de quantos caracteres faltando o apoio da mensagem vira a contagem (estados.md, seção 7). */
    const val REMAINING_NOTICE_FROM: Int = 200

    /** Um texto sem espaço, um `@`, um texto sem espaço, um ponto e um texto sem espaço: "nome@exemplo.com". */
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+$")

    fun codePoints(text: CharSequence): Int = Character.codePointCount(text, 0, text.length)

    /** [text] cortado em [max] pontos de código, sem partir um par substituto (emoji). */
    fun limit(
        text: String,
        max: Int,
    ): String = if (codePoints(text) <= max) text else text.substring(0, text.offsetByCodePoints(0, max))

    /** Quantos caracteres ainda cabem na mensagem. */
    fun remaining(body: String): Int = (BODY_MAX_CODE_POINTS - codePoints(body)).coerceAtLeast(0)

    fun isValidEmail(email: String): Boolean = codePoints(email) <= EMAIL_MAX_CODE_POINTS && EMAIL.matches(email)

    fun messageError(body: String): SupportFieldError? =
        when {
            body.isBlank() -> SupportFieldError.MESSAGE_EMPTY
            codePoints(body) > BODY_MAX_CODE_POINTS -> SupportFieldError.MESSAGE_TOO_LONG
            else -> null
        }

    fun emailError(
        subject: SupportSubject,
        email: String,
    ): SupportFieldError? {
        val trimmed = email.trim()
        return when {
            trimmed.isEmpty() -> if (subject.emailRequired) SupportFieldError.EMAIL_REQUIRED else null
            isValidEmail(trimmed) -> null
            else -> SupportFieldError.EMAIL_INVALID
        }
    }

    /** O erro de um campo que o servidor apontou (422), com o texto que o aluno tem agora. */
    fun serverError(
        field: SupportField,
        subject: SupportSubject,
        body: String,
        email: String,
    ): SupportFieldError =
        when (field) {
            SupportField.MESSAGE -> if (body.isBlank()) SupportFieldError.MESSAGE_EMPTY else SupportFieldError.MESSAGE_TOO_LONG
            SupportField.EMAIL ->
                if (email.isBlank() && subject.emailRequired) SupportFieldError.EMAIL_REQUIRED else SupportFieldError.EMAIL_INVALID
        }
}

/**
 * Uma Mensagem de suporte (`support_message`, CONTEXT.md) pronta para enviar. [body] e [replyEmail] são dado pessoal:
 * nunca vão para log, evento de análise de uso ou relatório de falha, nem por um `toString`.
 */
data class SupportMessage(
    val subject: SupportSubject,
    val body: String,
    val replyEmail: String?,
) {
    fun toRequest(): SupportMessageRequestDto = SupportMessageRequestDto(subject = subject.apiValue, body = body, replyEmail = replyEmail)

    override fun toString(): String =
        "SupportMessage(subject=$subject, body=<oculto>, replyEmail=${if (replyEmail == null) "null" else "<oculto>"})"
}

/** O resultado do envio, no formato que a S-24 precisa para escolher o estado (estados.md, seção 7). */
sealed interface SupportSendResult {
    /** 201: a mensagem foi gravada. */
    data object Sent : SupportSendResult

    /** Sem rede: nada foi enviado. */
    data object Offline : SupportSendResult

    /** 5xx, 400, 401 depois da renovação, resposta fora do contrato ou tempo esgotado. */
    data object Failed : SupportSendResult

    /** 429: limite de mensagens da última hora. */
    data object RateLimited : SupportSendResult

    /** 422 com `errors[].pointer` em campos da tela ([fields] nunca vazio). */
    data class Invalid(
        val fields: Set<SupportField>,
    ) : SupportSendResult
}

/** Uma chamada a `POST /v1/support-messages`. */
fun interface SupportMessageSender {
    suspend fun send(message: SupportMessage): SupportSendResult
}

/**
 * `POST /v1/support-messages` (`createSupportMessage`, spec H2 e H3) com o token do aluno anônimo, renovado uma vez num
 * 401 como nas outras chamadas:
 * - sem rede, nem tenta ([SupportSendResult.Offline]);
 * - até [timeoutMillis] (15 s, estados.md seção 2) com o botão e o voltar travados; depois, erro com "Tentar de novo";
 * - 422 com `errors[].pointer` em `#/body` ou `#/reply_email` aponta o campo; `#/subject` ou sem ponteiro, erro comum;
 * - 429 explica o limite de envio.
 *
 * Sem fila no aparelho e sem `Idempotency-Key` (contrato): o texto fica na tela e no rascunho, e o aluno tenta de novo.
 * O cliente HTTP não tem interceptor de log ([com.moonglish.app.data.network.NetworkModule]).
 */
class NetworkSupportMessageSender(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
    private val isOnline: () -> Boolean,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
) : SupportMessageSender {
    override suspend fun send(message: SupportMessage): SupportSendResult {
        if (!isOnline()) return SupportSendResult.Offline
        val result =
            withTimeoutOrNull(timeoutMillis) {
                apiCall(json) {
                    learner.withAuthorization { authorization ->
                        val response = api.createSupportMessage(authorization, message.toRequest())
                        // O 401 sobe para a renovação do token; os outros status a tela decide.
                        if (response.code() == HTTP_UNAUTHORIZED) throw HttpException(response)
                        response
                    }
                }
            } ?: return SupportSendResult.Failed
        return when (result) {
            is ApiResult.Success -> result.value.toSendResult()
            is ApiResult.Failure ->
                if (result.error == ApiError.Network && !isOnline()) SupportSendResult.Offline else SupportSendResult.Failed
        }
    }

    private fun Response<SupportMessageDto>.toSendResult(): SupportSendResult =
        when {
            isSuccessful -> SupportSendResult.Sent
            code() == HTTP_UNPROCESSABLE ->
                invalidFields().takeIf { it.isNotEmpty() }?.let(SupportSendResult::Invalid)
                    ?: SupportSendResult.Failed
            code() == HTTP_TOO_MANY_REQUESTS -> SupportSendResult.RateLimited
            else -> SupportSendResult.Failed
        }

    /** Os campos apontados no 422. `detail` é para quem desenvolve e nunca aparece na tela. */
    private fun Response<SupportMessageDto>.invalidFields(): Set<SupportField> {
        val problem =
            try {
                errorBody()?.string()?.takeIf { it.isNotBlank() }?.let { json.decodeFromString<ProblemDto>(it) }
            } catch (unreadable: IOException) {
                null
            } catch (invalid: SerializationException) {
                null
            } catch (invalid: IllegalArgumentException) {
                null
            }
        return problem
            ?.errors
            .orEmpty()
            .mapNotNullTo(LinkedHashSet()) { error -> POINTERS[error.pointer] }
    }

    companion object {
        /** O máximo com o botão e o voltar travados (estados.md, seção 2). */
        const val TIMEOUT_MILLIS: Long = 15_000L

        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_UNPROCESSABLE = 422
        private const val HTTP_TOO_MANY_REQUESTS = 429

        private val POINTERS: Map<String, SupportField> =
            mapOf(
                "#/body" to SupportField.MESSAGE,
                "#/reply_email" to SupportField.EMAIL,
            )
    }
}
