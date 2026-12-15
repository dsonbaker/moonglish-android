package com.moonglish.app.widget

import android.appwidget.AppWidgetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.util.SizeF
import com.moonglish.app.R

/**
 * Os dois desenhos do widget (S-41, spec R1.2 e prévia P4): o pequeno (2 x 2, meta e Lumi) e o médio (4 x 2,
 * meta, sequência e botão). É um widget só; quem escolhe o desenho é o tamanho que o launcher dá a ele.
 */
enum class WidgetSize {
    SMALL,
    MEDIUM,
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
    /** O desenho para um widget com [widthDp] de largura; sem a medida (launcher que não passa), o pequeno. */
    fun sizeFor(
        widthDp: Float?,
        mediumMinWidthDp: Float,
    ): WidgetSize = if (widthDp != null && widthDp >= mediumMinWidthDp) WidgetSize.MEDIUM else WidgetSize.SMALL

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

    /** O desenho do widget com as medidas [options] do launcher, na orientação de [resources]. */
    fun sizeFromOptions(
        options: Bundle?,
        resources: Resources,
    ): WidgetSize {
        val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        return sizeFor(widthFromOptions(options, portrait), mediumMinWidthDp(resources))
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
