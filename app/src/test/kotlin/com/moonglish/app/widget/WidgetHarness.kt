package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import com.moonglish.app.R
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAppWidgetManager
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Relógio que o teste move: nenhum teste do widget usa o tempo real. */
class MovableClock(
    var instant: Instant,
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = instant
}

/** O que os testes do widget em Robolectric dividem: o widget na tela falsa e a leitura do que ele mostra. */
internal object WidgetHarness {
    fun widgets(context: Context): ShadowAppWidgetManager = shadowOf(AppWidgetManager.getInstance(context))

    /**
     * Põe um widget do Moonglish na tela inicial falsa; o sistema pede a primeira atualização ao provedor. [entered] é o
     * widget da lista do celular: "Meta de hoje" (o pequeno, o provedor de sempre) ou "Meta e sequência" (o médio).
     */
    fun addWidget(
        context: Context,
        entered: WidgetSize = WidgetSize.SMALL,
    ): Int =
        widgets(context).createWidget(
            WidgetProviders.providerFor(entered),
            if (entered == WidgetSize.SMALL) R.layout.widget_small else R.layout.widget_medium,
        )

    /** Os widgets do Moonglish na tela inicial falsa, dos dois provedores, como o sistema responde ao app. */
    fun idsOnScreen(context: Context): Set<Int> =
        WidgetSize.entries
            .flatMap { size ->
                AppWidgetManager
                    .getInstance(context)
                    .getAppWidgetIds(ComponentName(context, WidgetProviders.providerFor(size)))
                    .toList()
            }.toSet()

