package com.l0kayata.locationinfo.data.model

import androidx.compose.runtime.Immutable

@Immutable
enum class LocationSourceType(
    val isPrimaryDefault: Boolean,
) {
    FRAMEWORK_GPS(isPrimaryDefault = true),
    FRAMEWORK_FUSED(isPrimaryDefault = true),
    GMS_FUSED(isPrimaryDefault = true),
    FRAMEWORK_NETWORK(isPrimaryDefault = false),
    FRAMEWORK_PASSIVE(isPrimaryDefault = false);

    companion object {
        val defaultEnabled: Set<LocationSourceType> = entries
            .filter { it.isPrimaryDefault }
            .toSet()

        val secondarySources: List<LocationSourceType> = entries
            .filterNot { it.isPrimaryDefault }
    }
}

@Immutable
sealed interface ProviderState {
    data object Idle : ProviderState
    data object Searching : ProviderState
    data class Active(val location: LocationSnapshot) : ProviderState
    data class Unavailable(val reason: String) : ProviderState
}

@Immutable
data class LocationSnapshot(
    val source: LocationSourceType,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val mslAltitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val timeMillis: Long = 0L,
    val elapsedRealtimeNanos: Long = 0L,
    val isMock: Boolean = false,
    val extrasSummary: Map<String, String> = emptyMap(),
)

/**
 * Matches android.location.GnssStatus.CONSTELLATION_* integer values so models
 * and mappers remain pure and testable on JVM without Android runtime stubs.
 */
@Immutable
enum class GnssConstellation(
    val typeId: Int,
    val shortName: String,
    val displayName: String,
) {
    GPS(typeId = 1, shortName = "GPS", displayName = "GPS"),
    BEIDOU(typeId = 5, shortName = "BDS", displayName = "BeiDou"),
    GLONASS(typeId = 3, shortName = "GLO", displayName = "GLONASS"),
    GALILEO(typeId = 6, shortName = "GAL", displayName = "Galileo"),
    QZSS(typeId = 4, shortName = "QZSS", displayName = "QZSS"),
    IRNSS(typeId = 7, shortName = "NavIC", displayName = "NavIC"),
    SBAS(typeId = 2, shortName = "SBAS", displayName = "SBAS"),
    UNKNOWN(typeId = 0, shortName = "UNK", displayName = "Unknown");

    companion object {
        fun fromType(typeId: Int): GnssConstellation =
            entries.firstOrNull { it.typeId == typeId } ?: UNKNOWN
    }
}

@Immutable
data class SatellitePhysicalId(
    val constellationType: Int,
    val svid: Int,
)

@Immutable
data class SatelliteSignalInfo(
    val signalKey: String,
    val constellationType: Int,
    val constellation: GnssConstellation,
    val svid: Int,
    val cn0DbHz: Float,
    val basebandCn0DbHz: Float? = null,
    val elevationDegrees: Float,
    val azimuthDegrees: Float,
    val carrierFrequencyHz: Float? = null,
    val frequencyBandLabel: String? = null,
    val hasEphemeris: Boolean = false,
    val hasAlmanac: Boolean = false,
    val usedInFix: Boolean = false,
) {
    val physicalId: SatellitePhysicalId
        get() = SatellitePhysicalId(constellationType = constellationType, svid = svid)
}

@Immutable
data class GnssStatusSnapshot(
    val isStarted: Boolean = false,
    val ttffMillis: Int? = null,
    val signals: List<SatelliteSignalInfo> = emptyList(),
    val updatedAtMillis: Long? = null,
) {
    val trackedSignalCount: Int
        get() = signals.size

    val visiblePhysicalSatelliteCount: Int
        get() = signals.asSequence().map { it.physicalId }.distinct().count()

    val usedPhysicalSatelliteCount: Int
        get() = signals.asSequence().filter { it.usedInFix }.map { it.physicalId }.distinct().count()
}

@Immutable
enum class CapabilitySupport {
    SUPPORTED,
    UNSUPPORTED,
    UNKNOWN,
}

@Immutable
data class GnssHardwareInfo(
    val hardwareModelName: String? = null,
    val yearOfHardware: Int = 0,
    val hasMeasurements: Boolean = false,
    val hasNavigationMessages: Boolean = false,
    val hasGnssAntennaInfo: Boolean = false,
    val hasSatellitePvt: Boolean = false,
    val hasMeasurementCorrections: Boolean = false,
    val hasScheduling: Boolean = false,
    val hasLowPowerMode: Boolean = false,
    val accumulatedDeltaRangeSupport: CapabilitySupport = CapabilitySupport.UNKNOWN,
    val supportedSignalTypes: List<String> = emptyList(),
)

@Immutable
data class NmeaRecord(
    val id: Long,
    val timestampMillis: Long,
    val rawMessage: String,
    val talkerId: String,
    val sentenceType: String,
)

@Immutable
data class GnssClockSnapshot(
    val timeNanos: Long,
    val fullBiasNanos: Long? = null,
    val biasNanos: Double? = null,
    val biasUncertaintyNanos: Double? = null,
    val driftNanosPerSecond: Double? = null,
    val driftUncertaintyNanosPerSecond: Double? = null,
    val hardwareClockDiscontinuityCount: Int = 0,
    val leapSecond: Int? = null,
    val timeUncertaintyNanos: Double? = null,
    val elapsedRealtimeNanos: Long? = null,
)

@Immutable
data class RawMeasurementItem(
    val measurementKey: String,
    val constellationType: Int,
    val constellation: GnssConstellation,
    val svid: Int,
    val codeType: String? = null,
    val cn0DbHz: Double,
    val basebandCn0DbHz: Double? = null,
    val carrierFrequencyHz: Float? = null,
    val frequencyBandLabel: String? = null,
    val pseudorangeRateMps: Double,
    val pseudorangeRateUncertaintyMps: Double,
    val accumulatedDeltaRangeState: Int,
    val accumulatedDeltaRangeMeters: Double,
    val accumulatedDeltaRangeUncertaintyMeters: Double,
    val state: Int,
    val receivedSvTimeNanos: Long,
    val receivedSvTimeUncertaintyNanos: Long,
    val multipathIndicator: Int,
    val snrInDb: Double? = null,
    val timeOffsetNanos: Double,
)

@Immutable
data class GnssAgcInfo(
    val agcKey: String,
    val constellationType: Int,
    val constellation: GnssConstellation,
    val carrierFrequencyHz: Long,
    val levelDb: Double,
)

@Immutable
data class RawMeasurementSnapshot(
    val clock: GnssClockSnapshot? = null,
    val measurements: List<RawMeasurementItem> = emptyList(),
    val agcList: List<GnssAgcInfo> = emptyList(),
    val updatedAtMillis: Long? = null,
)
