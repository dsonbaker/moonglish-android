package com.moonglish.app.data.account

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.UiModeManager
import android.app.backup.BackupManager
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.data.attempts.DataStoreAttemptQueueStore
import com.moonglish.app.data.completions.DataStoreCompletionQueueStore
import com.moonglish.app.data.config.DataStoreAppConfigStore
import com.moonglish.app.data.consent.DataStoreConsentRepository
import com.moonglish.app.data.learner.DataStoreLearnerSessionStore
import com.moonglish.app.data.learner.LearnerSession
import com.moonglish.app.data.onboarding.DataStoreOnboardingStore
import com.moonglish.app.data.progress.DataStoreAnsweredExercisesStore
import com.moonglish.app.data.progress.DataStoreDailyProgressStore
import com.moonglish.app.data.progress.DataStoreInARowStore
import com.moonglish.app.data.progress.DataStoreSwipeHintStore
import com.moonglish.app.data.progress.StoredShownNumbers
import com.moonglish.app.data.reminder.AlarmReminderScheduler
import com.moonglish.app.data.reminder.DataStoreReminderStore
import com.moonglish.app.data.reminder.SystemReminderNotifier
import com.moonglish.app.data.security.SecretCipher
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.DataStoreAppThemeStore
import com.moonglish.app.data.theme.SystemAppNightMode
import com.moonglish.app.widget.AlarmWidgetMidnight
import com.moonglish.app.widget.DataStoreWidgetIdsStore
import com.moonglish.app.widget.DataStoreWidgetSuggestionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A limpeza do celular depois do 204 da exclusão (S-27, spec H1 e P6): nenhum dado do aluno sobra. Os DataStores de
 * verdade do app (inclusive `app_config`, lembrete, widget, avatar, tema, consentimento e o `installation_id` cifrado), os
 * arquivos do PostHog e os caches, os alarmes do lembrete e do widget e os avisos na bandeja. A marca da exclusão vem antes de
 * tudo e é o único arquivo que fica.
 */
@RunWith(AndroidJUnit4::class)
class LocalDataWipeTest {
    private val app: MoonglishApplication = ApplicationProvider.getApplicationContext()
    private val context: Context = app
    private val marker = AccountDeletionMarker.of(context)
    private val calls = mutableListOf<String>()

    /** Cifra que não cifra: o teste lê o que ficou no arquivo do aluno. */
    private object PlainCipher : SecretCipher {
        override fun encrypt(plain: String): String = plain

        override fun decrypt(encoded: String): String = encoded
    }

    /** O aparelho de verdade, registrando quando apaga. */
    private val device =
        object : DeviceData {
            private val real = AndroidDeviceData(context)

            override fun erase(keep: File) {
                calls += "device"
                real.erase(keep)
            }
        }

    /**
     * Os 16 arquivos DataStore do app (o 14º é o avatar da Conta; o 15º, a marca da sugestão do widget, spec
     * adicionar-widget; o 16º, o tema do app, spec tema-do-app), com os nomes de verdade, nas pastas deste teste. Os do
     * [AppContainer] ficam presos às pastas do primeiro teste do Robolectric (o delegate é estático); o
     * [AppContainer.localDataStores] tem os mesmos 16, conferidos em [theContainerHandsEveryDataStoreToTheWipe].
     */
    private val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStores: Map<String, DataStore<Preferences>> =
        listOf(
            DataStoreLearnerSessionStore.FILE_NAME,
            DataStoreConsentRepository.FILE_NAME,
            DataStoreAttemptQueueStore.FILE_NAME,
            DataStoreCompletionQueueStore.FILE_NAME,
            DataStoreDailyProgressStore.FILE_NAME,
            DataStoreReminderStore.FILE_NAME,
            DataStoreInARowStore.FILE_NAME,
            DataStoreAnsweredExercisesStore.FILE_NAME,
            DataStoreSwipeHintStore.FILE_NAME,
            StoredShownNumbers.FILE_NAME,
            DataStoreOnboardingStore.FILE_NAME,
            DataStoreAppConfigStore.FILE_NAME,
            DataStoreWidgetIdsStore.FILE_NAME,
            DataStoreAvatarStore.FILE_NAME,
            DataStoreWidgetSuggestionStore.FILE_NAME,
            DataStoreAppThemeStore.FILE_NAME,
        ).associateWith { name -> PreferenceDataStoreFactory.create(scope = dataStoreScope) { context.preferencesDataStoreFile(name) } }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    private fun wipe() =
        LocalDataWipe(
            marker = marker,
            stopBackgroundWork = { calls += if (marker.isPresent()) "stop (com a marca)" else "stop (sem a marca)" },
            forgetSupportDraft = { calls += "rascunho" },
            analytics = { calls += "analytics" },
            dataStores = dataStores.values.toList(),
            device = device,
            redrawWidget = { calls += "widget" },
            ioDispatcher = Dispatchers.Unconfined,
        )

