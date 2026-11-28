package com.l0kayata.locationinfo.data.repository

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class GnssOverviewSummary(
    val frameworkGpsSummary: String? = null,
    val gmsFusedSummary: String? = null,
    val usedSatellites: Int = 0,
    val visibleSatellites: Int = 0,
    val trackedSignals: Int = 0,
    val isImplemented: Boolean = false,
)

interface GnssRepository {
    val overviewSummary: StateFlow<GnssOverviewSummary>
}

class DefaultGnssRepository : GnssRepository {
    private val _overviewSummary = MutableStateFlow(GnssOverviewSummary())
    override val overviewSummary: StateFlow<GnssOverviewSummary> = _overviewSummary.asStateFlow()
}
