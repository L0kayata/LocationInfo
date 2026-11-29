package com.l0kayata.locationinfo.data.repository

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.source.FrameworkLocationDataSource
import com.l0kayata.locationinfo.data.source.GmsFusedLocationDataSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultGnssRepositoryTest {

    @Test
    fun pauseCancelsUpstreamFlowsAndResumeResubscribes() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 4.25f },
        )

        val job1 = backgroundScope.launch { repo.providerStates.collect {} }
        val job2 = backgroundScope.launch { repo.gnssStatus.collect {} }
        runCurrent()

        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_FUSED])
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_NETWORK])
        assertEquals(1, gmsSource.activeCollectors)
        assertEquals(1, frameworkSource.activeStatusCollectors)

        // Pause immediately cancels all upstream callbacks
        repo.setPaused(true)
        runCurrent()

        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_FUSED])
        assertEquals(0, gmsSource.activeCollectors)
        assertEquals(0, frameworkSource.activeStatusCollectors)
        assertEquals(ProviderState.Idle, repo.providerStates.value[LocationSourceType.FRAMEWORK_GPS])

        // Resume re-subscribes cleanly
        repo.setPaused(false)
        runCurrent()

        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, gmsSource.activeCollectors)
        assertEquals(1, frameworkSource.activeStatusCollectors)

        job1.cancel()
        job2.cancel()
    }

    @Test
    fun togglingSecondarySourceDoesNotRestartPrimaryGps() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        val job = backgroundScope.launch { repo.providerStates.collect {} }
        runCurrent()

        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(0, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_NETWORK])

        repo.setSourceEnabled(LocationSourceType.FRAMEWORK_NETWORK, true)
        runCurrent()

        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_NETWORK])

        repo.setSourceEnabled(LocationSourceType.FRAMEWORK_NETWORK, false)
        runCurrent()

        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_NETWORK])

        job.cancel()
    }

    @Test
    fun gmsUnavailableDegradesGracefullyWithoutAffectingFramework() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(
            grantedReadyPermission(
                gmsStatus = GmsAvailabilityStatus.Unavailable(
                    statusCode = 1,
                    reason = "SERVICE_MISSING",
                ),
            ),
        )
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        val job = backgroundScope.launch { repo.providerStates.collect {} }
        runCurrent()

        assertEquals(0, gmsSource.activeCollectors)
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])

        val gmsState = repo.providerStates.value[LocationSourceType.GMS_FUSED]
        assertTrue(gmsState is ProviderState.Unavailable)
        assertTrue((gmsState as ProviderState.Unavailable).reason.contains("SERVICE_MISSING"))

        job.cancel()
    }

    @Test
    fun overviewSummaryAndDistanceDeltaDeriveFromActiveProvidersAndSatellites() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 6.5f },
        )

        val job = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        frameworkSource.providerFlows[LocationSourceType.FRAMEWORK_GPS]!!.value = ProviderState.Active(
            LocationSnapshot(
                source = LocationSourceType.FRAMEWORK_GPS,
                latitude = 31.2304,
                longitude = 121.4737,
                accuracyMeters = 3.0f,
            ),
        )
        gmsSource.flow.value = ProviderState.Active(
            LocationSnapshot(
                source = LocationSourceType.GMS_FUSED,
                latitude = 31.2305,
                longitude = 121.4738,
                accuracyMeters = 4.5f,
            ),
        )
        frameworkSource.statusFlow.value = GnssStatusSnapshot(
            isStarted = true,
            signals = listOf(
                SatelliteSignalInfo(
                    signalKey = "1:1:1575420:0",
                    constellationType = GnssConstellation.GPS.typeId,
                    constellation = GnssConstellation.GPS,
                    svid = 1,
                    cn0DbHz = 36f,
                    elevationDegrees = 50f,
                    azimuthDegrees = 100f,
                    usedInFix = true,
                ),
                SatelliteSignalInfo(
                    signalKey = "1:1:1176450:0",
                    constellationType = GnssConstellation.GPS.typeId,
                    constellation = GnssConstellation.GPS,
                    svid = 1,
                    cn0DbHz = 34f,
                    elevationDegrees = 50f,
                    azimuthDegrees = 100f,
                    usedInFix = true,
                ),
            ),
        )
        runCurrent()

        val summary = repo.overviewSummary.value
        assertTrue(summary.isImplemented)
        assertEquals("31.230400, 121.473700 ±3.0m", summary.frameworkGpsSummary)
        assertEquals("31.230500, 121.473800 ±4.5m", summary.gmsFusedSummary)
        assertEquals(6.5f, summary.distanceDeltaMeters)
        assertEquals(1, summary.usedSatellites)
        assertEquals(1, summary.visibleSatellites)
        assertEquals(2, summary.trackedSignals)

        job.cancel()
    }

    @Test
    fun nmeaAndRawStreamsAreOnDemandAndRawIsThrottled() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
            rawThrottleIntervalMillis = 250L,
        )

        assertEquals(0, frameworkSource.activeNmeaCollectors)
        assertEquals(0, frameworkSource.activeRawCollectors)

        val receivedRaw = mutableListOf<RawMeasurementSnapshot>()
        val rawJob = backgroundScope.launch {
            repo.observeRawMeasurements().collect { receivedRaw.add(it) }
        }
        runCurrent()
        assertEquals(1, frameworkSource.activeRawCollectors)

        frameworkSource.rawFlow.emit(RawMeasurementSnapshot(updatedAtMillis = 1L))
        runCurrent()
        assertEquals(1, receivedRaw.size)

        // Emit rapid updates within 250ms throttle window; only latest conflated value arrives after window
        frameworkSource.rawFlow.emit(RawMeasurementSnapshot(updatedAtMillis = 2L))
        frameworkSource.rawFlow.emit(RawMeasurementSnapshot(updatedAtMillis = 3L))
        runCurrent()
        assertEquals(1, receivedRaw.size)

        advanceTimeBy(250L)
        runCurrent()
        assertEquals(2, receivedRaw.size)
        assertEquals(3L, receivedRaw.last().updatedAtMillis)

        rawJob.cancelAndJoin()
        assertEquals(0, frameworkSource.activeRawCollectors)
        assertNull(repo.frameworkGpsToGmsDistanceMeters.value)
    }

    @Test
    fun gnssStatusAndNmeaKeepSharedGpsEngineAliveWithoutDuplicateRegistrations() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        // Collecting only gnssStatus (e.g. SatelliteDetailScreen after GnssViewModel times out)
        // must keep GPS engine active.
        val statusJob = backgroundScope.launch { repo.gnssStatus.collect {} }
        runCurrent()
        assertEquals(1, frameworkSource.activeStatusCollectors)
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_GPS])

        // Adding NMEA stream and providerStates shares the exact same single GPS registration.
        val nmeaJob = backgroundScope.launch { repo.observeNmeaStream().collect {} }
        val providerJob = backgroundScope.launch { repo.providerStates.collect {} }
        runCurrent()
        assertEquals(1, frameworkSource.activeNmeaCollectors)
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.providerStartCount[LocationSourceType.FRAMEWORK_GPS])

        // Even after providerStates & gnssStatus stop (simulating NmeaStreamScreen after 6s timeout),
        // NMEA alone still keeps GPS engine alive.
        providerJob.cancelAndJoin()
        statusJob.cancelAndJoin()
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(1, frameworkSource.activeNmeaCollectors)
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])

        // Cancelling NMEA releases the shared GPS engine immediately.
        nmeaJob.cancelAndJoin()
        runCurrent()
        assertEquals(0, frameworkSource.activeNmeaCollectors)
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
    }

    @Test
    fun overviewSummaryReportsUnavailableReasonSymmetrically() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(
            PermissionState(
                hasFineLocation = false,
                hasCoarseLocation = false,
                hasReadPhoneState = false,
                isLocationEnabled = true,
                isWifiEnabled = true,
                gmsStatus = GmsAvailabilityStatus.Available,
            ),
        )
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        val job = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        val summary = repo.overviewSummary.value
        assertEquals("缺少精确位置权限", summary.frameworkGpsSummary)
        assertEquals("缺少精确位置权限", summary.gmsFusedSummary)

        job.cancel()
    }

    @Test
    fun backgroundUnsubscribeReleasesAllProvidersAndResumesCleanly() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        val providerJob = backgroundScope.launch { repo.providerStates.collect {} }
        val statusJob = backgroundScope.launch { repo.gnssStatus.collect {} }
        runCurrent()

        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_FUSED])
        assertEquals(1, gmsSource.activeCollectors)
        assertEquals(1, frameworkSource.activeStatusCollectors)

        // Simulate app moving to background (all UI/VM collectors cancelled)
        providerJob.cancel()
        statusJob.cancel()
        advanceTimeBy(1_001L)
        runCurrent()

        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_FUSED])
        assertEquals(0, gmsSource.activeCollectors)
        assertEquals(0, frameworkSource.activeStatusCollectors)

        // Simulate returning to foreground
        val resumedProviderJob = backgroundScope.launch { repo.providerStates.collect {} }
        val resumedStatusJob = backgroundScope.launch { repo.gnssStatus.collect {} }
        runCurrent()

        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_FUSED])
        assertEquals(1, gmsSource.activeCollectors)
        assertEquals(1, frameworkSource.activeStatusCollectors)

        resumedProviderJob.cancel()
        resumedStatusJob.cancel()
    }

    @Test
    fun locationDisabledGatesProvidersAndPreservesMockFlagWhenActive() = runTest(StandardTestDispatcher()) {
        val permRepo = FakePermRepo(grantedReadyPermission())
        val frameworkSource = FakeFrameworkSource()
        val gmsSource = FakeGmsSource()

        val repo = DefaultGnssRepository(
            frameworkDataSource = frameworkSource,
            gmsDataSource = gmsSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
            distanceCalculator = { _, _, _, _ -> 0f },
        )

        val job = backgroundScope.launch { repo.providerStates.collect {} }
        runCurrent()

        frameworkSource.providerFlows[LocationSourceType.FRAMEWORK_GPS]!!.value = ProviderState.Active(
            LocationSnapshot(
                source = LocationSourceType.FRAMEWORK_GPS,
                latitude = 39.9042,
                longitude = 116.4074,
                isMock = true,
            ),
        )
        runCurrent()
        val activeGps = repo.providerStates.value[LocationSourceType.FRAMEWORK_GPS] as ProviderState.Active
        assertTrue(activeGps.location.isMock)

        // Turn off system location switch -> cancels upstream listeners & reports unavailable
        permRepo.emit(
            grantedReadyPermission().copy(isLocationEnabled = false),
        )
        runCurrent()
        assertEquals(0, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(0, gmsSource.activeCollectors)
        assertEquals(
            ProviderState.Unavailable("系统位置服务已关闭"),
            repo.providerStates.value[LocationSourceType.FRAMEWORK_GPS],
        )

        // Re-enable system location switch -> automatically re-subscribes
        permRepo.emit(grantedReadyPermission())
        runCurrent()
        assertEquals(1, frameworkSource.activeProviderCollectors[LocationSourceType.FRAMEWORK_GPS])
        assertEquals(1, gmsSource.activeCollectors)

        job.cancel()
    }
}

