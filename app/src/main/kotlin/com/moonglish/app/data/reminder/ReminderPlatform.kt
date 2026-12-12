package com.moonglish.app.data.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.moonglish.app.MainActivity
import com.moonglish.app.R

/** Agenda e cancela o alarme do lembrete no celular: um só pendente por vez. */
interface ReminderScheduler {
    /** Agenda o próximo alarme da cadeia ([ReminderWake]), no lugar do pendente; `false` se o sistema recusou. */
    fun schedule(wake: ReminderWake): Boolean

    fun cancel()
}

/** Se o celular deixa o lembrete aparecer e se falta o pedido do Android 13+. */
interface NotificationAccess {
    /** O sistema deixa a notificação do lembrete sair agora (permissão, app e canal). */
    fun allowed(): Boolean

    /** Android 13+ sem POST_NOTIFICATIONS concedida: "Ativar lembrete" pede a permissão (S-30). */
    fun needsRequest(): Boolean
}

/** Mostra a notificação do lembrete. */
fun interface ReminderNotifier {
    /** `true` quando a notificação saiu. */
    fun post(message: ReminderMessage): Boolean
}

/**
 * O alarme do lembrete no `AlarmManager` do sistema: `setAndAllowWhileIdle` com `RTC_WAKEUP`, inexato e
 * sem permissão nova (spec seção 11). É o tipo que o sistema deixa disparar em Doze e com a Economia de
 * energia, dentro da cota de alarmes do app; um alarme de janela comum fica retido até o app abrir (bug do
 * QA da 04c). Cada alarme da cadeia (04e) leva o horário da notificação e se é o último, para o recebedor
 * saber de que dia ele é e se mostra a notificação ou só agenda o seguinte. Todos usam o mesmo
 * `PendingIntent`, então agendar um substitui o pendente.
 */
class AlarmReminderScheduler(
    context: Context,
) : ReminderScheduler {
    private val context = context.applicationContext
    private val alarms: AlarmManager? = ContextCompat.getSystemService(this.context, AlarmManager::class.java)

    override fun schedule(wake: ReminderWake): Boolean {
        val manager = alarms ?: return false
        val operation = ReminderAlarmReceiver.pendingIntent(context, wake, PendingIntent.FLAG_UPDATE_CURRENT) ?: return false
        return try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wake.at.toEpochMilli(), operation)
            true
        } catch (refused: RuntimeException) {
            // Raro (limite de alarmes do sistema): a S-20 volta o interruptor e avisa.
            false
        }
    }

    override fun cancel() {
        val operation = ReminderAlarmReceiver.pendingIntent(context, wake = null, PendingIntent.FLAG_NO_CREATE) ?: return
        alarms?.cancel(operation)
        operation.cancel()
    }
}

/**
 * A notificação do lembrete no canal "Lembrete diário" ([CHANNEL_ID]): título e corpo da variação da vez,
 * toque abre Hoje ([MainActivity] com a variação, para `reminder_opened`) e some da barra.
 */
class SystemReminderNotifier(
    context: Context,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : ReminderNotifier,
    NotificationAccess {
    private val context = context.applicationContext
    private val notifications = NotificationManagerCompat.from(this.context)

    override fun allowed(): Boolean {
        ensureChannel()
        if (needsRequest()) return false
        if (!notifications.areNotificationsEnabled()) return false
        val channel = notifications.getNotificationChannelCompat(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    override fun needsRequest(): Boolean =
        sdkInt >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    override fun post(message: ReminderMessage): Boolean {
        if (!allowed()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val (title, body) = ReminderTexts.of(context, message)
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_reminder)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(ReminderLaunch.pendingIntent(context, message.variation))
                .build()
        return try {
            notifications.notify(NOTIFICATION_ID, notification)
            true
        } catch (refused: SecurityException) {
            false
        }
    }

    /** O canal "Lembrete diário" (Android 8+), criado uma vez; o aluno o vê nos ajustes do celular. */
    private fun ensureChannel() {
        val manager = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notifications_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    companion object {
        const val CHANNEL_ID = "daily_reminder"
        const val NOTIFICATION_ID = 4_001
    }
}

/** Título e corpo da notificação, de `strings.xml` (textos.md, "Lembrete diário"). */
object ReminderTexts {
    fun of(
        context: Context,
        message: ReminderMessage,
    ): Pair<String, String> {
        val reduction = message.reduction
        return when (message.variation) {
            1 -> context.getString(R.string.reminder_notification_1_title) to context.getString(R.string.reminder_notification_1_body)
            2 ->
                if (reduction != null) {
                    context.getString(R.string.reminder_notification_2_title, reduction.form) to
                        context.getString(R.string.reminder_notification_2_body, reduction.form, reduction.fullForm)
                } else {
                    context.getString(R.string.reminder_notification_2_title_generic) to
                        context.getString(R.string.reminder_notification_2_body_generic)
                }
            3 -> context.getString(R.string.reminder_notification_3_title) to context.getString(R.string.reminder_notification_3_body)
            else -> context.getString(R.string.reminder_notification_4_title) to context.getString(R.string.reminder_notification_4_body)
        }
    }
}

/** O toque na notificação: abre o app em Hoje, com a variação que saiu. */
object ReminderLaunch {
    const val EXTRA_VARIATION = "com.moonglish.app.reminder.VARIATION"

    fun pendingIntent(
        context: Context,
        variation: Int,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_VARIATION, variation),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** A variação da notificação tocada, ou nula quando o app não abriu por ela. */
    fun variationFrom(intent: Intent?): Int? {
        if (intent?.action != ACTION_OPEN) return null
        return intent.getIntExtra(EXTRA_VARIATION, 0).takeIf { it in 1..ReminderRules.VARIATIONS }
    }

    const val ACTION_OPEN = "com.moonglish.app.reminder.OPEN"
    private const val REQUEST_CODE = 4_001
}
