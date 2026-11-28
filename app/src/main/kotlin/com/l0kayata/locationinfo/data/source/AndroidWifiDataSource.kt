package com.l0kayata.locationinfo.data.source

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.MloLink
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.RawWifiScanEntry
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiMloLinkInfo
import com.l0kayata.locationinfo.data.model.buildWifiApList
import com.l0kayata.locationinfo.data.model.cleanConnectedSsid
import com.l0kayata.locationinfo.data.model.cleanPositiveSpeedMbps
import com.l0kayata.locationinfo.data.model.cleanValidRssi
import com.l0kayata.locationinfo.data.model.convertFrequencyMhzToChannel
import com.l0kayata.locationinfo.data.model.isWifiLocationRedacted
import com.l0kayata.locationinfo.data.model.normalizeBssid
import com.l0kayata.locationinfo.data.model.resolveMloLinkStateLabel
import com.l0kayata.locationinfo.data.model.resolveWifiBand
import com.l0kayata.locationinfo.data.model.resolveWifiBandFromConstant
import com.l0kayata.locationinfo.data.model.resolveWifiSecurityTypeLabel
import com.l0kayata.locationinfo.data.model.resolveWifiStandardLabel
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

data class WifiScanSnapshot(
    val accessPoints: List<WifiApInfo> = emptyList(),
    val updatedAtMillis: Long? = null,
    val isScanThrottleEnabled: Boolean? = null,
)

enum class ManualScanResult {
    ACCEPTED,
    THROTTLED_OR_FAILED,
    UNAVAILABLE,
}

interface WifiDataSource {
    fun observeConnectedWifi(): Flow<WifiConnectionState>
    fun observeScanResults(): Flow<WifiScanSnapshot>
    fun triggerManualScan(): ManualScanResult
    fun getHardwareInfo(): WifiHardwareInfo
}

class AndroidWifiDataSource(
    private val context: Context,
    private val callbackExecutor: Executor = Dispatchers.Default.asExecutor(),
) : WifiDataSource {

    private val connectivityManager: ConnectivityManager?
        get() = context.getSystemService(ConnectivityManager::class.java)

    private val wifiManager: WifiManager?
        get() = context.getSystemService(WifiManager::class.java)

    private val locationManager: LocationManager?
        get() = context.getSystemService(LocationManager::class.java)

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun isLocationEnabled(): Boolean =
        locationManager?.isLocationEnabled == true

    @SuppressLint("MissingPermission")
    override fun observeConnectedWifi(): Flow<WifiConnectionState> = callbackFlow {
        val cm = connectivityManager
        val wm = wifiManager
        if (cm == null || wm == null) {
            trySend(WifiConnectionState.Unavailable("系统网络服务不可用"))
            close()
            return@callbackFlow
        }

        if (!wm.isWifiEnabled) {
            trySend(WifiConnectionState.WifiDisabled)
            close()
            return@callbackFlow
        }

        trySend(WifiConnectionState.Disconnected)

        val lock = Any()
        val activeWifiNetworks = LinkedHashMap<Network, ConnectedWifiInfo>()

        val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                val wifiInfo = networkCapabilities.transportInfo as? WifiInfo ?: return
                val mapped = wifiInfo.toConnectedWifiInfo()
                synchronized(lock) {
                    activeWifiNetworks[network] = mapped
                }
                trySend(WifiConnectionState.Connected(mapped))
            }

            override fun onLost(network: Network) {
                val remaining = synchronized(lock) {
                    activeWifiNetworks.remove(network)
                    activeWifiNetworks.values.lastOrNull()
                }
                if (remaining != null) {
                    trySend(WifiConnectionState.Connected(remaining))
                } else {
                    trySend(WifiConnectionState.Disconnected)
                }
            }
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        var registered = false
        try {
            cm.registerNetworkCallback(request, callback)
            registered = true
        } catch (e: SecurityException) {
            trySend(WifiConnectionState.Unavailable("权限不足：${e.localizedMessage ?: "SecurityException"}"))
            close()
            return@callbackFlow
        }

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.conflate()

    @SuppressLint("MissingPermission")
    override fun observeScanResults(): Flow<WifiScanSnapshot> = callbackFlow {
        val wm = wifiManager
        if (wm == null || !wm.isWifiEnabled || !hasFineLocationPermission() || !isLocationEnabled()) {
            trySend(WifiScanSnapshot())
            close()
            return@callbackFlow
        }

        fun emitCurrentResults() {
            val rawList = runCatching { wm.scanResults }.getOrDefault(emptyList())
            val entries = rawList.map { it.toRawWifiScanEntry() }
            val aps = buildWifiApList(entries)
            val throttleEnabled = runCatching { wm.isScanThrottleEnabled }.getOrNull()
            trySend(
                WifiScanSnapshot(
                    accessPoints = aps,
                    updatedAtMillis = System.currentTimeMillis(),
                    isScanThrottleEnabled = throttleEnabled,
                ),
            )
        }

        // Emit cached scan snapshot immediately upon subscription
        emitCurrentResults()

        val callback = object : WifiManager.ScanResultsCallback() {
            override fun onScanResultsAvailable() {
                emitCurrentResults()
            }
        }

        var registered = false
        try {
            wm.registerScanResultsCallback(callbackExecutor, callback)
            registered = true
        } catch (_: SecurityException) {
            trySend(WifiScanSnapshot())
            close()
            return@callbackFlow
        }

        awaitClose {
            if (registered) {
                runCatching { wm.unregisterScanResultsCallback(callback) }
            }
        }
    }.conflate()

    override fun triggerManualScan(): ManualScanResult {
        val wm = wifiManager ?: return ManualScanResult.UNAVAILABLE
        if (!wm.isWifiEnabled || !hasFineLocationPermission() || !isLocationEnabled()) {
            return ManualScanResult.UNAVAILABLE
        }
        return try {
            @Suppress("DEPRECATION")
            val accepted = wm.startScan()
            if (accepted) ManualScanResult.ACCEPTED else ManualScanResult.THROTTLED_OR_FAILED
        } catch (_: SecurityException) {
            ManualScanResult.UNAVAILABLE
        }
    }

    override fun getHardwareInfo(): WifiHardwareInfo {
        val wm = wifiManager ?: return WifiHardwareInfo()
        return runCatching {
            WifiHardwareInfo(
                supports24Ghz = wm.is24GHzBandSupported,
                supports5Ghz = wm.is5GHzBandSupported,
                supports6Ghz = wm.is6GHzBandSupported,
                supports60Ghz = wm.is60GHzBandSupported,
                supportsWifi6 = wm.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AX),
                supportsWifi7 = wm.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11BE),
                supportsRtt = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT),
                isScanThrottleEnabled = wm.isScanThrottleEnabled,
            )
        }.getOrDefault(WifiHardwareInfo())
    }
}

