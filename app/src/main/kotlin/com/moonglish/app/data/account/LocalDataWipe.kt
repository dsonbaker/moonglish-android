package com.moonglish.app.data.account

import android.app.backup.BackupManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.moonglish.app.analytics.AnalyticsForget
import com.moonglish.app.data.reminder.AlarmReminderScheduler
import com.moonglish.app.data.reminder.SystemReminderNotifier
import com.moonglish.app.data.security.KeystoreSecretCipher
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.SystemAppNightMode
import com.moonglish.app.widget.AlarmWidgetMidnight
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Apaga os dados do celular depois da exclusão no servidor (S-27). */
fun interface LocalDataWiper {
    suspend fun wipe()
}

/**
 * Marca no aparelho que a conta foi excluída e o celular tem de estar limpo. É o único arquivo que passa pela limpeza:
 * diz à próxima subida do processo para terminar uma limpeza que tenha sido cortada no meio e para a S-02 mostrar
 * "Conta e dados excluídos." (P6). Não tem nada do aluno. Fica em `no_backup` (fora de qualquer backup).
 */
class AccountDeletionMarker(
    val file: File,
) {
    fun isPresent(): Boolean = file.exists()

    fun write() {
        file.parentFile?.mkdirs()
        file.createNewFile()
    }

    fun clear() {
        file.delete()
    }

    companion object {
        private const val FILE_NAME = "account_deleted"

        fun of(context: Context): AccountDeletionMarker = AccountDeletionMarker(File(context.noBackupFilesDir, FILE_NAME))
    }
}

/** O que o sistema e o disco guardam do app, fora dos DataStores. */
interface DeviceData {
    /**
     * Apaga tudo como numa instalação nova, menos [keep]: alarmes, avisos na bandeja, arquivos e a chave do Keystore.
     * Síncrono e sem depender de nada aberto no processo: roda também na subida do processo, antes de tudo.
     */
    fun erase(keep: File)
}

/**
 * O aparelho como numa instalação nova (o mesmo que "Limpar armazenamento" nos ajustes, menos [DeviceData.erase] `keep`):
 * - o alarme do lembrete e o da meia-noite do widget saem do `AlarmManager`;
 * - os avisos do app saem da bandeja, e o canal "Lembrete diário" sai dos ajustes (volta quando o lembrete for ligado);
 * - os arquivos: `files` (com os DataStores e o `installation_id` cifrado), `cache` (com a fila do PostHog),
 *   `no_backup`, `shared_prefs` (com o id anônimo e o opt-out do PostHog), `databases` e as pastas `app_*` (a fila
 *   antiga do PostHog);
 * - a chave do Keystore que cifrava o token e o `installation_id`;
 * - o tema do app guardado pelo sistema (Android 12+) volta a "Igual ao celular", para a próxima abertura não sair no
 *   tema da conta excluída (spec tema-do-app).
 *
 * No fim, avisa o [BackupManager] que os dados mudaram: o próximo backup substitui o anterior à exclusão, e restaurá-lo
 * não traz nada de volta.
 */
