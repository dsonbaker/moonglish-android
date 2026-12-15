package com.moonglish.app.feature.comingsoon

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.moonglish.app.R
import com.moonglish.app.navigation.TopLevelDestination

/** O que o aviso "chega em breve" de cada aba mostra (estados.md, seção 9). */
data class ComingSoonContent(
    @param:StringRes val screenTitleRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val titleRes: Int,
    @param:StringRes val bodyRes: Int,
    /** "Ver lições de hoje": caminho de volta para o feed. */
    val showTodayAction: Boolean,
)

/**
 * Abas ainda sem conteúdo. Hoje não entra: desde o ticket 03 é o feed vertical (S-05). Progresso também não:
 * desde o ticket 06 do Progresso diário é a S-07 com os números. A Conta saiu nas telas da loja (P5 A).
 */
val comingSoonDestinations: List<TopLevelDestination> =
    listOf(TopLevelDestination.FRIENDS)

fun comingSoonContentFor(destination: TopLevelDestination): ComingSoonContent =
    when (destination) {
        TopLevelDestination.TODAY -> throw IllegalArgumentException("Hoje é o feed de lições, não um aviso")
        TopLevelDestination.FRIENDS ->
            ComingSoonContent(
                screenTitleRes = R.string.tab_friends,
                iconRes = R.drawable.ic_tab_friends_outlined,
                titleRes = R.string.friends_soon_title,
                bodyRes = R.string.friends_soon_body,
                showTodayAction = true,
            )
        TopLevelDestination.PROGRESS -> throw IllegalArgumentException("Progresso é a S-07, não um aviso")
        TopLevelDestination.ACCOUNT -> throw IllegalArgumentException("Conta é a S-08 com os grupos, não um aviso")
    }
