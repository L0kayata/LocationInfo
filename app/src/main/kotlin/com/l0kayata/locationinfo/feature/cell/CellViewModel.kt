package com.l0kayata.locationinfo.feature.cell

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.CellRatType
import com.l0kayata.locationinfo.data.model.CellRefreshStatus
import com.l0kayata.locationinfo.data.model.CellSubscriptionState
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.repository.CellRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class CellUiState(
    val permissionState: PermissionState = PermissionState(),
    val isPaused: Boolean = false,
    val activeSims: List<SimSlotInfo> = emptyList(),
    val selectedSubId: Int? = null,
    val selectedState: CellSubscriptionState? = null,
    val selectedNeighborRatFilter: CellRatType? = null,
    val filteredNeighbors: List<CellTowerInfo> = emptyList(),
    val neighborRatCounts: Map<CellRatType, Int> = emptyMap(),
) {
    val selectedSim: SimSlotInfo?
        get() = selectedState?.simSlot ?: activeSims.firstOrNull { it.subscriptionId == selectedSubId }

    val servingCells: List<CellTowerInfo>
        get() = selectedState?.servingCells.orEmpty()

    val allNeighbors: List<CellTowerInfo>
        get() = selectedState?.neighborCells.orEmpty()

    val canRefresh: Boolean
        get() = !isPaused &&
            selectedSubId != null &&
            permissionState.hasReadPhoneState &&
            permissionState.hasFineLocation &&
            permissionState.isLocationEnabled &&
            selectedState?.refreshStatus != CellRefreshStatus.REFRESHING
}

class CellViewModel(
    permissionRepository: PermissionRepository,
    private val cellRepository: CellRepository,
) : ViewModel() {

    private val neighborRatFilter = MutableStateFlow<CellRatType?>(null)

    private val repoSnapshot = combine(
        cellRepository.isPaused,
        cellRepository.activeSims,
        cellRepository.selectedSubId,
        cellRepository.selectedSubscriptionState,
    ) { isPaused, activeSims, selectedSubId, selectedState ->
        CellRepoSnapshot(
            isPaused = isPaused,
            activeSims = activeSims,
            selectedSubId = selectedSubId,
            selectedState = selectedState,
        )
    }

    val uiState: StateFlow<CellUiState> = combine(
        permissionRepository.permissionState,
        repoSnapshot,
        neighborRatFilter,
    ) { permissionState, repo, ratFilter ->
        val neighbors = repo.selectedState?.neighborCells.orEmpty()
        val ratCounts = neighbors.groupingBy { it.rat }.eachCount()
        val filteredNeighbors = if (ratFilter == null) {
            neighbors
        } else {
            neighbors.filter { it.rat == ratFilter }
        }

        CellUiState(
            permissionState = permissionState,
            isPaused = repo.isPaused,
            activeSims = repo.activeSims,
            selectedSubId = repo.selectedSubId,
            selectedState = repo.selectedState,
            selectedNeighborRatFilter = ratFilter,
            filteredNeighbors = filteredNeighbors,
            neighborRatCounts = ratCounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CellUiState(
            permissionState = permissionRepository.permissionState.value,
            isPaused = cellRepository.isPaused.value,
            activeSims = cellRepository.activeSims.value,
            selectedSubId = cellRepository.selectedSubId.value,
            selectedState = cellRepository.selectedSubscriptionState.value,
        ),
    )

    fun selectSubscription(subscriptionId: Int) {
        neighborRatFilter.value = null
        cellRepository.selectSubscription(subscriptionId)
    }

    fun togglePause() {
        cellRepository.togglePause()
    }

    fun refreshCellInfo() {
        cellRepository.refreshCellInfo(uiState.value.selectedSubId)
    }

    fun selectNeighborRatFilter(rat: CellRatType?) {
        neighborRatFilter.value = rat
    }

    private data class CellRepoSnapshot(
        val isPaused: Boolean,
        val activeSims: List<SimSlotInfo>,
        val selectedSubId: Int?,
        val selectedState: CellSubscriptionState?,
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CellViewModel(
                    permissionRepository = container.permissionRepository,
                    cellRepository = container.cellRepository,
                )
            }
        }
    }
}
