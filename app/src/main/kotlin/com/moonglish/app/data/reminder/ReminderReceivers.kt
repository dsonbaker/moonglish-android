package com.moonglish.app.data.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moonglish.app.MoonglishApplication
import java.time.Instant

/**
 * O alarme do lembrete tocou: decide se a notificação sai ([ReminderRepository.onAlarm]) e agenda o do dia
 * seguinte, no horário. Não exportado: só o alarme do próprio app chega aqui.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FIRE) return
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, NO_TIME).takeIf { it != NO_TIME }?.let(Instant::ofEpochMilli)
        val reminder = (context.applicationContext as? MoonglishApplication)?.reminder ?: return
        val pending = goAsync()
        // O repositório desiste em 9 s e chama o finish sempre, também no estouro.
        reminder.handleAlarm(scheduledAt) { pending.finish() }
    }

    companion object {
        const val ACTION_FIRE = "com.moonglish.app.reminder.FIRE"

        /**
         * O horário do lembrete que o alarme leva. Os elos intermediários da cadeia da 04e (ainda pendentes no
         * celular de quem atualizou) levam o horário da notificação e tocam antes dele: [ReminderRepository.onAlarm]
         * só agenda o alarme único.
         */
        const val EXTRA_SCHEDULED_AT = "com.moonglish.app.reminder.SCHEDULED_AT"
        private const val NO_TIME = Long.MIN_VALUE

        /** O mesmo da 04d e da 04e: agendar o alarme único substitui um elo da cadeia ainda pendente. */
        internal const val REQUEST_CODE = 4_002

        /** O `PendingIntent` do alarme ([at] nulo só para achar o que já existe, com [PendingIntent.FLAG_NO_CREATE]). */
        fun pendingIntent(
            context: Context,
            at: Instant?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_FIRE)
            if (at != null) intent.putExtra(EXTRA_SCHEDULED_AT, at.toEpochMilli())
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
