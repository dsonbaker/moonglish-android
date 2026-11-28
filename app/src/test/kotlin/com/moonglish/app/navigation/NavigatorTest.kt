package com.moonglish.app.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Test

/** Destino de teste dentro de uma aba (as telas da Lição entram assim nos próximos tickets). */
@Serializable
data object NestedTestRoute : NavKey

class NavigatorTest {
    private val state =
        NavigationState(
            currentDestination = mutableStateOf(TopLevelDestination.START),
            backStacks = TopLevelDestination.entries.associateWith { NavBackStack(it.route) },
        )
    private val navigator = Navigator(state)

    @Test
    fun startsOnTodayWithOnlyTodayInUse() {
        assertEquals(TopLevelDestination.TODAY, state.currentDestination)
        assertEquals(listOf(TopLevelDestination.TODAY), state.destinationsInUse)
    }

    @Test
    fun selectingTabKeepsTodayUnderneath() {
        navigator.selectTab(TopLevelDestination.FRIENDS)

        assertEquals(TopLevelDestination.FRIENDS, state.currentDestination)
        assertEquals(listOf(TopLevelDestination.TODAY, TopLevelDestination.FRIENDS), state.destinationsInUse)
    }

    @Test
    fun backFromAnotherTabReturnsToToday() {
        navigator.selectTab(TopLevelDestination.ACCOUNT)

        navigator.goBack()

        assertEquals(TopLevelDestination.TODAY, state.currentDestination)
    }

    @Test
    fun navigatingToTopLevelRouteSwitchesTab() {
        navigator.navigate(ProgressRoute)

        assertEquals(TopLevelDestination.PROGRESS, state.currentDestination)
        assertEquals(listOf<NavKey>(ProgressRoute), state.backStacks.getValue(TopLevelDestination.PROGRESS).toList())
    }

    @Test
    fun nestedRouteIsPushedOnCurrentTabAndPoppedOnBack() {
        navigator.selectTab(TopLevelDestination.FRIENDS)
        navigator.navigate(NestedTestRoute)

        assertEquals(
            listOf(FriendsRoute, NestedTestRoute),
            state.backStacks.getValue(TopLevelDestination.FRIENDS).toList(),
        )

        navigator.goBack()

        assertEquals(TopLevelDestination.FRIENDS, state.currentDestination)
        assertEquals(listOf<NavKey>(FriendsRoute), state.backStacks.getValue(TopLevelDestination.FRIENDS).toList())
    }
}
