package com.l0kayata.locationinfo.feature.wifi

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.repository.WifiRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

@Immutable
data class WifiApDetailUiState(
    val bssid: String,
    val ap: WifiApInfo? = null,
    val connectedInfo: ConnectedWifiInfo? = null,
    val isCurrentlyVisibleInScan: Boolean = false,
    val scanUpdatedAtMillis: Long? = null,
) {
    val isConnectedAp: Boolean
        get() = connectedInfo != null

    val hasAnyData: Boolean
        get() = ap != null || connectedInfo != null
}

class WifiApDetailViewModel(
    private val targetBssid: String,
    wifiRepository: WifiRepository,
) : ViewModel() {

    private val initialState = WifiApDetailUiState(bssid = targetBssid)

    val uiState: StateFlow<WifiApDetailUiState> = combine(
        wifiRepository.scanState,
        wifiRepository.connectedWifi,
    ) { scanState, connectionState ->
        scanState to connectionState
    }.scan(initialState) { previous, (scanState, connectionState) ->
        val matchedAp = scanState.accessPoints.firstOrNull { ap ->
            ap.bssid.equals(targetBssid, ignoreCase = true)
        }
        val matchedConnected = (connectionState as? WifiConnectionState.Connected)?.info?.takeIf { info ->
            info.bssid?.equals(targetBssid, ignoreCase = true) == true
        }

        if (matchedAp != null) {
            WifiApDetailUiState(
                bssid = matchedAp.bssid,
                ap = matchedAp,
                connectedInfo = matchedConnected,
                isCurrentlyVisibleInScan = true,
                scanUpdatedAtMillis = scanState.lastScanUpdatedAtMillis,
            )
        } else {
            previous.copy(
                connectedInfo = matchedConnected,
                isCurrentlyVisibleInScan = false,
                scanUpdatedAtMillis = scanState.lastScanUpdatedAtMillis ?: previous.scanUpdatedAtMillis,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = initialState,
    )

    companion object {
        fun factory(
            container: AppContainer,
            bssid: String,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                WifiApDetailViewModel(
                    targetBssid = bssid,
                    wifiRepository = container.wifiRepository,
                )
            }
        }
    }
}
