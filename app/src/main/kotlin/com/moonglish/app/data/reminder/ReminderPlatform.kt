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
import java.time.Duration
import java.time.Instant

/** Agenda e cancela o alarme do lembrete no celular. */
interface ReminderScheduler {
    /** Agenda o próximo lembrete para [at] (alarme inexato, até 1 h depois, L29); `false` se o sistema recusou. */
    fun schedule(at: Instant): Boolean

    fun cancel()
}

/** Se o celular deixa o lembrete aparecer e se falta o pedido do Android 13+. */
interface NotificationAccess {
    /** O sistema deixa a notificação do lembrete sair agora (permissão, app e canal). */
    fun allowed(): Boolean

    /** Android 13+ sem POST_NOTIFICATIONS concedida: "Ativar lembrete" pede a permissão (S-30). */
    fun needsRequest(): Boolean
}

/** Mostra e tira da bandeja a notificação do lembrete. */
interface ReminderNotifier {
    /**
     * `true` quando a notificação saiu. Sem toque, o sistema a tira da bandeja depois de [timeout]: a
     * meia-noite do fuso do celular, calculada na hora de postar ([ReminderRules.untilEndOfDay]).
     */
    fun post(
        message: ReminderMessage,
        timeout: Duration,
    ): Boolean

    /** Tira da bandeja o aviso do lembrete, pelo id; sem efeito quando ele não está lá. */
    fun cancel()
}

/**
 * O alarme do lembrete no `AlarmManager` do sistema: `setAndAllowWhileIdle` com `RTC_WAKEUP`, inexato e
 * sem permissão nova (spec seção 11). É o tipo que o sistema deixa disparar em Doze e com a Economia de
 * energia, dentro da cota de alarmes do app; um alarme de janela comum fica retido até o app abrir (bug do
 * QA da 04c). O alarme leva o instante agendado, para o recebedor saber de que dia ele é.
 */
class AlarmReminderScheduler(
    context: Context,
) : ReminderScheduler {
    private val context = context.applicationContext
    private val alarms: AlarmManager? = ContextCompat.getSystemService(this.context, AlarmManager::class.java)

    override fun schedule(at: Instant): Boolean {
        val manager = alarms ?: return false
        val operation = ReminderAlarmReceiver.pendingIntent(context, at, PendingIntent.FLAG_UPDATE_CURRENT) ?: return false
        return try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), operation)
            true
        } catch (refused: RuntimeException) {
            // Raro (limite de alarmes do sistema): a S-20 volta o interruptor e avisa.
            false
        }
    }

    override fun cancel() {
        val operation = ReminderAlarmReceiver.pendingIntent(context, at = null, PendingIntent.FLAG_NO_CREATE) ?: return
        alarms?.cancel(operation)
        operation.cancel()
    }
}

/**
 * A notificação do lembrete no canal "Lembrete diário" ([CHANNEL_ID]): título e corpo do modelo da vez, já
 * montados; toque abre Hoje ([MainActivity] com o id do modelo, para `reminder_opened`) e some da barra. Sem
 * toque, some sozinha no prazo de [post] (`setTimeoutAfter`, Android 8+) ou quando [cancel] a tira (meta
 * cumprida).
 *
 * Marca (lembrete novo, H1 e P1): o ícone pequeno é o rosto do Lumi (`ic_stat_lembrete`, só alfa, branco) e a
 * cor de destaque é o `primary` dos tokens (`moonglish_primary`, gerado). Sem botão de ação e sem ícone
 * grande; o texto longo abre inteiro no aviso expandido (BigTextStyle).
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

    override fun post(
        message: ReminderMessage,
        timeout: Duration,
    ): Boolean {
        if (!allowed()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_lembrete)
                .setColor(ContextCompat.getColor(context, R.color.moonglish_primary))
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setTimeoutAfter(timeout.toMillis().coerceAtLeast(MIN_TIMEOUT_MILLIS))
                .setContentIntent(ReminderLaunch.pendingIntent(context, message.template.id))
                .build()
        return try {
            notifications.notify(NOTIFICATION_ID, notification)
            true
        } catch (refused: SecurityException) {
            false
        }
    }

    override fun cancel() {
        notifications.cancel(NOTIFICATION_ID)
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

        /** Prazo zero ou negativo deixaria o aviso para sempre na bandeja (zero desliga o timeout). */
        private const val MIN_TIMEOUT_MILLIS = 1L
    }
}

/**
 * Título e texto de cada modelo, do `strings.xml` (hub `docs/design/lembrete-novo/textos.md`, mesmas chaves).
 * Marcadores: redução foco e forma completa da próxima lição; no 08, 09 e 10, lições feitas e meta do dia,
 * com plural pela meta.
 */
