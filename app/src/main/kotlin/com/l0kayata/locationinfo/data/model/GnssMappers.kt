package com.l0kayata.locationinfo.data.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class RawSatelliteEntry(
    val constellationType: Int,
    val svid: Int,
    val cn0DbHz: Float,
    val basebandCn0DbHz: Float?,
    val elevationDegrees: Float,
    val azimuthDegrees: Float,
    val carrierFrequencyHz: Float?,
    val hasEphemeris: Boolean,
    val hasAlmanac: Boolean,
    val usedInFix: Boolean,
)

/**
 * Maps raw GnssStatus entries to collision-proof [SatelliteSignalInfo] list.
 *
 * Key format: "{constellation}:{svid}:{carrierFrequencyKhz ?: "null"}:{occurrenceIndex}"
 * guarantees LazyColumn key uniqueness across dual/multi-frequency signals and duplicate HAL entries.
 */
fun buildSatelliteSignals(rawEntries: List<RawSatelliteEntry>): List<SatelliteSignalInfo> {
    if (rawEntries.isEmpty()) return emptyList()

    val occurrenceCounter = HashMap<String, Int>(rawEntries.size)
    return rawEntries.map { entry ->
        val constellation = GnssConstellation.fromType(entry.constellationType)
        val freqKhz = entry.carrierFrequencyHz
            ?.takeIf { it.isFinite() && it > 0f }
            ?.let { (it / 1_000f).roundToLong() }
        val baseKey = "${entry.constellationType}:${entry.svid}:${freqKhz ?: "null"}"
        val occurrenceIndex = occurrenceCounter.getOrDefault(baseKey, 0)
        occurrenceCounter[baseKey] = occurrenceIndex + 1

        SatelliteSignalInfo(
            signalKey = "$baseKey:$occurrenceIndex",
            constellationType = entry.constellationType,
            constellation = constellation,
            svid = entry.svid,
            cn0DbHz = entry.cn0DbHz,
            basebandCn0DbHz = entry.basebandCn0DbHz,
            elevationDegrees = entry.elevationDegrees,
            azimuthDegrees = entry.azimuthDegrees,
            carrierFrequencyHz = entry.carrierFrequencyHz?.takeIf { it.isFinite() && it > 0f },
            frequencyBandLabel = resolveFrequencyBandLabel(
                constellation = constellation,
                carrierFrequencyHz = entry.carrierFrequencyHz,
            ),
            hasEphemeris = entry.hasEphemeris,
            hasAlmanac = entry.hasAlmanac,
            usedInFix = entry.usedInFix,
        )
    }
}

/**
 * Resolves a standard GNSS carrier frequency (Hz) to a human-readable band label
 * (e.g., L1, L5, B1I, B1C, B2a, E1, E5a, G1). Falls back to formatted MHz when unknown.
 */
fun resolveFrequencyBandLabel(
    constellation: GnssConstellation,
    carrierFrequencyHz: Float?,
): String? {
    val freqHz = carrierFrequencyHz?.takeIf { it.isFinite() && it > 0f } ?: return null
    val freqMhz = freqHz / 1_000_000.0

    val band = when (constellation) {
        GnssConstellation.GPS,
        GnssConstellation.QZSS,
        GnssConstellation.SBAS,
        -> when {
            freqMhz.near(1575.42, 12.0) -> "L1"
            freqMhz.near(1227.60, 12.0) -> "L2"
            freqMhz.near(1176.45, 12.0) -> "L5"
            else -> null
        }

        GnssConstellation.BEIDOU -> when {
            freqMhz.near(1561.098, 5.0) -> "B1I"
            freqMhz.near(1575.42, 5.0) -> "B1C"
            freqMhz.near(1176.45, 12.0) -> "B2a"
            freqMhz.near(1207.14, 12.0) -> "B2b"
            freqMhz.near(1268.52, 12.0) -> "B3I"
            else -> null
        }

        GnssConstellation.GLONASS -> when {
            freqMhz in 1592.0..1612.0 -> "G1"
            freqMhz in 1237.0..1258.0 -> "G2"
            freqMhz.near(1202.025, 10.0) -> "G3"
            else -> null
        }

        GnssConstellation.GALILEO -> when {
            freqMhz.near(1575.42, 12.0) -> "E1"
            freqMhz.near(1176.45, 12.0) -> "E5a"
            freqMhz.near(1207.14, 12.0) -> "E5b"
            freqMhz.near(1191.795, 10.0) -> "E5"
            freqMhz.near(1278.75, 12.0) -> "E6"
            else -> null
        }

        GnssConstellation.IRNSS -> when {
            freqMhz.near(1176.45, 12.0) -> "L5"
            freqMhz.near(2492.028, 15.0) -> "S"
            freqMhz.near(1575.42, 12.0) -> "L1"
            else -> null
        }

        GnssConstellation.UNKNOWN -> null
    }

    return band ?: String.format(Locale.US, "%.2f MHz", freqMhz)
}

private fun Double.near(target: Double, tolerance: Double): Boolean = abs(this - target) <= tolerance

