package com.moonglish.app.data.learner

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.moonglish.app.data.security.SecretCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

/** O aluno anônimo guardado no DataStore, com o token e os identificadores cifrados. */
class LearnerSessionStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    /** Cifra reversível de teste: o Keystore real não roda na JVM. */
    private val cipher =
        object : SecretCipher {
            override fun encrypt(plain: String): String = "cifrado:" + plain.reversed()

            override fun decrypt(encoded: String): String? = encoded.removePrefix("cifrado:").takeIf { it != encoded }?.reversed()
        }

    private fun TestScope.dataStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("learner_session.preferences_pb") }

    private fun store(
        dataStore: DataStore<Preferences>,
        secretCipher: SecretCipher = cipher,
    ) = DataStoreLearnerSessionStore(dataStore, secretCipher, testDispatcher)

    @Test
    fun emptyStoreHasNoLearner() =
        runTest(testDispatcher) {
            val stored = store(dataStore()).read()

            assertNull(stored.installationId)
            assertNull(stored.session)
        }

    @Test
    fun savesAndReadsTheAnonymousLearner() =
        runTest(testDispatcher) {
            val dataStore = dataStore()
            val session = LearnerSession("learner-1", "token-1", Instant.parse("2026-12-28T12:00:00Z"))
            store(dataStore).saveInstallationId("install-1")
            store(dataStore).saveSession(session)

            val stored = store(dataStore).read()

            assertEquals("install-1", stored.installationId)
            assertEquals(session, stored.session)
        }

    @Test
    fun tokenAndIdsAreNotStoredInClearText() =
        runTest(testDispatcher) {
            val dataStore = dataStore()
            store(dataStore).saveInstallationId("install-1")
            store(dataStore).saveSession(LearnerSession("learner-1", "token-1", Instant.parse("2026-12-28T12:00:00Z")))

            val raw =
                dataStore.data
                    .first()
                    .asMap()
                    .values
                    .map { it.toString() }

            listOf("install-1", "learner-1", "token-1").forEach { secret ->
                assertTrue("$secret gravado sem cifra", raw.none { it == secret })
            }
        }

    @Test
    fun unreadableValuesAreTreatedAsMissing() =
        runTest(testDispatcher) {
            val dataStore = dataStore()
            store(dataStore).saveInstallationId("install-1")
            val lostKey =
                object : SecretCipher {
                    override fun encrypt(plain: String): String = plain

                    override fun decrypt(encoded: String): String? = null
                }

            assertNull(store(dataStore, lostKey).read().installationId)
        }
}
