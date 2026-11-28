package com.moonglish.app.feature.comingsoon

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.moonglish.app.R
import com.moonglish.app.navigation.TopLevelDestination

/** O que o aviso "chega em breve" de cada aba mostra (estados.md, seção 7). */
data class ComingSoonContent(
    @param:StringRes val screenTitleRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val titleRes: Int,
    @param:StringRes val bodyRes: Int,
    /** "Ver lições de hoje": só faz sentido fora da aba Hoje. */
    val showTodayAction: Boolean,
    /** Link para a Política de privacidade: só na aba Conta (D6). */
    val showPrivacyPolicy: Boolean,
)

fun comingSoonContentFor(destination: TopLevelDestination): ComingSoonContent =
    when (destination) {
        TopLevelDestination.TODAY ->
            ComingSoonContent(
                screenTitleRes = R.string.tab_today,
                iconRes = R.drawable.ic_tab_today_outlined,
                titleRes = R.string.today_soon_title,
                bodyRes = R.string.today_soon_body,
                showTodayAction = false,
                showPrivacyPolicy = false,
            )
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
                iconRes = R.drawable.ic_tab_progress,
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
