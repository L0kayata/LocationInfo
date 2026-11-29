package com.l0kayata.locationinfo.data.repository

import androidx.compose.runtime.Immutable
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.CellRefreshStatus
import com.l0kayata.locationinfo.data.model.CellSubscriptionState
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.model.formatServingCellSummary
import com.l0kayata.locationinfo.data.model.formatSimOverviewSummary
import com.l0kayata.locationinfo.data.model.partitionAndSortCells
import com.l0kayata.locationinfo.data.source.CellDataSource
import com.l0kayata.locationinfo.data.source.CellSubscriptionTelemetry
import com.l0kayata.locationinfo.data.source.CellUpdateRequestResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class SimOverviewSummary(
    val subscriptionId: Int,
    val slotIndex: Int,
    val slotLabel: String,
    val simSummary: String,
    val servingCellSummary: String?,
)

@Immutable
data class CellOverviewSummary(
    val activeSimSummary: String? = null,
    val servingCellSummary: String? = null,
    val simSummaries: List<SimOverviewSummary> = emptyList(),
    val isImplemented: Boolean = false,
)

interface CellRepository {
    val overviewSummary: StateFlow<CellOverviewSummary>
    val activeSims: StateFlow<List<SimSlotInfo>>
    val selectedSubId: StateFlow<Int?>
    val subscriptionStates: StateFlow<Map<Int, CellSubscriptionState>>
    val selectedSubscriptionState: StateFlow<CellSubscriptionState?>
    val isPaused: StateFlow<Boolean>

