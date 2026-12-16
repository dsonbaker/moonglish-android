package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.moonglish.app.MoonglishApplication

/**
 * O widget da tela inicial (S-41) no sistema: adicionado, celular reiniciado ou app atualizado (o sistema pede a
 * atualização), redimensionado antes do Android 12 (pequeno ou médio, pelo tamanho) e hora ou fuso mudados
 * (ações protegidas, só o sistema envia) redesenham os widgets e agendam a meia-noite no fuso de agora. Removido,
 * sai o `widget_removed`. O trabalho é do [WidgetUpdater] do processo, que confere a remoção e o último widget
 * fora da tela com o que o sistema mostra: o provedor é exportado e pode receber aviso forjado.
 *
 * Os dois widgets da lista do celular (spec adicionar-widget, P5) são dois provedores com este mesmo trabalho:
 * [MoonglishWidgetProvider] ("Meta de hoje", o pequeno) e [MoonglishMediumWidgetProvider] ("Meta e sequência", o
 * médio). O [WidgetUpdater] redesenha os widgets dos dois a cada vez.
 */
abstract class MoonglishWidgetReceiver : AppWidgetProvider() {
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
        work(context, goAsync()) { widget, done -> widget.onResized(done) }
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        work(context, goAsync()) { widget, done -> widget.onDeleted(appWidgetIds, done) }
    }

    override fun onRestored(
        context: Context,
        oldWidgetIds: IntArray,
        newWidgetIds: IntArray,
    ) {
        work(context, goAsync()) { widget, done -> widget.onRestored(oldWidgetIds, newWidgetIds, done) }
    }

    override fun onDisabled(context: Context) {
        work(context, goAsync()) { widget, done -> widget.onDisabled(done) }
    }

    companion object {
        val TIME_ACTIONS = setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}

/**
 * "Meta de hoje", o widget pequeno (2 x 2 ao entrar, `widget_info`). É o provedor de antes da spec adicionar-widget:
 * a classe e o nome no manifesto não mudam, para os widgets que o aluno já tinha continuarem ligados a ele. Só ele
 * recebe a hora e o fuso mudados, que redesenham os dois widgets.
 */
class MoonglishWidgetProvider : MoonglishWidgetReceiver()

/** "Meta e sequência", o widget médio (4 x 2 ao entrar, `widget_info_medium`), com o mesmo desenho (P5). */
class MoonglishMediumWidgetProvider : MoonglishWidgetReceiver()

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

/** Pede o redesenho ao [WidgetUpdater] do processo e termina o recebedor quando ele acaba. */
private fun refresh(
    context: Context,
    pending: BroadcastReceiver.PendingResult?,
) = work(context, pending) { widget, done -> widget.refresh(done) }

/**
 * Passa o trabalho ao [WidgetUpdater] do processo e termina o recebedor quando ele avisa (`done`), ou na hora sem
 * o widget. [pending] é nulo quando o método do provedor é chamado fora de um `onReceive` (testes).
 */
private fun work(
    context: Context,
    pending: BroadcastReceiver.PendingResult?,
    job: (widget: WidgetUpdater, done: () -> Unit) -> Unit,
) {
    val widget = (context.applicationContext as? MoonglishApplication)?.widget
    if (widget == null) {
        pending?.finish()
        return
    }
    job(widget) { pending?.finish() }
}
