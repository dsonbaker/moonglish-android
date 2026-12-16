package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.util.SizeF
import com.moonglish.app.R

/**
 * Os dois desenhos do widget (S-41, spec R1.2 e prévia P4): o pequeno (2 x 2, meta e Lumi) e o médio (4 x 2,
 * meta, sequência e botão). Quem escolhe o desenho é o tamanho que o launcher dá ao widget.
 *
 * Desde a spec adicionar-widget (P5), cada um é também um widget na lista do celular ([WidgetProviders]): "Meta de
 * hoje" entra pequeno e "Meta e sequência" entra médio. Os dois têm o mesmo desenho e são redimensionáveis.
 */
enum class WidgetSize {
    SMALL,
    MEDIUM,
}

/**
 * Os dois widgets do Moonglish na lista do celular (spec adicionar-widget, P5), um por tamanho de entrada: o pedido
 * do sistema (`requestPinAppWidget`) sempre põe o tamanho padrão do provedor. Toda conta de "widgets na tela"
 * passa pelos dois ([ids]).
 */
object WidgetProviders {
    /** O provedor que entra com o tamanho [size]. */
    fun providerFor(size: WidgetSize): Class<out AppWidgetProvider> =
        when (size) {
            WidgetSize.SMALL -> MoonglishWidgetProvider::class.java
            WidgetSize.MEDIUM -> MoonglishMediumWidgetProvider::class.java
        }

    fun componentFor(
        context: Context,
        size: WidgetSize,
    ): ComponentName = ComponentName(context, providerFor(size))

    /** Os ids dos widgets de [size] que o sistema mostra agora (vazio sem resposta). Chamada ao sistema. */
    fun ids(
        context: Context,
        manager: AppWidgetManager,
        size: WidgetSize,
    ): IntArray = manager.getAppWidgetIds(componentFor(context, size)) ?: IntArray(0)

    /** Os ids dos widgets do Moonglish na tela inicial, dos dois provedores. Chamada ao sistema. */
    fun ids(
        context: Context,
        manager: AppWidgetManager,
    ): IntArray = WidgetSize.entries.fold(IntArray(0)) { all, size -> all + ids(context, manager, size) }
}

/**
 * A escolha do desenho pelo tamanho do widget na tela inicial, em dp:
 * - Android 12 ou mais novo: o app manda os dois desenhos com o tamanho a partir do qual cada um vale
 *   ([responsiveSizes]) e o launcher escolhe o maior que cabe, a cada redimensionamento, sem o app acordar;
 * - Android 8 a 11: o app lê as medidas que o launcher passa ([widthFromOptions]) e manda um desenho por widget,
 *   de novo a cada `onAppWidgetOptionsChanged`.
 *
 * O médio vale a partir de [mediumMinWidthDp] de largura (`widget_medium_min_width`); abaixo dele, o pequeno.
 */
object WidgetSizeRules {
    /**
     * O desenho para um widget com [widthDp] de largura; sem a medida (launcher que não passa), o tamanho com que o
     * widget entrou ([unknown]: o pequeno no "Meta de hoje", o médio no "Meta e sequência").
     */
    fun sizeFor(
        widthDp: Float?,
        mediumMinWidthDp: Float,
        unknown: WidgetSize = WidgetSize.SMALL,
    ): WidgetSize =
        when {
            widthDp == null -> unknown
            widthDp >= mediumMinWidthDp -> WidgetSize.MEDIUM
            else -> WidgetSize.SMALL
        }

    /**
     * A largura do widget nas medidas do launcher no Android 8 a 11 (`getAppWidgetOptions`): em retrato,
     * `OPTION_APPWIDGET_MIN_WIDTH`; em paisagem, `OPTION_APPWIDGET_MAX_WIDTH` (guia de widgets do Android,
     * "Provide flexible widget layouts"). Nulo quando o launcher não passou a medida.
     */
    fun widthFromOptions(
        options: Bundle?,
        portrait: Boolean,
    ): Float? {
        val key = if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        val width = options?.getInt(key, 0) ?: 0
        return width.takeIf { it > 0 }?.toFloat()
    }

    /**
     * O desenho do widget com as medidas [options] do launcher, na orientação de [resources]; sem elas, o tamanho
     * com que ele entrou ([unknown]).
     */
    fun sizeFromOptions(
        options: Bundle?,
        resources: Resources,
        unknown: WidgetSize = WidgetSize.SMALL,
    ): WidgetSize {
        val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        return sizeFor(widthFromOptions(options, portrait), mediumMinWidthDp(resources), unknown)
    }

    /**
     * O tamanho a partir do qual cada desenho vale, para o `RemoteViews` com os dois (Android 12 ou mais novo):
     * o pequeno no mínimo do widget (2 x 2), o médio a partir de [mediumMinWidthDp], com a mesma altura.
     */
    fun responsiveSizes(resources: Resources): Map<WidgetSize, SizeF> {
        val min = dp(resources, R.dimen.widget_min_size)
        return mapOf(
            WidgetSize.SMALL to SizeF(min, min),
            WidgetSize.MEDIUM to SizeF(mediumMinWidthDp(resources), min),
        )
    }

    fun mediumMinWidthDp(resources: Resources): Float = dp(resources, R.dimen.widget_medium_min_width)

    private fun dp(
        resources: Resources,
        id: Int,
    ): Float = resources.getDimension(id) / resources.displayMetrics.density
}
