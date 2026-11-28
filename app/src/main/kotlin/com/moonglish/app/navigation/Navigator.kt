package com.moonglish.app.navigation

import androidx.navigation3.runtime.NavKey

/** Muda o [NavigationState]: troca de aba, empilha destinos dentro da aba e volta. */
class Navigator(
    private val state: NavigationState,
) {
    fun selectTab(destination: TopLevelDestination) {
        state.currentDestination = destination
    }

    /** Empilha um destino dentro da aba atual (as telas da Lição entram aqui nos próximos tickets). */
    fun navigate(route: NavKey) {
        val destination = TopLevelDestination.fromRoute(route)
        if (destination != null) {
            selectTab(destination)
        } else {
            state.backStacks.getValue(state.currentDestination).add(route)
        }
    }

    fun goBack() {
        val current = state.currentDestination
        val stack = state.backStacks.getValue(current)
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else if (current != TopLevelDestination.START) {
            state.currentDestination = TopLevelDestination.START
        }
    }
}
