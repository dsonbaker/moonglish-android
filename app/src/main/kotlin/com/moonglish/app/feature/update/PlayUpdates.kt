package com.moonglish.app.feature.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.core.net.toUri
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import kotlinx.coroutines.CancellationException

/**
 * As chamadas à Play da S-28, atrás de uma interface para os testes trocarem por uma falsa. A ordem de tentativa fica
 * em [ForceUpdateOpener].
 */
interface PlayUpdates {
    /**
     * Abre a atualização imediata da Play (In-App Updates, `AppUpdateType.IMMEDIATE`). `false` quando ela não está
     * disponível: app que não veio da Play (o build de debug), Play antiga ou desativada, ou a versão nova ainda não
     * chegou a este aparelho.
     */
    suspend fun startImmediateUpdate(): Boolean

    /** Abre [uri] (a página do app na Play). `false` quando nada no celular abre o endereço. */
    fun openStorePage(uri: String): Boolean
}

/**
 * O "Atualizar" da S-28: a atualização imediata da Play; sem ela, a página do app pelo app da Play (`market://`); sem o
 * app da Play, a mesma página no navegador. `false` só quando nada abriu: a S-28 mostra `update_error`.
 */
class ForceUpdateOpener(
    private val play: PlayUpdates,
    private val packageName: String,
) {
    suspend fun open(): Boolean =
        play.startImmediateUpdate() ||
            play.openStorePage(marketUri(packageName)) ||
            play.openStorePage(webUri(packageName))

    companion object {
        fun marketUri(packageName: String): String = "market://details?id=$packageName"

        fun webUri(packageName: String): String = "https://play.google.com/store/apps/details?id=$packageName"
    }
}

/**
 * A Play de verdade. [launcher] é o `StartIntentSenderForResult` da Activity: a tela da Play abre por cima da S-28 e,
 * fechada sem atualizar, volta para ela (a S-28 continua enquanto a versão estiver abaixo da mínima). O resultado não
 * muda nada aqui: a volta da tela da Play é uma volta do segundo plano, e a regra consulta o servidor de novo.
 */
class PlayStoreUpdates(
    private val activity: Activity,
    private val launcher: ActivityResultLauncher<IntentSenderRequest>,
    private val manager: () -> AppUpdateManager,
) : PlayUpdates {
    override suspend fun startImmediateUpdate(): Boolean =
        try {
            val updates = manager()
            val info = updates.requestAppUpdateInfo()
            val usable =
                when (info.updateAvailability()) {
                    // Uma atualização imediata que já começou (o aluno saiu no meio): a Play retoma a mesma tela.
                    UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> true
                    UpdateAvailability.UPDATE_AVAILABLE -> info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                    else -> false
                }
            usable && updates.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unavailable: Exception) {
            // InstallException (app fora da Play, API indisponível), falha da tarefa ou do IntentSender: vai para a
            // página da Play.
            false
        }

    override fun openStorePage(uri: String): Boolean {
        val intent =
            Intent(Intent.ACTION_VIEW, uri.toUri()).apply {
                // `market://` só pelo app da Play: o texto da S-28 fala da Play Store, não de outra loja.
                if (uri.startsWith(MARKET_SCHEME)) setPackage(PLAY_STORE_PACKAGE)
            }
        return try {
            activity.startActivity(intent)
            true
        } catch (notFound: ActivityNotFoundException) {
            false
        } catch (denied: SecurityException) {
            false
        }
    }

    private companion object {
        const val MARKET_SCHEME = "market:"
        const val PLAY_STORE_PACKAGE = "com.android.vending"
    }
}
