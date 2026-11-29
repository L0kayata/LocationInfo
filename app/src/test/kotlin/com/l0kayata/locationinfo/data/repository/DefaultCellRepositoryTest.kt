package com.l0kayata.locationinfo.data.repository

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_NONE
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_PRIMARY_SERVING
import com.l0kayata.locationinfo.data.model.CellRefreshStatus
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.source.CellDataSource
import com.l0kayata.locationinfo.data.source.CellSubscriptionTelemetry
import com.l0kayata.locationinfo.data.source.CellUpdateRequestResult
import com.l0kayata.locationinfo.data.source.CellUpdateResponse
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
class DefaultCellRepositoryTest {

    @Test
    fun multiSimAutoSelectsDefaultDataAndSwitchesCleanly() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeCellPermRepo(readyCellPermission())
        val dataSource = FakeCellDataSource()
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 1, slotIndex = 0, carrier = "中国移动", isDefaultData = false),
            sampleSim(subId = 2, slotIndex = 1, carrier = "中国联通", isDefaultData = true),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 1,
                cells = listOf(sampleLteServing(ci = 1001, rsrp = -88)),
                lastUpdatedAtMillis = 1_000L,
                overrideNetworkTypeLabel = "4G LTE",
            ),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 2,
                cells = listOf(sampleNrServing(nci = 999001L, rsrp = -82)),
                lastUpdatedAtMillis = 1_000L,
                overrideNetworkTypeLabel = "5G SA",
            ),
        )

        val repo = DefaultCellRepository(
            cellDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val subJob = backgroundScope.launch { repo.selectedSubId.collect {} }
        val stateJob = backgroundScope.launch { repo.selectedSubscriptionState.collect {} }
        val overviewJob = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        // Automatically chooses default data SIM (subId = 2)
        assertEquals(2, repo.selectedSubId.value)
        assertEquals("5G SA", repo.selectedSubscriptionState.value?.simSlot?.overrideNetworkTypeLabel)
        assertEquals(1, repo.selectedSubscriptionState.value?.servingCells?.size)

        // Overview aggregates both SIMs
        val overview = repo.overviewSummary.value
        assertTrue(overview.isImplemented)
        assertEquals(2, overview.simSummaries.size)
        assertTrue(overview.simSummaries[0].servingCellSummary!!.contains("1001"))
        assertTrue(overview.simSummaries[1].servingCellSummary!!.contains("999001"))

        // Switch to SIM 1
        repo.selectSubscription(1)
        runCurrent()
        assertEquals(1, repo.selectedSubId.value)
        assertEquals("4G LTE", repo.selectedSubscriptionState.value?.simSlot?.overrideNetworkTypeLabel)

        subJob.cancel()
        stateJob.cancel()
        overviewJob.cancel()
    }

    @Test
    fun pauseCancelsAllUpstreamCollectorsAndResumeResubscribes() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeCellPermRepo(readyCellPermission())
        val dataSource = FakeCellDataSource()
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 1, slotIndex = 0, carrier = "SIM1", isDefaultData = true),
            sampleSim(subId = 2, slotIndex = 1, carrier = "SIM2", isDefaultData = false),
        )
        dataSource.emitTelemetry(CellSubscriptionTelemetry(subscriptionId = 1))
        dataSource.emitTelemetry(CellSubscriptionTelemetry(subscriptionId = 2))

        val repo = DefaultCellRepository(
            cellDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val stateJob = backgroundScope.launch { repo.subscriptionStates.collect {} }
        val overviewJob = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        assertEquals(1, dataSource.activeSimCollectors)
        assertEquals(2, dataSource.activeTelemetryCollectors)

        repo.setPaused(true)
        runCurrent()

        assertEquals(0, dataSource.activeSimCollectors)
        assertEquals(0, dataSource.activeTelemetryCollectors)
        assertEquals("已暂停", repo.overviewSummary.value.activeSimSummary)

        repo.setPaused(false)
        runCurrent()

        assertEquals(1, dataSource.activeSimCollectors)
        assertEquals(2, dataSource.activeTelemetryCollectors)

        stateJob.cancel()
        overviewJob.cancel()
    }

    @Test
    fun partialPermissionAllowsSimDisplayInfoButGatesCellInfoUntilFineGranted() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeCellPermRepo(
            readyCellPermission(hasFineLocation = false),
        )
        val dataSource = FakeCellDataSource()
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 1, slotIndex = 0, carrier = "中国电信", isDefaultData = true),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 1,
                overrideNetworkTypeLabel = "LTE+",
                cellInfoUnavailableReason = "缺少精确位置权限",
            ),
        )

        val repo = DefaultCellRepository(
            cellDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val job = backgroundScope.launch { repo.selectedSubscriptionState.collect {} }
        runCurrent()

        assertEquals(false, dataSource.lastIncludeCellInfoBySub[1])
        assertEquals("LTE+", repo.selectedSubscriptionState.value?.simSlot?.overrideNetworkTypeLabel)
        assertNotNull(repo.selectedSubscriptionState.value?.unavailableReason)

        // Grant Fine Location -> re-subscribes with includeCellInfo = true
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 1,
                cells = listOf(sampleLteServing(ci = 2002, rsrp = -90)),
                lastUpdatedAtMillis = 2_000L,
                overrideNetworkTypeLabel = "LTE+",
                cellInfoUnavailableReason = null,
            ),
        )
        permRepo.emit(readyCellPermission(hasFineLocation = true))
        runCurrent()

        assertEquals(true, dataSource.lastIncludeCellInfoBySub[1])
        assertNull(repo.selectedSubscriptionState.value?.unavailableReason)
        assertEquals(1, repo.selectedSubscriptionState.value?.servingCells?.size)

        job.cancel()
    }

    @Test
    fun manualRefreshUpdatesCellsAndHandlesFailure() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeCellPermRepo(readyCellPermission())
        val dataSource = FakeCellDataSource()
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 1, slotIndex = 0, carrier = "中国移动", isDefaultData = true),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 1,
                cells = listOf(sampleLteServing(ci = 100, rsrp = -95)),
                lastUpdatedAtMillis = 1_000L,
            ),
        )

        val repo = DefaultCellRepository(
            cellDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val job = backgroundScope.launch { repo.selectedSubscriptionState.collect {} }
        runCurrent()

        val refreshedCells = listOf(
            sampleLteServing(ci = 200, rsrp = -84),
            sampleLteNeighbor(pci = 33, rsrp = -101),
        )
        dataSource.nextUpdateResponse = CellUpdateResponse(
            result = CellUpdateRequestResult.SUCCESS,
            cells = refreshedCells,
            updatedAtMillis = 2_500L,
        )

        repo.refreshCellInfo()
        runCurrent()

        assertEquals(CellRefreshStatus.IDLE, repo.selectedSubscriptionState.value?.refreshStatus)
        assertEquals(1, repo.selectedSubscriptionState.value?.servingCells?.size)
        assertEquals(1, repo.selectedSubscriptionState.value?.neighborCells?.size)
        assertEquals(2_500L, repo.selectedSubscriptionState.value?.lastUpdatedAtMillis)

        // Failure updates refreshStatus to FAILED while keeping previous cells
        dataSource.nextUpdateResponse = CellUpdateResponse(result = CellUpdateRequestResult.FAILED)
        repo.refreshCellInfo()
        runCurrent()

        assertEquals(CellRefreshStatus.FAILED, repo.selectedSubscriptionState.value?.refreshStatus)
        assertEquals(1, repo.selectedSubscriptionState.value?.servingCells?.size)

        job.cancel()
    }

    @Test
    fun missingReadPhoneStateAndSimRemovalHandleFallbacksCleanly() = runTest(StandardTestDispatcher()) {
        val permRepo = FakeCellPermRepo(readyCellPermission(hasReadPhoneState = false))
        val dataSource = FakeCellDataSource()
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 1, slotIndex = 0, carrier = "SIM1", isDefaultData = false),
            sampleSim(subId = 2, slotIndex = 1, carrier = "SIM2", isDefaultData = true),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 1,
                serviceStateLabel = "服务正常",
                duplexModeLabel = "TDD",
                cellBandwidthsKhz = listOf(100_000),
                isRoaming = true,
            ),
        )
        dataSource.emitTelemetry(
            CellSubscriptionTelemetry(
                subscriptionId = 2,
                serviceStateLabel = "服务正常",
                duplexModeLabel = "FDD",
                cellBandwidthsKhz = listOf(20_000),
            ),
        )

        val repo = DefaultCellRepository(
            cellDataSource = dataSource,
            permissionRepository = permRepo,
            externalScope = backgroundScope,
        )

        val subJob = backgroundScope.launch { repo.selectedSubId.collect {} }
        val stateJob = backgroundScope.launch { repo.selectedSubscriptionState.collect {} }
        val overviewJob = backgroundScope.launch { repo.overviewSummary.collect {} }
        runCurrent()

        // Without READ_PHONE_STATE, no collectors start and overview shows reason
        assertEquals(0, dataSource.activeSimCollectors)
        assertEquals(0, dataSource.activeTelemetryCollectors)
        assertEquals("缺少手机状态权限", repo.overviewSummary.value.activeSimSummary)

        // Grant READ_PHONE_STATE -> both SIMs subscribe and ServiceState metadata merges
        permRepo.emit(readyCellPermission(hasReadPhoneState = true))
        runCurrent()
        assertEquals(1, dataSource.activeSimCollectors)
        assertEquals(2, dataSource.activeTelemetryCollectors)

        repo.selectSubscription(1)
        runCurrent()
        val sim1State = repo.selectedSubscriptionState.value!!.simSlot!!
        assertEquals("TDD", sim1State.duplexModeLabel)
        assertEquals(listOf(100_000), sim1State.cellBandwidthsKhz)
        assertEquals(true, sim1State.isRoaming)

        // Remove SIM 1 -> selectedSubId falls back to SIM 2 and only 1 telemetry collector remains
        dataSource.simsFlow.value = listOf(
            sampleSim(subId = 2, slotIndex = 1, carrier = "SIM2", isDefaultData = true),
        )
        runCurrent()
        assertEquals(2, repo.selectedSubId.value)
        assertEquals(1, dataSource.activeTelemetryCollectors)

        // Background unsubscribe releases all SIM & telemetry collectors
        subJob.cancel()
        stateJob.cancel()
        overviewJob.cancel()
        advanceTimeBy(3_500L)
        runCurrent()
        assertEquals(0, dataSource.activeSimCollectors)
        assertEquals(0, dataSource.activeTelemetryCollectors)
    }
}

