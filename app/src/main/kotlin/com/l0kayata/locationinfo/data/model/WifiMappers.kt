package com.l0kayata.locationinfo.data.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

private const val REDACTED_BSSID = "02:00:00:00:00:00"
private const val UNKNOWN_SSID_SENTINEL = "<unknown ssid>"
private const val INVALID_RSSI_SENTINEL = -127

/**
 * Pure Kotlin raw representation of an Android ScanResult for deterministic unit testing.
 */
data class RawWifiScanEntry(
    val ssidBytes: ByteArray?,
    val bssid: String?,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channelWidth: Int,
    val centerFreq0Mhz: Int,
    val centerFreq1Mhz: Int,
    val wifiStandard: Int,
    val capabilities: String?,
    val securityTypes: IntArray,
    val timestampMicros: Long,
    val supports80211mc: Boolean,
    val supports80211az: Boolean,
    val isPasspointNetwork: Boolean,
    val isTwtResponder: Boolean,
    val mldMacAddress: String?,
    val apMloLinkId: Int?,
    val affiliatedLinks: List<WifiMloLinkInfo>,
)

/**
 * Resolves IEEE 802.11 frequency (MHz) to its operating band.
 */
fun resolveWifiBand(frequencyMhz: Int): WifiBand = when (frequencyMhz) {
    in 2400..2500 -> WifiBand.BAND_2_4_GHZ
    in 4900..5925 -> WifiBand.BAND_5_GHZ
    in 5926..7125 -> WifiBand.BAND_6_GHZ
    in 58320..70200 -> WifiBand.BAND_60_GHZ
    else -> WifiBand.UNKNOWN
}

/**
 * Resolves Android ScanResult.WIFI_BAND_* integer constant to [WifiBand].
 */
fun resolveWifiBandFromConstant(bandConstant: Int): WifiBand = when (bandConstant) {
    1 -> WifiBand.BAND_2_4_GHZ
    2 -> WifiBand.BAND_5_GHZ
    8 -> WifiBand.BAND_6_GHZ
    16 -> WifiBand.BAND_60_GHZ
    else -> WifiBand.UNKNOWN
}

/**
 * Converts a Wi-Fi center frequency (MHz) to its IEEE 802.11 channel number.
 */
fun convertFrequencyMhzToChannel(frequencyMhz: Int): Int? = when {
    frequencyMhz == 2484 -> 14
    frequencyMhz in 2412..2472 && (frequencyMhz - 2412) % 5 == 0 -> (frequencyMhz - 2412) / 5 + 1
    frequencyMhz in 5005..5925 && (frequencyMhz - 5000) % 5 == 0 -> (frequencyMhz - 5000) / 5
    frequencyMhz == 5935 -> 2
    frequencyMhz in 5955..7115 && (frequencyMhz - 5950) % 5 == 0 -> (frequencyMhz - 5950) / 5
    frequencyMhz in 58320..70200 && (frequencyMhz - 56160) % 2160 == 0 -> (frequencyMhz - 56160) / 2160
    else -> null
}

/**
 * Maps Android ScanResult.WIFI_STANDARD_* constants to readable labels.
 */
fun resolveWifiStandardLabel(standard: Int): String = when (standard) {
    8 -> "Wi-Fi 7 (11be)"
    6 -> "Wi-Fi 6 (11ax)"
    5 -> "Wi-Fi 5 (11ac)"
    4 -> "Wi-Fi 4 (11n)"
    7 -> "Wi-Fi 60G (11ad)"
    1 -> "Legacy (a/b/g)"
    else -> "未知"
}

/**
 * Compact Wi-Fi standard badge text suitable for list rows & overview summary.
 */
fun resolveWifiStandardShortLabel(standard: Int): String = when (standard) {
    8 -> "Wi-Fi 7"
    6 -> "Wi-Fi 6"
    5 -> "Wi-Fi 5"
    4 -> "Wi-Fi 4"
    7 -> "11ad"
    1 -> "Legacy"
    else -> "未知"
}

/**
 * Maps Android ScanResult.CHANNEL_WIDTH_* constants to human-readable width labels.
 */
fun resolveChannelWidthLabel(channelWidth: Int): String = when (channelWidth) {
    0 -> "20 MHz"
    1 -> "40 MHz"
    2 -> "80 MHz"
    3 -> "160 MHz"
    4 -> "80+80 MHz"
    5 -> "320 MHz"
    else -> "未知"
}