class AndroidDeviceData(
    context: Context,
) : DeviceData {
    private val context = context.applicationContext

    override fun erase(keep: File) {
        AlarmReminderScheduler(context).cancel()
        AlarmWidgetMidnight(context).cancel()
        NotificationManagerCompat.from(context).apply {
            cancelAll()
            deleteNotificationChannel(SystemReminderNotifier.CHANNEL_ID)
        }
        val dataDir = context.dataDir
        // As pastas padrão ficam (vazias); as de `Context.getDir` saem inteiras, como numa instalação nova.
        listOf(context.filesDir, context.cacheDir, context.noBackupFilesDir, File(dataDir, SHARED_PREFS_DIR), File(dataDir, DATABASES_DIR))
            .forEach { folder -> folder.listFiles()?.forEach { child -> deleteAllBut(child, keep) } }
        dataDir
            .listFiles { file -> file.isDirectory && file.name.startsWith(APP_DIR_PREFIX) }
            ?.forEach { folder -> deleteAllBut(folder, keep) }
        KeystoreSecretCipher.deleteKey()
        SystemAppNightMode(context).apply(AppTheme.DEFAULT)
        BackupManager(context).dataChanged()
    }

    /** Apaga [file] (e o que tiver dentro), menos [keep] e as pastas que levam até ele. */
    private fun deleteAllBut(
        file: File,
        keep: File,
    ) {
        if (file.absoluteFile == keep.absoluteFile) return
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteAllBut(it, keep) }
            if (!keep.absolutePath.startsWith(file.absolutePath + File.separator)) file.delete()
        } else {
            file.delete()
        }
    }

    private companion object {
        const val SHARED_PREFS_DIR = "shared_prefs"
        const val DATABASES_DIR = "databases"

        /** Pastas de `Context.getDir`, como a fila antiga do PostHog (`app_app_posthog-disk-queue`). */
        const val APP_DIR_PREFIX = "app_"
    }
}

/**
 * A limpeza do celular depois do 204 da exclusão (S-27, spec H1 e P6), para o app voltar à S-02 como instalação nova.
 * Nenhum dado do aluno sobra. A ordem:
 * 1. a marca ([marker]) primeiro: se o processo morrer no meio, a próxima subida termina a limpeza
 *    ([finishAfterProcessStart]);
 * 2. o trabalho de fundo para ([stopBackgroundWork]): filas de envio, meta diária, lembrete e widget não gravam mais
 *    nada nem pedem nada ao servidor;
 * 3. o rascunho da S-24 sai da memória ([forgetSupportDraft]), com o texto e o e-mail: nada dele vai mais para o estado
 *    salvo da Activity;
 * 4. a análise de uso esquece o aparelho ([analytics]: opt-out, fila descartada sem enviar e `reset()` do PostHog);
 * 5. todos os DataStores ([dataStores]) esvaziados: aluno e `installation_id`, configuração do app (`app_config`),
 *    escolha de análise, filas, meta diária, sequência, lembrete, widget, abertura, avatar e tema do app;
 * 6. o aparelho ([device]): alarmes, avisos, arquivos (inclusive os do PostHog e os caches) e a chave do Keystore;
 * 7. o widget redesenhado como numa instalação nova ([redrawWidget]: "Abra o Moonglish para começar").
 *
 * Quem chama abre a S-02 depois, num processo novo, sem nada da memória deste.
 */
class LocalDataWipe(
    private val marker: AccountDeletionMarker,
    private val stopBackgroundWork: suspend () -> Unit,
    private val forgetSupportDraft: () -> Unit,
    private val analytics: AnalyticsForget,
    private val dataStores: List<DataStore<Preferences>>,
    private val device: DeviceData,
    private val redrawWidget: suspend () -> Unit,
    private val ioDispatcher: CoroutineDispatcher,
) : LocalDataWiper {
    override suspend fun wipe() {
        withContext(ioDispatcher) { marker.write() }
        stopBackgroundWork()
        forgetSupportDraft()
        analytics.forget()
        dataStores.forEach { store ->
            try {
                store.edit { it.clear() }
            } catch (unwritable: IOException) {
                // O arquivo é apagado no passo seguinte de qualquer jeito.
            }
        }
        withContext(ioDispatcher) { device.erase(keep = marker.file) }
        redrawWidget()
    }

    companion object {
        /**
         * Na subida do processo, antes de abrir qualquer arquivo: com a marca presente, a exclusão aconteceu e o celular
         * é limpo de novo (de graça quando a limpeza terminou; necessário quando o processo morreu no meio dela ou quando
         * algo gravou entre a limpeza e o fim do processo). Devolve `true` com a marca presente: a S-02 mostra o aviso.
         */
        fun finishAfterProcessStart(
            marker: AccountDeletionMarker,
            device: DeviceData,
        ): Boolean {
            if (!marker.isPresent()) return false
            device.erase(keep = marker.file)
            return true
        }
    }
}
