package com.l0kayata.locationinfo.feature.cell

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.repository.CellRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

@Immutable
data class CellDetailUiState(
    val subId: Int,
    val cellKey: String,
    val simSlot: SimSlotInfo? = null,
    val cell: CellTowerInfo? = null,
    val isCurrentlyPresent: Boolean = false,
    val lastUpdatedAtMillis: Long? = null,
) {
    val hasCellSnapshot: Boolean
        get() = cell != null
}

class CellDetailViewModel(
    private val subId: Int,
    private val cellKey: String,
    cellRepository: CellRepository,
) : ViewModel() {

    private val initialState = CellDetailUiState(
        subId = subId,
        cellKey = cellKey,
    )

    val uiState: StateFlow<CellDetailUiState> = cellRepository.subscriptionStates
        .map { states -> states[subId] }
        .scan(initialState) { previous, subState ->
            val matchedCell = subState?.allCells?.firstOrNull { it.cellKey == cellKey }
            val simSlot = subState?.simSlot ?: previous.simSlot
            val updatedAt = subState?.lastUpdatedAtMillis ?: previous.lastUpdatedAtMillis

            if (matchedCell != null) {
                CellDetailUiState(
                    subId = subId,
                    cellKey = cellKey,
                    simSlot = simSlot,
                    cell = matchedCell,
                    isCurrentlyPresent = true,
                    lastUpdatedAtMillis = updatedAt,
                )
            } else {
                previous.copy(
                    simSlot = simSlot,
                    isCurrentlyPresent = false,
                    lastUpdatedAtMillis = updatedAt,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = initialState,
        )

    companion object {
        fun factory(
            container: AppContainer,
            subId: Int,
            cellKey: String,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CellDetailViewModel(
                    subId = subId,
                    cellKey = cellKey,
                    cellRepository = container.cellRepository,
                )
            }
        }
    }
}
