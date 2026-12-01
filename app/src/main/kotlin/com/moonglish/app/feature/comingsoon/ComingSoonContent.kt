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
    /** Grupo Privacidade (interruptor "Análise de uso" e Política de privacidade): só na Conta. */
    val showPrivacyPolicy: Boolean,
)

/** Abas ainda sem conteúdo. Hoje não entra: desde o ticket 03 é o feed vertical (S-05). */
val comingSoonDestinations: List<TopLevelDestination> =
    listOf(TopLevelDestination.FRIENDS, TopLevelDestination.PROGRESS, TopLevelDestination.ACCOUNT)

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
                showPrivacyPolicy = false,
            )
        TopLevelDestination.PROGRESS ->
            ComingSoonContent(
                screenTitleRes = R.string.tab_progress,
                iconRes = R.drawable.ic_tab_progress_outlined,
                titleRes = R.string.progress_soon_title,
                bodyRes = R.string.progress_soon_body,
                showTodayAction = true,
                showPrivacyPolicy = false,
            )
        TopLevelDestination.ACCOUNT ->
            ComingSoonContent(
                screenTitleRes = R.string.tab_account,
                iconRes = R.drawable.ic_tab_account_outlined,
                titleRes = R.string.account_soon_title,
                bodyRes = R.string.account_soon_body,
                showTodayAction = true,
                showPrivacyPolicy = true,
            )
    }