class ResourceReminderTexts(
    context: Context,
) : ReminderTextRenderer {
    private val resources = context.applicationContext.resources

    override fun render(
        template: ReminderTemplate,
        inputs: ReminderInputs,
    ): ReminderText {
        val form = inputs.lesson?.form.orEmpty()
        val full = inputs.lesson?.fullForm.orEmpty()
        val done = inputs.progress?.done ?: 0
        val goal = inputs.progress?.goal ?: 0

        fun text(
            title: Int,
            body: Int,
        ) = ReminderText(resources.getString(title), resources.getString(body))
        return when (template) {
            ReminderTemplate.REDUCTION ->
                ReminderText(
                    resources.getString(R.string.reminder_reduction_title, form),
                    resources.getString(R.string.reminder_reduction_body, full, form),
                )
            ReminderTemplate.NO_SUBTITLE ->
                ReminderText(
                    resources.getString(R.string.reminder_no_subtitle_title, form),
                    resources.getString(R.string.reminder_no_subtitle_body),
                )
            ReminderTemplate.WHO_SAYS ->
                ReminderText(
                    resources.getString(R.string.reminder_who_says_title, form),
                    resources.getString(R.string.reminder_who_says_body),
                )
            ReminderTemplate.FULL_FORM ->
                ReminderText(
                    resources.getString(R.string.reminder_full_form_title, form),
                    resources.getString(R.string.reminder_full_form_body, full),
                )
            ReminderTemplate.MEANING ->
                ReminderText(
                    resources.getString(R.string.reminder_meaning_title, form),
                    resources.getString(R.string.reminder_meaning_body),
                )
            ReminderTemplate.THREE_TIMES ->
                ReminderText(
                    resources.getString(R.string.reminder_three_times_title, form),
                    resources.getString(R.string.reminder_three_times_body),
                )
            ReminderTemplate.SCENE ->
                ReminderText(resources.getString(R.string.reminder_scene_title, form), resources.getString(R.string.reminder_scene_body))
            ReminderTemplate.GOAL_START ->
                ReminderText(
                    resources.getQuantityString(R.plurals.reminder_goal_start_title, goal, goal),
                    resources.getString(R.string.reminder_goal_start_body, form),
                )
            ReminderTemplate.GOAL_PROGRESS ->
                ReminderText(
                    resources.getQuantityString(R.plurals.reminder_goal_progress_title, goal, done, goal),
                    resources.getString(R.string.reminder_goal_progress_body, form),
                )
            ReminderTemplate.GOAL_LESSON ->
                ReminderText(
                    resources.getString(R.string.reminder_goal_lesson_title, done + 1, goal),
                    resources.getString(R.string.reminder_goal_lesson_body, form, full),
                )
            ReminderTemplate.GENERIC_NO_SUBTITLE ->
                text(
                    R.string.reminder_generic_no_subtitle_title,
                    R.string.reminder_generic_no_subtitle_body,
                )
            ReminderTemplate.GENERIC_SCREEN -> text(R.string.reminder_generic_screen_title, R.string.reminder_generic_screen_body)
            ReminderTemplate.GENERIC_MISSED_WORDS ->
                text(R.string.reminder_generic_missed_words_title, R.string.reminder_generic_missed_words_body)
            ReminderTemplate.GENERIC_SHORTENING ->
                text(
                    R.string.reminder_generic_shortening_title,
                    R.string.reminder_generic_shortening_body,
                )
            ReminderTemplate.GENERIC_BEFORE_SERIES ->
                text(R.string.reminder_generic_before_series_title, R.string.reminder_generic_before_series_body)
            ReminderTemplate.GENERIC_QUESTION -> text(R.string.reminder_generic_question_title, R.string.reminder_generic_question_body)
            ReminderTemplate.GENERIC_STAGES -> text(R.string.reminder_generic_stages_title, R.string.reminder_generic_stages_body)
            ReminderTemplate.GENERIC_CHECK_MEANING ->
                text(R.string.reminder_generic_check_meaning_title, R.string.reminder_generic_check_meaning_body)
        }
    }
}

/** O toque na notificação: abre o app em Hoje, com o id do modelo que saiu. */
object ReminderLaunch {
    const val EXTRA_TEMPLATE = "com.moonglish.app.reminder.TEMPLATE"

    /** O extra da versão anterior (variação 1 a 4), de um aviso que ainda esteja na bandeja depois de atualizar. */
    private const val LEGACY_EXTRA_VARIATION = "com.moonglish.app.reminder.VARIATION"
    private const val LEGACY_VARIATIONS = 4

    fun pendingIntent(
        context: Context,
        template: String,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_TEMPLATE, template),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * O id do modelo da notificação tocada, ou nulo quando o app não abriu por ela. Um aviso da versão
     * anterior (variação 1 a 4) vira o id daquele texto, "lembrete-diario-01" a "-04".
     */
    fun templateFrom(intent: Intent?): String? {
        if (intent?.action != ACTION_OPEN) return null
        ReminderTemplate.ofId(intent.getStringExtra(EXTRA_TEMPLATE))?.let { return it.id }
        val legacy = intent.getIntExtra(LEGACY_EXTRA_VARIATION, 0).takeIf { it in 1..LEGACY_VARIATIONS } ?: return null
        return "lembrete-diario-0$legacy"
    }

    const val ACTION_OPEN = "com.moonglish.app.reminder.OPEN"
    private const val REQUEST_CODE = 4_001
}
