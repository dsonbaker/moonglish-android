package com.moonglish.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator

/**
 * Estado da navegação com uma pilha por aba (Navigation 3, receita "multiple stacks" do
 * android/nav3-recipes). Sobrevive à rotação e à morte do processo.
 */
@Composable
fun rememberNavigationState(): NavigationState {
    val current = rememberSaveable { mutableStateOf(TopLevelDestination.START) }
    val backStacks = TopLevelDestination.entries.associateWith { rememberNavBackStack(it.route) }
    return remember(current) { NavigationState(current, backStacks) }
}

/**
 * Guarda a aba atual e as pilhas. Quem muda o estado é o [Navigator].
 *
 * Padrão "sair por Hoje": voltar na base de outra aba leva a Hoje; voltar em Hoje fecha o app.
 */
class NavigationState(
    currentDestination: MutableState<TopLevelDestination>,
    val backStacks: Map<TopLevelDestination, NavBackStack<NavKey>>,
) {
    var currentDestination: TopLevelDestination by currentDestination

    /** Abas cujas pilhas aparecem no NavDisplay: sempre Hoje primeiro, mais a aba atual. */
    val destinationsInUse: List<TopLevelDestination>
        get() =
            if (currentDestination == TopLevelDestination.START) {
                listOf(TopLevelDestination.START)
            } else {
                listOf(TopLevelDestination.START, currentDestination)
            }

    @Composable
    fun toDecoratedEntries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val decorated =
            backStacks.mapValues { (_, stack) ->
                rememberDecoratedNavEntries(
                    backStack = stack,
                    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                    entryProvider = entryProvider,
                )
            }
        return destinationsInUse.flatMap { decorated[it].orEmpty() }
    }
}
