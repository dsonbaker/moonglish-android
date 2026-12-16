package com.moonglish.app.widget

import android.content.Context
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.moonglish.app.R

/**
 * A partir desta escala da fonte do celular, o widget usa o desenho de fonte grande: "1 de 3 lições" já não cabe
 * numa linha do pequeno (prévia, fonte grande). A prévia da folha S-42 segue a mesma regra.
 */
internal const val WIDGET_LARGE_FONT_SCALE = 1.3f

/**
 * O widget (S-41) em `RemoteViews`, como na prévia aprovada (hub `docs/design/widget/previa`). Textos e plurais
 * do `strings.xml` (hub `docs/design/widget/textos.md`); a quantidade dos plurais da meta é a meta.
 *
 * Pequeno ([render], `res/layout/widget_small.xml`): o Lumi parado, as bolinhas da meta (a lua com a meta
 * cumprida), o rótulo e a meta, ou o "Abra o Moonglish para começar". Fonte grande ([largeFont]): o Lumi encolhe
 * para 40 dp e o rótulo sai; no vazio, o Lumi sai e o texto usa o papel supporting, para nada ser cortado.
 *
 * Médio ([renderMedium], `widget_medium.xml`): o mesmo do pequeno, mais a chama com "N dias" (some com a
 * sequência em 0) e o botão "Fazer lição", que abre Hoje na próxima lição como o resto do widget. Antes do teste
 * de nível, só o Lumi e o texto, sem botão (P3). Fonte grande (`widget_medium_large_font.xml`): meta, sequência
 * e botão um por linha, sem Lumi, rótulo nem bolinhas.
 *
 * Os dois juntos ([renderResponsive], Android 12 ou mais novo): o launcher escolhe pelo tamanho do widget.
 *
 * TalkBack: a raiz é um elemento só, com a frase do estado ([accessibilitySentence]); no médio, o botão é o
 * segundo elemento, com o próprio texto. O Lumi e os símbolos são decorativos.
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

    /** O desenho de [size]: o pequeno ([render]) ou o médio ([renderMedium]). */
    fun renderFor(
        size: WidgetSize,
        state: WidgetState,
        largeFont: Boolean = isLargeFont(),
    ): RemoteViews =
        when (size) {
            WidgetSize.SMALL -> render(state, largeFont)
            WidgetSize.MEDIUM -> renderMedium(state, largeFont)
        }

    /**
     * Os dois desenhos num `RemoteViews` só (Android 12 ou mais novo): o launcher mostra o maior que cabe no
     * tamanho do widget ([WidgetSizeRules.responsiveSizes]) e troca sozinho quando o aluno o redimensiona.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    fun renderResponsive(
        state: WidgetState,
        largeFont: Boolean = isLargeFont(),
    ): RemoteViews {
        val layouts = WidgetSizeRules.responsiveSizes(resources).entries.associate { (size, at) -> at to renderFor(size, state, largeFont) }
        return RemoteViews(layouts)
    }

    /** O médio (4 x 2): meta, sequência (some em 0) e o botão "Fazer lição"; antes do teste de nível, sem botão. */
    fun renderMedium(
        state: WidgetState,
        largeFont: Boolean = isLargeFont(),
    ): RemoteViews {
        val layout = if (largeFont) R.layout.widget_medium_large_font else R.layout.widget_medium
        val views = RemoteViews(context.packageName, layout)
        val launch = WidgetLaunch.pendingIntent(context, state)
        when (state) {
            WidgetState.Start -> {
                views.setViewVisibility(R.id.widget_goal_content, View.GONE)
                views.setViewVisibility(R.id.widget_start_content, View.VISIBLE)
                views.setImageViewResource(R.id.widget_start_lumi, state.lumi.drawable)
                views.setTextViewText(R.id.widget_start, resources.getString(R.string.widget_start))
            }
            is WidgetState.Goal -> {
                views.setViewVisibility(R.id.widget_start_content, View.GONE)
                views.setViewVisibility(R.id.widget_goal_content, View.VISIBLE)
                renderMediumGoal(views, state, largeFont)
                views.setTextViewText(R.id.widget_button, resources.getString(R.string.widget_lesson_button))
                views.setOnClickPendingIntent(R.id.widget_button, launch)
            }
        }
        views.setContentDescription(android.R.id.background, accessibilitySentence(state, WidgetSize.MEDIUM))
        views.setOnClickPendingIntent(android.R.id.background, launch)
        return views
    }

    /**
     * O que o TalkBack lê na raiz (textos.md, "Leitura do TalkBack"): o nome do app e a frase da meta; no médio,
     * a sequência no fim, só com 1 dia ou mais; antes do teste de nível, só "Abra o Moonglish para começar.",
     * que já diz o nome.
     */
    fun accessibilitySentence(
        state: WidgetState,
        size: WidgetSize = WidgetSize.SMALL,
    ): String =
        when (state) {
            WidgetState.Start -> resources.getString(R.string.widget_start_a11y)
            is WidgetState.Goal -> {
                val plural = if (state.met) R.plurals.widget_goal_met_a11y else R.plurals.widget_goal_a11y
                val goal = resources.getQuantityString(plural, state.goal, state.done, state.goal)
                val name = resources.getString(R.string.widget_a11y_name, resources.getString(R.string.app_name))
                val sentence = resources.getString(R.string.widget_a11y_join, name, goal)
                if (size == WidgetSize.MEDIUM && state.showsStreak) {
                    val streak = resources.getQuantityString(R.plurals.widget_streak_a11y, state.streak, state.streak)
                    resources.getString(R.string.widget_a11y_join, sentence, streak)
                } else {
                    sentence
                }
            }
        }

    /** Fonte do celular a partir de 130%: "1 de 3 lições" já não cabe numa linha do pequeno (prévia, fonte grande). */
    fun isLargeFont(): Boolean = resources.configuration.fontScale >= WIDGET_LARGE_FONT_SCALE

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

    private fun renderMediumGoal(
        views: RemoteViews,
        state: WidgetState.Goal,
        largeFont: Boolean,
    ) {
        tint(views, R.id.widget_moon, R.color.moonglish_primary)
        tint(views, R.id.widget_flame, R.color.moonglish_primary)
        views.setTextViewText(
            R.id.widget_goal,
            resources.getQuantityString(R.plurals.widget_goal_progress, state.goal, state.done, state.goal),
        )
        views.setViewVisibility(R.id.widget_moon, if (state.met) View.VISIBLE else View.GONE)
        if (state.showsStreak) {
            views.setTextViewText(R.id.widget_streak, resources.getQuantityString(R.plurals.widget_streak, state.streak, state.streak))
            views.setViewVisibility(R.id.widget_streak_row, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_streak_row, View.GONE)
        }
        // Com a fonte grande, o desenho não tem Lumi, rótulo nem bolinhas (prévia).
        if (largeFont) return
        views.setImageViewResource(R.id.widget_lumi, state.lumi.drawable)
        val label = if (state.met) R.string.widget_goal_met_label else R.string.widget_goal_label
        views.setTextViewText(R.id.widget_label, resources.getString(label))
        DOTS.forEach { dot ->
            tint(views, dot.done, R.color.moonglish_primary)
            tint(views, dot.todo, R.color.moonglish_outline)
        }
        views.setViewVisibility(R.id.widget_dots, if (state.met) View.GONE else View.VISIBLE)
        if (!state.met) renderDots(views, state)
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
        val DOTS =
            listOf(
                Dot(R.id.widget_dot_1, R.id.widget_dot_1_done, R.id.widget_dot_1_todo),
                Dot(R.id.widget_dot_2, R.id.widget_dot_2_done, R.id.widget_dot_2_todo),
                Dot(R.id.widget_dot_3, R.id.widget_dot_3_done, R.id.widget_dot_3_todo),
            )
    }
}
