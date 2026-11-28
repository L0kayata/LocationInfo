package com.l0kayata.locationinfo.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

sealed interface AppNavKey : NavKey

sealed interface TopLevelNavKey : AppNavKey

@Serializable
data object OverviewKey : TopLevelNavKey

@Serializable
data object GnssKey : TopLevelNavKey

@Serializable
data object WifiKey : TopLevelNavKey

@Serializable
data object CellKey : TopLevelNavKey

@Serializable
data object NmeaStreamKey : AppNavKey

@Serializable
data object GnssRawKey : AppNavKey

@Serializable
data class SatelliteDetailKey(
    val constellation: Int,
    val svid: Int,
) : AppNavKey

@Serializable
data class WifiApDetailKey(
    val bssid: String,
) : AppNavKey

@Serializable
data class CellDetailKey(
    val subId: Int,
    val cellKey: String,
) : AppNavKey
