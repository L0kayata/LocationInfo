package com.l0kayata.locationinfo.feature.overview

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.repository.CellOverviewSummary
import com.l0kayata.locationinfo.data.repository.CellRepository
import com.l0kayata.locationinfo.data.repository.GnssOverviewSummary
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.data.repository.WifiOverviewSummary
import com.l0kayata.locationinfo.data.repository.WifiRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class OverviewUiState(
    val permissionState: PermissionState = PermissionState(),
    val gnssSummary: GnssOverviewSummary = GnssOverviewSummary(),
    val wifiSummary: WifiOverviewSummary = WifiOverviewSummary(),
    val cellSummary: CellOverviewSummary = CellOverviewSummary(),
)

class OverviewViewModel(
    permissionRepository: PermissionRepository,
    gnssRepository: GnssRepository,
    wifiRepository: WifiRepository,
    cellRepository: CellRepository,
) : ViewModel() {

    val uiState: StateFlow<OverviewUiState> = combine(
        permissionRepository.permissionState,
        gnssRepository.overviewSummary,
        wifiRepository.overviewSummary,
        cellRepository.overviewSummary,
    ) { permission, gnss, wifi, cell ->
        OverviewUiState(
            permissionState = permission,
            gnssSummary = gnss,
            wifiSummary = wifi,
            cellSummary = cell,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OverviewUiState(
            permissionState = permissionRepository.permissionState.value,
            gnssSummary = gnssRepository.overviewSummary.value,
            wifiSummary = wifiRepository.overviewSummary.value,
            cellSummary = cellRepository.overviewSummary.value,
        ),
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                OverviewViewModel(
                    permissionRepository = container.permissionRepository,
                    gnssRepository = container.gnssRepository,
                    wifiRepository = container.wifiRepository,
                    cellRepository = container.cellRepository,
                )
            }
        }
    }
}
