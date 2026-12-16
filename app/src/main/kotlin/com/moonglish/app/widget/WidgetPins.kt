package com.moonglish.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.moonglish.app.MoonglishApplication
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * O que a folha S-42 (spec adicionar-widget) pergunta e pede ao sistema sobre os widgets do Moonglish na tela
 * inicial. Chamadas ao sistema; nos testes, um falso.
 */
interface HomeWidgets {
    /** A launcher aceita o pedido do sistema para pôr um widget (`isRequestPinAppWidgetSupported`). */
    fun pinSupported(): Boolean

    /** Há algum widget do Moonglish na tela inicial, dos dois provedores ([WidgetProviders]). */
    fun hasWidget(): Boolean

    /**
     * Abre o pedido do sistema para pôr o widget que entra com o tamanho [size] (o provedor dele). Falso quando o
     * sistema não abre o pedido.
     */
    fun requestPin(size: WidgetSize): Boolean
}

/**
 * [HomeWidgets] no `AppWidgetManager`. O pedido leva o [WidgetPinned.callback], que a launcher devolve ao app só
 * quando o widget entra de fato na tela inicial.
 */
class AndroidHomeWidgets(
    context: Context,
) : HomeWidgets {
    private val context = context.applicationContext

    private fun manager(): AppWidgetManager? = AppWidgetManager.getInstance(context)

    override fun pinSupported(): Boolean = manager()?.isRequestPinAppWidgetSupported == true

    override fun hasWidget(): Boolean = manager()?.let { WidgetProviders.ids(context, it).isNotEmpty() } == true

    override fun requestPin(size: WidgetSize): Boolean {
        val manager = manager() ?: return false
        return try {
            manager.requestPinAppWidget(WidgetProviders.componentFor(context, size), null, WidgetPinned.callback(context, size))
        } catch (notInFront: IllegalStateException) {
            // O sistema só aceita o pedido com o app na frente: com ele saindo da tela, o pedido não abre.
            false
        }
    }
}

/**
 * O aviso de que o widget pedido pela S-42 entrou na tela inicial: um `PendingIntent` explícito para o
 * [WidgetPinnedReceiver] do próprio app (não exportado) e imutável, com o tamanho pedido. A launcher o envia só
 * depois de pôr o widget; cancelar o pedido não envia nada.
 */
object WidgetPinned {
    const val ACTION_PINNED = "com.moonglish.app.widget.PINNED"
    const val EXTRA_SIZE = "com.moonglish.app.widget.SIZE"

    private const val REQUEST_SMALL = 4_104
    private const val REQUEST_MEDIUM = 4_105

    fun callback(
        context: Context,
        size: WidgetSize,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            if (size == WidgetSize.SMALL) REQUEST_SMALL else REQUEST_MEDIUM,
            Intent(context, WidgetPinnedReceiver::class.java)
                .setAction(ACTION_PINNED)
                .putExtra(EXTRA_SIZE, size.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** O tamanho que entrou, do aviso [intent]; nulo em qualquer outra coisa. */
    fun sizeFrom(intent: Intent?): WidgetSize? {
        if (intent?.action != ACTION_PINNED) return null
        val name = intent.getStringExtra(EXTRA_SIZE)
        return WidgetSize.entries.firstOrNull { it.name == name }
    }
}

/** Os avisos de widget que entrou pela S-42, para a folha mostrar a confirmação. Um por processo, sem guardar nada. */
class WidgetPinResults {
    private val pinnedSizes = MutableSharedFlow<WidgetSize>(extraBufferCapacity = PINNED_BUFFER)

    /** O tamanho de cada widget que a launcher pôs na tela pelo pedido da S-42. */
    val pinned: SharedFlow<WidgetSize> = pinnedSizes.asSharedFlow()

    fun onPinned(size: WidgetSize) {
        pinnedSizes.tryEmit(size)
    }

    private companion object {
        const val PINNED_BUFFER = 4
    }
}

/**
 * Recebe o [WidgetPinned.callback] que a launcher envia depois de pôr o widget pedido pela S-42. Não exportado: só o
 * `PendingIntent` do próprio app chega aqui. Passa o tamanho às [WidgetPinResults] do processo.
 */
class WidgetPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val size = WidgetPinned.sizeFrom(intent) ?: return
        (context.applicationContext as? MoonglishApplication)?.container?.widgetPins?.onPinned(size)
    }
}