private fun grantedReadyPermission(
    gmsStatus: GmsAvailabilityStatus = GmsAvailabilityStatus.Available,
) = PermissionState(
    hasFineLocation = true,
    hasCoarseLocation = true,
    hasReadPhoneState = true,
    isLocationEnabled = true,
    isWifiEnabled = true,
    gmsStatus = gmsStatus,
)

private class FakePermRepo(initial: PermissionState) : PermissionRepository {
    private val state = MutableStateFlow(initial)
    override val permissionState: StateFlow<PermissionState> = state.asStateFlow()
    override fun refresh() = Unit
    fun emit(newState: PermissionState) {
        state.value = newState
    }
}

private class FakeFrameworkSource : FrameworkLocationDataSource {
    val providerFlows = LocationSourceType.entries
        .filter { it != LocationSourceType.GMS_FUSED }
        .associateWith { MutableStateFlow<ProviderState>(ProviderState.Searching) }
    val activeProviderCollectors = LocationSourceType.entries.associateWith { 0 }.toMutableMap()
    val providerStartCount = LocationSourceType.entries.associateWith { 0 }.toMutableMap()

    val statusFlow = MutableStateFlow(GnssStatusSnapshot())
    var activeStatusCollectors = 0

    val nmeaFlow = MutableSharedFlow<NmeaRecord>(extraBufferCapacity = 32)
    var activeNmeaCollectors = 0

