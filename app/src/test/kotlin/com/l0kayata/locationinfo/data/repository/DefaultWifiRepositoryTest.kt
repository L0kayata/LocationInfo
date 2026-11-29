package com.l0kayata.locationinfo.data.repository

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiBand
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiScanTriggerStatus
import com.l0kayata.locationinfo.data.source.ManualScanResult
import com.l0kayata.locationinfo.data.source.WifiDataSource
import com.l0kayata.locationinfo.data.source.WifiScanSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWifiRepositoryTest {

    @Test
    fun pauseCancelsUpstreamWifiCallbacksAndResumeResubscribes() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(readyWifiPermission())
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val connJob = backgroundScope.launch { repo.connectedWifi.collect {} }
        val scanJob = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()

        assertEquals(1, dataSource.activeConnectionCollectors)
        assertEquals(1, dataSource.activeScanCollectors)

        repo.setPaused(true)
        runCurrent()

        assertEquals(0, dataSource.activeConnectionCollectors)
        assertEquals(0, dataSource.activeScanCollectors)
        assertEquals(WifiConnectionState.Paused, repo.connectedWifi.value)
        assertEquals(WifiScanTriggerStatus.UNAVAILABLE, repo.scanState.value.triggerStatus)

        repo.setPaused(false)
        runCurrent()

        assertEquals(1, dataSource.activeConnectionCollectors)
        assertEquals(1, dataSource.activeScanCollectors)

        connJob.cancel()
        scanJob.cancel()
    }

    @Test
    fun grantingFineLocationReRegistersNetworkCallbackForUnredactedWifiInfo() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(
            readyWifiPermission(hasFineLocation = false),
        )
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val connJob = backgroundScope.launch { repo.connectedWifi.collect {} }
        val scanJob = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()

        // Connection observer runs (for RSSI/speed), scan observer stays gated until Fine Location granted
        assertEquals(1, dataSource.connectionStartCount)
        assertEquals(0, dataSource.activeScanCollectors)
        assertNotNull(repo.scanState.value.unavailableReason)

        // Grant Fine Location -> NetworkCallback re-registers to receive unredacted SSID/BSSID, scan starts
        permRepo.emit(readyWifiPermission(hasFineLocation = true))
        runCurrent()

        assertEquals(2, dataSource.connectionStartCount)
        assertEquals(1, dataSource.activeScanCollectors)
        assertNull(repo.scanState.value.unavailableReason)

        connJob.cancel()
        scanJob.cancel()
    }

    @Test
    fun manualScanReflectsScanningThrottledAndClearsOnNextSnapshot() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(readyWifiPermission())
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val scanJob = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()

        assertEquals(WifiScanTriggerStatus.IDLE, repo.scanState.value.triggerStatus)

        // Manual scan accepted -> SCANNING
        dataSource.nextManualScanResult = ManualScanResult.ACCEPTED
        repo.triggerManualScan()
        runCurrent()
        assertEquals(WifiScanTriggerStatus.SCANNING, repo.scanState.value.triggerStatus)

        // New scan snapshot arrives -> automatically clears back to IDLE
        dataSource.scanFlow.value = WifiScanSnapshot(
            accessPoints = listOf(sampleAp("AA:BB:CC:DD:EE:01", "Lab-5G", -52)),
            updatedAtMillis = 2_000L,
            isScanThrottleEnabled = true,
        )
        runCurrent()
        assertEquals(WifiScanTriggerStatus.IDLE, repo.scanState.value.triggerStatus)
        assertEquals(1, repo.scanState.value.accessPoints.size)

        // Manual scan throttled -> THROTTLED
        dataSource.nextManualScanResult = ManualScanResult.THROTTLED_OR_FAILED
        repo.triggerManualScan()
        runCurrent()
        assertEquals(WifiScanTriggerStatus.THROTTLED, repo.scanState.value.triggerStatus)

        scanJob.cancel()
    }

    @Test
    fun overviewSummaryCombinesConnectedWifiAndScanCount() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(readyWifiPermission())
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val job = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        dataSource.connectionFlow.value = WifiConnectionState.Connected(
            ConnectedWifiInfo(
                ssid = "Lab-WiFi7",
                bssid = "AA:BB:CC:DD:EE:01",
                rssiDbm = -49,
                frequencyMhz = 5180,
                channel = 36,
                band = WifiBand.BAND_5_GHZ,
                wifiStandardLabel = "Wi-Fi 7 (11be)",
                linkSpeedMbps = 2401,
                txLinkSpeedMbps = 2401,
                rxLinkSpeedMbps = 2401,
                securityTypeLabel = "WPA3-SAE",
            ),
        )
        dataSource.scanFlow.value = WifiScanSnapshot(
            accessPoints = listOf(
                sampleAp("AA:BB:CC:DD:EE:01", "Lab-WiFi7", -49),
                sampleAp("AA:BB:CC:DD:EE:02", "Guest", -72),
            ),
            updatedAtMillis = 3_000L,
        )
        runCurrent()

        val summary = repo.overviewSummary.value
        assertTrue(summary.isImplemented)
        assertEquals("Lab-WiFi7 · Wi-Fi 7 · -49 dBm", summary.connectedSummary)
        assertEquals("AA:BB:CC:DD:EE:01", summary.connectedBssid)
        assertEquals(2, summary.scannedApCount)

        // Turn Wi-Fi off -> summary reflects disabled state
        permRepo.emit(readyWifiPermission(isWifiEnabled = false))
        runCurrent()
        assertEquals("Wi-Fi 已关闭", repo.overviewSummary.value.connectedSummary)
        assertNull(repo.overviewSummary.value.connectedBssid)
        assertEquals(0, repo.overviewSummary.value.scannedApCount)

        job.cancel()
    }

    @Test
    fun backgroundUnsubscribeReleasesWifiCallbacksAndResumesCleanly() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(readyWifiPermission())
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val connJob = backgroundScope.launch { repo.connectedWifi.collect {} }
        val scanJob = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()
        assertEquals(1, dataSource.activeConnectionCollectors)
        assertEquals(1, dataSource.activeScanCollectors)

        connJob.cancel()
        scanJob.cancel()
        advanceTimeBy(1_001L)
        runCurrent()
        assertEquals(0, dataSource.activeConnectionCollectors)
        assertEquals(0, dataSource.activeScanCollectors)

        val resumedConn = backgroundScope.launch { repo.connectedWifi.collect {} }
        val resumedScan = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()
        assertEquals(1, dataSource.activeConnectionCollectors)
        assertEquals(1, dataSource.activeScanCollectors)

        resumedConn.cancel()
        resumedScan.cancel()
    }

    @Test
    fun locationSwitchReRegistersNetworkCallbackAndGuardsManualScan() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeWifiPermRepo(readyWifiPermission(isLocationEnabled = false))
        val dataSource = FakeWifiDataSource()
        val repo = DefaultWifiRepository(
            wifiDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val connJob = backgroundScope.launch { repo.connectedWifi.collect {} }
        val scanJob = backgroundScope.launch { repo.scanState.collect {} }
        runCurrent()

        assertEquals(1, dataSource.connectionStartCount)
        assertEquals(0, dataSource.activeScanCollectors)
        assertEquals("系统位置服务已关闭", repo.scanState.value.unavailableReason)

        // Manual scan blocked while location is disabled (does not hit dataSource)
        repo.triggerManualScan()
        runCurrent()
        assertEquals(0, dataSource.manualScanCalls)
        assertEquals(WifiScanTriggerStatus.UNAVAILABLE, repo.scanState.value.triggerStatus)

        // Enable location -> NetworkCallback re-registers for unredacted SSID/BSSID and scan starts
        permRepo.emit(readyWifiPermission(isLocationEnabled = true))
        runCurrent()
        assertEquals(2, dataSource.connectionStartCount)
        assertEquals(1, dataSource.activeScanCollectors)
        assertNull(repo.scanState.value.unavailableReason)

        // Pause also blocks manual scan
        repo.setPaused(true)
        runCurrent()
        repo.triggerManualScan()
        runCurrent()
        assertEquals(0, dataSource.manualScanCalls)

        connJob.cancel()
        scanJob.cancel()
    }
}

