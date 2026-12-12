package com.moonglish.app.data.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moonglish.app.MoonglishApplication
import java.time.Instant

/**
 * Um alarme da cadeia do lembrete tocou (04e): o último decide se a notificação sai
 * ([ReminderRepository.onAlarm]) e agenda a cadeia do dia seguinte; o intermediário só agenda o seguinte
 * ([ReminderRepository.onWake]). Não exportado: só o alarme do próprio app chega aqui.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FIRE) return
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, NO_TIME).takeIf { it != NO_TIME }?.let(Instant::ofEpochMilli)
        // Alarme agendado antes da cadeia (versão anterior do app) não tem o extra: é o da notificação.
        val final = intent.getBooleanExtra(EXTRA_FINAL, true)
        val reminder = (context.applicationContext as? MoonglishApplication)?.reminder ?: return
        val pending = goAsync()
        // O repositório desiste em 9 s e chama o finish sempre, também no estouro.
        reminder.handleAlarm(scheduledAt, final) { pending.finish() }
    }

    companion object {
        const val ACTION_FIRE = "com.moonglish.app.reminder.FIRE"
        const val EXTRA_SCHEDULED_AT = "com.moonglish.app.reminder.SCHEDULED_AT"

        /** `true` no alarme da notificação; `false` no intermediário, que só agenda o seguinte. */
        const val EXTRA_FINAL = "com.moonglish.app.reminder.FINAL"
        private const val NO_TIME = Long.MIN_VALUE
        private const val REQUEST_CODE = 4_002

        /**
         * O `PendingIntent` do alarme, o mesmo para todos os elos da cadeia: o extra diz qual é. [wake] nulo só
         * para achar o que já existe, com [PendingIntent.FLAG_NO_CREATE].
         */
        fun pendingIntent(
            context: Context,
            wake: ReminderWake?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_FIRE)
            if (wake != null) {
                intent.putExtra(EXTRA_SCHEDULED_AT, wake.target.toEpochMilli())
                intent.putExtra(EXTRA_FINAL, wake.final)
            }
            return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

/**
 * O celular reiniciou, o app foi atualizado ou a hora ou o fuso mudaram: o lembrete é agendado de novo
 * para o horário certo no fuso atual (alarmes somem ao reiniciar; o instante agendado vale para o fuso de
 * antes). Só ações protegidas, que só o sistema envia.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        val reminder = (context.applicationContext as? MoonglishApplication)?.reminder ?: return
        val pending = goAsync()
        // O repositório desiste em 9 s e chama o finish sempre, também no estouro.
        reminder.handleReschedule { pending.finish() }
    }

    companion object {
        val RESCHEDULE_ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
    }
}