    val rawFlow = MutableSharedFlow<RawMeasurementSnapshot>(extraBufferCapacity = 32)
    var activeRawCollectors = 0

    override fun observeProvider(source: LocationSourceType): Flow<ProviderState> =
        providerFlows.getValue(source)
            .onStart {
                activeProviderCollectors[source] = activeProviderCollectors.getValue(source) + 1
                providerStartCount[source] = providerStartCount.getValue(source) + 1
            }
            .onCompletion {
                activeProviderCollectors[source] = activeProviderCollectors.getValue(source) - 1
            }

    override fun observeGnssStatus(): Flow<GnssStatusSnapshot> =
        statusFlow
            .onStart { activeStatusCollectors++ }
            .onCompletion { activeStatusCollectors-- }

    override fun observeNmea(): Flow<NmeaRecord> =
        nmeaFlow
            .onStart { activeNmeaCollectors++ }
            .onCompletion { activeNmeaCollectors-- }

    override fun observeRawMeasurements(): Flow<RawMeasurementSnapshot> =
        rawFlow
            .onStart { activeRawCollectors++ }
            .onCompletion { activeRawCollectors-- }

    override fun getHardwareInfo(): GnssHardwareInfo = GnssHardwareInfo(
        hardwareModelName = "Test GNSS",
        yearOfHardware = 2025,
        hasMeasurements = true,
    )
}

private class FakeGmsSource : GmsFusedLocationDataSource {
    val flow = MutableStateFlow<ProviderState>(ProviderState.Searching)
    var activeCollectors = 0

    override fun observeFusedLocation(): Flow<ProviderState> =
        flow
            .onStart { activeCollectors++ }
            .onCompletion { activeCollectors-- }
}
