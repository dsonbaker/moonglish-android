package com.moonglish.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.moonglish.app.MainActivity

/**
 * O toque no widget (S-41, H3). Os dois `PendingIntent` são explícitos (a [MainActivity] do próprio app) e
 * imutáveis:
 * - com a meta ([WidgetState.Goal]): Hoje (S-05) na próxima lição, como o toque na notificação do lembrete;
 * - antes do teste de nível ou com dado ilegível ([WidgetState.Start]): a abertura normal (S-01), igual ao
 *   ícone do app, que decide a primeira tela.
 */
object WidgetLaunch {
    /** A ação do toque com a meta: a [MainActivity] leva Hoje para a tela na próxima lição. */
    const val ACTION_OPEN_TODAY = "com.moonglish.app.widget.OPEN_TODAY"

    private const val REQUEST_TODAY = 4_101
    private const val REQUEST_OPENING = 4_102

    fun pendingIntent(
        context: Context,
        state: WidgetState,
    ): PendingIntent =
        when (state) {
            is WidgetState.Goal ->
                PendingIntent.getActivity(
                    context,
                    REQUEST_TODAY,
                    Intent(context, MainActivity::class.java)
                        .setAction(ACTION_OPEN_TODAY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            WidgetState.Start ->
                PendingIntent.getActivity(
                    context,
                    REQUEST_OPENING,
                    Intent(context, MainActivity::class.java)
                        .setAction(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
        }

    /** O app abriu pelo toque no widget com a meta: Hoje vai para a tela, na próxima lição. */
    fun opensToday(intent: Intent?): Boolean = intent?.action == ACTION_OPEN_TODAY
}
