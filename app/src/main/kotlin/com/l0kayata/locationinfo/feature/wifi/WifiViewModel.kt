package com.l0kayata.locationinfo.feature.wifi

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiBand
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiScanState
import com.l0kayata.locationinfo.data.repository.WifiRepository
import com.l0kayata.locationinfo.di.AppContainer
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@Immutable
enum class WifiApSortOrder {
    RSSI_DESC,
    FREQUENCY_ASC,
    SSID_ASC,
}

@Immutable
data class WifiUiState(
    val permissionState: PermissionState = PermissionState(),
    val isPaused: Boolean = false,
    val connectionState: WifiConnectionState = WifiConnectionState.Disconnected,
    val scanState: WifiScanState = WifiScanState(),
    val hardwareInfo: WifiHardwareInfo = WifiHardwareInfo(),
    val selectedBand: WifiBand? = null,
    val sortOrder: WifiApSortOrder = WifiApSortOrder.RSSI_DESC,
    val filteredAps: List<WifiApInfo> = emptyList(),
    val bandCounts: Map<WifiBand, Int> = emptyMap(),
) {
    val connectedBssid: String?
        get() = (connectionState as? WifiConnectionState.Connected)?.info?.bssid

    val canTriggerManualScan: Boolean
        get() = !isPaused &&
            permissionState.isWifiEnabled &&
            permissionState.hasFineLocation &&
            permissionState.isLocationEnabled
}

private data class WifiFilterOptions(
    val selectedBand: WifiBand? = null,
    val sortOrder: WifiApSortOrder = WifiApSortOrder.RSSI_DESC,
)

class WifiViewModel(
    permissionRepository: PermissionRepository,
    private val wifiRepository: WifiRepository,
) : ViewModel() {

    private val filterOptions = MutableStateFlow(WifiFilterOptions())

    private val repoState = combine(
        wifiRepository.isPaused,
        wifiRepository.connectedWifi,
        wifiRepository.scanState,
    ) { isPaused, connectionState, scanState ->
        RepoSnapshot(
            isPaused = isPaused,
            connectionState = connectionState,
            scanState = scanState,
        )
    }

    val uiState: StateFlow<WifiUiState> = combine(
        permissionRepository.permissionState,
        repoState,
        filterOptions,
    ) { permissionState, repo, options ->
        val allAps = repo.scanState.accessPoints
        val bandCounts = allAps.groupingBy { it.band }.eachCount()

        val filtered = allAps
            .asSequence()
            .filter { ap -> options.selectedBand == null || ap.band == options.selectedBand }
            .sortedWith(options.sortOrder.toComparator())
            .toList()

        WifiUiState(
            permissionState = permissionState,
            isPaused = repo.isPaused,
            connectionState = repo.connectionState,
            scanState = repo.scanState,
            hardwareInfo = wifiRepository.hardwareInfo,
            selectedBand = options.selectedBand,
            sortOrder = options.sortOrder,
            filteredAps = filtered,
            bandCounts = bandCounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WifiUiState(
            permissionState = permissionRepository.permissionState.value,
            isPaused = wifiRepository.isPaused.value,
            connectionState = wifiRepository.connectedWifi.value,
            scanState = wifiRepository.scanState.value,
            hardwareInfo = wifiRepository.hardwareInfo,
        ),
    )

    fun togglePause() {
        wifiRepository.togglePause()
    }

    fun triggerManualScan() {
        wifiRepository.triggerManualScan()
    }

    fun selectBand(band: WifiBand?) {
        filterOptions.update { it.copy(selectedBand = band) }
    }

    fun setSortOrder(order: WifiApSortOrder) {
        filterOptions.update { it.copy(sortOrder = order) }
    }

    private data class RepoSnapshot(
        val isPaused: Boolean,
        val connectionState: WifiConnectionState,
        val scanState: WifiScanState,
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                WifiViewModel(
                    permissionRepository = container.permissionRepository,
                    wifiRepository = container.wifiRepository,
                )
            }
        }
    }
}

private fun WifiApSortOrder.toComparator(): Comparator<WifiApInfo> = when (this) {
    WifiApSortOrder.RSSI_DESC -> compareByDescending<WifiApInfo> { it.rssiDbm }
        .thenBy { it.frequencyMhz }
        .thenBy { it.bssid }
    WifiApSortOrder.FREQUENCY_ASC -> compareBy<WifiApInfo> { it.frequencyMhz }
        .thenByDescending { it.rssiDbm }
        .thenBy { it.bssid }
    WifiApSortOrder.SSID_ASC -> compareBy<WifiApInfo> { it.ssid.isBlank() }
        .thenBy { it.ssid.lowercase(Locale.ROOT) }
        .thenByDescending { it.rssiDbm }
        .thenBy { it.bssid }
}
