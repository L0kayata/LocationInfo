package com.l0kayata.locationinfo.data.repository

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class WifiOverviewSummary(
    val connectedSummary: String? = null,
    val scannedApCount: Int = 0,
    val isImplemented: Boolean = false,
)

interface WifiRepository {
    val overviewSummary: StateFlow<WifiOverviewSummary>
}

class DefaultWifiRepository : WifiRepository {
    private val _overviewSummary = MutableStateFlow(WifiOverviewSummary())
    override val overviewSummary: StateFlow<WifiOverviewSummary> = _overviewSummary.asStateFlow()
}