private fun WifiInfo.toConnectedWifiInfo(): ConnectedWifiInfo {
    val rawSsid = ssid
    val rawBssid = bssid
    val band = resolveWifiBand(frequency)
    val links = (affiliatedMloLinks.takeIf { it.isNotEmpty() } ?: associatedMloLinks)
        .map { it.toWifiMloLinkInfo() }

    return ConnectedWifiInfo(
        ssid = cleanConnectedSsid(rawSsid),
        bssid = normalizeBssid(rawBssid),
        rssiDbm = rssi,
        frequencyMhz = frequency,
        channel = convertFrequencyMhzToChannel(frequency),
        band = band,
        bandLabel = band.label,
        wifiStandardLabel = resolveWifiStandardLabel(wifiStandard),
        linkSpeedMbps = linkSpeed,
        txLinkSpeedMbps = txLinkSpeedMbps,
        rxLinkSpeedMbps = rxLinkSpeedMbps,
        maxSupportedTxLinkSpeedMbps = cleanPositiveSpeedMbps(maxSupportedTxLinkSpeedMbps),
        maxSupportedRxLinkSpeedMbps = cleanPositiveSpeedMbps(maxSupportedRxLinkSpeedMbps),
        securityTypeLabel = resolveWifiSecurityTypeLabel(currentSecurityType),
        mldMacAddress = normalizeBssid(apMldMacAddress?.toString()),
        affiliatedLinkCount = links.size,
        affiliatedLinks = links,
        apMloLinkId = apMloLinkId.takeIf { it != MloLink.INVALID_MLO_LINK_ID },
        isHiddenSsid = hiddenSSID,
        isLocationRedacted = isWifiLocationRedacted(rawSsid, rawBssid),
        supplicantStateLabel = supplicantState?.name,
        updatedAtMillis = System.currentTimeMillis(),
    )
}

private fun ScanResult.toRawWifiScanEntry(): RawWifiScanEntry = RawWifiScanEntry(
    ssidBytes = wifiSsid?.bytes,
    bssid = BSSID,
    rssiDbm = level,
    frequencyMhz = frequency,
    channelWidth = channelWidth,
    centerFreq0Mhz = centerFreq0,
    centerFreq1Mhz = centerFreq1,
    wifiStandard = wifiStandard,
    capabilities = capabilities,
    securityTypes = securityTypes,
    timestampMicros = timestamp,
    supports80211mc = is80211mcResponder,
    supports80211az = is80211azNtbResponder,
    isPasspointNetwork = isPasspointNetwork,
    isTwtResponder = isTwtResponder,
    mldMacAddress = apMldMacAddress?.toString(),
    apMloLinkId = apMloLinkId.takeIf { it != MloLink.INVALID_MLO_LINK_ID },
    affiliatedLinks = affiliatedMloLinks.map { it.toWifiMloLinkInfo() },
)

private fun MloLink.toWifiMloLinkInfo(): WifiMloLinkInfo = WifiMloLinkInfo(
    linkId = linkId,
    band = resolveWifiBandFromConstant(band),
    channel = channel.takeIf { it > 0 },
    apMacAddress = normalizeBssid(apMacAddress?.toString()),
    staMacAddress = normalizeBssid(staMacAddress?.toString()),
    rssiDbm = cleanValidRssi(rssi),
    txLinkSpeedMbps = cleanPositiveSpeedMbps(txLinkSpeedMbps),
    rxLinkSpeedMbps = cleanPositiveSpeedMbps(rxLinkSpeedMbps),
    stateLabel = resolveMloLinkStateLabel(state),
)
