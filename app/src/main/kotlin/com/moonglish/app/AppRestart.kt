package com.moonglish.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Recomeça o app como numa instalação nova, depois da conta excluída e do celular limpo (S-27). */
fun interface AppRestarter {
    fun restartAsNewInstall()
}

/**
 * Abre a [MainActivity] numa tarefa nova (sem nada da pilha anterior) e termina este processo, para nada da memória
 * dele sobrar: meta diária, filas, sessão do aluno, telas e o SDK do PostHog. O sistema sobe um processo novo para a
 * Activity; nele, a abertura vê o aparelho vazio e vai às Boas-vindas (S-02), que mostram "Conta e dados excluídos."
 * pela marca da exclusão ([MoonglishApplication.takeAccountDeletedNotice]). Se o sistema não abrir a Activity, o app
 * fica fechado e a próxima abertura chega ao mesmo lugar.
 */
class ProcessAppRestarter(
    context: Context,
) : AppRestarter {
    private val context = context.applicationContext

    override fun restartAsNewInstall() {
        // O processo termina mesmo se o sistema recusar a Activity: a marca da exclusão leva a próxima abertura à S-02.
        try {
            context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
        } finally {
            Runtime.getRuntime().exit(0)
        }
    }
}
