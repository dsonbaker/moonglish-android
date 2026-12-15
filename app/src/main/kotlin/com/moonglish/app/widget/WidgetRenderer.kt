package com.moonglish.app.widget

import android.content.Context
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import androidx.core.content.ContextCompat
import com.moonglish.app.R

/**
 * O widget pequeno (S-41) em `RemoteViews`, sobre `res/layout/widget_small.xml`, como na prévia aprovada (hub
 * `docs/design/widget/previa`): o Lumi parado, as bolinhas da meta (a lua com a meta cumprida), o rótulo e a
 * meta, ou o "Abra o Moonglish para começar". Textos e plurais do `strings.xml` (hub
 * `docs/design/widget/textos.md`); a quantidade dos plurais da meta é a meta.
 *
 * Fonte grande ([largeFont]): o Lumi encolhe para 40 dp e o rótulo sai; no vazio, o Lumi sai e o texto usa o
 * papel supporting, para nada ser cortado.
 *
 * TalkBack: a raiz é um elemento só, com a frase do estado ([accessibilitySentence]); o Lumi e os símbolos são
 * decorativos.
 */
class WidgetRenderer(
    context: Context,
) {
    private val context = context.applicationContext
    private val resources = this.context.resources

    fun render(
        state: WidgetState,
        largeFont: Boolean = isLargeFont(),
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_small)
        val lumi = if (largeFont) R.id.widget_lumi_large_font else R.id.widget_lumi
        val otherLumi = if (largeFont) R.id.widget_lumi else R.id.widget_lumi_large_font
        views.setImageViewResource(lumi, state.lumi.drawable)
        views.setViewVisibility(otherLumi, View.GONE)
        tintSymbols(views)
        when (state) {
            WidgetState.Start -> renderStart(views, largeFont, lumi)
            is WidgetState.Goal -> renderGoal(views, state, largeFont, lumi)
        }
        views.setContentDescription(android.R.id.background, accessibilitySentence(state))
        views.setOnClickPendingIntent(android.R.id.background, WidgetLaunch.pendingIntent(context, state))
        return views
    }

    /**
     * O que o TalkBack lê na raiz (textos.md, "Leitura do TalkBack"): o nome do app e a frase da meta; antes do
     * teste de nível, só "Abra o Moonglish para começar.", que já diz o nome.
     */
    fun accessibilitySentence(state: WidgetState): String =
        when (state) {
            WidgetState.Start -> resources.getString(R.string.widget_start_a11y)
            is WidgetState.Goal -> {
                val plural = if (state.met) R.plurals.widget_goal_met_a11y else R.plurals.widget_goal_a11y
                val goal = resources.getQuantityString(plural, state.goal, state.done, state.goal)
                val name = resources.getString(R.string.widget_a11y_name, resources.getString(R.string.app_name))
                resources.getString(R.string.widget_a11y_join, name, goal)
            }
        }

    /** Fonte do celular a partir de 130%: "1 de 3 lições" já não cabe numa linha do pequeno (prévia, fonte grande). */
    fun isLargeFont(): Boolean = resources.configuration.fontScale >= LARGE_FONT_SCALE

    private fun renderStart(
        views: RemoteViews,
        largeFont: Boolean,
        lumi: Int,
    ) {
        val text = resources.getString(R.string.widget_start)
        views.setViewVisibility(lumi, if (largeFont) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_dots, View.GONE)
        views.setViewVisibility(R.id.widget_moon_slot, View.GONE)
        views.setViewVisibility(R.id.widget_label, View.GONE)
        views.setViewVisibility(R.id.widget_goal, View.GONE)
        val shown = if (largeFont) R.id.widget_start_large_font else R.id.widget_start
        val hidden = if (largeFont) R.id.widget_start else R.id.widget_start_large_font
        views.setTextViewText(shown, text)
        views.setViewVisibility(shown, View.VISIBLE)
        views.setViewVisibility(hidden, View.GONE)
    }

    private fun renderGoal(
        views: RemoteViews,
        state: WidgetState.Goal,
        largeFont: Boolean,
        lumi: Int,
    ) {
        views.setViewVisibility(lumi, View.VISIBLE)
        views.setViewVisibility(R.id.widget_start, View.GONE)
        views.setViewVisibility(R.id.widget_start_large_font, View.GONE)
        views.setViewVisibility(R.id.widget_dots, if (state.met) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_moon_slot, if (state.met) View.VISIBLE else View.GONE)
        if (!state.met) renderDots(views, state)
        val label = if (state.met) R.string.widget_goal_met_label else R.string.widget_goal_label
        views.setTextViewText(R.id.widget_label, resources.getString(label))
        views.setViewVisibility(R.id.widget_label, if (largeFont) View.GONE else View.VISIBLE)
        views.setTextViewText(
            R.id.widget_goal,
            resources.getQuantityString(R.plurals.widget_goal_progress, state.goal, state.done, state.goal),
        )
        views.setViewVisibility(R.id.widget_goal, View.VISIBLE)
    }

    /**
     * As cores dos símbolos: bolinha feita e lua em `primary`, bolinha que falta em `outline` (prévia, "Como ler").
     * No Android 12 ou mais novo vai o recurso de cor, que o launcher resolve com o tema do celular na hora de
     * desenhar; antes dele, a cor do tema de agora (o `primary` é igual nos dois temas; o `outline` acompanha o
     * próximo redesenho).
     */
    private fun tintSymbols(views: RemoteViews) {
        DOTS.forEach { dot ->
            tint(views, dot.done, R.color.moonglish_primary)
            tint(views, dot.todo, R.color.moonglish_outline)
        }
        tint(views, R.id.widget_moon, R.color.moonglish_primary)
    }

    private fun tint(
        views: RemoteViews,
        @IdRes view: Int,
        @ColorRes color: Int,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(view, "setImageTintList", color)
        } else {
            views.setInt(view, "setColorFilter", ContextCompat.getColor(context, color))
        }
    }

    /** Uma bolinha por lição da meta (até 3, a maior meta que o aluno escolhe): cheias as feitas, vazias as que faltam. */
    private fun renderDots(
        views: RemoteViews,
        state: WidgetState.Goal,
    ) {
        DOTS.forEachIndexed { index, dot ->
            val inGoal = index < state.goal
            val done = index < state.done
            views.setViewVisibility(dot.slot, if (inGoal) View.VISIBLE else View.GONE)
            views.setViewVisibility(dot.done, if (inGoal && done) View.VISIBLE else View.GONE)
            views.setViewVisibility(dot.todo, if (inGoal && !done) View.VISIBLE else View.GONE)
        }
    }

    private class Dot(
        val slot: Int,
        val done: Int,
        val todo: Int,
    )

    private companion object {
        const val LARGE_FONT_SCALE = 1.3f

        val DOTS =
            listOf(
                Dot(R.id.widget_dot_1, R.id.widget_dot_1_done, R.id.widget_dot_1_todo),
                Dot(R.id.widget_dot_2, R.id.widget_dot_2_done, R.id.widget_dot_2_todo),
                Dot(R.id.widget_dot_3, R.id.widget_dot_3_done, R.id.widget_dot_3_todo),
            )
    }
}
