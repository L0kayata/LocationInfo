package com.l0kayata.locationinfo.data.source

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.ServiceState
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.RawCellEntry
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.model.buildCellTowerList
import com.l0kayata.locationinfo.data.model.cleanNonBlankText
import com.l0kayata.locationinfo.data.model.resolveDuplexModeLabel
import com.l0kayata.locationinfo.data.model.resolveNetworkTypeLabel
import com.l0kayata.locationinfo.data.model.resolveOverrideNetworkTypeLabel
import com.l0kayata.locationinfo.data.model.resolveServiceStateLabel
import java.util.Locale
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class CellSubscriptionTelemetry(
    val subscriptionId: Int,
    val cells: List<CellTowerInfo> = emptyList(),
    val lastUpdatedAtMillis: Long? = null,
    val dataNetworkTypeLabel: String? = null,
    val overrideNetworkTypeLabel: String? = null,
    val serviceStateLabel: String? = null,
    val isRoaming: Boolean? = null,
    val operatorAlphaLong: String? = null,
    val duplexModeLabel: String? = null,
    val cellBandwidthsKhz: List<Int> = emptyList(),
    val cellInfoUnavailableReason: String? = null,
)

enum class CellUpdateRequestResult {
    SUCCESS,
    FAILED,
    UNAVAILABLE,
}

data class CellUpdateResponse(
    val result: CellUpdateRequestResult,
    val cells: List<CellTowerInfo> = emptyList(),
    val updatedAtMillis: Long? = null,
)

interface CellDataSource {
    fun observeActiveSims(): Flow<List<SimSlotInfo>>

    fun observeSubscriptionTelemetry(
        subscriptionId: Int,
        includeCellInfo: Boolean,
    ): Flow<CellSubscriptionTelemetry>

    suspend fun requestCellInfoUpdate(subscriptionId: Int): CellUpdateResponse
}

