package com.moonglish.app.data.support

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.DeviceData
import com.moonglish.app.data.account.LocalDataWipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * O rascunho da S-24 no arquivo DataStore `support_draft` (P7 A, spec H2 "Sair com texto"): cada mudança vai para o
 * disco sem diálogo e volta num processo novo (o sistema encerrou o app em segundo plano); o rascunho vazio e o envio
 * com 201 esvaziam o arquivo; a exclusão da conta (LocalDataWipe) também.
 */
class SupportDraftsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File by lazy { File(folder.root, "datastore/${DataStoreSupportDraftStore.FILE_NAME}.preferences_pb") }

    /** Um "processo": o DataStore aberto no arquivo e o escopo do app, cancelados juntos quando o processo morre. */
    private inner class Process {
        val scope = CoroutineScope(SupervisorJob())
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        val store = DataStoreSupportDraftStore(dataStore)
        val drafts = SupportDrafts(store = store, scope = scope)

        suspend fun kill() = scope.coroutineContext.job.cancelAndJoin()
    }

    private val processes = mutableListOf<Process>()

    private fun process(): Process = Process().also { processes += it }

    @After
    fun tearDown() =
        runBlocking {
            processes.forEach { it.kill() }
        }

    /** Espera a gravação em segundo plano chegar ao disco. */
    private suspend fun DataStoreSupportDraftStore.awaitStored(expected: SupportDraft?) {
        withTimeout(5_000) {
            while (read() != expected) delay(10)
        }
    }

    @Test
    fun theDraftIsWrittenAndComesBackInANewProcess() =
        runBlocking<Unit> {
            val first = process()
            first.drafts.keep(SupportDraft(SupportSubject.OTHER, "O áudio", "ana@"))
            first.drafts.keep(SupportDraft(SupportSubject.MY_DATA, "O áudio da lição 12", "ana@exemplo.com"))
            first.store.awaitStored(SupportDraft(SupportSubject.MY_DATA, "O áudio da lição 12", "ana@exemplo.com"))

            // O sistema encerra o processo; o próximo abre o mesmo arquivo.
            first.kill()
            val next = process()

            assertEquals(SupportDraft(SupportSubject.MY_DATA, "O áudio da lição 12", "ana@exemplo.com"), next.drafts.read())
        }

    @Test
    fun readGivesTheLastKeptDraftEvenBeforeTheDiskHasIt() =
        runBlocking<Unit> {
            val drafts = process().drafts

            drafts.keep(SupportDraft(SupportSubject.HELP, "A", ""))

            assertEquals(SupportDraft(SupportSubject.HELP, "A", ""), drafts.read())
        }

    @Test
    fun anEmptyDraftEmptiesTheFile() =
        runBlocking<Unit> {
            val process = process()
            process.drafts.keep(SupportDraft(SupportSubject.HELP, "A", ""))
            process.store.awaitStored(SupportDraft(SupportSubject.HELP, "A", ""))

            process.drafts.keep(SupportDraft(SupportSubject.OTHER, "", ""))
            process.store.awaitStored(null)

            assertTrue(
                process.dataStore.data
                    .first()
                    .asMap()
                    .isEmpty(),
            )
            assertNull(process.drafts.read())
        }

    @Test
    fun clearAfterTheSendEmptiesTheFileAndANewProcessFindsNothing() =
        runBlocking<Unit> {
            val first = process()
            first.drafts.keep(SupportDraft(SupportSubject.HELP, "texto", "ana@exemplo.com"))
            first.store.awaitStored(SupportDraft(SupportSubject.HELP, "texto", "ana@exemplo.com"))

            first.drafts.clear()
            first.store.awaitStored(null)
            first.kill()

            assertNull(process().drafts.read())
        }

    @Test
    fun theAccountDeletionWipeEmptiesTheDraft() =
        runBlocking<Unit> {
            val process = process()
            process.drafts.keep(SupportDraft(SupportSubject.MY_DATA, "Quero uma cópia", "ana@exemplo.com"))
            process.store.awaitStored(SupportDraft(SupportSubject.MY_DATA, "Quero uma cópia", "ana@exemplo.com"))

            LocalDataWipe(
                marker = AccountDeletionMarker(File(folder.root, "marca")),
                stopBackgroundWork = {},
                analytics = {},
                dataStores = listOf(process.dataStore),
                device =
                    object : DeviceData {
                        override fun erase(keep: File) = Unit
                    },
                redrawWidget = {},
                ioDispatcher = UnconfinedTestDispatcher(),
            ).wipe()

            assertTrue(
                process.dataStore.data
                    .first()
                    .asMap()
                    .isEmpty(),
            )
            assertNull(process.store.read())
        }

    @Test
    fun aFileWithAnUnknownSubjectReadsAsNoDraft() =
        runBlocking<Unit> {
            val process = process()
            process.dataStore.edit {
                it[stringPreferencesKey("subject")] = "billing"
                it[stringPreferencesKey("body")] = "texto"
            }

            assertNull(process.drafts.read())
        }
}
