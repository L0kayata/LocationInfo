package com.l0kayata.locationinfo.data.model

import androidx.compose.runtime.Immutable

@Immutable
enum class WifiBand(
    val label: String,
    val shortLabel: String,
) {
    BAND_2_4_GHZ(label = "2.4 GHz", shortLabel = "2.4G"),
    BAND_5_GHZ(label = "5 GHz", shortLabel = "5G"),
    BAND_6_GHZ(label = "6 GHz", shortLabel = "6G"),
    BAND_60_GHZ(label = "60 GHz", shortLabel = "60G"),
    UNKNOWN(label = "未知", shortLabel = "未知"),
}

@Immutable
data class WifiMloLinkInfo(
    val linkId: Int,
    val band: WifiBand,
    val channel: Int? = null,
    val apMacAddress: String? = null,
    val staMacAddress: String? = null,
    val rssiDbm: Int? = null,
    val txLinkSpeedMbps: Int? = null,
    val rxLinkSpeedMbps: Int? = null,
    val stateLabel: String = "UNKNOWN",
)

@Immutable
data class ConnectedWifiInfo(
    val ssid: String? = null,
    val bssid: String? = null,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int? = null,
    val band: WifiBand = WifiBand.UNKNOWN,
    val bandLabel: String = band.label,
    val wifiStandardLabel: String = "未知",
    val linkSpeedMbps: Int = -1,
    val txLinkSpeedMbps: Int = -1,
    val rxLinkSpeedMbps: Int = -1,
    val maxSupportedTxLinkSpeedMbps: Int? = null,
    val maxSupportedRxLinkSpeedMbps: Int? = null,
    val securityTypeLabel: String = "未知",
    val mldMacAddress: String? = null,
    val affiliatedLinkCount: Int = 0,
    val affiliatedLinks: List<WifiMloLinkInfo> = emptyList(),
    val apMloLinkId: Int? = null,
    val isHiddenSsid: Boolean = false,
    val isLocationRedacted: Boolean = false,
    val supplicantStateLabel: String? = null,
    val updatedAtMillis: Long = 0L,
)

@Immutable
sealed interface WifiConnectionState {
    data object Paused : WifiConnectionState
    data object WifiDisabled : WifiConnectionState
    data object Disconnected : WifiConnectionState
    data class Connected(val info: ConnectedWifiInfo) : WifiConnectionState
    data class Unavailable(val reason: String) : WifiConnectionState
}

@Immutable
data class WifiApInfo(
    val apKey: String,
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int? = null,
    val band: WifiBand = WifiBand.UNKNOWN,
    val bandLabel: String = band.label,
    val channelWidthLabel: String = "20 MHz",
    val centerFreq0Mhz: Int? = null,
    val centerFreq1Mhz: Int? = null,
    val wifiStandardLabel: String = "未知",
    val capabilities: String = "",
    val securityTypeLabels: List<String> = emptyList(),
    val timestampMicros: Long = 0L,
    val supports80211mc: Boolean = false,
    val supports80211az: Boolean = false,
    val isPasspointNetwork: Boolean = false,
    val isTwtResponder: Boolean = false,
    val mldMacAddress: String? = null,
    val apMloLinkId: Int? = null,
    val affiliatedLinks: List<WifiMloLinkInfo> = emptyList(),
)

@Immutable
enum class WifiScanTriggerStatus {
    IDLE,
    SCANNING,
    THROTTLED,
    UNAVAILABLE,
}

@Immutable
data class WifiScanState(
    val accessPoints: List<WifiApInfo> = emptyList(),
    val lastScanUpdatedAtMillis: Long? = null,
    val isScanThrottleEnabled: Boolean? = null,
    val triggerStatus: WifiScanTriggerStatus = WifiScanTriggerStatus.IDLE,
    val unavailableReason: String? = null,
)

@Immutable
data class WifiHardwareInfo(
    val supports24Ghz: Boolean = false,
    val supports5Ghz: Boolean = false,
    val supports6Ghz: Boolean = false,
    val supports60Ghz: Boolean = false,
    val supportsWifi6: Boolean = false,
    val supportsWifi7: Boolean = false,
    val supportsRtt: Boolean = false,
    val isScanThrottleEnabled: Boolean? = null,
)
