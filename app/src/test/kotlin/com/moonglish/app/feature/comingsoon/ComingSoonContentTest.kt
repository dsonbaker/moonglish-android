package com.moonglish.app.feature.comingsoon

import com.moonglish.app.R
import com.moonglish.app.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComingSoonContentTest {
    @Test
    fun onlyAccountShowsPrivacyPolicyLink() {
        val withLink = TopLevelDestination.entries.filter { comingSoonContentFor(it).showPrivacyPolicy }

        assertEquals(listOf(TopLevelDestination.ACCOUNT), withLink)
    }

    @Test
    fun todayActionAppearsOutsideToday() {
        assertFalse(comingSoonContentFor(TopLevelDestination.TODAY).showTodayAction)
        listOf(TopLevelDestination.FRIENDS, TopLevelDestination.PROGRESS, TopLevelDestination.ACCOUNT).forEach {
            assertTrue("$it deveria ter o botão Ver lições de hoje", comingSoonContentFor(it).showTodayAction)
        }
    }

    @Test
    fun usesCopyKeysFromDesignStates() {
        assertEquals(R.string.friends_soon_title, comingSoonContentFor(TopLevelDestination.FRIENDS).titleRes)
        assertEquals(R.string.friends_soon_body, comingSoonContentFor(TopLevelDestination.FRIENDS).bodyRes)
        assertEquals(R.string.progress_soon_title, comingSoonContentFor(TopLevelDestination.PROGRESS).titleRes)
        assertEquals(R.string.progress_soon_body, comingSoonContentFor(TopLevelDestination.PROGRESS).bodyRes)
        assertEquals(R.string.account_soon_title, comingSoonContentFor(TopLevelDestination.ACCOUNT).titleRes)
        assertEquals(R.string.account_soon_body, comingSoonContentFor(TopLevelDestination.ACCOUNT).bodyRes)
    }

    @Test
    fun screenTitleIsTheTabLabel() {
        TopLevelDestination.entries.forEach {
            assertEquals(it.labelRes, comingSoonContentFor(it).screenTitleRes)
        }
    }
}
