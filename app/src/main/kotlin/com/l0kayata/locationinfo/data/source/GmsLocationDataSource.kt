package com.l0kayata.locationinfo.data.source

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.permission.checkGmsAvailability
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.ProviderState
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

interface GmsFusedLocationDataSource {
    fun observeFusedLocation(): Flow<ProviderState>
}

class GmsLocationDataSource(
    private val context: Context,
    private val callbackExecutor: Executor = Dispatchers.Default.asExecutor(),
) : GmsFusedLocationDataSource {

    @SuppressLint("MissingPermission")
    override fun observeFusedLocation(): Flow<ProviderState> = callbackFlow {
        when (val gmsStatus = checkGmsAvailability(context)) {
            is GmsAvailabilityStatus.Unavailable -> {
                trySend(ProviderState.Unavailable("GMS 不可用：${gmsStatus.reason}"))
                close()
                return@callbackFlow
            }
            GmsAvailabilityStatus.Available -> Unit
        }

        val hasFinePermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFinePermission) {
            trySend(ProviderState.Unavailable("缺少精确位置权限"))
            close()
            return@callbackFlow
        }

        val locationManager = context.getSystemService(LocationManager::class.java)
        if (locationManager?.isLocationEnabled != true) {
            trySend(ProviderState.Unavailable("系统位置服务已关闭"))
            close()
            return@callbackFlow
        }

        trySend(ProviderState.Searching)

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
            .setMinUpdateIntervalMillis(500L)
            .setMinUpdateDistanceMeters(0f)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                trySend(ProviderState.Active(location.toLocationSnapshot(LocationSourceType.GMS_FUSED)))
            }
        }

        var registered = false
        try {
            fusedClient.requestLocationUpdates(request, callbackExecutor, callback)
                .addOnFailureListener(callbackExecutor) { error ->
                    trySend(
                        ProviderState.Unavailable(
                            "GMS 请求失败：${error.localizedMessage ?: error.javaClass.simpleName}",
                        ),
                    )
                    close()
                }
            registered = true
        } catch (e: SecurityException) {
            trySend(ProviderState.Unavailable("权限不足：${e.localizedMessage ?: "SecurityException"}"))
            close()
            return@callbackFlow
        } catch (e: RuntimeException) {
            trySend(ProviderState.Unavailable("GMS 初始化异常：${e.localizedMessage ?: e.javaClass.simpleName}"))
            close()
            return@callbackFlow
        }

        awaitClose {
            if (registered) {
                runCatching { fusedClient.removeLocationUpdates(callback) }
            }
        }
    }.conflate()
}
