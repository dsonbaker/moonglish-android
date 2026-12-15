package com.moonglish.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.MoonglishApi
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.network.apiCall
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

/** As duas chamadas do progresso, já convertidas em [ApiResult]. */
interface ProgressRemote {
    /** `GET /v1/progress`. */
    suspend fun progress(): ApiResult<ProgressDto>

    /** `PATCH /v1/progress/settings`. */
    suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto>
}

/** As chamadas reais, com o token do aluno anônimo (renovado uma vez num 401, como as outras). */
class NetworkProgressRemote(
    private val api: MoonglishApi,
    private val learner: LearnerRepository,
    private val json: Json,
) : ProgressRemote {
    override suspend fun progress(): ApiResult<ProgressDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.getProgress(authorization) } }

    override suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> =
        apiCall(json) { learner.withAuthorization { authorization -> api.updateProgressSettings(authorization, request) } }
}

/** Onde a meta diária fica guardada entre aberturas do app. */
interface DailyProgressStore {
    suspend fun read(): DailyProgressSnapshot

    suspend fun write(snapshot: DailyProgressSnapshot)
}

/**
 * A meta diária num arquivo do DataStore (`files/datastore/daily_progress.preferences_pb`), fora do backup
 * e da transferência entre aparelhos como o resto de `datastore/`. Arquivo ilegível ou falha de disco não
 * travam o app: vale o padrão (meta 3) e a próxima gravação tenta de novo.
 */
class DataStoreDailyProgressStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) : DailyProgressStore {
    private val key = stringPreferencesKey(PREFERENCE_NAME)

    override suspend fun read(): DailyProgressSnapshot = readOrNull() ?: DailyProgressSnapshot()

    /**
     * O que está guardado, ou nulo quando o arquivo está ilegível (falha de leitura ou conteúdo que não se
     * decodifica). Nada guardado ainda é o padrão (meta 3, nenhuma lição). O widget (S-41) mostra o estado
     * inicial com o nulo, em vez de uma meta que pode estar errada.
     */
    suspend fun readOrNull(): DailyProgressSnapshot? {
        val prefs =
            try {
                dataStore.data.first()
            } catch (failure: IOException) {
                return null
            }
        val stored = prefs[key] ?: return DailyProgressSnapshot()
        return try {
            json.decodeFromString(DailyProgressSnapshot.serializer(), stored)
        } catch (invalid: SerializationException) {
            null
        } catch (invalid: IllegalArgumentException) {
            null
        }
    }

    override suspend fun write(snapshot: DailyProgressSnapshot) {
        try {
            dataStore.edit { it[key] = json.encodeToString(DailyProgressSnapshot.serializer(), snapshot) }
        } catch (failure: IOException) {
            // Fica em memória; a próxima mudança grava o estado inteiro de novo.
        }
    }

    companion object {
        /** Nome do arquivo do DataStore. */
        const val FILE_NAME = "daily_progress"

        private const val PREFERENCE_NAME = "daily_progress"
    }
}