private fun readyCellPermission(
    hasReadPhoneState: Boolean = true,
    hasFineLocation: Boolean = true,
    isLocationEnabled: Boolean = true,
) = PermissionState(
    hasFineLocation = hasFineLocation,
    hasCoarseLocation = hasFineLocation,
    hasReadPhoneState = hasReadPhoneState,
    isLocationEnabled = isLocationEnabled,
    isWifiEnabled = true,
    gmsStatus = GmsAvailabilityStatus.Available,
)

private fun sampleSim(
    subId: Int,
    slotIndex: Int,
    carrier: String,
    isDefaultData: Boolean,
) = SimSlotInfo(
    subscriptionId = subId,
    slotIndex = slotIndex,
    displayName = carrier,
    carrierName = carrier,
    mccMnc = "460-0$slotIndex",
    isDefaultData = isDefaultData,
    dataNetworkTypeLabel = "4G LTE",
    overrideNetworkTypeLabel = "4G LTE",
)

private fun sampleLteServing(ci: Int, rsrp: Int) = CellTowerInfo.Lte(
    cellKey = "lte:id:460_00:$ci:1850",
    isRegistered = true,
    isServing = true,
    connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
    connectionStatusLabel = "主服务 (Primary)",
    mcc = "460",
    mnc = "00",
    signalDbm = rsrp,
    signalLevel = 3,
    timestampMillis = 100L,
    ci = ci,
    pci = 10,
    tac = 1000,
    earfcn = 1850,
    rsrpDbm = rsrp,
)

