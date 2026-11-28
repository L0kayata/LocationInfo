package com.l0kayata.locationinfo.navigation

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

class TopLevelNavigationTest {

    @Test
    fun switchTopLevelDestination_keepsOverviewAtRoot() {
        val stack = mutableListOf<NavKey>(OverviewKey)

        switchTopLevelDestination(stack, GnssKey)
        assertEquals(listOf<NavKey>(OverviewKey, GnssKey), stack)

        switchTopLevelDestination(stack, WifiKey)
        assertEquals(listOf<NavKey>(OverviewKey, WifiKey), stack)

        switchTopLevelDestination(stack, OverviewKey)
        assertEquals(listOf<NavKey>(OverviewKey), stack)
    }

    @Test
    fun switchTopLevelDestination_clearsDetailRoutesWhenSwitchingTab() {
        val stack = mutableListOf<NavKey>(OverviewKey, GnssKey, NmeaStreamKey)

        switchTopLevelDestination(stack, CellKey)
        assertEquals(listOf<NavKey>(OverviewKey, CellKey), stack)
    }

    @Test
    fun switchTopLevelDestination_ignoresSameDestination() {
        val stack = mutableListOf<NavKey>(OverviewKey, WifiKey)

        switchTopLevelDestination(stack, WifiKey)
        assertEquals(listOf<NavKey>(OverviewKey, WifiKey), stack)
    }
}
