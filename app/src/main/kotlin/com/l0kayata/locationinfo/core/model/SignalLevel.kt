package com.l0kayata.locationinfo.core.model

import androidx.compose.runtime.Immutable

@Immutable
enum class SignalLevel(val level: Int) {
    NONE(0),
    POOR(1),
    MODERATE(2),
    GOOD(3),
    GREAT(4);

    companion object {
        fun fromLevel(level: Int): SignalLevel = when (level.coerceIn(0, 4)) {
            0 -> NONE
            1 -> POOR
            2 -> MODERATE
            3 -> GOOD
            else -> GREAT
        }

        fun fromWifiRssi(rssiDbm: Int): SignalLevel = when {
            rssiDbm >= -55 -> GREAT
            rssiDbm >= -67 -> GOOD
            rssiDbm >= -75 -> MODERATE
            rssiDbm >= -85 -> POOR
            else -> NONE
        }

        fun fromCellRsrp(rsrpDbm: Int?): SignalLevel = when {
            rsrpDbm == null -> NONE
            rsrpDbm >= -85 -> GREAT
            rsrpDbm >= -95 -> GOOD
            rsrpDbm >= -105 -> MODERATE
            rsrpDbm >= -115 -> POOR
            else -> NONE
        }
    }
}
