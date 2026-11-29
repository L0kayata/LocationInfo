package com.l0kayata.locationinfo.feature.cell

import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_NONE
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_PRIMARY_SERVING
import com.l0kayata.locationinfo.data.model.CellRatType
import com.l0kayata.locationinfo.data.model.CellSubscriptionState
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.repository.CellOverviewSummary
import com.l0kayata.locationinfo.data.repository.CellRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CellViewModelsTest {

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
    fun cellViewModel_filtersNeighborsByRatAndResetsFilterOnSimSwitch() = runTest(testDispatcher) {
        val permRepo = TestCellPermRepo()
        val cellRepo = TestCellRepo()
        val nrNeighbor = sampleNrCell("nr:phy:627264:101", isServing = false)
        val lteNeighbor = sampleLteCell("lte:phy:1850:202", isServing = false)
        val sim1 = SimSlotInfo(1, 0, "SIM 1", "中国移动", "460-00", isDefaultData = true)
        val sim2 = SimSlotInfo(2, 1, "SIM 2", "中国联通", "460-01")

        cellRepo.activeSimsFlow.value = listOf(sim1, sim2)
        cellRepo.selectedSubIdFlow.value = 1
        cellRepo.selectedStateFlow.value = CellSubscriptionState(
            subscriptionId = 1,
            simSlot = sim1,
            servingCells = listOf(sampleLteCell("lte:id:460_00:1001:1850", isServing = true)),
            neighborCells = listOf(nrNeighbor, lteNeighbor),
            lastUpdatedAtMillis = 1_000L,
        )

        val vm = CellViewModel(permRepo, cellRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertEquals(2, vm.uiState.value.filteredNeighbors.size)
        assertEquals(1, vm.uiState.value.neighborRatCounts[CellRatType.NR])
        assertEquals(1, vm.uiState.value.neighborRatCounts[CellRatType.LTE])
        assertTrue(vm.uiState.value.canRefresh)

        vm.selectNeighborRatFilter(CellRatType.NR)
        runCurrent()
        assertEquals(listOf("nr:phy:627264:101"), vm.uiState.value.filteredNeighbors.map { it.cellKey })

        // Switching SIM clears RAT filter and delegates selection
        vm.selectSubscription(2)
        runCurrent()
        assertNull(vm.uiState.value.selectedNeighborRatFilter)
        assertEquals(2, cellRepo.lastSelectedSubId)

        // Manual refresh delegates with current subId
        vm.refreshCellInfo()
        assertEquals(1, cellRepo.refreshCalls.size)

        job.cancel()
    }

    @Test
    fun cellDetailViewModel_retainsLastSnapshotWhenCellDropsOutOfFrame() = runTest(testDispatcher) {
        val cellRepo = TestCellRepo()
        val sim1 = SimSlotInfo(1, 0, "SIM 1", "中国移动", "460-00", isDefaultData = true)
        val targetCell = sampleNrCell("nr:id:460_00:555:627264", isServing = true)

        cellRepo.subscriptionStatesFlow.value = mapOf(
            1 to CellSubscriptionState(
                subscriptionId = 1,
                simSlot = sim1,
                servingCells = listOf(targetCell),
                lastUpdatedAtMillis = 5_000L,
            ),
        )

        val vm = CellDetailViewModel(
            subId = 1,
            cellKey = "nr:id:460_00:555:627264",
            cellRepository = cellRepo,
        )
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertTrue(vm.uiState.value.isCurrentlyPresent)
        assertEquals(targetCell, vm.uiState.value.cell)

        // Cell leaves latest list -> retain last snapshot and mark stale
        cellRepo.subscriptionStatesFlow.value = mapOf(
            1 to CellSubscriptionState(
                subscriptionId = 1,
                simSlot = sim1,
                servingCells = emptyList(),
                lastUpdatedAtMillis = 6_000L,
            ),
        )
        runCurrent()

        assertFalse(vm.uiState.value.isCurrentlyPresent)
        assertNotNull(vm.uiState.value.cell)
        assertEquals("nr:id:460_00:555:627264", vm.uiState.value.cell?.cellKey)
        assertEquals(6_000L, vm.uiState.value.lastUpdatedAtMillis)

        job.cancel()
    }

    @Test
    fun cellDetailViewModel_isolatesTargetSubscriptionAndHandlesMissingCell() = runTest(testDispatcher) {
        val cellRepo = TestCellRepo()
        val sim1 = SimSlotInfo(1, 0, "SIM 1", "中国移动", "460-00", isDefaultData = true)
        val sim2 = SimSlotInfo(2, 1, "SIM 2", "中国联通", "460-01")
        val sim1Cell = sampleNrCell("nr:id:460_00:555:627264", isServing = true)

        cellRepo.subscriptionStatesFlow.value = mapOf(
            1 to CellSubscriptionState(subscriptionId = 1, simSlot = sim1, servingCells = listOf(sim1Cell)),
            2 to CellSubscriptionState(subscriptionId = 2, simSlot = sim2, servingCells = emptyList()),
        )

        val vm = CellDetailViewModel(
            subId = 2,
            cellKey = "nr:id:460_00:555:627264",
            cellRepository = cellRepo,
        )
        val job = backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        assertFalse(vm.uiState.value.hasCellSnapshot)
        assertFalse(vm.uiState.value.isCurrentlyPresent)
        assertNull(vm.uiState.value.cell)
        assertEquals(sim2, vm.uiState.value.simSlot)

        job.cancel()
    }
}

private fun sampleNrCell(key: String, isServing: Boolean) = CellTowerInfo.Nr(
    cellKey = key,
    isRegistered = isServing,
    isServing = isServing,
    connectionStatus = if (isServing) CELL_CONNECTION_PRIMARY_SERVING else CELL_CONNECTION_NONE,
    connectionStatusLabel = if (isServing) "主服务 (Primary)" else "邻区",
    mcc = "460",
    mnc = "00",
    signalDbm = -88,
    signalLevel = 4,
    timestampMillis = 100L,
    nci = if (isServing) 555L else null,
    pci = 101,
    tac = if (isServing) 41234 else null,
    nrarfcn = 627264,
    ssRsrpDbm = -88,
)

private fun sampleLteCell(key: String, isServing: Boolean) = CellTowerInfo.Lte(
    cellKey = key,
    isRegistered = isServing,
    isServing = isServing,
    connectionStatus = if (isServing) CELL_CONNECTION_PRIMARY_SERVING else CELL_CONNECTION_NONE,
    connectionStatusLabel = if (isServing) "主服务 (Primary)" else "邻区",
    mcc = "460",
    mnc = "00",
    signalDbm = -95,
    signalLevel = 3,
    timestampMillis = 100L,
    ci = if (isServing) 1001 else null,
    pci = 202,
    tac = if (isServing) 12345 else null,
    earfcn = 1850,
    rsrpDbm = -95,
)

private class TestCellPermRepo : PermissionRepository {
    override val permissionState: StateFlow<PermissionState> = MutableStateFlow(
        PermissionState(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasReadPhoneState = true,
            isLocationEnabled = true,
            isWifiEnabled = true,
            gmsStatus = GmsAvailabilityStatus.Available,
        ),
    ).asStateFlow()

    override fun refresh() = Unit
}

private class TestCellRepo : CellRepository {
    val overviewFlow = MutableStateFlow(CellOverviewSummary(isImplemented = true))
    val activeSimsFlow = MutableStateFlow<List<SimSlotInfo>>(emptyList())
    val selectedSubIdFlow = MutableStateFlow<Int?>(null)
    val subscriptionStatesFlow = MutableStateFlow<Map<Int, CellSubscriptionState>>(emptyMap())
    val selectedStateFlow = MutableStateFlow<CellSubscriptionState?>(null)
    val pausedFlow = MutableStateFlow(false)

    var lastSelectedSubId: Int? = null
    val refreshCalls = mutableListOf<Int?>()

    override val overviewSummary: StateFlow<CellOverviewSummary> = overviewFlow
    override val activeSims: StateFlow<List<SimSlotInfo>> = activeSimsFlow
    override val selectedSubId: StateFlow<Int?> = selectedSubIdFlow
    override val subscriptionStates: StateFlow<Map<Int, CellSubscriptionState>> = subscriptionStatesFlow
    override val selectedSubscriptionState: StateFlow<CellSubscriptionState?> = selectedStateFlow
    override val isPaused: StateFlow<Boolean> = pausedFlow

    override fun selectSubscription(subscriptionId: Int) {
        lastSelectedSubId = subscriptionId
        selectedSubIdFlow.value = subscriptionId
    }

    override fun setPaused(paused: Boolean) {
        pausedFlow.value = paused
    }

    override fun togglePause() {
        pausedFlow.value = !pausedFlow.value
    }

    override fun refreshCellInfo(subscriptionId: Int?) {
        refreshCalls += subscriptionId
    }
}