private fun readyWifiPermission(
    hasFineLocation: Boolean = true,
    isLocationEnabled: Boolean = true,
    isWifiEnabled: Boolean = true,
) = PermissionState(
    hasFineLocation = hasFineLocation,
    hasCoarseLocation = hasFineLocation,
    hasReadPhoneState = true,
    isLocationEnabled = isLocationEnabled,
    isWifiEnabled = isWifiEnabled,
    gmsStatus = GmsAvailabilityStatus.Available,
)

private fun sampleAp(bssid: String, ssid: String, rssi: Int) = WifiApInfo(
    apKey = bssid,
    ssid = ssid,
    bssid = bssid,
    rssiDbm = rssi,
    frequencyMhz = 5180,
    channel = 36,
    band = WifiBand.BAND_5_GHZ,
    channelWidthLabel = "80 MHz",
    wifiStandardLabel = "Wi-Fi 6",
    capabilities = "[WPA2-PSK-CCMP][ESS]",
    timestampMicros = 1000L,
)

private class FakeWifiPermRepo(initial: PermissionState) : PermissionRepository {
    private val state = MutableStateFlow(initial)
    override val permissionState: StateFlow<PermissionState> = state.asStateFlow()
    override fun refresh() = Unit
    fun emit(newState: PermissionState) {
        state.value = newState
    }
}

private class FakeWifiDataSource : WifiDataSource {
    val connectionFlow = MutableStateFlow<WifiConnectionState>(WifiConnectionState.Disconnected)
    val scanFlow = MutableStateFlow(WifiScanSnapshot())

    var activeConnectionCollectors = 0
    var connectionStartCount = 0
    var activeScanCollectors = 0
    var manualScanCalls = 0
    var nextManualScanResult = ManualScanResult.ACCEPTED

    override fun observeConnectedWifi(): Flow<WifiConnectionState> =
        connectionFlow
            .onStart {
                activeConnectionCollectors++
                connectionStartCount++
            }
            .onCompletion { activeConnectionCollectors-- }

    override fun observeScanResults(): Flow<WifiScanSnapshot> =
        scanFlow
            .onStart { activeScanCollectors++ }
            .onCompletion { activeScanCollectors-- }

    override fun triggerManualScan(): ManualScanResult {
        manualScanCalls++
        return nextManualScanResult
    }

    override fun getHardwareInfo(): WifiHardwareInfo = WifiHardwareInfo(
        supports24Ghz = true,
        supports5Ghz = true,
        supports6Ghz = true,
        supportsWifi6 = true,
        supportsWifi7 = true,
        isScanThrottleEnabled = true,
    )
}
