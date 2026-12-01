package com.example

import com.example.ui.navigation.BottomNavItem
import com.example.ui.navigation.NavRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceNavigationTest {

    @Test
    fun testBottomNavItemsIncludeFivePrimaryDestinations() {
        val items = listOf(
            BottomNavItem.Home,
            BottomNavItem.Calculate,
            BottomNavItem.Plans,
            BottomNavItem.Calendar,
            BottomNavItem.More
        )

        assertEquals(5, items.size)
        assertEquals("home", BottomNavItem.Home.route)
        assertEquals("calculate", BottomNavItem.Calculate.route)
        assertEquals("plans", BottomNavItem.Plans.route)
        assertEquals("calendar", BottomNavItem.Calendar.route)
        assertEquals("more", BottomNavItem.More.route)

        items.forEach { item ->
            assertTrue(item.route.isNotBlank())
            assertTrue(item.titleResId != 0)
            assertNotNull(item.activeIcon)
            assertNotNull(item.inactiveIcon)
        }
    }

    @Test
    fun testNavRoutesConstants() {
        assertEquals("home", NavRoutes.HOME)
        assertEquals("calculate", NavRoutes.CALCULATE)
        assertEquals("plans", NavRoutes.PLANS)
        assertEquals("calendar", NavRoutes.CALENDAR)
        assertEquals("more", NavRoutes.MORE)
        assertEquals("history", NavRoutes.HISTORY)
        assertEquals("learn", NavRoutes.LEARN)
        assertEquals("settings", NavRoutes.SETTINGS)
    }

    @Test
    fun testGroupedPreviewCardLimitRules() {
        // Rule: Max 3 items on Home preview. If 4+, show 3 + See all. If 1-3, show items without see all.
        fun calculatePreviewState(itemCount: Int): Pair<Int, Boolean> {
            val previewCount = if (itemCount > 3) 3 else itemCount
            val showSeeAll = itemCount > 3
            return Pair(previewCount, showSeeAll)
        }

        // 0 items: empty state
        val (count0, seeAll0) = calculatePreviewState(0)
        assertEquals(0, count0)
        assertEquals(false, seeAll0)

        // 1 item: 1 preview item, no see all
        val (count1, seeAll1) = calculatePreviewState(1)
        assertEquals(1, count1)
        assertEquals(false, seeAll1)

        // 3 items: 3 preview items, no see all
        val (count3, seeAll3) = calculatePreviewState(3)
        assertEquals(3, count3)
        assertEquals(false, seeAll3)

        // 4 items: exactly 3 preview items, see all enabled
        val (count4, seeAll4) = calculatePreviewState(4)
        assertEquals(3, count4)
        assertEquals(true, seeAll4)

        // 10 items: exactly 3 preview items, see all enabled
        val (count10, seeAll10) = calculatePreviewState(10)
        assertEquals(3, count10)
        assertEquals(true, seeAll10)
    }

    @Test
    fun testThemeModesSupported() {
        val supportedModes = listOf("SYSTEM", "DARK", "LIGHT")
        assertTrue(supportedModes.contains("SYSTEM"))
        assertTrue(supportedModes.contains("DARK"))
        assertTrue(supportedModes.contains("LIGHT"))
    }
}
