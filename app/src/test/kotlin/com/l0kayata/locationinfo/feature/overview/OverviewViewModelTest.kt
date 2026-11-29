package com.l0kayata.locationinfo.feature.overview

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.CellSubscriptionState
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiScanState
import com.l0kayata.locationinfo.data.repository.CellOverviewSummary
import com.l0kayata.locationinfo.data.repository.CellRepository
import com.l0kayata.locationinfo.data.repository.GnssOverviewSummary
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.data.repository.WifiOverviewSummary
import com.l0kayata.locationinfo.data.repository.WifiRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun uiState_combinesRepositoriesAndUpdatesOnPermissionChange() = runTest(testDispatcher) {
        val permRepo = FakePermissionRepository(
            PermissionState(
                hasFineLocation = false,
                hasCoarseLocation = false,
                hasReadPhoneState = false,
                isLocationEnabled = true,
                isWifiEnabled = true,
                gmsStatus = GmsAvailabilityStatus.Available,
            ),
        )
        val gnssRepo = FakeGnssRepository(
            GnssOverviewSummary(
                frameworkGpsSummary = "31.2304, 121.4737",
                usedSatellites = 12,
                visibleSatellites = 20,
                trackedSignals = 34,
                isImplemented = true,
            ),
        )
        val wifiRepo = FakeWifiRepository(
            WifiOverviewSummary(
                connectedSummary = "Lab-5G (-54 dBm)",
                scannedApCount = 15,
                isImplemented = true,
            ),
        )
        val cellRepo = FakeCellRepository(
            CellOverviewSummary(
                activeSimSummary = "SIM1 5G SA",
                servingCellSummary = "NCI 123456 (-88 dBm)",
                isImplemented = true,
            ),
        )

        val viewModel = OverviewViewModel(permRepo, gnssRepo, wifiRepo, cellRepo)

        val collectJob = backgroundScope.launch {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        assertEquals("31.2304, 121.4737", viewModel.uiState.value.gnssSummary.frameworkGpsSummary)
        assertEquals(15, viewModel.uiState.value.wifiSummary.scannedApCount)
        assertEquals("SIM1 5G SA", viewModel.uiState.value.cellSummary.activeSimSummary)
        assertEquals(false, viewModel.uiState.value.permissionState.allRequiredPermissionsGranted)

        permRepo.emit(
            PermissionState(
                hasFineLocation = true,
                hasCoarseLocation = true,
                hasReadPhoneState = true,
                isLocationEnabled = true,
                isWifiEnabled = true,
                gmsStatus = GmsAvailabilityStatus.Available,
            ),
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.permissionState.allRequiredPermissionsGranted)
        collectJob.cancel()
    }
}

private class FakePermissionRepository(
    initial: PermissionState,
) : PermissionRepository {
    private val state = MutableStateFlow(initial)
    override val permissionState: StateFlow<PermissionState> = state.asStateFlow()

    override fun refresh() = Unit

    fun emit(newState: PermissionState) {
        state.value = newState
    }
}

private class FakeGnssRepository(initial: GnssOverviewSummary) : GnssRepository {
    override val overviewSummary: StateFlow<GnssOverviewSummary> = MutableStateFlow(initial)
    override val providerStates: StateFlow<Map<LocationSourceType, ProviderState>> = MutableStateFlow(emptyMap())
    override val enabledSources: StateFlow<Set<LocationSourceType>> = MutableStateFlow(LocationSourceType.defaultEnabled)
    override val isPaused: StateFlow<Boolean> = MutableStateFlow(false)
    override val gnssStatus: StateFlow<GnssStatusSnapshot> = MutableStateFlow(GnssStatusSnapshot())
    override val hardwareInfo: GnssHardwareInfo = GnssHardwareInfo()
    override val frameworkGpsToGmsDistanceMeters: StateFlow<Float?> = MutableStateFlow(null)

    override fun setSourceEnabled(source: LocationSourceType, enabled: Boolean) = Unit
    override fun setPaused(paused: Boolean) = Unit
    override fun togglePause() = Unit
    override fun observeNmeaStream(): Flow<NmeaRecord> = emptyFlow()
    override fun observeRawMeasurements(): Flow<RawMeasurementSnapshot> = emptyFlow()
}

private class FakeWifiRepository(initial: WifiOverviewSummary) : WifiRepository {
    override val overviewSummary: StateFlow<WifiOverviewSummary> = MutableStateFlow(initial)
    override val connectedWifi: StateFlow<WifiConnectionState> = MutableStateFlow(WifiConnectionState.Disconnected)
    override val scanState: StateFlow<WifiScanState> = MutableStateFlow(WifiScanState())
    override val isPaused: StateFlow<Boolean> = MutableStateFlow(false)
    override val hardwareInfo: WifiHardwareInfo = WifiHardwareInfo()

    override fun setPaused(paused: Boolean) = Unit
    override fun togglePause() = Unit
    override fun triggerManualScan() = Unit
}

private class FakeCellRepository(initial: CellOverviewSummary) : CellRepository {
    override val overviewSummary: StateFlow<CellOverviewSummary> = MutableStateFlow(initial)
    override val activeSims: StateFlow<List<SimSlotInfo>> = MutableStateFlow(emptyList())
    override val selectedSubId: StateFlow<Int?> = MutableStateFlow(null)
    override val subscriptionStates: StateFlow<Map<Int, CellSubscriptionState>> = MutableStateFlow(emptyMap())
    override val selectedSubscriptionState: StateFlow<CellSubscriptionState?> = MutableStateFlow(null)
    override val isPaused: StateFlow<Boolean> = MutableStateFlow(false)

    override fun selectSubscription(subscriptionId: Int) = Unit
    override fun setPaused(paused: Boolean) = Unit
    override fun togglePause() = Unit
    override fun refreshCellInfo(subscriptionId: Int?) = Unit
}
