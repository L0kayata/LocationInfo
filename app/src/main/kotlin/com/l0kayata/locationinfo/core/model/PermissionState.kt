package com.l0kayata.locationinfo.core.model

import android.Manifest
import androidx.compose.runtime.Immutable

@Immutable
enum class LocationPermissionLevel {
    NONE,
    COARSE_ONLY,
    FINE,
}

@Immutable
sealed interface GmsAvailabilityStatus {
    data object Available : GmsAvailabilityStatus

    data class Unavailable(
        val statusCode: Int,
        val reason: String,
    ) : GmsAvailabilityStatus
}

@Immutable
data class PermissionState(
    val hasFineLocation: Boolean = false,
    val hasCoarseLocation: Boolean = false,
    val hasReadPhoneState: Boolean = false,
    val isLocationEnabled: Boolean = false,
    val isWifiEnabled: Boolean = false,
    val gmsStatus: GmsAvailabilityStatus = GmsAvailabilityStatus.Unavailable(
        statusCode = -1,
        reason = "Not checked",
    ),
) {
    val locationPermissionLevel: LocationPermissionLevel
        get() = when {
            hasFineLocation -> LocationPermissionLevel.FINE
            hasCoarseLocation -> LocationPermissionLevel.COARSE_ONLY
            else -> LocationPermissionLevel.NONE
        }

    val allRequiredPermissionsGranted: Boolean
        get() = hasFineLocation && hasReadPhoneState

    val hasAnyPermissionGranted: Boolean
        get() = hasFineLocation || hasCoarseLocation || hasReadPhoneState

    /**
     * Missing runtime permissions to request in one global RequestMultiplePermissions call.
     * On Android 12+, requesting ACCESS_FINE_LOCATION requires also including ACCESS_COARSE_LOCATION.
     */
    val missingRuntimePermissions: List<String>
        get() = buildList {
            if (!hasFineLocation) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (!hasReadPhoneState) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
}
