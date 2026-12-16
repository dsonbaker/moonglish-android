package com.moonglish.app.data.onboarding

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.lessons.toPlayback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.WelcomeSampleDto
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.format.DateTimeParseException

/**
 * A amostra do cartão "como se escreve e como se fala" das Boas-vindas (S-02, onboarding H1): a frase escrita, a
 * frase falada com a parte que encurta ([shortened], em [highlightStart] com [highlightLength] unidades UTF-16), o
 * sentido em pt-BR e o trecho ([clipId]) que o "Ouvir" toca. Igual para todo aluno: nada do aluno.
 */
@Serializable
data class WelcomeSample(
    val written: String,
    val spoken: String,
    @SerialName("highlight_start") val highlightStart: Int,
    @SerialName("highlight_length") val highlightLength: Int,
    val meaning: String,
    @SerialName("clip_id") val clipId: String,
) {
    /** A parte da frase falada que encurta (ex. `gonna`), ou a frase inteira se o destaque não couber nela. */
    val shortened: String
        get() = if (validHighlight()) spoken.substring(highlightStart, highlightStart + highlightLength) else spoken

    /** O destaque cabe na frase falada. Fora dela, a frase aparece sem destaque. */
    fun validHighlight(): Boolean = highlightStart >= 0 && highlightLength > 0 && highlightStart + highlightLength <= spoken.length

    companion object {
        /** Da resposta do contrato; frase vazia fica de fora (o cartão não aparece). */
        fun from(dto: WelcomeSampleDto): WelcomeSample? {
            if (dto.written.text.isBlank() || dto.spoken.text.isBlank() || dto.meaning.isBlank()) return null
            return WelcomeSample(
                written = dto.written.text,
                spoken = dto.spoken.text,
                highlightStart = dto.spoken.highlight.start,
                highlightLength = dto.spoken.highlight.length,
                meaning = dto.meaning,
                clipId = dto.clipId,
            )
        }
    }
}

/** O que a S-02 sabe da amostra ao abrir. */
sealed interface WelcomeSampleLoad {
    /**
     * A amostra, para o cartão. [playback] é a reprodução assinada que veio com ela; `null` quando o texto veio do
     * aparelho (sem rede), e o "Ouvir" pede uma nova.
     */
    data class Found(
        val sample: WelcomeSample,
        val playback: Playback?,
    ) : WelcomeSampleLoad

    /**
     * Sem cartão: o servidor não tem amostra (404), deu erro, ou o aparelho está sem rede e nunca guardou uma
     * ([offline]: vale tentar de novo quando a rede voltar).
     */
    data class Missing(
        val offline: Boolean,
    ) : WelcomeSampleLoad
}

/** As chamadas da amostra, já convertidas em [ApiResult]. */
interface WelcomeSampleRemote {
    /** `GET /v1/welcome-sample`. */
    suspend fun fetch(): ApiResult<WelcomeSampleDto>

    /** `POST /v1/clips/{id}/playback`: reprodução assinada nova, quando a que veio venceu. */
    suspend fun renewPlayback(clipId: String): ApiResult<Playback>
}

/** As chamadas reais, com o token do aluno anônimo (renovado uma vez num 401, como as outras). */
class NetworkWelcomeSampleRemote(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : WelcomeSampleRemote {
    override suspend fun fetch(): ApiResult<WelcomeSampleDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.getWelcomeSample(authorization) } }

    override suspend fun renewPlayback(clipId: String): ApiResult<Playback> =
        apiCall(json) { learner.withAuthorization { api.renewClipPlayback(it, clipId) }.toPlayback() }
}

/** A última amostra recebida, guardada no aparelho para o cartão mostrar o texto sem rede (spec, seção 7). */
interface WelcomeSampleStore {
    suspend fun read(): WelcomeSample?

    /** Guarda [sample]; `null` apaga (o servidor disse que não há amostra). */
    suspend fun write(sample: WelcomeSample?)
}

/**
 * No mesmo arquivo da primeira abertura (`onboarding.preferences_pb`), numa chave própria: sai com ele na exclusão da
 * conta. Só o texto da amostra e o id do trecho, sem a URL assinada. Arquivo ilegível ou falha de disco valem "sem
 * amostra guardada".
 */
class DataStoreWelcomeSampleStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) : WelcomeSampleStore {
    override suspend fun read(): WelcomeSample? {
        val stored =
            try {
                dataStore.data.first()[SAMPLE]
            } catch (failure: IOException) {
                null
            } ?: return null
        return try {
            json.decodeFromString(WelcomeSample.serializer(), stored)
        } catch (invalid: SerializationException) {
            null
        } catch (invalid: IllegalArgumentException) {
            null
        }
    }

    override suspend fun write(sample: WelcomeSample?) {
        try {
            dataStore.edit { prefs ->
                if (sample == null) prefs.remove(SAMPLE) else prefs[SAMPLE] = json.encodeToString(WelcomeSample.serializer(), sample)
            }
        } catch (failure: IOException) {
            // Fica sem guardar: sem rede, a próxima abertura mostra as Boas-vindas sem o cartão.
        }
    }

    private companion object {
        val SAMPLE = stringPreferencesKey("welcome_sample")
    }
}

/**
 * A amostra das Boas-vindas (onboarding H1, spec seção 7): busca no servidor e guarda o texto no aparelho.
 *
 * - Com resposta: o cartão com a amostra e a reprodução assinada que veio com ela.
 * - 404 (sem amostra configurada, ou a configurada deixou de valer): sem cartão, e o texto guardado é esquecido.
 * - Sem rede: o texto guardado da última vez, sem a reprodução (o "Ouvir" avisa que precisa de conexão); sem nada
 *   guardado, sem cartão até a rede voltar.
 * - Outro erro (500, resposta fora do contrato): sem cartão e sem aviso.
 */
class WelcomeSampleRepository(
    private val remote: WelcomeSampleRemote,
    private val store: WelcomeSampleStore,
    private val isOnline: () -> Boolean,
) {
    suspend fun load(): WelcomeSampleLoad {
        if (!isOnline()) return stored(offline = true)
        return when (val result = remote.fetch()) {
            is ApiResult.Success -> {
                val sample = WelcomeSample.from(result.value) ?: return WelcomeSampleLoad.Missing(offline = false)
                val playback =
                    try {
                        result.value.playback.toPlayback()
                    } catch (invalid: DateTimeParseException) {
                        null
                    }
                store.write(sample)
                WelcomeSampleLoad.Found(sample, playback)
            }
            is ApiResult.Failure -> {
                val error = result.error
                when {
                    error is ApiError.Http && error.status == HTTP_NOT_FOUND -> {
                        store.write(null)
                        WelcomeSampleLoad.Missing(offline = false)
                    }
                    error == ApiError.Network && !isOnline() -> stored(offline = true)
                    else -> WelcomeSampleLoad.Missing(offline = false)
                }
            }
        }
    }

    /** Reprodução assinada nova para o trecho da amostra. */
    suspend fun renewPlayback(clipId: String): ApiResult<Playback> = remote.renewPlayback(clipId)

    private suspend fun stored(offline: Boolean): WelcomeSampleLoad =
        store.read()?.let { WelcomeSampleLoad.Found(it, playback = null) } ?: WelcomeSampleLoad.Missing(offline = offline)

    private companion object {
        const val HTTP_NOT_FOUND = 404
    }
}