    fun selectSubscription(subscriptionId: Int)
    fun setPaused(paused: Boolean)
    fun togglePause()
    fun refreshCellInfo(subscriptionId: Int? = null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultCellRepository(
    private val cellDataSource: CellDataSource,
    private val permissionRepository: PermissionRepository,
    private val externalScope: CoroutineScope,
) : CellRepository {

    private val _isPaused = MutableStateFlow(false)
    override val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _userSelectedSubId = MutableStateFlow<Int?>(null)
    private val _manualRefreshStates = MutableStateFlow<Map<Int, ManualRefreshState>>(emptyMap())
    private val refreshJobsLock = Any()
    private val refreshJobs = HashMap<Int, Job>()

    private val permissionGateFlow = permissionRepository.permissionState.map { perm ->
        CellPermissionGate(
            hasReadPhoneState = perm.hasReadPhoneState,
            hasFineLocation = perm.hasFineLocation,
            isLocationEnabled = perm.isLocationEnabled,
        )
    }.distinctUntilChanged()

    private val rawActiveSims: StateFlow<List<SimSlotInfo>> =
        combine(_isPaused, permissionGateFlow) { paused, gate ->
            paused to gate.hasReadPhoneState
        }.distinctUntilChanged().flatMapLatest { (paused, hasReadPhoneState) ->
            when {
                paused || !hasReadPhoneState -> flowOf(emptyList())
                else -> cellDataSource.observeActiveSims()
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = emptyList(),
        )

    private val rawTelemetryMap: StateFlow<Map<Int, CellSubscriptionTelemetry>> =
        combine(
            _isPaused,
            permissionGateFlow,
            rawActiveSims,
        ) { paused, gate, sims ->
            TelemetrySubscriptionKey(
                paused = paused,
                gate = gate,
                simIds = sims.map { it.subscriptionId },
            )
        }.distinctUntilChanged().flatMapLatest { key ->
            when {
                key.paused || !key.gate.hasReadPhoneState || key.simIds.isEmpty() -> {
                    flowOf(emptyMap())
                }
                else -> {
                    val includeCellInfo = key.gate.hasFineLocation && key.gate.isLocationEnabled
                    val perSimFlows = key.simIds.map { subId ->
                        cellDataSource.observeSubscriptionTelemetry(
                            subscriptionId = subId,
                            includeCellInfo = includeCellInfo,
                        )
                    }
                    combine(perSimFlows) { telemetryArray ->
                        telemetryArray.associateBy { it.subscriptionId }
                    }
                }
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = emptyMap(),
        )

    override val subscriptionStates: StateFlow<Map<Int, CellSubscriptionState>> =
        combine(
            rawActiveSims,
            rawTelemetryMap,
            _manualRefreshStates,
        ) { sims, telemetryMap, refreshMap ->
            if (sims.isEmpty()) {
                emptyMap()
            } else {
                sims.associate { sim ->
                    val subId = sim.subscriptionId
                    val telemetry = telemetryMap[subId]
                    val manual = refreshMap[subId]
                    val enrichedSim = sim.mergeWith(telemetry)

                    val telemetryTime = telemetry?.lastUpdatedAtMillis ?: 0L
                    val manualTime = manual?.updatedAtMillis ?: 0L
                    val useManualCells = manual?.cells != null && manualTime >= telemetryTime

                    val effectiveCells = when {
                        telemetry?.cellInfoUnavailableReason != null -> emptyList()
                        useManualCells -> manual.cells
                        else -> telemetry?.cells.orEmpty()
                    }
                    val effectiveUpdatedAt = when {
                        telemetry?.cellInfoUnavailableReason != null -> null
                        useManualCells -> manual.updatedAtMillis
                        else -> telemetry?.lastUpdatedAtMillis
                    }
                    val (serving, neighbors) = partitionAndSortCells(effectiveCells)

                    val effectiveRefreshStatus = when {
                        telemetry?.cellInfoUnavailableReason != null -> CellRefreshStatus.UNAVAILABLE
                        manual == null -> CellRefreshStatus.IDLE
                        else -> manual.status
                    }

                    subId to CellSubscriptionState(
                        subscriptionId = subId,
                        simSlot = enrichedSim,
                        servingCells = serving,
                        neighborCells = neighbors,
                        lastUpdatedAtMillis = effectiveUpdatedAt,
                        refreshStatus = effectiveRefreshStatus,
                        unavailableReason = telemetry?.cellInfoUnavailableReason,
                    )
                }
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = emptyMap(),
        )

    override val activeSims: StateFlow<List<SimSlotInfo>> =
        combine(rawActiveSims, subscriptionStates) { sims, states ->
            sims.map { sim -> states[sim.subscriptionId]?.simSlot ?: sim }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = emptyList(),
        )

    override val selectedSubId: StateFlow<Int?> =
        combine(rawActiveSims, _userSelectedSubId) { sims, userChoice ->
            when {
                sims.isEmpty() -> null
                userChoice != null && sims.any { it.subscriptionId == userChoice } -> userChoice
                else -> sims.firstOrNull { it.isDefaultData }?.subscriptionId
                    ?: sims.first().subscriptionId
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = null,
        )

    override val selectedSubscriptionState: StateFlow<CellSubscriptionState?> =
        combine(selectedSubId, subscriptionStates) { subId, states ->
            subId?.let { states[it] }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = null,
        )

    override val overviewSummary: StateFlow<CellOverviewSummary> =
        combine(
            _isPaused,
            permissionGateFlow,
            activeSims,
            subscriptionStates,
        ) { paused, gate, sims, states ->
            when {
                paused -> CellOverviewSummary(
                    activeSimSummary = "已暂停",
                    servingCellSummary = "已暂停",
                    isImplemented = true,
                )
                !gate.hasReadPhoneState -> CellOverviewSummary(
                    activeSimSummary = "缺少手机状态权限",
                    servingCellSummary = null,
                    isImplemented = true,
                )
                sims.isEmpty() -> CellOverviewSummary(
                    activeSimSummary = "未检测到激活 SIM 卡",
                    servingCellSummary = null,
                    isImplemented = true,
                )
                else -> {
                    val simSummaries = sims.map { sim ->
                        val state = states[sim.subscriptionId]
                        val primaryServing = state?.servingCells?.firstOrNull()
                        val servingSummary = when {
                            !gate.hasFineLocation -> "缺少精确位置权限"
                            !gate.isLocationEnabled -> "位置服务已关闭"
                            else -> formatServingCellSummary(primaryServing) ?: "等待基站数据"
                        }
                        SimOverviewSummary(
                            subscriptionId = sim.subscriptionId,
                            slotIndex = sim.slotIndex,
                            slotLabel = sim.slotLabel,
                            simSummary = formatSimOverviewSummary(sim),
                            servingCellSummary = servingSummary,
                        )
                    }
                    val primarySimSummary = simSummaries.firstOrNull { summary ->
                        sims.firstOrNull { it.subscriptionId == summary.subscriptionId }?.isDefaultData == true
                    } ?: simSummaries.first()

                    CellOverviewSummary(
                        activeSimSummary = simSummaries.joinToString(" | ") { it.simSummary },
                        servingCellSummary = primarySimSummary.servingCellSummary,
                        simSummaries = simSummaries,
                        isImplemented = true,
                    )
                }
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = CellOverviewSummary(isImplemented = true),
        )

    override fun selectSubscription(subscriptionId: Int) {
        _userSelectedSubId.value = subscriptionId
    }

    override fun setPaused(paused: Boolean) {
        _isPaused.value = paused
        if (paused) {
            cancelAllRefreshJobs()
            _manualRefreshStates.value = emptyMap()
        }
    }

    override fun togglePause() {
        setPaused(!_isPaused.value)
    }

    override fun refreshCellInfo(subscriptionId: Int?) {
        val targetSubId = subscriptionId
            ?: selectedSubId.value
            ?: rawActiveSims.value.firstOrNull { it.isDefaultData }?.subscriptionId
            ?: rawActiveSims.value.firstOrNull()?.subscriptionId
            ?: return
        val perm = permissionRepository.permissionState.value
        if (_isPaused.value || !perm.hasReadPhoneState || !perm.hasFineLocation || !perm.isLocationEnabled) {
            _manualRefreshStates.update { current ->
                current + (targetSubId to ManualRefreshState(status = CellRefreshStatus.UNAVAILABLE))
            }
            return
        }

        synchronized(refreshJobsLock) {
            refreshJobs.remove(targetSubId)?.cancel()
            val job = externalScope.launch {
                _manualRefreshStates.update { current ->
                    val prev = current[targetSubId]
                    current + (targetSubId to ManualRefreshState(
                        status = CellRefreshStatus.REFRESHING,
                        cells = prev?.cells,
                        updatedAtMillis = prev?.updatedAtMillis,
                    ))
                }

                val response = cellDataSource.requestCellInfoUpdate(targetSubId)
                _manualRefreshStates.update { current ->
                    val prev = current[targetSubId]
                    val next = when (response.result) {
                        CellUpdateRequestResult.SUCCESS -> ManualRefreshState(
                            status = CellRefreshStatus.IDLE,
                            cells = response.cells,
                            updatedAtMillis = response.updatedAtMillis,
                        )
                        CellUpdateRequestResult.FAILED -> ManualRefreshState(
                            status = CellRefreshStatus.FAILED,
                            cells = prev?.cells,
                            updatedAtMillis = prev?.updatedAtMillis,
                        )
                        CellUpdateRequestResult.UNAVAILABLE -> ManualRefreshState(
                            status = CellRefreshStatus.UNAVAILABLE,
                            cells = prev?.cells,
                            updatedAtMillis = prev?.updatedAtMillis,
                        )
                    }
                    current + (targetSubId to next)
                }
            }
            refreshJobs[targetSubId] = job
        }
    }

    private fun cancelAllRefreshJobs() {
        synchronized(refreshJobsLock) {
            refreshJobs.values.forEach { it.cancel() }
            refreshJobs.clear()
        }
    }

    private data class CellPermissionGate(
        val hasReadPhoneState: Boolean,
        val hasFineLocation: Boolean,
        val isLocationEnabled: Boolean,
    )

    private data class TelemetrySubscriptionKey(
        val paused: Boolean,
        val gate: CellPermissionGate,
        val simIds: List<Int>,
    )

    private data class ManualRefreshState(
        val status: CellRefreshStatus = CellRefreshStatus.IDLE,
        val cells: List<CellTowerInfo>? = null,
        val updatedAtMillis: Long? = null,
    )
}

private fun SimSlotInfo.mergeWith(telemetry: CellSubscriptionTelemetry?): SimSlotInfo {
    if (telemetry == null) return this
    return copy(
        dataNetworkTypeLabel = telemetry.dataNetworkTypeLabel ?: dataNetworkTypeLabel,
        overrideNetworkTypeLabel = telemetry.overrideNetworkTypeLabel
            ?: telemetry.dataNetworkTypeLabel
            ?: overrideNetworkTypeLabel,
        serviceStateLabel = telemetry.serviceStateLabel ?: serviceStateLabel,
        isRoaming = telemetry.isRoaming ?: isRoaming,
        operatorAlphaLong = telemetry.operatorAlphaLong ?: operatorAlphaLong,
        duplexModeLabel = telemetry.duplexModeLabel ?: duplexModeLabel,
        cellBandwidthsKhz = telemetry.cellBandwidthsKhz.takeIf { it.isNotEmpty() } ?: cellBandwidthsKhz,
    )
}
