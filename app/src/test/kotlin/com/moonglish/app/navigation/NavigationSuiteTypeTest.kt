package com.moonglish.app.navigation

import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.window.core.layout.WindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationSuiteTypeTest {
    @Test
    fun phoneAndMediumWidthUseShortNavigationBar() {
        assertEquals(NavigationSuiteType.ShortNavigationBarCompact, navigationSuiteTypeFor(WindowSizeClass(411, 891)))
        assertEquals(NavigationSuiteType.ShortNavigationBarCompact, navigationSuiteTypeFor(WindowSizeClass(700, 900)))
    }

    @Test
    fun expandedWidthUsesNavigationRail() {
        assertEquals(NavigationSuiteType.NavigationRail, navigationSuiteTypeFor(WindowSizeClass(840, 600)))
        assertEquals(NavigationSuiteType.NavigationRail, navigationSuiteTypeFor(WindowSizeClass(1280, 800)))
    }
}