    /** Os widgets de um provedor só ([provider]) na tela inicial falsa. */
    private fun idsOf(
        context: Context,
        provider: Class<*>,
    ): IntArray = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, provider))

    /**
     * O aluno tira o widget [id] da tela inicial falsa, como o sistema faz: o widget sai da lista de
     * `getAppWidgetIds` e só depois o provedor dele recebe `APPWIDGET_DELETED` e, se era o último daquele provedor,
     * `APPWIDGET_DISABLED`. O Robolectric não tem a remoção: o widget sai da tabela dele por reflexão.
     */
    fun removeWidget(
        context: Context,
        id: Int,
    ) {
        val shadow = widgets(context)
        val provider = shadow.getAppWidgetProviderFor(id).javaClass
        val infos =
            shadow.javaClass
                .getDeclaredField("widgetInfos")
                .apply { isAccessible = true }
                .get(shadow) as MutableMap<*, *>
        val keys = infos.keys.iterator()
        while (keys.hasNext()) if (keys.next() == id) keys.remove()
        context.sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
                .setClass(context, provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        )
        if (idsOf(context, provider).isEmpty()) {
            context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED).setClass(context, provider))
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** O widget como o launcher o mostra agora. */
    fun viewOf(
        context: Context,
        id: Int,
    ): View = widgets(context).getViewFor(id)

    /** O [state] desenhado pelo [WidgetRenderer], aplicado como o launcher aplica. */
    fun apply(
        context: Context,
        state: WidgetState,
        largeFont: Boolean = false,
    ): View = WidgetRenderer(context).render(state, largeFont).apply(context, FrameLayout(context))

    /** O médio desenhado pelo [WidgetRenderer], aplicado como o launcher aplica. */
    fun applyMedium(
        context: Context,
        state: WidgetState,
        largeFont: Boolean = false,
    ): View = WidgetRenderer(context).renderMedium(state, largeFont).apply(context, FrameLayout(context))

    /**
     * O desenho que o launcher do Android 12 ou mais novo escolhe para um widget de [widthDp] x [heightDp] num
     * `RemoteViews` com mais de um tamanho: o mesmo método do sistema que o `AppWidgetHostView` usa
     * (`getRemoteViewsToApply(Context, SizeF)`, escondido da API pública, chamado por reflexão).
     */
    fun chosenFor(
        context: Context,
        views: RemoteViews,
        widthDp: Float,
        heightDp: Float,
    ): RemoteViews =
        RemoteViews::class.java
            .getMethod("getRemoteViewsToApply", Context::class.java, SizeF::class.java)
            .invoke(views, context, SizeF(widthDp, heightDp)) as RemoteViews

    /**
     * Aplica [views] num widget de [widthDp] x [heightDp], mede e posiciona como o launcher faria, para conferir
     * se algo foi cortado.
     */
    fun laidOut(
        context: Context,
        views: RemoteViews,
        widthDp: Int,
        heightDp: Int,
    ): View {
        val density = context.resources.displayMetrics.density
        val width = (widthDp * density).toInt()
        val height = (heightDp * density).toInt()
        val view = views.apply(context, FrameLayout(context))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        return view
    }

    /**
     * O que aparece cortado no widget já posicionado ([laidOut]): texto com mais linhas do que cabem nele ou com
     * reticências, e peça visível que passa da borda de dentro (o respiro) do widget. Vazio quando nada corta.
     */
    fun View.cuts(): List<String> {
        val cuts = mutableListOf<String>()
        val name: (View) -> String = { runCatching { it.resources.getResourceEntryName(it.id) }.getOrDefault(it.javaClass.simpleName) }
        val inner = android.graphics.Rect(paddingLeft, paddingTop, width - paddingRight, height - paddingBottom)

        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            if (view !== this) {
                val box = android.graphics.Rect()
                view.getDrawingRect(box)
                (this as ViewGroup).offsetDescendantRectToMyCoords(view, box)
                if (view.width > 0 && view.height > 0 && !inner.contains(box)) cuts += "${name(view)} passa da borda: $box fora de $inner"
            }
            if (view is TextView && view.text.isNotEmpty()) {
                val layout = view.layout
                when {
                    layout == null -> cuts += "${name(view)} sem layout"
                    layout.lineCount > view.maxLines -> cuts += "${name(view)}: ${layout.lineCount} linhas, cabem ${view.maxLines}"
                    (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 } -> cuts += "${name(view)} com reticências"
                    layout.height > view.height - view.compoundPaddingTop - view.compoundPaddingBottom ->
                        cuts += "${name(view)}: texto de ${layout.height} px numa caixa de ${view.height} px"
                }
            }
            if (view is ViewGroup) (0 until view.childCount).forEach { walk(view.getChildAt(it)) }
        }
        walk(this)
        return cuts
    }

    fun View.text(id: Int): String? = findViewById<TextView>(id)?.takeIf { it.visibleInTree() }?.text?.toString()

    fun View.shown(id: Int): Boolean = findViewById<View>(id).visibleInTree()

    /** O Lumi que aparece e o desenho dele (o recurso de onde a imagem veio). */
    fun View.lumi(): Int? =
        listOf(R.id.widget_lumi, R.id.widget_lumi_large_font)
            .map { findViewById<ImageView>(it) }
            .singleOrNull { it.visibleInTree() }
            ?.let { shadowOf(it.drawable).createdFromResId }

    /** Os textos visíveis, na ordem da árvore. */
    fun View.visibleTexts(): List<String> {
        val texts = mutableListOf<String>()

        fun walk(view: View) {
            if (!view.visibleInTree()) return
            if (view is TextView) texts += view.text.toString()
            if (view is ViewGroup) (0 until view.childCount).forEach { walk(view.getChildAt(it)) }
        }
        walk(this)
        return texts
    }

    /** A raiz do widget, que leva a frase do TalkBack e o toque. */
    fun View.root(): View = findViewById(android.R.id.background) ?: this

    /** Visível com todos os pais (a árvore aplicada não está numa janela, então `View.isShown` não serve). */
    fun View.visibleInTree(): Boolean {
        var current: View? = this
        while (current != null) {
            if (current.visibility != View.VISIBLE) return false
            current = current.parent as? View
        }
        return true
    }
}

/** Os ids dos widgets já vistos, na memória; com [unreadable], a leitura falha como a do arquivo. */
class MemoryWidgetIds(
    var stored: Set<Int> = emptySet(),
) : WidgetIdsStore {
    var writes = 0
    var unreadable = false

    override suspend fun read(): Set<Int>? = stored.takeUnless { unreadable }

    override suspend fun write(ids: Set<Int>) {
        writes++
        stored = ids
    }
}
