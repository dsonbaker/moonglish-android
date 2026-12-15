package com.moonglish.app.feature.comingsoon

import com.moonglish.app.R
import com.moonglish.app.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ComingSoonContentTest {
    @Test
    fun accountIsTheS08NotAComingSoonNotice() {
        // Telas da loja, P5 A: o aviso "Conta chega em breve" saiu; a aba mostra os grupos da S-08.
        assertFalse(TopLevelDestination.ACCOUNT in comingSoonDestinations)
        assertThrows(IllegalArgumentException::class.java) { comingSoonContentFor(TopLevelDestination.ACCOUNT) }
    }

    @Test
    fun todayIsTheFeedNotAComingSoonNotice() {
        assertFalse(TopLevelDestination.TODAY in comingSoonDestinations)
        assertThrows(IllegalArgumentException::class.java) { comingSoonContentFor(TopLevelDestination.TODAY) }
    }

    @Test
    fun progressIsTheS07NotAComingSoonNotice() {
        // Ticket 06 do Progresso diário: a aba Progresso saiu da casca.
        assertFalse(TopLevelDestination.PROGRESS in comingSoonDestinations)
        assertThrows(IllegalArgumentException::class.java) { comingSoonContentFor(TopLevelDestination.PROGRESS) }
    }

    @Test
    fun todayActionAppearsOnEveryComingSoonTab() {
        assertEquals(
            listOf(TopLevelDestination.FRIENDS),
            comingSoonDestinations,
        )
        comingSoonDestinations.forEach {
            assertTrue("$it deveria ter o botão Ver lições de hoje", comingSoonContentFor(it).showTodayAction)
        }
    }

    @Test
    fun usesCopyKeysFromDesignStates() {
        assertEquals(R.string.friends_soon_title, comingSoonContentFor(TopLevelDestination.FRIENDS).titleRes)
        assertEquals(R.string.friends_soon_body, comingSoonContentFor(TopLevelDestination.FRIENDS).bodyRes)
    }

    @Test
    fun screenTitleIsTheTabLabel() {
        comingSoonDestinations.forEach {
            assertEquals(it.labelRes, comingSoonContentFor(it).screenTitleRes)
        }
    }
}
