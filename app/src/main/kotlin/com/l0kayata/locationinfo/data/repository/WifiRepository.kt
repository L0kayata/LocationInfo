package com.l0kayata.locationinfo.data.repository

import androidx.compose.runtime.Immutable
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiScanState
import com.l0kayata.locationinfo.data.model.WifiScanTriggerStatus
import com.l0kayata.locationinfo.data.model.formatConnectedWifiSummary
import com.l0kayata.locationinfo.data.source.ManualScanResult
import com.l0kayata.locationinfo.data.source.WifiDataSource
import com.l0kayata.locationinfo.data.source.WifiScanSnapshot
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@Immutable
data class WifiOverviewSummary(
    val connectedSummary: String? = null,
    val connectedBssid: String? = null,
    val scannedApCount: Int = 0,
    val isImplemented: Boolean = false,
)

interface WifiRepository {
    val overviewSummary: StateFlow<WifiOverviewSummary>
    val connectedWifi: StateFlow<WifiConnectionState>
    val scanState: StateFlow<WifiScanState>
    val isPaused: StateFlow<Boolean>
    val hardwareInfo: WifiHardwareInfo

    fun setPaused(paused: Boolean)
    fun togglePause()
    fun triggerManualScan()
}

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWifiRepository(
    private val wifiDataSource: WifiDataSource,
    private val permissionRepository: PermissionRepository,
    externalScope: CoroutineScope,
) : WifiRepository {

    private val _isPaused = MutableStateFlow(false)
    override val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val scanEmissionCounter = AtomicLong(0L)
    private val _manualScanFeedback = MutableStateFlow(ManualScanFeedback())

    override val hardwareInfo: WifiHardwareInfo by lazy {
        wifiDataSource.getHardwareInfo()
    }

    override val connectedWifi: StateFlow<WifiConnectionState> =
        combine(
            _isPaused,
            permissionRepository.permissionState.map { perm ->
                ConnectionGate(
                    isWifiEnabled = perm.isWifiEnabled,
                    hasFineLocation = perm.hasFineLocation,
                    isLocationEnabled = perm.isLocationEnabled,
                )
            }.distinctUntilChanged(),
        ) { paused, gate ->
            paused to gate
        }.distinctUntilChanged().flatMapLatest { (paused, gate) ->
            when {
                paused -> flowOf(WifiConnectionState.Paused)
                !gate.isWifiEnabled -> flowOf(WifiConnectionState.WifiDisabled)
                else -> wifiDataSource.observeConnectedWifi()
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = WifiConnectionState.Disconnected,
        )

    private val rawScanFlow =
        combine(
            _isPaused,
            permissionRepository.permissionState.map { perm ->
                ScanGate(
                    isWifiEnabled = perm.isWifiEnabled,
                    hasFineLocation = perm.hasFineLocation,
                    isLocationEnabled = perm.isLocationEnabled,
                )
            }.distinctUntilChanged(),
        ) { paused, gate ->
            paused to gate
        }.distinctUntilChanged().flatMapLatest { (paused, gate) ->
            when {
                paused -> flowOf(
                    IndexedScanEmission(
                        emissionId = scanEmissionCounter.incrementAndGet(),
                        snapshot = WifiScanSnapshot(),
                        unavailableReason = "Wi-Fi 采集已暂停",
                    ),
                )
                !gate.isWifiEnabled -> flowOf(
                    IndexedScanEmission(
                        emissionId = scanEmissionCounter.incrementAndGet(),
                        snapshot = WifiScanSnapshot(),
                        unavailableReason = "系统 Wi-Fi 开关已关闭",
                    ),
                )
                !gate.hasFineLocation -> flowOf(
                    IndexedScanEmission(
                        emissionId = scanEmissionCounter.incrementAndGet(),
                        snapshot = WifiScanSnapshot(),
                        unavailableReason = "缺少精确位置权限",
                    ),
                )
                !gate.isLocationEnabled -> flowOf(
                    IndexedScanEmission(
                        emissionId = scanEmissionCounter.incrementAndGet(),
                        snapshot = WifiScanSnapshot(),
                        unavailableReason = "系统位置服务已关闭",
                    ),
                )
                else -> wifiDataSource.observeScanResults().map { snapshot ->
                    IndexedScanEmission(
                        emissionId = scanEmissionCounter.incrementAndGet(),
                        snapshot = snapshot,
                        unavailableReason = null,
                    )
                }
            }
        }

    override val scanState: StateFlow<WifiScanState> =
        combine(
            rawScanFlow,
            _manualScanFeedback,
        ) { emission, feedback ->
            val effectiveTriggerStatus = when {
                emission.unavailableReason != null -> WifiScanTriggerStatus.UNAVAILABLE
                feedback.status == WifiScanTriggerStatus.IDLE -> WifiScanTriggerStatus.IDLE
                emission.emissionId > feedback.atEmissionId -> WifiScanTriggerStatus.IDLE
                else -> feedback.status
            }
            WifiScanState(
                accessPoints = emission.snapshot.accessPoints,
                lastScanUpdatedAtMillis = emission.snapshot.updatedAtMillis,
                isScanThrottleEnabled = emission.snapshot.isScanThrottleEnabled
                    ?: hardwareInfo.isScanThrottleEnabled,
                triggerStatus = effectiveTriggerStatus,
                unavailableReason = emission.unavailableReason,
            )
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = WifiScanState(),
        )

    override val overviewSummary: StateFlow<WifiOverviewSummary> =
        combine(
            connectedWifi,
            scanState,
        ) { connection, scan ->
            val connectedSummary = when (connection) {
                is WifiConnectionState.Connected -> formatConnectedWifiSummary(connection.info)
                WifiConnectionState.Disconnected -> "未连接"
                WifiConnectionState.WifiDisabled -> "Wi-Fi 已关闭"
                WifiConnectionState.Paused -> "已暂停"
                is WifiConnectionState.Unavailable -> connection.reason
            }
            val connectedBssid = (connection as? WifiConnectionState.Connected)?.info?.bssid

            WifiOverviewSummary(
                connectedSummary = connectedSummary,
                connectedBssid = connectedBssid,
                scannedApCount = scan.accessPoints.size,
                isImplemented = true,
            )
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = WifiOverviewSummary(isImplemented = true),
        )

    override fun setPaused(paused: Boolean) {
        _isPaused.value = paused
        if (paused) {
            _manualScanFeedback.value = ManualScanFeedback()
        }
    }

    override fun togglePause() {
        val nextPaused = !_isPaused.value
        setPaused(nextPaused)
    }

    override fun triggerManualScan() {
        val perm = permissionRepository.permissionState.value
        val currentEmission = scanEmissionCounter.get()
        if (_isPaused.value || !perm.isWifiEnabled || !perm.hasFineLocation || !perm.isLocationEnabled) {
            _manualScanFeedback.value = ManualScanFeedback(
                status = WifiScanTriggerStatus.UNAVAILABLE,
                atEmissionId = currentEmission,
            )
            return
        }

        val status = when (wifiDataSource.triggerManualScan()) {
            ManualScanResult.ACCEPTED -> WifiScanTriggerStatus.SCANNING
            ManualScanResult.THROTTLED_OR_FAILED -> WifiScanTriggerStatus.THROTTLED
            ManualScanResult.UNAVAILABLE -> WifiScanTriggerStatus.UNAVAILABLE
        }
        _manualScanFeedback.value = ManualScanFeedback(
            status = status,
            atEmissionId = currentEmission,
        )
    }

    private data class ConnectionGate(
        val isWifiEnabled: Boolean,
        val hasFineLocation: Boolean,
        val isLocationEnabled: Boolean,
    )

    private data class ScanGate(
        val isWifiEnabled: Boolean,
        val hasFineLocation: Boolean,
        val isLocationEnabled: Boolean,
    )

    private data class IndexedScanEmission(
        val emissionId: Long,
        val snapshot: WifiScanSnapshot,
        val unavailableReason: String?,
    )

    private data class ManualScanFeedback(
        val status: WifiScanTriggerStatus = WifiScanTriggerStatus.IDLE,
        val atEmissionId: Long = 0L,
    )
}