/**
 * Maps Android WifiInfo.SECURITY_TYPE_* constants to readable security protocol labels.
 */
fun resolveWifiSecurityTypeLabel(securityType: Int): String = when (securityType) {
    0 -> "Open"
    1 -> "WEP"
    2 -> "WPA/WPA2-PSK"
    3 -> "WPA/WPA2-EAP"
    4 -> "WPA3-SAE"
    5 -> "WPA3-Enterprise 192-bit"
    6 -> "OWE (Enhanced Open)"
    7 -> "WAPI-PSK"
    8 -> "WAPI-CERT"
    9 -> "WPA3-Enterprise"
    10 -> "OSEN"
    11 -> "Passpoint R1/R2"
    12 -> "Passpoint R3"
    13 -> "DPP (Easy Connect)"
    else -> "未知"
}

/**
 * Maps Android MloLink.MLO_LINK_STATE_* constants to readable labels.
 */
fun resolveMloLinkStateLabel(state: Int): String = when (state) {
    3 -> "ACTIVE"
    2 -> "IDLE"
    1 -> "UNASSOCIATED"
    0 -> "INVALID"
    else -> "UNKNOWN($state)"
}

/**
 * Cleans a raw SSID string returned by WifiInfo.getSSID().
 * Strips surrounding quotes and converts `<unknown ssid>` or blank to null.
 */
fun cleanConnectedSsid(rawSsid: String?): String? {
    if (rawSsid == null) return null
    val trimmed = rawSsid.trim()
    if (trimmed.isEmpty() || trimmed.equals(UNKNOWN_SSID_SENTINEL, ignoreCase = true)) {
        return null
    }
    val unquoted = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
        trimmed.substring(1, trimmed.length - 1)
    } else {
        trimmed
    }
    return unquoted.takeIf { it.isNotEmpty() }
}

/**
 * Decodes raw bytes from ScanResult.wifiSsid.bytes into a displayable SSID string.
 * Returns empty string for hidden SSIDs; falls back to hex notation for non-UTF-8 SSIDs.
 */
fun decodeWifiSsidBytes(bytes: ByteArray?): String {
    if (bytes == null || bytes.isEmpty()) return ""
    return try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
        if (decoded.any { it == '\u0000' }) {
            formatHexSsid(bytes)
        } else {
            decoded
        }
    } catch (_: CharacterCodingException) {
        formatHexSsid(bytes)
    }
}

private fun formatHexSsid(bytes: ByteArray): String = buildString(2 + bytes.size * 2) {
    append("0x")
    for (b in bytes) {
        append(String.format(Locale.US, "%02X", b))
    }
}

/**
 * Normalizes a BSSID/MAC address string to uppercase colon-separated form.
 * Returns null if blank or equal to Android's redacted placeholder `02:00:00:00:00:00`.
 */
fun normalizeBssid(rawBssid: String?): String? {
    val trimmed = rawBssid?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.equals(REDACTED_BSSID, ignoreCase = true)) return null
    return trimmed.uppercase(Locale.US)
}

fun isWifiLocationRedacted(rawSsid: String?, rawBssid: String?): Boolean {
    val ssidRedacted = rawSsid != null && rawSsid.trim().equals(UNKNOWN_SSID_SENTINEL, ignoreCase = true)
    val bssidRedacted = rawBssid != null && rawBssid.trim().equals(REDACTED_BSSID, ignoreCase = true)
    return ssidRedacted || bssidRedacted
}

fun cleanValidRssi(rssiDbm: Int): Int? =
    rssiDbm.takeIf { it > INVALID_RSSI_SENTINEL && it <= 0 }

fun cleanPositiveSpeedMbps(speedMbps: Int): Int? =
    speedMbps.takeIf { it > 0 }

/**
 * Deduplicates and maps raw scan entries into collision-proof [WifiApInfo] snapshots.
 * When duplicate normalized BSSIDs appear in a single scan frame, retains the fresher / stronger entry.
 */
