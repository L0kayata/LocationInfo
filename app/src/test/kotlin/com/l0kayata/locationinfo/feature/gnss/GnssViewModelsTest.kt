package com.l0kayata.locationinfo.feature.gnss

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.repository.GnssOverviewSummary
import com.l0kayata.locationinfo.data.repository.GnssRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GnssViewModelsTest {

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
    fun gnssViewModel_filtersByConstellationAndSortsSignals() = runTest(testDispatcher) {
        val permRepo = TestPermissionRepo()
        val gnssRepo = TestGnssRepo()
        gnssRepo.statusFlow.value = GnssStatusSnapshot(
            isStarted = true,
            signals = listOf(
                sampleSignal("1:10:1575420:0", GnssConstellation.GPS, 10, cn0 = 25f, used = true),
                sampleSignal("1:2:1575420:0", GnssConstellation.GPS, 2, cn0 = 40f, used = false),
                sampleSignal("5:5:1575420:0", GnssConstellation.BEIDOU, 5, cn0 = 32f, used = true),
            ),
        )

        val vm = GnssViewModel(permRepo, gnssRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        // Default CN0_DESC
        assertEquals(listOf(2, 5, 10), vm.uiState.value.filteredSignals.map { it.svid })

        // Sort USED_FIRST
        vm.setSortOrder(SatelliteSortOrder.USED_FIRST)
        runCurrent()
        assertEquals(listOf(5, 10, 2), vm.uiState.value.filteredSignals.map { it.svid })

        // Filter GPS only
        vm.selectConstellation(GnssConstellation.GPS)
        runCurrent()
        assertEquals(listOf(10, 2), vm.uiState.value.filteredSignals.map { it.svid })

        // Sort SVID_ASC
        vm.setSortOrder(SatelliteSortOrder.SVID_ASC)
        runCurrent()
        assertEquals(listOf(2, 10), vm.uiState.value.filteredSignals.map { it.svid })

        job.cancel()
    }

    @Test
    fun nmeaStreamViewModel_enforcesRingBufferFiltersAndPausesUpstream() = runTest(testDispatcher) {
        val gnssRepo = TestGnssRepo()
        val vm = NmeaStreamViewModel(
            gnssRepository = gnssRepo,
            maxBufferSize = 3,
            uiThrottleMillis = 0L,
        )

        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        assertEquals(1, gnssRepo.activeNmeaCollectors)

        gnssRepo.nmeaFlow.emit(NmeaRecord(1, 100L, "\$GNGGA,1", "GN", "GGA"))
        gnssRepo.nmeaFlow.emit(NmeaRecord(2, 200L, "\$GNRMC,2", "GN", "RMC"))
        gnssRepo.nmeaFlow.emit(NmeaRecord(3, 300L, "\$GNGSA,3", "GN", "GSA"))
        gnssRepo.nmeaFlow.emit(NmeaRecord(4, 400L, "\$GNGGA,4", "GN", "GGA"))
        runCurrent()

        // Ring buffer keeps newest 3 (ids 4, 3, 2)
        assertEquals(3, vm.uiState.value.totalBufferedCount)
        assertEquals(listOf(4L, 3L, 2L), vm.uiState.value.visibleRecords.map { it.id })

        // Filter GGA only -> id 4
        vm.selectFilter(NmeaSentenceFilter.GGA)
        runCurrent()
        assertEquals(listOf(4L), vm.uiState.value.visibleRecords.map { it.id })

        // Pause cancels upstream NMEA listener
        vm.togglePause()
        runCurrent()
        assertTrue(vm.uiState.value.isPaused)
        assertEquals(0, gnssRepo.activeNmeaCollectors)

        // Clear empties buffer
        vm.clear()
        runCurrent()
        assertEquals(0, vm.uiState.value.totalBufferedCount)
        assertTrue(vm.uiState.value.visibleRecords.isEmpty())

        job.cancel()
    }

    @Test
    fun gnssRawViewModel_pausesUpstreamAndPreservesLastSnapshot() = runTest(testDispatcher) {
        val gnssRepo = TestGnssRepo()
        val vm = GnssRawViewModel(gnssRepo)

        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()
        assertEquals(1, gnssRepo.activeRawCollectors)

        gnssRepo.rawFlow.emit(RawMeasurementSnapshot(updatedAtMillis = 999L))
        runCurrent()
        assertEquals(999L, vm.uiState.value.snapshot.updatedAtMillis)

        vm.togglePause()
        runCurrent()
        assertEquals(0, gnssRepo.activeRawCollectors)
        assertEquals(999L, vm.uiState.value.snapshot.updatedAtMillis)

        job.cancel()
        advanceUntilIdle()
    }

    @Test
    fun satelliteDetailViewModel_aggregatesCarriersAndHandlesDropoutGracefully() = runTest(testDispatcher) {
        val gnssRepo = TestGnssRepo()
        val l1 = sampleSignal("1:12:1575420:0", GnssConstellation.GPS, 12, cn0 = 38f, freq = 1_575_420_000f, used = true)
        val l5 = sampleSignal("1:12:1176450:0", GnssConstellation.GPS, 12, cn0 = 35f, freq = 1_176_450_000f, used = false)
        val other = sampleSignal("5:7:1575420:0", GnssConstellation.BEIDOU, 7, cn0 = 30f, freq = 1_575_420_000f, used = true)

        gnssRepo.statusFlow.value = GnssStatusSnapshot(
            isStarted = true,
            signals = listOf(l1, l5, other),
            updatedAtMillis = 1234L,
        )

        val vm = SatelliteDetailViewModel(
            constellationType = GnssConstellation.GPS.typeId,
            svid = 12,
            gnssRepository = gnssRepo,
        )
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertTrue(vm.uiState.value.isCurrentlyVisible)
        assertEquals(2, vm.uiState.value.signals.size)
        assertTrue(vm.uiState.value.anyUsedInFix)

        // Satellite temporarily drops out -> keep last known snapshot, mark not currently visible
        gnssRepo.statusFlow.value = GnssStatusSnapshot(isStarted = true, signals = listOf(other))
        runCurrent()

        assertFalse(vm.uiState.value.isCurrentlyVisible)
        assertEquals(2, vm.uiState.value.signals.size)

        job.cancel()
    }

    @Test
    fun gnssViewModel_togglesSecondarySourcesAndAutoClearsDisappearedConstellation() = runTest(testDispatcher) {
        val permRepo = TestPermissionRepo()
        val gnssRepo = TestGnssRepo()
        gnssRepo.statusFlow.value = GnssStatusSnapshot(
            isStarted = true,
            signals = listOf(
                sampleSignal("1:1:1575420:0", GnssConstellation.GPS, 1, cn0 = 35f, used = true),
                sampleSignal("6:3:1575420:0", GnssConstellation.GALILEO, 3, cn0 = 30f, used = false),
            ),
        )

        val vm = GnssViewModel(permRepo, gnssRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertFalse(vm.uiState.value.showSecondarySources)
        vm.toggleSecondarySources()
        vm.setSourceEnabled(LocationSourceType.FRAMEWORK_NETWORK, true)
        vm.selectConstellation(GnssConstellation.GALILEO)
        runCurrent()

        assertTrue(vm.uiState.value.showSecondarySources)
        assertTrue(LocationSourceType.FRAMEWORK_NETWORK in vm.uiState.value.enabledSources)
        assertEquals(GnssConstellation.GALILEO, vm.uiState.value.selectedConstellation)
        assertEquals(1, vm.uiState.value.filteredSignals.size)

        // When Galileo disappears from next frame, effective selection falls back to null (All)
        gnssRepo.statusFlow.value = GnssStatusSnapshot(
            isStarted = true,
            signals = listOf(
                sampleSignal("1:1:1575420:0", GnssConstellation.GPS, 1, cn0 = 35f, used = true),
            ),
        )
        runCurrent()
        assertEquals(null, vm.uiState.value.selectedConstellation)
        assertEquals(1, vm.uiState.value.filteredSignals.size)

        job.cancel()
    }

    @Test
    fun nmeaStreamViewModel_throttlesRapidBurstsAt250ms() = runTest(testDispatcher) {
        val gnssRepo = TestGnssRepo()
        val vm = NmeaStreamViewModel(
            gnssRepository = gnssRepo,
            maxBufferSize = 10,
            uiThrottleMillis = 250L,
        )

        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        // First sentence flushes immediately
        gnssRepo.nmeaFlow.emit(NmeaRecord(1, 100L, "\$GNGGA,1", "GN", "GGA"))
        runCurrent()
        assertEquals(1, vm.uiState.value.totalBufferedCount)

        // Rapid burst within 250ms window is buffered but UI refresh is throttled
        gnssRepo.nmeaFlow.emit(NmeaRecord(2, 110L, "\$GNRMC,2", "GN", "RMC"))
        gnssRepo.nmeaFlow.emit(NmeaRecord(3, 120L, "\$GNGSA,3", "GN", "GSA"))
        runCurrent()
        assertEquals(1, vm.uiState.value.totalBufferedCount)

        // After 250ms throttle window, entire ring buffer snapshot flushes
        advanceTimeBy(250L)
        runCurrent()
        assertEquals(3, vm.uiState.value.totalBufferedCount)
        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.visibleRecords.map { it.id })

        job.cancel()
    }
}

private fun sampleSignal(
    key: String,
    constellation: GnssConstellation,
    svid: Int,
    cn0: Float,
    freq: Float? = 1_575_420_000f,
    used: Boolean,
) = SatelliteSignalInfo(
    signalKey = key,
    constellationType = constellation.typeId,
    constellation = constellation,
    svid = svid,
    cn0DbHz = cn0,
    elevationDegrees = 45f,
    azimuthDegrees = 180f,
    carrierFrequencyHz = freq,
    usedInFix = used,
)

private class TestPermissionRepo : PermissionRepository {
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

private class TestGnssRepo : GnssRepository {
    val statusFlow = MutableStateFlow(GnssStatusSnapshot())
    val nmeaFlow = MutableSharedFlow<NmeaRecord>(extraBufferCapacity = 32)
    val rawFlow = MutableSharedFlow<RawMeasurementSnapshot>(extraBufferCapacity = 32)
    private val pausedFlow = MutableStateFlow(false)
    private val enabledFlow = MutableStateFlow(LocationSourceType.defaultEnabled)

    var activeNmeaCollectors = 0
    var activeRawCollectors = 0

    override val overviewSummary: StateFlow<GnssOverviewSummary> = MutableStateFlow(GnssOverviewSummary(isImplemented = true))
    override val providerStates: StateFlow<Map<LocationSourceType, ProviderState>> = MutableStateFlow(emptyMap())
    override val enabledSources: StateFlow<Set<LocationSourceType>> = enabledFlow.asStateFlow()
    override val isPaused: StateFlow<Boolean> = pausedFlow.asStateFlow()
    override val gnssStatus: StateFlow<GnssStatusSnapshot> = statusFlow.asStateFlow()
    override val hardwareInfo: GnssHardwareInfo = GnssHardwareInfo(hasMeasurements = true)
    override val frameworkGpsToGmsDistanceMeters: StateFlow<Float?> = MutableStateFlow(null)

    override fun setSourceEnabled(source: LocationSourceType, enabled: Boolean) {
        enabledFlow.value = if (enabled) enabledFlow.value + source else enabledFlow.value - source
    }

    override fun setPaused(paused: Boolean) {
        pausedFlow.value = paused
    }

    override fun togglePause() {
        pausedFlow.value = !pausedFlow.value
    }

    override fun observeNmeaStream(): Flow<NmeaRecord> =
        nmeaFlow
            .onStart { activeNmeaCollectors++ }
            .onCompletion { activeNmeaCollectors-- }

    override fun observeRawMeasurements(): Flow<RawMeasurementSnapshot> =
        rawFlow
            .onStart { activeRawCollectors++ }
            .onCompletion { activeRawCollectors-- }
}
