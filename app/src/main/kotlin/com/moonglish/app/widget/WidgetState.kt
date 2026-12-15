package com.moonglish.app.widget

import androidx.annotation.DrawableRes
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.StreakRules
import java.time.Instant
import java.time.ZoneId

/**
 * O Lumi parado do widget (hub `docs/design/widget/lumi/README.md`): neutro com a meta aberta e em qualquer
 * estado que não seja a meta cumprida, feliz com a meta cumprida. Não existe outra expressão no widget: nunca
 * triste (D-16). Decorativo: a meta já está no texto e na frase do TalkBack.
 */
enum class WidgetLumi(
    @param:DrawableRes val drawable: Int,
) {
    NEUTRAL(R.drawable.ill_lumi_neutro),
    HAPPY(R.drawable.ill_lumi_feliz),
}

/** O que o widget mostra (S-41, spec do widget, seções 5 e 7). */
sealed interface WidgetState {
    val lumi: WidgetLumi

    /**
     * "Abra o Moonglish para começar": antes do teste de nível e com dado ilegível (spec, seção 7). Sem meta e
     * sem sequência; o toque abre a abertura normal (S-01).
     */
    data object Start : WidgetState {
        override val lumi: WidgetLumi = WidgetLumi.NEUTRAL
    }

    /**
     * A meta de hoje: [done] lições de [goal] (o número nunca passa da meta, como no topo de Hoje) e se o dia
     * está cumprido ([met]). O toque abre Hoje (S-05) na próxima lição.
     *
     * [streak]: a sequência em dias, a mesma de Hoje e da Sequência (S-16), só no médio. Com 0, a linha some
     * (spec, R1.5). O pequeno não a mostra.
     */
    data class Goal(
        val done: Int,
        val goal: Int,
        val met: Boolean,
        val streak: Int = 0,
    ) : WidgetState {
        /** A linha da sequência do médio aparece só com 1 dia ou mais. */
        val showsStreak: Boolean get() = streak > 0

        override val lumi: WidgetLumi get() = if (met) WidgetLumi.HAPPY else WidgetLumi.NEUTRAL
    }
}

/**
 * Os dados do aparelho que o widget usa, sem rede: se a primeira abertura (o teste de nível e a S-04) foi
 * concluída e a meta diária guardada. [progress] nulo é a meta ilegível (arquivo corrompido ou falha de leitura).
 */
data class WidgetInputs(
    val placementDone: Boolean,
    val progress: DailyProgressSnapshot?,
) {
    companion object {
        /** Nada pôde ser lido: o widget mostra o estado inicial, e abrir o app regrava os dados. */
        val UNREADABLE = WidgetInputs(placementDone = false, progress = null)

        /** O aparelho de uma instalação nova: nada feito ainda (também depois da conta excluída, S-27). */
        val FRESH_INSTALL = WidgetInputs(placementDone = false, progress = null)
    }
}

/**
 * As regras do widget sobre os dados do aparelho. O dia é o mesmo da meta em Hoje e no lembrete: a data no fuso
 * do celular ([DailyGoalRules.localDate]), então à meia-noite desse fuso a meta volta a 0.
 */
object WidgetStateRules {
    /**
     * O estado do widget em [now] no fuso [zone]. A meta do dia vem de [DailyGoalRules.dayProgress], a mesma
     * conta de Hoje: cada lição uma vez, o que o servidor já confirmou mais o que está na fila. O dia cumprido
     * segue o da meta (e o da sequência): aumentar a meta depois de cumprida não o desfaz (R1.4).
     *
     * A sequência vem de [StreakRules.compute] sobre os mesmos dados, a conta de Hoje e da Sequência (S-16): a
     * última resposta do servidor guardada no aparelho mais os dias fechados depois dela, sem rede. Conta hoje
     * só com a meta de hoje cumprida; enquanto não, vale a de ontem.
     */
    fun stateOf(
        inputs: WidgetInputs,
        now: Instant,
        zone: ZoneId,
    ): WidgetState {
        val progress = inputs.progress
        if (!inputs.placementDone || progress == null) return WidgetState.Start
        val date = DailyGoalRules.localDate(now, zone)
        val day = DailyGoalRules.dayProgress(progress, date)
        val streak = StreakRules.compute(progress, date).summary.current
        return WidgetState.Goal(done = day.shownCompleted, goal = day.goal, met = day.dayMet, streak = streak)
    }

    /**
     * A próxima meia-noite no fuso [zone] depois de [now]: o começo do dia seguinte. Num dia em que o relógio
     * pula a meia-noite (horário de verão que começa às 0h), é o primeiro instante do dia novo.
     */
    fun nextMidnight(
        now: Instant,
        zone: ZoneId,
    ): Instant =
        DailyGoalRules
            .localDate(now, zone)
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
}
