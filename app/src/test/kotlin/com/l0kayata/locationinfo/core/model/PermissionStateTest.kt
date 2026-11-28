package com.l0kayata.locationinfo.core.model

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionStateTest {

    @Test
    fun locationPermissionLevel_mapsCorrectly() {
        assertEquals(
            LocationPermissionLevel.NONE,
            PermissionState(hasFineLocation = false, hasCoarseLocation = false).locationPermissionLevel,
        )
        assertEquals(
            LocationPermissionLevel.COARSE_ONLY,
            PermissionState(hasFineLocation = false, hasCoarseLocation = true).locationPermissionLevel,
        )
        assertEquals(
            LocationPermissionLevel.FINE,
            PermissionState(hasFineLocation = true, hasCoarseLocation = true).locationPermissionLevel,
        )
    }

    @Test
    fun allRequiredPermissionsGranted_requiresFineAndPhoneState() {
        assertFalse(
            PermissionState(
                hasFineLocation = false,
                hasCoarseLocation = true,
                hasReadPhoneState = true,
            ).allRequiredPermissionsGranted,
        )
        assertFalse(
            PermissionState(
                hasFineLocation = true,
                hasCoarseLocation = true,
                hasReadPhoneState = false,
            ).allRequiredPermissionsGranted,
        )
        assertTrue(
            PermissionState(
                hasFineLocation = true,
                hasCoarseLocation = true,
                hasReadPhoneState = true,
            ).allRequiredPermissionsGranted,
        )
    }

    @Test
    fun missingRuntimePermissions_includesCoarseWhenUpgradingToFine() {
        val state = PermissionState(
            hasFineLocation = false,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
        )
        assertEquals(
            listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            state.missingRuntimePermissions,
        )
    }

    @Test
    fun missingRuntimePermissions_returnsOnlyPhoneStateWhenFineGranted() {
        val state = PermissionState(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = false,
        )
        assertEquals(
            listOf(Manifest.permission.READ_PHONE_STATE),
            state.missingRuntimePermissions,
        )
    }

    @Test
    fun missingRuntimePermissions_emptyWhenAllGranted() {
        val state = PermissionState(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
        )
        assertTrue(state.missingRuntimePermissions.isEmpty())
    }
}