    private val alarms by lazy { shadowOf(context.getSystemService(AlarmManager::class.java)) }
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }

    /** Um aluno que usou o app: cada arquivo com algo dentro, alarmes e um aviso na bandeja. */
    private fun useTheApp() =
        runBlocking {
            dataStores.values.forEach { store -> store.edit { it[stringPreferencesKey("teste")] = "do aluno" } }
            learnerStore().apply {
                saveInstallationId(INSTALLATION_ID)
                saveSession(LearnerSession("aluno", "token", Instant.now().plus(1, ChronoUnit.HOURS)))
            }
            // O PostHog: preferências com o id anônimo, fila no cache e a fila antiga numa pasta `app_`.
            postHogPreferences().apply {
                parentFile?.mkdirs()
                writeText("<map><string name=\"anonymousId\">0197c9e0-7a00-7000-8000-0000000000aa</string></map>")
            }
            File(context.cacheDir, "posthog-disk-queue/phc_test/evento.json").apply { parentFile?.mkdirs() }.writeText("{}")
            File(context.getDir("app_posthog-disk-queue", Context.MODE_PRIVATE), "evento.json").writeText("{}")
            File(context.noBackupFilesDir, "outro").writeText("x")
            // O lembrete e a meia-noite do widget agendados, e o aviso do lembrete na bandeja.
            assertTrue(AlarmReminderScheduler(context).schedule(Instant.now().plus(1, ChronoUnit.DAYS)))
            AlarmWidgetMidnight(context).schedule(Instant.now().plus(2, ChronoUnit.HOURS))
            val manager = NotificationManagerCompat.from(context)
            manager.createNotificationChannel(
                NotificationChannelCompat
                    .Builder(SystemReminderNotifier.CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Lembrete diário")
                    .build(),
            )
            val notification: Notification =
                NotificationCompat
                    .Builder(context, SystemReminderNotifier.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_lembrete)
                    .setContentTitle("Lembrete")
                    .build()
            manager.notify(SystemReminderNotifier.NOTIFICATION_ID, notification)
        }

    private fun learnerStore() =
        DataStoreLearnerSessionStore(dataStores.getValue(DataStoreLearnerSessionStore.FILE_NAME), PlainCipher, Dispatchers.Unconfined)

    private fun postHogPreferences() = File(context.dataDir, "shared_prefs/posthog-android-phc_test.xml")

    @Test
    fun theMarkComesFirstThenBackgroundWorkStopsThenEverythingIsWipedAndTheWidgetRedrawn() =
        runBlocking {
            useTheApp()

            wipe().wipe()

            assertEquals(listOf("stop (com a marca)", "rascunho", "analytics", "device", "widget"), calls)
        }

    @Test
    fun everyDataStoreIsEmptyIncludingTheInstallationIdConfigReminderWidgetAndConsent() =
        runBlocking {
            useTheApp()
            assertEquals(dataStores.keys, datastoreFiles())

            wipe().wipe()

            assertEquals("nenhum arquivo DataStore sobra", emptySet<String>(), datastoreFiles())
            dataStores.forEach { (name, store) ->
                assertTrue(
                    name,
                    store.data
                        .first()
                        .asMap()
                        .isEmpty(),
                )
            }
            val learner = learnerStore().read()
            assertEquals(null, learner.installationId)
            assertEquals(null, learner.session)
        }

    @Test
    fun theContainerHandsEveryDataStoreToTheWipe() {
        // Um por arquivo do app, sem repetir. Um DataStore novo que fique de fora ainda some com a pasta `files/`.
        assertEquals(
            dataStores.size,
            app.container.localDataStores
                .toSet()
                .size,
        )
    }

    @Test
    fun theAppThemeKeptByTheSystemGoesBackToFollowingThePhone() {
        SystemAppNightMode(context).apply(AppTheme.DARK)

        // O passo do aparelho da limpeza (também o da próxima subida do processo, se ela for cortada).
        AndroidDeviceData(context).erase(keep = marker.file)

        // O tema guardado pelo sistema (Android 12+) também sai: a próxima abertura não fica no tema da conta excluída.
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, shadowOf(context.getSystemService(UiModeManager::class.java)).applicationNightMode)
    }

    private fun datastoreFiles(): Set<String> =
        File(context.filesDir, "datastore")
            .list()
            .orEmpty()
            .map { it.removeSuffix(".preferences_pb") }
            .toSet()

    @Test
    fun postHogFilesCachesAndOtherFoldersAreGoneAndOnlyTheMarkStays() =
        runBlocking {
            useTheApp()

            wipe().wipe()

            assertFalse("preferências do PostHog", postHogPreferences().exists())
            assertEquals(
                "cache",
                emptyList<String>(),
                context.cacheDir
                    .list()
                    .orEmpty()
                    .toList(),
            )
            assertFalse("fila antiga do PostHog", File(context.dataDir, "app_app_posthog-disk-queue").exists())
            assertEquals(
                listOf(marker.file.name),
                context.noBackupFilesDir
                    .list()
                    .orEmpty()
                    .toList(),
            )
            assertTrue(marker.isPresent())
        }

    @Test
    fun theWipeTellsTheBackupManagerSoTheNextBackupReplacesTheOldOne() =
        runBlocking {
            useTheApp()
            val backup = shadowOf(BackupManager(context))
            val before = backup.dataChangedCount

            wipe().wipe()

            // O backup anterior (com o id do PostHog, se o aparelho for anterior a estas regras) é substituído.
            assertEquals(before + 1, backup.dataChangedCount)
        }

    @Test
    fun reminderAndWidgetAlarmsAndNotificationsAreCancelled() =
        runBlocking {
            useTheApp()
            assertEquals(2, alarms.scheduledAlarms.size)
            assertEquals(1, notifications.allNotifications.size)

            wipe().wipe()

            assertEquals(0, alarms.scheduledAlarms.size)
            assertEquals(0, notifications.allNotifications.size)
            assertEquals(null, NotificationManagerCompat.from(context).getNotificationChannelCompat(SystemReminderNotifier.CHANNEL_ID))
        }

    @Test
    fun theNextProcessStartFinishesAWipeCutShortAndTheS02ShowsTheNotice() {
        // O processo morreu depois da marca e antes do fim: o arquivo do aluno ainda está lá.
        marker.write()
        val leftover = File(context.filesDir, "datastore/learner_session.preferences_pb").apply { parentFile?.mkdirs() }
        leftover.writeText("restos")

        val notice = LocalDataWipe.finishAfterProcessStart(marker, AndroidDeviceData(context))

        assertTrue(notice)
        assertFalse(leftover.exists())
        assertTrue("a marca fica até a S-02 mostrar o aviso", marker.isPresent())
    }

    @Test
    fun aNormalProcessStartWipesNothing() {
        val kept = File(context.filesDir, "datastore/learner_session.preferences_pb").apply { parentFile?.mkdirs() }
        kept.writeText("do aluno")

        val notice = LocalDataWipe.finishAfterProcessStart(marker, AndroidDeviceData(context))

        assertFalse(notice)
        assertTrue(kept.exists())
    }

    private companion object {
        const val INSTALLATION_ID = "5f0c6a8e-2b1d-4c3e-9f7a-1d2e3f4a5b6c"
    }
}
