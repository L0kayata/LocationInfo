package com.l0kayata.locationinfo.core.permission

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

interface PermissionRepository {
    val permissionState: StateFlow<PermissionState>

    fun refresh()
}

class DefaultPermissionRepository(
    private val context: Context,
    externalScope: CoroutineScope,
    private val stateReader: () -> PermissionState = { readAndroidPermissionState(context) },
    systemToggleEvents: Flow<Unit> = observeSystemToggleBroadcasts(context),
) : PermissionRepository {

    private val _permissionState = MutableStateFlow(stateReader())

    override val permissionState: StateFlow<PermissionState> =
        merge(
            _permissionState,
            systemToggleEvents.map {
                stateReader().also { latest -> _permissionState.value = latest }
            },
        ).stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = _permissionState.value,
        )

    override fun refresh() {
        _permissionState.value = stateReader()
    }
}

private fun observeSystemToggleBroadcasts(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            trySend(Unit)
        }
    }
    val filter = IntentFilter().apply {
        addAction(LocationManager.MODE_CHANGED_ACTION)
        addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
    }
    context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    trySend(Unit)
    awaitClose {
        context.unregisterReceiver(receiver)
    }
}

internal fun readAndroidPermissionState(context: Context): PermissionState {
    val hasFine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    val hasCoarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    val hasReadPhoneState = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_PHONE_STATE,
    ) == PackageManager.PERMISSION_GRANTED

    val locationManager = context.getSystemService(LocationManager::class.java)
    val wifiManager = context.getSystemService(WifiManager::class.java)

    val gmsStatus = checkGmsAvailability(context)

    return PermissionState(
        hasFineLocation = hasFine,
        hasCoarseLocation = hasCoarse,
        hasReadPhoneState = hasReadPhoneState,
        isLocationEnabled = locationManager?.isLocationEnabled == true,
        isWifiEnabled = wifiManager?.isWifiEnabled == true,
        gmsStatus = gmsStatus,
    )
}

internal fun checkGmsAvailability(context: Context): GmsAvailabilityStatus {
    val availability = GoogleApiAvailability.getInstance()
    val resultCode = availability.isGooglePlayServicesAvailable(context)
    return if (resultCode == ConnectionResult.SUCCESS) {
        GmsAvailabilityStatus.Available
    } else {
        GmsAvailabilityStatus.Unavailable(
            statusCode = resultCode,
            reason = availability.getErrorString(resultCode),
        )
    }
}
