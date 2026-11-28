package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@Immutable
enum class SatelliteSortOrder {
    CN0_DESC,
    USED_FIRST,
    SVID_ASC,
}

@Immutable
data class GnssUiState(
    val permissionState: PermissionState = PermissionState(),
    val isPaused: Boolean = false,
    val enabledSources: Set<LocationSourceType> = LocationSourceType.defaultEnabled,
    val showSecondarySources: Boolean = false,
    val providerStates: Map<LocationSourceType, ProviderState> = emptyMap(),
    val frameworkGpsToGmsDistanceMeters: Float? = null,
    val hardwareInfo: GnssHardwareInfo = GnssHardwareInfo(),
    val gnssStatus: GnssStatusSnapshot = GnssStatusSnapshot(),
    val selectedConstellation: GnssConstellation? = null,
    val sortOrder: SatelliteSortOrder = SatelliteSortOrder.CN0_DESC,
    val filteredSignals: List<SatelliteSignalInfo> = emptyList(),
    val availableConstellations: List<GnssConstellation> = emptyList(),
)

private data class GnssFilterOptions(
    val showSecondarySources: Boolean = false,
    val selectedConstellation: GnssConstellation? = null,
    val sortOrder: SatelliteSortOrder = SatelliteSortOrder.CN0_DESC,
)

class GnssViewModel(
    permissionRepository: PermissionRepository,
    private val gnssRepository: GnssRepository,
) : ViewModel() {

    private val filterOptions = MutableStateFlow(GnssFilterOptions())

    private val repoState = combine(
        gnssRepository.isPaused,
        gnssRepository.enabledSources,
        gnssRepository.providerStates,
        gnssRepository.frameworkGpsToGmsDistanceMeters,
        gnssRepository.gnssStatus,
    ) { isPaused, enabledSources, providerStates, distanceMeters, gnssStatus ->
        RepoSnapshot(
            isPaused = isPaused,
            enabledSources = enabledSources,
            providerStates = providerStates,
            distanceMeters = distanceMeters,
            gnssStatus = gnssStatus,
        )
    }

    val uiState: StateFlow<GnssUiState> = combine(
        permissionRepository.permissionState,
        repoState,
        filterOptions,
    ) { permissionState, repo, options ->
        val signals = repo.gnssStatus.signals
        val availableConstellations = signals
            .asSequence()
            .map { it.constellation }
            .distinct()
            .sortedBy { it.ordinal }
            .toList()

        val effectiveSelection = options.selectedConstellation?.takeIf {
            availableConstellations.isEmpty() || it in availableConstellations
        }

        val filtered = signals
            .asSequence()
            .filter { signal ->
                effectiveSelection == null || signal.constellation == effectiveSelection
            }
            .sortedWith(options.sortOrder.toComparator())
            .toList()

        GnssUiState(
            permissionState = permissionState,
            isPaused = repo.isPaused,
            enabledSources = repo.enabledSources,
            showSecondarySources = options.showSecondarySources,
            providerStates = repo.providerStates,
            frameworkGpsToGmsDistanceMeters = repo.distanceMeters,
            hardwareInfo = gnssRepository.hardwareInfo,
            gnssStatus = repo.gnssStatus,
            selectedConstellation = effectiveSelection,
            sortOrder = options.sortOrder,
            filteredSignals = filtered,
            availableConstellations = availableConstellations,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GnssUiState(
            permissionState = permissionRepository.permissionState.value,
            isPaused = gnssRepository.isPaused.value,
            enabledSources = gnssRepository.enabledSources.value,
            providerStates = gnssRepository.providerStates.value,
            frameworkGpsToGmsDistanceMeters = gnssRepository.frameworkGpsToGmsDistanceMeters.value,
            hardwareInfo = gnssRepository.hardwareInfo,
            gnssStatus = gnssRepository.gnssStatus.value,
        ),
    )

    fun togglePause() {
        gnssRepository.togglePause()
    }

    fun setSourceEnabled(source: LocationSourceType, enabled: Boolean) {
        gnssRepository.setSourceEnabled(source, enabled)
    }

    fun toggleSecondarySources() {
        filterOptions.update { it.copy(showSecondarySources = !it.showSecondarySources) }
    }

    fun selectConstellation(constellation: GnssConstellation?) {
        filterOptions.update { it.copy(selectedConstellation = constellation) }
    }

    fun setSortOrder(order: SatelliteSortOrder) {
        filterOptions.update { it.copy(sortOrder = order) }
    }

    private data class RepoSnapshot(
        val isPaused: Boolean,
        val enabledSources: Set<LocationSourceType>,
        val providerStates: Map<LocationSourceType, ProviderState>,
        val distanceMeters: Float?,
        val gnssStatus: GnssStatusSnapshot,
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GnssViewModel(
                    permissionRepository = container.permissionRepository,
                    gnssRepository = container.gnssRepository,
                )
            }
        }
    }
}

private fun SatelliteSortOrder.toComparator(): Comparator<SatelliteSignalInfo> = when (this) {
    SatelliteSortOrder.CN0_DESC -> compareByDescending<SatelliteSignalInfo> { it.cn0DbHz }
        .thenByDescending { it.usedInFix }
        .thenBy { it.constellation.ordinal }
        .thenBy { it.svid }
    SatelliteSortOrder.USED_FIRST -> compareByDescending<SatelliteSignalInfo> { it.usedInFix }
        .thenByDescending { it.cn0DbHz }
        .thenBy { it.constellation.ordinal }
        .thenBy { it.svid }
    SatelliteSortOrder.SVID_ASC -> compareBy<SatelliteSignalInfo> { it.constellation.ordinal }
        .thenBy { it.svid }
        .thenBy { it.carrierFrequencyHz ?: Float.MAX_VALUE }
}