class AndroidCellDataSource(
    private val context: Context,
    private val callbackExecutor: Executor = Dispatchers.Default.asExecutor(),
) : CellDataSource {

    private val telephonyManager: TelephonyManager?
        get() = context.getSystemService(TelephonyManager::class.java)

    private val subscriptionManager: SubscriptionManager?
        get() = context.getSystemService(SubscriptionManager::class.java)

    private val locationManager: LocationManager?
        get() = context.getSystemService(LocationManager::class.java)

    private fun hasReadPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean =
        locationManager?.isLocationEnabled == true

    @SuppressLint("MissingPermission")
    override fun observeActiveSims(): Flow<List<SimSlotInfo>> = callbackFlow {
        val sm = subscriptionManager
        val tm = telephonyManager
        if (sm == null || tm == null || !hasReadPhoneStatePermission()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        fun emitActiveSims() {
            val activeList = runCatching { sm.activeSubscriptionInfoList.orEmpty() }
                .getOrDefault(emptyList())
            val defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
            val mapped = activeList
                .sortedWith(
                    compareBy<SubscriptionInfo> { it.simSlotIndex }
                        .thenBy { it.subscriptionId },
                )
                .map { info ->
                    info.toSimSlotInfo(
                        telephonyManager = tm,
                        defaultDataSubId = defaultDataSubId,
                    )
                }
            trySend(mapped)
        }

        emitActiveSims()

        val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() {
                emitActiveSims()
            }
        }

        var registered = false
        try {
            sm.addOnSubscriptionsChangedListener(callbackExecutor, listener)
            registered = true
        } catch (_: SecurityException) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        awaitClose {
            if (registered) {
                runCatching { sm.removeOnSubscriptionsChangedListener(listener) }
            }
        }
    }.distinctUntilChanged().conflate()

    @SuppressLint("MissingPermission")
    override fun observeSubscriptionTelemetry(
        subscriptionId: Int,
        includeCellInfo: Boolean,
    ): Flow<CellSubscriptionTelemetry> = callbackFlow {
        val baseTm = telephonyManager
        if (baseTm == null || !hasReadPhoneStatePermission()) {
            trySend(
                CellSubscriptionTelemetry(
                    subscriptionId = subscriptionId,
                    cellInfoUnavailableReason = "缺少读取手机状态权限",
                ),
            )
            close()
            return@callbackFlow
        }

        val subTm = baseTm.createForSubscriptionId(subscriptionId)
        val canReadCellInfo = includeCellInfo && hasFineLocationPermission() && isLocationEnabled()
        val unavailableReason = when {
            !hasFineLocationPermission() -> "缺少精确位置权限"
            !isLocationEnabled() -> "系统位置服务已关闭"
            !includeCellInfo -> "基站采集未启用"
            else -> null
        }

        val lock = Any()
        var current = CellSubscriptionTelemetry(
            subscriptionId = subscriptionId,
            dataNetworkTypeLabel = runCatching { resolveNetworkTypeLabel(subTm.dataNetworkType) }
                .getOrNull(),
            cellInfoUnavailableReason = unavailableReason,
        )

        fun updateAndSend(transform: (CellSubscriptionTelemetry) -> CellSubscriptionTelemetry) {
            val updated = synchronized(lock) {
                current = transform(current)
                current
            }
            trySend(updated)
        }

        // Emit initial baseline immediately
        trySend(current)

        fun handleDisplayInfo(displayInfo: TelephonyDisplayInfo) {
            val networkType = displayInfo.networkType
            val overrideType = displayInfo.overrideNetworkType
            updateAndSend { state ->
                state.copy(
                    dataNetworkTypeLabel = resolveNetworkTypeLabel(networkType),
                    overrideNetworkTypeLabel = resolveOverrideNetworkTypeLabel(
                        networkType = networkType,
                        overrideNetworkType = overrideType,
                    ),
                    isRoaming = displayInfo.isRoaming,
                )
            }
        }

        fun handleServiceState(serviceState: ServiceState) {
            val stateLabel = resolveServiceStateLabel(serviceState.state)
            val duplexLabel = resolveDuplexModeLabel(serviceState.duplexMode)
            val operatorLong = cleanNonBlankText(serviceState.operatorAlphaLong)
            val bandwidths = runCatching {
                serviceState.cellBandwidths.filter { it > 0 }
            }.getOrDefault(emptyList())
            updateAndSend { state ->
                state.copy(
                    serviceStateLabel = stateLabel,
                    isRoaming = serviceState.roaming,
                    operatorAlphaLong = operatorLong ?: state.operatorAlphaLong,
                    duplexModeLabel = duplexLabel,
                    cellBandwidthsKhz = bandwidths,
                )
            }
        }

        fun handleCellInfoList(cellInfoList: List<CellInfo>) {
            val mapped = buildCellTowerList(cellInfoList.map { it.toRawCellEntry() })
            val now = System.currentTimeMillis()
            updateAndSend { state ->
                state.copy(
                    cells = mapped,
                    lastUpdatedAtMillis = now,
                    cellInfoUnavailableReason = null,
                )
            }
        }

        val callback: TelephonyCallback = if (canReadCellInfo) {
            object : TelephonyCallback(),
                TelephonyCallback.CellInfoListener,
                TelephonyCallback.DisplayInfoListener,
                TelephonyCallback.ServiceStateListener {
                override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
                    handleCellInfoList(cellInfo)
                }

                override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                    handleDisplayInfo(telephonyDisplayInfo)
                }

                override fun onServiceStateChanged(serviceState: ServiceState) {
                    handleServiceState(serviceState)
                }
            }
        } else {
            object : TelephonyCallback(),
                TelephonyCallback.DisplayInfoListener,
                TelephonyCallback.ServiceStateListener {
                override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                    handleDisplayInfo(telephonyDisplayInfo)
                }

                override fun onServiceStateChanged(serviceState: ServiceState) {
                    handleServiceState(serviceState)
                }
            }
        }

        var registered = false
        try {
            subTm.registerTelephonyCallback(callbackExecutor, callback)
            registered = true
        } catch (e: SecurityException) {
            updateAndSend { state ->
                state.copy(
                    cellInfoUnavailableReason = "权限不足：${e.localizedMessage ?: "SecurityException"}",
                )
            }
            close()
            return@callbackFlow
        }

        // Proactively request an initial fresh cell snapshot via modern async API
        if (canReadCellInfo) {
            runCatching {
                subTm.requestCellInfoUpdate(
                    callbackExecutor,
                    object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                            handleCellInfoList(cellInfo)
                        }

                        override fun onError(errorCode: Int, detail: Throwable?) {
                            // Keep passive CellInfoListener active even if initial update fails
                        }
                    },
                )
            }
        }

        awaitClose {
            if (registered) {
                runCatching { subTm.unregisterTelephonyCallback(callback) }
            }
        }
    }.conflate()

    @SuppressLint("MissingPermission")
    override suspend fun requestCellInfoUpdate(subscriptionId: Int): CellUpdateResponse {
        val baseTm = telephonyManager ?: return CellUpdateResponse(CellUpdateRequestResult.UNAVAILABLE)
        if (!hasReadPhoneStatePermission() || !hasFineLocationPermission() || !isLocationEnabled()) {
            return CellUpdateResponse(CellUpdateRequestResult.UNAVAILABLE)
        }

        val subTm = baseTm.createForSubscriptionId(subscriptionId)
        val response = withTimeoutOrNull(CELL_UPDATE_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    subTm.requestCellInfoUpdate(
                        callbackExecutor,
                        object : TelephonyManager.CellInfoCallback() {
                            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                                if (continuation.isActive) {
                                    val mapped = buildCellTowerList(cellInfo.map { it.toRawCellEntry() })
                                    continuation.resume(
                                        CellUpdateResponse(
                                            result = CellUpdateRequestResult.SUCCESS,
                                            cells = mapped,
                                            updatedAtMillis = System.currentTimeMillis(),
                                        ),
                                    )
                                }
                            }

                            override fun onError(errorCode: Int, detail: Throwable?) {
                                if (continuation.isActive) {
                                    continuation.resume(
                                        CellUpdateResponse(result = CellUpdateRequestResult.FAILED),
                                    )
                                }
                            }
                        },
                    )
                } catch (_: SecurityException) {
                    if (continuation.isActive) {
                        continuation.resume(
                            CellUpdateResponse(result = CellUpdateRequestResult.UNAVAILABLE),
                        )
                    }
                }
            }
        }

        return response ?: CellUpdateResponse(result = CellUpdateRequestResult.FAILED)
    }

    private companion object {
        const val CELL_UPDATE_TIMEOUT_MILLIS = 8_000L
    }
}

