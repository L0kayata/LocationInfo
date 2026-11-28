package com.l0kayata.locationinfo.data.repository

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class CellOverviewSummary(
    val activeSimSummary: String? = null,
    val servingCellSummary: String? = null,
    val isImplemented: Boolean = false,
)

interface CellRepository {
    val overviewSummary: StateFlow<CellOverviewSummary>
}

class DefaultCellRepository : CellRepository {
    private val _overviewSummary = MutableStateFlow(CellOverviewSummary())
    override val overviewSummary: StateFlow<CellOverviewSummary> = _overviewSummary.asStateFlow()
}
