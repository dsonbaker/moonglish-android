package com.moonglish.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import com.moonglish.app.R
import com.moonglish.app.feature.support.SupportOrigin
import kotlinx.serialization.Serializable

@Serializable
data object TodayRoute : NavKey

@Serializable
data object FriendsRoute : NavKey

@Serializable
data object ProgressRoute : NavKey

@Serializable
data object AccountRoute : NavKey

/** S-20 Notificações, empilhada na aba Conta (Progresso diário, ticket 04). */
@Serializable
data object NotificationsRoute : NavKey

/** S-25 Sobre, empilhada na aba Conta (telas da loja, ticket 02). */
@Serializable
data object AboutRoute : NavKey

/** S-26 Licenças de código aberto, empilhada sobre Sobre. */
@Serializable
data object LicensesRoute : NavKey

/** S-27 Excluir conta e dados, empilhada na aba Conta (telas da loja, ticket 04). */
@Serializable
data object DeleteAccountRoute : NavKey

/** S-23 Ajuda, empilhada na aba Conta (telas da loja, ticket 03). */
@Serializable
data object HelpRoute : NavKey

/**
 * S-24 Fale com o suporte, empilhada sobre a S-23 ou sobre a Conta (S-22). A [origin] escolhe o assunto inicial e o
 * botão de volta da confirmação; o texto do aluno nunca vai na chave (ela é salva no estado da Activity).
 */
@Serializable
data class SupportRoute(
    val origin: SupportOrigin,
) : NavKey

/** A licença de uma biblioteca da S-26, pela chave `grupo:artefato:versão`. */
@Serializable
data class LicenseRoute(
    val coordinates: String,
) : NavKey

/**
 * As 4 abas da barra (S-05 a S-08), na ordem em que aparecem. Hoje abre por padrão.
 *
 * Ícones do Material Symbols Outlined: preenchido na aba selecionada, só contorno nas outras
 * (estados.md, seção 9, P35c). [labelRes] é o nome da aba para o leitor de tela e a dica do toque
 * longo; a barra não mostra o nome (P35a, P35b).
 */
enum class TopLevelDestination(
    val route: NavKey,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val selectedIconRes: Int,
    @param:DrawableRes val unselectedIconRes: Int,
    val testTag: String,
) {
    TODAY(
        route = TodayRoute,
        labelRes = R.string.tab_today,
        selectedIconRes = R.drawable.ic_tab_today_filled,
        unselectedIconRes = R.drawable.ic_tab_today_outlined,
        testTag = "tab_today",
    ),
    FRIENDS(
        route = FriendsRoute,
        labelRes = R.string.tab_friends,
        selectedIconRes = R.drawable.ic_tab_friends_filled,
        unselectedIconRes = R.drawable.ic_tab_friends_outlined,
        testTag = "tab_friends",
    ),
    PROGRESS(
        route = ProgressRoute,
        labelRes = R.string.tab_progress,
        selectedIconRes = R.drawable.ic_tab_progress_filled,
        unselectedIconRes = R.drawable.ic_tab_progress_outlined,
        testTag = "tab_progress",
    ),
    ACCOUNT(
        route = AccountRoute,
        labelRes = R.string.tab_account,
        selectedIconRes = R.drawable.ic_tab_account_filled,
        unselectedIconRes = R.drawable.ic_tab_account_outlined,
        testTag = "tab_account",
    ),
    ;

    companion object {
        val START: TopLevelDestination = TODAY

        fun fromRoute(route: NavKey): TopLevelDestination? = entries.firstOrNull { it.route == route }
    }
}