@SuppressLint("MissingPermission")
private fun SubscriptionInfo.toSimSlotInfo(
    telephonyManager: TelephonyManager,
    defaultDataSubId: Int,
): SimSlotInfo {
    val subTm = telephonyManager.createForSubscriptionId(subscriptionId)
    val mcc = cleanNonBlankText(mccString)
    val mnc = cleanNonBlankText(mncString)
    val mccMnc = if (mcc != null && mnc != null) "$mcc-$mnc" else "—"
    val slotFallback = if (simSlotIndex >= 0) "SIM ${simSlotIndex + 1}" else "SIM"
    val display = cleanNonBlankText(displayName?.toString()) ?: slotFallback
    val carrier = cleanNonBlankText(carrierName?.toString()) ?: display
    val dataNetworkType = runCatching { subTm.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
    val networkLabel = resolveNetworkTypeLabel(dataNetworkType)

    return SimSlotInfo(
        subscriptionId = subscriptionId,
        slotIndex = simSlotIndex,
        displayName = display,
        carrierName = carrier,
        mccMnc = mccMnc,
        countryIso = cleanNonBlankText(countryIso)?.uppercase(Locale.US),
        isDefaultData = defaultDataSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID &&
            subscriptionId == defaultDataSubId,
        isEmbedded = isEmbedded,
        dataNetworkTypeLabel = networkLabel,
        overrideNetworkTypeLabel = networkLabel,
    )
}

private fun CellInfo.toRawCellEntry(): RawCellEntry = when (this) {
    is CellInfoNr -> {
        val id = cellIdentity as CellIdentityNr
        val sig = cellSignalStrength as CellSignalStrengthNr
        RawCellEntry.Nr(
            isRegistered = isRegistered,
            connectionStatus = cellConnectionStatus,
            mcc = id.mccString,
            mnc = id.mncString,
            operatorAlphaLong = id.operatorAlphaLong?.toString(),
            operatorAlphaShort = id.operatorAlphaShort?.toString(),
            additionalPlmns = id.additionalPlmns.toList(),
            dbm = sig.dbm,
            level = sig.level,
            timestampMillis = timestampMillis,
            nci = id.nci,
            pci = id.pci,
            tac = id.tac,
            nrarfcn = id.nrarfcn,
            bands = id.bands.toList(),
            ssRsrp = sig.ssRsrp,
            ssRsrq = sig.ssRsrq,
            ssSinr = sig.ssSinr,
            csiRsrp = sig.csiRsrp,
            csiRsrq = sig.csiRsrq,
            csiSinr = sig.csiSinr,
            timingAdvanceMicros = sig.timingAdvanceMicros,
        )
    }

    is CellInfoLte -> {
        val id: CellIdentityLte = cellIdentity
        val sig: CellSignalStrengthLte = cellSignalStrength
        RawCellEntry.Lte(
            isRegistered = isRegistered,
            connectionStatus = cellConnectionStatus,
            mcc = id.mccString,
            mnc = id.mncString,
            operatorAlphaLong = id.operatorAlphaLong?.toString(),
            operatorAlphaShort = id.operatorAlphaShort?.toString(),
            additionalPlmns = id.additionalPlmns.toList(),
            dbm = sig.dbm,
            level = sig.level,
            timestampMillis = timestampMillis,
            ci = id.ci,
            pci = id.pci,
            tac = id.tac,
            earfcn = id.earfcn,
            bandwidthKhz = id.bandwidth,
            bands = id.bands.toList(),
            rsrp = sig.rsrp,
            rsrq = sig.rsrq,
            rssnr = sig.rssnr,
            rssi = sig.rssi,
            cqi = sig.cqi,
            cqiTableIndex = sig.cqiTableIndex,
            timingAdvance = sig.timingAdvance,
        )
    }

    is CellInfoWcdma -> {
        val id: CellIdentityWcdma = cellIdentity
        val sig: CellSignalStrengthWcdma = cellSignalStrength
        RawCellEntry.Wcdma(
            isRegistered = isRegistered,
            connectionStatus = cellConnectionStatus,
            mcc = id.mccString,
            mnc = id.mncString,
            operatorAlphaLong = id.operatorAlphaLong?.toString(),
            operatorAlphaShort = id.operatorAlphaShort?.toString(),
            additionalPlmns = id.additionalPlmns.toList(),
            dbm = sig.dbm,
            level = sig.level,
            timestampMillis = timestampMillis,
            cid = id.cid,
            lac = id.lac,
            psc = id.psc,
            uarfcn = id.uarfcn,
            ecNo = sig.ecNo,
        )
    }

    is CellInfoGsm -> {
        val id: CellIdentityGsm = cellIdentity
        val sig: CellSignalStrengthGsm = cellSignalStrength
        RawCellEntry.Gsm(
            isRegistered = isRegistered,
            connectionStatus = cellConnectionStatus,
            mcc = id.mccString,
            mnc = id.mncString,
            operatorAlphaLong = id.operatorAlphaLong?.toString(),
            operatorAlphaShort = id.operatorAlphaShort?.toString(),
            additionalPlmns = id.additionalPlmns.toList(),
            dbm = sig.dbm,
            level = sig.level,
            timestampMillis = timestampMillis,
            cid = id.cid,
            lac = id.lac,
            bsic = id.bsic,
            arfcn = id.arfcn,
            rssi = sig.rssi,
            bitErrorRate = sig.bitErrorRate,
            timingAdvance = sig.timingAdvance,
        )
    }

    else -> {
        val id = cellIdentity
        val sig = cellSignalStrength
        RawCellEntry.Other(
            typeName = javaClass.simpleName.removePrefix("CellInfo").ifBlank { "Unknown" },
            summary = id.toString(),
            isRegistered = isRegistered,
            connectionStatus = cellConnectionStatus,
            operatorAlphaLong = id.operatorAlphaLong?.toString(),
            operatorAlphaShort = id.operatorAlphaShort?.toString(),
            dbm = sig.dbm,
            level = sig.level,
            timestampMillis = timestampMillis,
        )
    }
}
