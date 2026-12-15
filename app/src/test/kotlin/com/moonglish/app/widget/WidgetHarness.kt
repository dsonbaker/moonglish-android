package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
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

    /** Põe um widget do Moonglish na tela inicial falsa; o sistema pede a primeira atualização ao provedor. */
    fun addWidget(context: Context): Int = widgets(context).createWidget(MoonglishWidgetProvider::class.java, R.layout.widget_small)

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
