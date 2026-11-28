package com.moonglish.app.data.learner

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.security.SecretCipher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant

/** Sessão do aluno anônimo guardada no aparelho. */
data class LearnerSession(
    val learnerId: String,
    val accessToken: String,
    val expiresAt: Instant,
) {
    override fun toString(): String = "LearnerSession(learnerId=<oculto>, accessToken=<oculto>, expiresAt=$expiresAt)"
}

/** O que o aparelho guarda do aluno: o identificador de instalação e a última sessão. */
data class StoredLearner(
    val installationId: String?,
    val session: LearnerSession?,
) {
    override fun toString(): String =
        "StoredLearner(installationId=${if (installationId == null) "null" else "<oculto>"}, session=$session)"
}

interface LearnerSessionStore {
    suspend fun read(): StoredLearner

    suspend fun saveInstallationId(installationId: String)

    suspend fun saveSession(session: LearnerSession)
}

/**
 * DataStore com os valores cifrados pelo [SecretCipher] (Keystore). O arquivo fica fora do backup
 * (`backup_rules.xml` e `data_extraction_rules.xml`): a chave do Keystore não vai junto, então um
 * backup restaurado não seria legível. Desinstalar apaga o aluno do aparelho.
 */
class DataStoreLearnerSessionStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
    private val ioDispatcher: CoroutineDispatcher,
) : LearnerSessionStore {
    override suspend fun read(): StoredLearner =
        withContext(ioDispatcher) {
            val prefs =
                dataStore.data
                    .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                    .first()
            val installationId = prefs[INSTALLATION_ID]?.let(cipher::decrypt)
            val learnerId = prefs[LEARNER_ID]?.let(cipher::decrypt)
            val accessToken = prefs[ACCESS_TOKEN]?.let(cipher::decrypt)
            val expiresAt = prefs[EXPIRES_AT_EPOCH_SECONDS]?.let(Instant::ofEpochSecond)
            val session =
                if (learnerId != null && accessToken != null && expiresAt != null) {
                    LearnerSession(learnerId, accessToken, expiresAt)
                } else {
                    null
                }
            StoredLearner(installationId = installationId, session = session)
        }

    override suspend fun saveInstallationId(installationId: String) {
        withContext(ioDispatcher) {
            val encrypted = cipher.encrypt(installationId)
            dataStore.edit { it[INSTALLATION_ID] = encrypted }
        }
    }

    override suspend fun saveSession(session: LearnerSession) {
        withContext(ioDispatcher) {
            val learnerId = cipher.encrypt(session.learnerId)
            val token = cipher.encrypt(session.accessToken)
            dataStore.edit {
                it[LEARNER_ID] = learnerId
                it[ACCESS_TOKEN] = token
                it[EXPIRES_AT_EPOCH_SECONDS] = session.expiresAt.epochSecond
            }
        }
    }

    companion object {
        /** Nome do arquivo do DataStore (`files/datastore/learner_session.preferences_pb`). */
        const val FILE_NAME = "learner_session"

        private val INSTALLATION_ID = stringPreferencesKey("installation_id")
        private val LEARNER_ID = stringPreferencesKey("learner_id")
        private val ACCESS_TOKEN = stringPreferencesKey("access_token")
        private val EXPIRES_AT_EPOCH_SECONDS = longPreferencesKey("expires_at_epoch_seconds")
    }
}
