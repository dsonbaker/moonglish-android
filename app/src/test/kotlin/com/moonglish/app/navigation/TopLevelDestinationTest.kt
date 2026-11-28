package com.moonglish.app.navigation

import com.moonglish.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopLevelDestinationTest {
    @Test
    fun barHasFourTabsInScreenMapOrder() {
        assertEquals(
            listOf(
                TopLevelDestination.TODAY,
                TopLevelDestination.FRIENDS,
                TopLevelDestination.PROGRESS,
                TopLevelDestination.ACCOUNT,
            ),
            TopLevelDestination.entries,
        )
    }

    @Test
    fun eachTabHasItsOwnRouteLabelAndTag() {
        val destinations = TopLevelDestination.entries

        assertEquals(
            listOf(TodayRoute, FriendsRoute, ProgressRoute, AccountRoute),
            destinations.map { it.route },
        )
        assertEquals(
            listOf(R.string.tab_today, R.string.tab_friends, R.string.tab_progress, R.string.tab_account),
            destinations.map { it.labelRes },
        )
        assertEquals(4, destinations.map { it.testTag }.toSet().size)
    }

    @Test
    fun todayOpensByDefault() {
        assertEquals(TopLevelDestination.TODAY, TopLevelDestination.START)
    }

    @Test
    fun fromRouteFindsOnlyTopLevelRoutes() {
        TopLevelDestination.entries.forEach { destination ->
            assertEquals(destination, TopLevelDestination.fromRoute(destination.route))
        }
        assertNull(TopLevelDestination.fromRoute(NestedTestRoute))
    }
}