private fun sampleLteNeighbor(pci: Int, rsrp: Int) = CellTowerInfo.Lte(
    cellKey = "lte:phy:1850:$pci",
    isRegistered = false,
    isServing = false,
    connectionStatus = CELL_CONNECTION_NONE,
    connectionStatusLabel = "邻区",
    mcc = null,
    mnc = null,
    signalDbm = rsrp,
    signalLevel = 2,
    timestampMillis = 100L,
    ci = null,
    pci = pci,
    tac = null,
    earfcn = 1850,
    rsrpDbm = rsrp,
)

private fun sampleNrServing(nci: Long, rsrp: Int) = CellTowerInfo.Nr(
    cellKey = "nr:id:460_01:$nci:627264",
    isRegistered = true,
    isServing = true,
    connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
    connectionStatusLabel = "主服务 (Primary)",
    mcc = "460",
    mnc = "01",
    signalDbm = rsrp,
    signalLevel = 4,
    timestampMillis = 100L,
    nci = nci,
    pci = 88,
    tac = 2000,
    nrarfcn = 627264,
    ssRsrpDbm = rsrp,
)

private class FakeCellPermRepo(initial: PermissionState) : PermissionRepository {
    private val state = MutableStateFlow(initial)
    override val permissionState: StateFlow<PermissionState> = state.asStateFlow()
    override fun refresh() = Unit
    fun emit(newState: PermissionState) {
        state.value = newState
    }
}

private class FakeCellDataSource : CellDataSource {
    val simsFlow = MutableStateFlow<List<SimSlotInfo>>(emptyList())
    private val telemetryFlows = HashMap<Int, MutableStateFlow<CellSubscriptionTelemetry>>()
    var activeSimCollectors = 0
    var activeTelemetryCollectors = 0
    val lastIncludeCellInfoBySub = HashMap<Int, Boolean>()
    var nextUpdateResponse = CellUpdateResponse(CellUpdateRequestResult.SUCCESS)

    fun emitTelemetry(telemetry: CellSubscriptionTelemetry) {
        telemetryFlows.getOrPut(telemetry.subscriptionId) {
            MutableStateFlow(telemetry)
        }.value = telemetry
    }

    override fun observeActiveSims(): Flow<List<SimSlotInfo>> = simsFlow
        .onStart { activeSimCollectors++ }
        .onCompletion { activeSimCollectors-- }

    override fun observeSubscriptionTelemetry(
        subscriptionId: Int,
        includeCellInfo: Boolean,
    ): Flow<CellSubscriptionTelemetry> {
        lastIncludeCellInfoBySub[subscriptionId] = includeCellInfo
        val flow = telemetryFlows.getOrPut(subscriptionId) {
            MutableStateFlow(CellSubscriptionTelemetry(subscriptionId = subscriptionId))
        }
        return flow
            .onStart { activeTelemetryCollectors++ }
            .onCompletion { activeTelemetryCollectors-- }
    }

    override suspend fun requestCellInfoUpdate(subscriptionId: Int): CellUpdateResponse =
        nextUpdateResponse
}
