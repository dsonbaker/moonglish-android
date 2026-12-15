package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.moonglish.app.MoonglishApplication

/**
 * O widget da tela inicial (S-41) no sistema: adicionado, redimensionado (pequeno ou médio, pelo tamanho),
 * celular reiniciado ou app atualizado (o sistema pede a atualização) e hora ou fuso mudados (ações protegidas,
 * só o sistema envia) redesenham o widget e agendam a meia-noite no fuso de agora. Removido, sai o
 * `widget_removed`. O trabalho é do [WidgetUpdater] do processo.
 */
class MoonglishWidgetProvider : AppWidgetProvider() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action in TIME_ACTIONS) {
            refresh(context, goAsync())
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        refresh(context, goAsync())
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        refresh(context, goAsync())
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        val widget = (context.applicationContext as? MoonglishApplication)?.widget
        if (widget == null) {
            pending?.finish()
            return
        }
        widget.onDeleted(appWidgetIds) { pending?.finish() }
    }

    override fun onRestored(
        context: Context,
        oldWidgetIds: IntArray,
        newWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        val widget = (context.applicationContext as? MoonglishApplication)?.widget
        if (widget == null) {
            pending?.finish()
            return
        }
        widget.onRestored(oldWidgetIds, newWidgetIds) { pending?.finish() }
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as? MoonglishApplication)?.widget?.onAllRemoved()
    }

    companion object {
        val TIME_ACTIONS = setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}

/** A meia-noite no fuso do aluno: a meta volta a 0 no widget. Não exportado: só o alarme do app chega aqui. */
class WidgetMidnightReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_MIDNIGHT) return
        refresh(context, goAsync())
    }

    companion object {
        const val ACTION_MIDNIGHT = "com.moonglish.app.widget.MIDNIGHT"
    }
}

/**
 * Pede o redesenho ao [WidgetUpdater] do processo e termina o recebedor quando ele acaba. [pending] é nulo
 * quando o método do provedor é chamado fora de um `onReceive` (testes).
 */
private fun refresh(
    context: Context,
    pending: BroadcastReceiver.PendingResult?,
) {
    val widget = (context.applicationContext as? MoonglishApplication)?.widget
    if (widget == null) {
        pending?.finish()
        return
    }
    widget.refresh { pending?.finish() }
}