/**
 * Parses a raw NMEA 0183 sentence such as "$GNGGA,..." into a structured [NmeaRecord].
 */
fun parseNmeaRecord(
    id: Long,
    message: String,
    timestampMillis: Long,
): NmeaRecord {
    val trimmed = message.trim()
    val header = trimmed.substringBefore(',')
    val cleanHeader = header.removePrefix("$").removePrefix("!").uppercase(Locale.US)

    val (talkerId, sentenceType) = when {
        cleanHeader.startsWith("P") && cleanHeader.length >= 5 ->
            cleanHeader.substring(0, 4) to cleanHeader.substring(4)
        cleanHeader.length >= 5 -> cleanHeader.substring(0, 2) to cleanHeader.substring(2)
        cleanHeader.length in 3..4 -> cleanHeader.take(1) to cleanHeader.drop(1)
        cleanHeader.isNotEmpty() -> "" to cleanHeader
        else -> "" to "OTHER"
    }

    return NmeaRecord(
        id = id,
        timestampMillis = timestampMillis,
        rawMessage = trimmed,
        talkerId = talkerId,
        sentenceType = sentenceType,
    )
}

fun formatCoordinateSummary(location: LocationSnapshot): String =
    String.format(
        Locale.US,
        "%.6f, %.6f",
        location.latitude,
        location.longitude,
    )

fun formatLocationWithAccuracy(location: LocationSnapshot): String {
    val coords = formatCoordinateSummary(location)
    val acc = location.accuracyMeters?.let { String.format(Locale.US, " ±%.1fm", it) }.orEmpty()
    return "$coords$acc"
}

fun formatDistanceMeters(meters: Float): String = when {
    !meters.isFinite() -> "—"
    meters >= 1_000f -> String.format(Locale.US, "%.2f km", meters / 1_000f)
    meters >= 100f -> String.format(Locale.US, "%.1f m", meters)
    else -> String.format(Locale.US, "%.2f m", meters)
}

fun formatCarrierFrequencyMhz(carrierFrequencyHz: Float?): String? {
    val hz = carrierFrequencyHz?.takeIf { it.isFinite() && it > 0f } ?: return null
    return String.format(Locale.US, "%.3f MHz", hz / 1_000_000.0)
}

/**
 * Formats android.location.GnssMeasurement state bitmask into compact readable tags.
 */
fun formatGnssMeasurementState(state: Int): String {
    if (state == 0) return "UNKNOWN"
    val flags = buildList {
        if ((state and (1 shl 0)) != 0) add("CODE_LOCK")
        if ((state and (1 shl 1)) != 0) add("BIT_SYNC")
        if ((state and (1 shl 2)) != 0) add("SUBFRAME_SYNC")
        if ((state and (1 shl 3)) != 0) add("TOW_DECODED")
        if ((state and (1 shl 4)) != 0) add("MSEC_AMBIG")
        if ((state and (1 shl 5)) != 0) add("SYMBOL_SYNC")
        if ((state and (1 shl 6)) != 0) add("GLO_STR_SYNC")
        if ((state and (1 shl 7)) != 0) add("GLO_TOD_DEC")
        if ((state and (1 shl 8)) != 0) add("BDS_D2_BIT")
        if ((state and (1 shl 9)) != 0) add("BDS_D2_SUB")
        if ((state and (1 shl 10)) != 0) add("GAL_E1BC_LOCK")
        if ((state and (1 shl 11)) != 0) add("GAL_E1C_2ND")
        if ((state and (1 shl 12)) != 0) add("GAL_E1B_PAGE")
        if ((state and (1 shl 13)) != 0) add("SBAS_SYNC")
        if ((state and (1 shl 14)) != 0) add("TOW_KNOWN")
        if ((state and (1 shl 15)) != 0) add("GLO_TOD_KNOWN")
        if ((state and (1 shl 16)) != 0) add("2ND_CODE_LOCK")
    }
    return if (flags.isEmpty()) "0x${state.toString(16)}" else flags.joinToString(" | ")
}

/**
 * Formats android.location.GnssMeasurement accumulatedDeltaRangeState bitmask.
 */
fun formatAdrState(state: Int): String {
    if (state == 0) return "UNKNOWN"
    val flags = buildList {
        if ((state and (1 shl 0)) != 0) add("VALID")
        if ((state and (1 shl 1)) != 0) add("RESET")
        if ((state and (1 shl 2)) != 0) add("CYCLE_SLIP")
        if ((state and (1 shl 3)) != 0) add("HALF_CYCLE_RES")
        if ((state and (1 shl 4)) != 0) add("HALF_CYCLE_REP")
    }
    return if (flags.isEmpty()) "0x${state.toString(16)}" else flags.joinToString(" | ")
}

fun formatMultipathIndicator(indicator: Int): String = when (indicator) {
    0 -> "UNKNOWN"
    1 -> "DETECTED"
    2 -> "NOT_DETECTED"
    else -> "CODE($indicator)"
}
