package com.l0kayata.locationinfo.core.permission

import android.content.ContextWrapper
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultPermissionRepositoryTest {

    @Test
    fun refreshUpdatesPermissionStateImmediately() = runTest(StandardTestDispatcher()) {
        var currentState = PermissionState(
            hasFineLocation = false,
            hasCoarseLocation = false,
            hasReadPhoneState = false,
            isLocationEnabled = false,
            isWifiEnabled = false,
            gmsStatus = GmsAvailabilityStatus.Available,
        )
        val toggleEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val repo = DefaultPermissionRepository(
            context = ContextWrapper(null),
            externalScope = backgroundScope,
            stateReader = { currentState },
            systemToggleEvents = toggleEvents,
        )

        val job = backgroundScope.launch { repo.permissionState.collect {} }
        runCurrent()

        assertFalse(repo.permissionState.value.allRequiredPermissionsGranted)

        currentState = currentState.copy(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
            isLocationEnabled = true,
            isWifiEnabled = true,
        )
        repo.refresh()
        runCurrent()

        assertTrue(repo.permissionState.value.allRequiredPermissionsGranted)
        assertTrue(repo.permissionState.value.isLocationEnabled)
        assertTrue(repo.permissionState.value.isWifiEnabled)

        job.cancel()
    }

    @Test
    fun systemToggleEventsRefreshStateAndUnsubscribeAfterShortTimeout() = runTest(StandardTestDispatcher()) {
        var currentState = PermissionState(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
            isLocationEnabled = true,
            isWifiEnabled = true,
            gmsStatus = GmsAvailabilityStatus.Available,
        )
        var activeToggleCollectors = 0
        var toggleStartCount = 0
        val toggleEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val trackedToggleFlow = toggleEvents
            .onStart {
                activeToggleCollectors++
                toggleStartCount++
            }
            .onCompletion { activeToggleCollectors-- }

        val repo = DefaultPermissionRepository(
            context = ContextWrapper(null),
            externalScope = backgroundScope,
            stateReader = { currentState },
            systemToggleEvents = trackedToggleFlow,
        )

        val job1 = backgroundScope.launch { repo.permissionState.collect {} }
        runCurrent()

        assertEquals(1, activeToggleCollectors)
        assertTrue(repo.permissionState.value.isWifiEnabled)

        // Simulate system Wi-Fi toggle broadcast
        currentState = currentState.copy(isWifiEnabled = false)
        toggleEvents.emit(Unit)
        runCurrent()
        assertFalse(repo.permissionState.value.isWifiEnabled)

        // Cancel UI collector -> stays alive briefly (< 1s) for fast tab switches, then unsubscribes
        job1.cancel()
        runCurrent()
        assertEquals(1, activeToggleCollectors)

        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(0, activeToggleCollectors)

        // Returning to foreground re-subscribes and picks up latest state
        currentState = currentState.copy(isWifiEnabled = true)
        val job2 = backgroundScope.launch { repo.permissionState.collect {} }
        runCurrent()
        assertEquals(1, activeToggleCollectors)
        assertEquals(2, toggleStartCount)
        toggleEvents.emit(Unit)
        runCurrent()
        assertTrue(repo.permissionState.value.isWifiEnabled)

        job2.cancel()
    }
}