fun buildWifiApList(rawEntries: List<RawWifiScanEntry>): List<WifiApInfo> {
    if (rawEntries.isEmpty()) return emptyList()

    val byBssid = LinkedHashMap<String, RawWifiScanEntry>(rawEntries.size)
    val blankBssidEntries = mutableListOf<RawWifiScanEntry>()

    for (entry in rawEntries) {
        val normalized = normalizeBssid(entry.bssid)
        if (normalized == null) {
            blankBssidEntries.add(entry)
        } else {
            val existing = byBssid[normalized]
            if (existing == null || isBetterScanEntry(candidate = entry, existing = existing)) {
                byBssid[normalized] = entry
            }
        }
    }

    val result = ArrayList<WifiApInfo>(byBssid.size + blankBssidEntries.size)
    for ((normalizedBssid, entry) in byBssid) {
        result.add(entry.toWifiApInfo(apKey = normalizedBssid, normalizedBssid = normalizedBssid))
    }
    blankBssidEntries.forEachIndexed { index, entry ->
        val fallbackBssid = entry.bssid?.trim()?.uppercase(Locale.US).orEmpty()
        result.add(
            entry.toWifiApInfo(
                apKey = "unknown:${entry.frequencyMhz}:$index",
                normalizedBssid = fallbackBssid,
            ),
        )
    }

    return result
}

private fun isBetterScanEntry(candidate: RawWifiScanEntry, existing: RawWifiScanEntry): Boolean =
    when {
        candidate.timestampMicros != existing.timestampMicros ->
            candidate.timestampMicros > existing.timestampMicros
        else -> candidate.rssiDbm > existing.rssiDbm
    }

private fun RawWifiScanEntry.toWifiApInfo(
    apKey: String,
    normalizedBssid: String,
): WifiApInfo {
    val band = resolveWifiBand(frequencyMhz)
    val channel = convertFrequencyMhzToChannel(frequencyMhz)
    val securityLabels = securityTypes
        .distinct()
        .map(::resolveWifiSecurityTypeLabel)
        .filter { it != "未知" }

    return WifiApInfo(
        apKey = apKey,
        ssid = decodeWifiSsidBytes(ssidBytes),
        bssid = normalizedBssid,
        rssiDbm = rssiDbm,
        frequencyMhz = frequencyMhz,
        channel = channel,
        band = band,
        bandLabel = band.label,
        channelWidthLabel = resolveChannelWidthLabel(channelWidth),
        centerFreq0Mhz = centerFreq0Mhz.takeIf { it > 0 && it != frequencyMhz },
        centerFreq1Mhz = centerFreq1Mhz.takeIf { it > 0 },
        wifiStandardLabel = resolveWifiStandardShortLabel(wifiStandard),
        capabilities = capabilities.orEmpty(),
        securityTypeLabels = securityLabels,
        timestampMicros = timestampMicros,
        supports80211mc = supports80211mc,
        supports80211az = supports80211az,
        isPasspointNetwork = isPasspointNetwork,
        isTwtResponder = isTwtResponder,
        mldMacAddress = normalizeBssid(mldMacAddress),
        apMloLinkId = apMloLinkId,
        affiliatedLinks = affiliatedLinks,
    )
}

/**
 * Formats connected Wi-Fi summary for Overview card:
 * e.g. "Lab-5G · Wi-Fi 6 · -54 dBm"
 */
fun formatConnectedWifiSummary(info: ConnectedWifiInfo): String {
    val name = when {
        !info.ssid.isNullOrBlank() -> info.ssid
        info.isHiddenSsid -> "<隐藏 SSID>"
        info.isLocationRedacted -> "<需要位置权限>"
        else -> "<未知 SSID>"
    }
    val parts = buildList {
        add(name)
        if (info.wifiStandardLabel != "未知") {
            add(info.wifiStandardLabel.substringBefore(" ("))
        }
        if (info.rssiDbm > INVALID_RSSI_SENTINEL) {
            add("${info.rssiDbm} dBm")
        }
    }
    return parts.joinToString(" · ")
}

fun formatFrequencyChannel(frequencyMhz: Int, channel: Int?): String {
    if (frequencyMhz <= 0) return "—"
    return if (channel != null) {
        "$frequencyMhz MHz (CH $channel)"
    } else {
        "$frequencyMhz MHz"
    }
}

fun formatLinkSpeed(speedMbps: Int): String =
    if (speedMbps > 0) "$speedMbps Mbps" else "—"

fun formatTxRxSpeed(txMbps: Int, rxMbps: Int): String {
    val tx = if (txMbps > 0) "$txMbps" else "—"
    val rx = if (rxMbps > 0) "$rxMbps" else "—"
    return "TX $tx / RX $rx Mbps"
}
