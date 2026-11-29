package com.l0kayata.locationinfo.feature.wifi

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiBand
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiScanState
import com.l0kayata.locationinfo.data.repository.WifiOverviewSummary
import com.l0kayata.locationinfo.data.repository.WifiRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WifiViewModelsTest {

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
    fun wifiViewModel_filtersByBandAndSortsAccessPoints() = runTest(testDispatcher) {
        val permRepo = TestWifiPermissionRepo()
        val wifiRepo = TestWifiRepo()
        wifiRepo.scanStateFlow.value = WifiScanState(
            accessPoints = listOf(
                sampleAp("AA:01", "Beta", rssi = -68, freq = 5180, band = WifiBand.BAND_5_GHZ),
                sampleAp("AA:02", "Alpha", rssi = -55, freq = 2437, band = WifiBand.BAND_2_4_GHZ),
                sampleAp("AA:03", "", rssi = -50, freq = 6115, band = WifiBand.BAND_6_GHZ),
            ),
            lastScanUpdatedAtMillis = 1_000L,
        )

        val vm = WifiViewModel(permRepo, wifiRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        // Default RSSI_DESC
        assertEquals(listOf("AA:03", "AA:02", "AA:01"), vm.uiState.value.filteredAps.map { it.bssid })
        assertEquals(1, vm.uiState.value.bandCounts[WifiBand.BAND_2_4_GHZ])
        assertEquals(1, vm.uiState.value.bandCounts[WifiBand.BAND_5_GHZ])
        assertEquals(1, vm.uiState.value.bandCounts[WifiBand.BAND_6_GHZ])

        // Sort FREQUENCY_ASC
        vm.setSortOrder(WifiApSortOrder.FREQUENCY_ASC)
        runCurrent()
        assertEquals(listOf("AA:02", "AA:01", "AA:03"), vm.uiState.value.filteredAps.map { it.bssid })

        // Sort SSID_ASC (hidden SSID placed last)
        vm.setSortOrder(WifiApSortOrder.SSID_ASC)
        runCurrent()
        assertEquals(listOf("AA:02", "AA:01", "AA:03"), vm.uiState.value.filteredAps.map { it.bssid })

        // Filter 5 GHz only
        vm.selectBand(WifiBand.BAND_5_GHZ)
        runCurrent()
        assertEquals(listOf("AA:01"), vm.uiState.value.filteredAps.map { it.bssid })

        // Manual scan delegates to repository
        vm.triggerManualScan()
        assertEquals(1, wifiRepo.manualScanTriggerCount)

        job.cancel()
    }

    @Test
    fun wifiApDetailViewModel_mergesConnectedStateAndRetainsSnapshotOnDropout() = runTest(testDispatcher) {
        val wifiRepo = TestWifiRepo()
        val ap = sampleAp("AA:BB:CC:DD:EE:01", "Lab-5G", rssi = -51, freq = 5180, band = WifiBand.BAND_5_GHZ)
        wifiRepo.scanStateFlow.value = WifiScanState(
            accessPoints = listOf(ap),
            lastScanUpdatedAtMillis = 5_000L,
        )
        wifiRepo.connectedWifiFlow.value = WifiConnectionState.Connected(
            ConnectedWifiInfo(
                ssid = "Lab-5G",
                bssid = "AA:BB:CC:DD:EE:01",
                rssiDbm = -51,
                frequencyMhz = 5180,
                channel = 36,
                band = WifiBand.BAND_5_GHZ,
                wifiStandardLabel = "Wi-Fi 6 (11ax)",
                linkSpeedMbps = 1201,
                txLinkSpeedMbps = 1201,
                rxLinkSpeedMbps = 1201,
                securityTypeLabel = "WPA3-SAE",
            ),
        )

        val vm = WifiApDetailViewModel(
            targetBssid = "aa:bb:cc:dd:ee:01",
            wifiRepository = wifiRepo,
        )
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertTrue(vm.uiState.value.isCurrentlyVisibleInScan)
        assertTrue(vm.uiState.value.isConnectedAp)
        assertEquals("Lab-5G", vm.uiState.value.ap?.ssid)

        // AP drops out of next scan frame -> preserve last known snapshot, mark not visible
        wifiRepo.scanStateFlow.value = WifiScanState(
            accessPoints = emptyList(),
            lastScanUpdatedAtMillis = 6_000L,
        )
        runCurrent()

        assertFalse(vm.uiState.value.isCurrentlyVisibleInScan)
        assertNotNull(vm.uiState.value.ap)
        assertEquals("Lab-5G", vm.uiState.value.ap?.ssid)

        job.cancel()
    }

    @Test
    fun wifiApDetailViewModel_showsConnectedInfoWhenApAbsentFromScanResults() = runTest(testDispatcher) {
        val wifiRepo = TestWifiRepo()
        wifiRepo.connectedWifiFlow.value = WifiConnectionState.Connected(
            ConnectedWifiInfo(
                ssid = "Hidden-Lab",
                bssid = "11:22:33:44:55:66",
                rssiDbm = -48,
                frequencyMhz = 5745,
                channel = 149,
                band = WifiBand.BAND_5_GHZ,
                wifiStandardLabel = "Wi-Fi 7 (11be)",
                linkSpeedMbps = 2401,
                txLinkSpeedMbps = 2401,
                rxLinkSpeedMbps = 2401,
                securityTypeLabel = "WPA3-SAE",
            ),
        )

        val vm = WifiApDetailViewModel(
            targetBssid = "11:22:33:44:55:66",
            wifiRepository = wifiRepo,
        )
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertTrue(vm.uiState.value.hasAnyData)
        assertTrue(vm.uiState.value.isConnectedAp)
        assertFalse(vm.uiState.value.isCurrentlyVisibleInScan)
        assertEquals("Hidden-Lab", vm.uiState.value.connectedInfo?.ssid)

        job.cancel()
    }
}

private fun sampleAp(
    bssid: String,
    ssid: String,
    rssi: Int,
    freq: Int,
    band: WifiBand,
) = WifiApInfo(
    apKey = bssid,
    ssid = ssid,
    bssid = bssid,
    rssiDbm = rssi,
    frequencyMhz = freq,
    band = band,
    bandLabel = band.label,
    channelWidthLabel = "80 MHz",
    wifiStandardLabel = "Wi-Fi 6",
    capabilities = "[WPA2-PSK-CCMP][ESS]",
    timestampMicros = 1234L,
)

private class TestWifiPermissionRepo : PermissionRepository {
    override val permissionState: StateFlow<PermissionState> = MutableStateFlow(
        PermissionState(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
            isLocationEnabled = true,
            isWifiEnabled = true,
            gmsStatus = GmsAvailabilityStatus.Available,
        ),
    )

    override fun refresh() = Unit
}

private class TestWifiRepo : WifiRepository {
    val connectedWifiFlow = MutableStateFlow<WifiConnectionState>(WifiConnectionState.Disconnected)
    val scanStateFlow = MutableStateFlow(WifiScanState())
    private val pausedFlow = MutableStateFlow(false)

    var manualScanTriggerCount = 0

    override val overviewSummary: StateFlow<WifiOverviewSummary> =
        MutableStateFlow(WifiOverviewSummary(isImplemented = true))
    override val connectedWifi: StateFlow<WifiConnectionState> = connectedWifiFlow.asStateFlow()
    override val scanState: StateFlow<WifiScanState> = scanStateFlow.asStateFlow()
    override val isPaused: StateFlow<Boolean> = pausedFlow.asStateFlow()
    override val hardwareInfo: WifiHardwareInfo = WifiHardwareInfo(supports24Ghz = true, supports5Ghz = true)

    override fun setPaused(paused: Boolean) {
        pausedFlow.value = paused
    }

    override fun togglePause() {
        pausedFlow.value = !pausedFlow.value
    }

    override fun triggerManualScan() {
        manualScanTriggerCount++
    }
}
