package com.l0kayata.locationinfo.data.source

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssCapabilities
import android.location.GnssClock
import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.location.OnNmeaMessageListener
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.l0kayata.locationinfo.data.model.CapabilitySupport
import com.l0kayata.locationinfo.data.model.GnssAgcInfo
import com.l0kayata.locationinfo.data.model.GnssClockSnapshot
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.RawMeasurementItem
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.RawSatelliteEntry
import com.l0kayata.locationinfo.data.model.buildSatelliteSignals
import com.l0kayata.locationinfo.data.model.parseNmeaRecord
import com.l0kayata.locationinfo.data.model.resolveFrequencyBandLabel
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

interface FrameworkLocationDataSource {
    fun observeProvider(source: LocationSourceType): Flow<ProviderState>
    fun observeGnssStatus(): Flow<GnssStatusSnapshot>
    fun observeNmea(): Flow<NmeaRecord>
    fun observeRawMeasurements(): Flow<RawMeasurementSnapshot>
    fun getHardwareInfo(): GnssHardwareInfo
}

class AndroidLocationDataSource(
    private val context: Context,
    private val callbackExecutor: Executor = Dispatchers.Default.asExecutor(),
) : FrameworkLocationDataSource {

    private val locationManager: LocationManager?
        get() = context.getSystemService(LocationManager::class.java)

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override fun observeProvider(source: LocationSourceType): Flow<ProviderState> = callbackFlow {
        val providerName = source.toFrameworkProviderName()
        if (providerName == null) {
            trySend(ProviderState.Unavailable("非 Framework 定位源"))
            close()
            return@callbackFlow
        }

        val manager = locationManager
        if (manager == null) {
            trySend(ProviderState.Unavailable("LocationManager 服务不可用"))
            close()
            return@callbackFlow
        }

        if (!hasFineLocationPermission()) {
            trySend(ProviderState.Unavailable("缺少精确位置权限"))
            close()
            return@callbackFlow
        }

        if (!manager.hasProvider(providerName)) {
            trySend(ProviderState.Unavailable("设备不支持 $providerName"))
            close()
            return@callbackFlow
        }

        if (!manager.isLocationEnabled) {
            trySend(ProviderState.Unavailable("系统位置服务已关闭"))
            close()
            return@callbackFlow
        }

        if (!manager.isProviderEnabled(providerName)) {
            trySend(ProviderState.Unavailable("Provider 已禁用"))
        } else {
            trySend(ProviderState.Searching)
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(ProviderState.Active(location.toLocationSnapshot(source)))
            }

            override fun onProviderDisabled(provider: String) {
                trySend(ProviderState.Unavailable("Provider 已禁用"))
            }

            override fun onProviderEnabled(provider: String) {
                trySend(ProviderState.Searching)
            }
        }

        val request = buildLocationRequest(source)
        var registered = false
        try {
            manager.requestLocationUpdates(providerName, request, callbackExecutor, listener)
            registered = true
        } catch (e: SecurityException) {
            trySend(ProviderState.Unavailable("权限不足：${e.localizedMessage ?: "SecurityException"}"))
            close()
            return@callbackFlow
        } catch (e: IllegalArgumentException) {
            trySend(ProviderState.Unavailable("Provider 不可用：${e.localizedMessage ?: providerName}"))
            close()
            return@callbackFlow
        }

        awaitClose {
            if (registered) {
                runCatching { manager.removeUpdates(listener) }
            }
        }
    }.conflate()

    @SuppressLint("MissingPermission")
    override fun observeGnssStatus(): Flow<GnssStatusSnapshot> = callbackFlow {
        val manager = locationManager
        if (manager == null || !hasFineLocationPermission() || !manager.isLocationEnabled) {
            trySend(GnssStatusSnapshot())
            close()
            return@callbackFlow
        }

        val lock = Any()
        var currentSnapshot = GnssStatusSnapshot()

        val callback = object : GnssStatus.Callback() {
            override fun onStarted() {
                val updated = synchronized(lock) {
                    currentSnapshot = currentSnapshot.copy(
                        isStarted = true,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    currentSnapshot
                }
                trySend(updated)
            }

            override fun onStopped() {
                val updated = synchronized(lock) {
                    currentSnapshot = currentSnapshot.copy(
                        isStarted = false,
                        signals = emptyList(),
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    currentSnapshot
                }
                trySend(updated)
            }

            override fun onFirstFix(ttffMillis: Int) {
                val updated = synchronized(lock) {
                    currentSnapshot = currentSnapshot.copy(
                        isStarted = true,
                        ttffMillis = ttffMillis,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    currentSnapshot
                }
                trySend(updated)
            }

            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val entries = List(status.satelliteCount) { index ->
                    RawSatelliteEntry(
                        constellationType = status.getConstellationType(index),
                        svid = status.getSvid(index),
                        cn0DbHz = status.getCn0DbHz(index),
                        basebandCn0DbHz = if (status.hasBasebandCn0DbHz(index)) {
                            status.getBasebandCn0DbHz(index)
                        } else {
                            null
                        },
                        elevationDegrees = status.getElevationDegrees(index),
                        azimuthDegrees = status.getAzimuthDegrees(index),
                        carrierFrequencyHz = if (status.hasCarrierFrequencyHz(index)) {
                            status.getCarrierFrequencyHz(index)
                        } else {
                            null
                        },
                        hasEphemeris = status.hasEphemerisData(index),
                        hasAlmanac = status.hasAlmanacData(index),
                        usedInFix = status.usedInFix(index),
                    )
                }
                val signals = buildSatelliteSignals(entries)
                val updated = synchronized(lock) {
                    currentSnapshot = currentSnapshot.copy(
                        isStarted = true,
                        signals = signals,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    currentSnapshot
                }
                trySend(updated)
            }
        }

        val registered = try {
            manager.registerGnssStatusCallback(callbackExecutor, callback)
        } catch (_: SecurityException) {
            false
        }

        if (!registered) {
            trySend(GnssStatusSnapshot())
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { manager.unregisterGnssStatusCallback(callback) }
        }
    }.conflate()

    @SuppressLint("MissingPermission")
    override fun observeNmea(): Flow<NmeaRecord> = callbackFlow {
        val manager = locationManager
        if (manager == null || !hasFineLocationPermission() || !manager.isLocationEnabled) {
            close()
            return@callbackFlow
        }

        val sequence = AtomicLong(0L)
        val listener = OnNmeaMessageListener { message, timestamp ->
            if (message.isNotBlank()) {
                val record = parseNmeaRecord(
                    id = sequence.incrementAndGet(),
                    message = message,
                    timestampMillis = timestamp,
                )
                trySend(record)
            }
        }

        val registered = try {
            manager.addNmeaListener(callbackExecutor, listener)
        } catch (_: SecurityException) {
            false
        }

        if (!registered) {
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { manager.removeNmeaListener(listener) }
        }
    }.buffer(capacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @SuppressLint("MissingPermission")
    override fun observeRawMeasurements(): Flow<RawMeasurementSnapshot> = callbackFlow {
        val manager = locationManager
        if (manager == null || !hasFineLocationPermission() || !manager.isLocationEnabled) {
            trySend(RawMeasurementSnapshot())
            close()
            return@callbackFlow
        }

        val callback = object : GnssMeasurementsEvent.Callback() {
            override fun onGnssMeasurementsReceived(eventArgs: GnssMeasurementsEvent) {
                trySend(eventArgs.toRawMeasurementSnapshot())
            }
        }

        val registered = try {
            manager.registerGnssMeasurementsCallback(callbackExecutor, callback)
        } catch (_: SecurityException) {
            false
        }

        if (!registered) {
            trySend(RawMeasurementSnapshot())
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { manager.unregisterGnssMeasurementsCallback(callback) }
        }
    }.conflate()

    override fun getHardwareInfo(): GnssHardwareInfo {
        val manager = locationManager ?: return GnssHardwareInfo()
        return runCatching {
            val caps = manager.gnssCapabilities
            val signalTypes = caps.gnssSignalTypes.map { signalType ->
                val constellation = GnssConstellation.fromType(signalType.constellationType)
                val band = resolveFrequencyBandLabel(
                    constellation = constellation,
                    carrierFrequencyHz = signalType.carrierFrequencyHz.toFloat(),
                )
                listOfNotNull(
                    constellation.shortName,
                    band,
                    signalType.codeType.takeIf { it.isNotBlank() },
                ).joinToString(" ")
            }.distinct()

            GnssHardwareInfo(
                hardwareModelName = manager.gnssHardwareModelName?.takeIf { it.isNotBlank() },
                yearOfHardware = manager.gnssYearOfHardware,
                hasMeasurements = caps.hasMeasurements(),
                hasNavigationMessages = caps.hasNavigationMessages(),
                hasGnssAntennaInfo = caps.hasAntennaInfo(),
                hasSatellitePvt = caps.hasSatellitePvt(),
                hasMeasurementCorrections = caps.hasMeasurementCorrections(),
                hasScheduling = caps.hasScheduling(),
                hasLowPowerMode = caps.hasLowPowerMode(),
                accumulatedDeltaRangeSupport = when (caps.hasAccumulatedDeltaRange()) {
                    GnssCapabilities.CAPABILITY_SUPPORTED -> CapabilitySupport.SUPPORTED
                    GnssCapabilities.CAPABILITY_UNSUPPORTED -> CapabilitySupport.UNSUPPORTED
                    else -> CapabilitySupport.UNKNOWN
                },
                supportedSignalTypes = signalTypes,
            )
        }.getOrDefault(GnssHardwareInfo())
    }

    private fun buildLocationRequest(source: LocationSourceType): LocationRequest = when (source) {
        LocationSourceType.FRAMEWORK_PASSIVE -> {
            LocationRequest.Builder(LocationRequest.PASSIVE_INTERVAL)
                .setMinUpdateIntervalMillis(0L)
                .build()
        }
        LocationSourceType.FRAMEWORK_NETWORK -> {
            LocationRequest.Builder(2_000L)
                .setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                .setMinUpdateIntervalMillis(1_000L)
                .setMinUpdateDistanceMeters(0f)
                .build()
        }
        LocationSourceType.FRAMEWORK_GPS,
        LocationSourceType.FRAMEWORK_FUSED,
        LocationSourceType.GMS_FUSED,
        -> {
            LocationRequest.Builder(1_000L)
                .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                .setMinUpdateIntervalMillis(500L)
                .setMinUpdateDistanceMeters(0f)
                .build()
        }
    }
}

private fun LocationSourceType.toFrameworkProviderName(): String? = when (this) {
    LocationSourceType.FRAMEWORK_GPS -> LocationManager.GPS_PROVIDER
    LocationSourceType.FRAMEWORK_NETWORK -> LocationManager.NETWORK_PROVIDER
    LocationSourceType.FRAMEWORK_FUSED -> LocationManager.FUSED_PROVIDER
    LocationSourceType.FRAMEWORK_PASSIVE -> LocationManager.PASSIVE_PROVIDER
    LocationSourceType.GMS_FUSED -> null
}

internal fun Location.toLocationSnapshot(source: LocationSourceType): LocationSnapshot =
    LocationSnapshot(
        source = source,
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = if (hasAltitude()) altitude else null,
        mslAltitudeMeters = if (hasMslAltitude()) mslAltitudeMeters else null,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        verticalAccuracyMeters = if (hasVerticalAccuracy()) verticalAccuracyMeters else null,
        speedMps = if (hasSpeed()) speed else null,
        bearingDegrees = if (hasBearing()) bearing else null,
        timeMillis = time,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        isMock = isMock,
        extrasSummary = extras.toSafeSummaryMap(),
    )

/**
 * Extracts primitive values from a Location extras Bundle without calling deprecated Bundle.get(String).
 */
private fun Bundle?.toSafeSummaryMap(): Map<String, String> {
    if (this == null || isEmpty) return emptyMap()
    val result = linkedMapOf<String, String>()
    for (key in keySet().sorted()) {
        val formatted = readTypedExtra(key) ?: continue
        result[key] = formatted
    }
    return result
}

private fun Bundle.readTypedExtra(key: String): String? {
    getString(key)?.let { return it }

    val intA = getInt(key, 0)
    val intB = getInt(key, 1)
    if (intA == intB) return intA.toString()

    val longA = getLong(key, 0L)
    val longB = getLong(key, 1L)
    if (longA == longB) return longA.toString()

    val floatA = getFloat(key, 0f)
    val floatB = getFloat(key, 1f)
    if (floatA == floatB && floatA.isFinite()) return floatA.toString()

    val doubleA = getDouble(key, 0.0)
    val doubleB = getDouble(key, 1.0)
    if (doubleA == doubleB && doubleA.isFinite()) return doubleA.toString()

    val boolA = getBoolean(key, false)
    val boolB = getBoolean(key, true)
    if (boolA == boolB) return boolA.toString()

    return null
}

private fun GnssMeasurementsEvent.toRawMeasurementSnapshot(): RawMeasurementSnapshot {
    val clockSnapshot = clock.toClockSnapshot()

    val occurrenceCounter = HashMap<String, Int>(measurements.size)
    val items = measurements.map { m ->
        val constellation = GnssConstellation.fromType(m.constellationType)
        val freqHz = if (m.hasCarrierFrequencyHz()) m.carrierFrequencyHz else null
        val freqKhz = freqHz?.takeIf { it.isFinite() && it > 0f }?.let { (it / 1_000f).roundToLong() }
        val codeType = if (m.hasCodeType()) m.codeType.takeIf { it.isNotBlank() } else null
        val baseKey = "${m.constellationType}:${m.svid}:${freqKhz ?: "null"}:${codeType ?: "_"}"
        val occurrence = occurrenceCounter.getOrDefault(baseKey, 0)
        occurrenceCounter[baseKey] = occurrence + 1

        RawMeasurementItem(
            measurementKey = "$baseKey:$occurrence",
            constellationType = m.constellationType,
            constellation = constellation,
            svid = m.svid,
            codeType = codeType,
            cn0DbHz = m.cn0DbHz,
            basebandCn0DbHz = if (m.hasBasebandCn0DbHz()) m.basebandCn0DbHz else null,
            carrierFrequencyHz = freqHz,
            frequencyBandLabel = resolveFrequencyBandLabel(constellation, freqHz),
            pseudorangeRateMps = m.pseudorangeRateMetersPerSecond,
            pseudorangeRateUncertaintyMps = m.pseudorangeRateUncertaintyMetersPerSecond,
            accumulatedDeltaRangeState = m.accumulatedDeltaRangeState,
            accumulatedDeltaRangeMeters = m.accumulatedDeltaRangeMeters,
            accumulatedDeltaRangeUncertaintyMeters = m.accumulatedDeltaRangeUncertaintyMeters,
            state = m.state,
            receivedSvTimeNanos = m.receivedSvTimeNanos,
            receivedSvTimeUncertaintyNanos = m.receivedSvTimeUncertaintyNanos,
            multipathIndicator = m.multipathIndicator,
            snrInDb = if (m.hasSnrInDb()) m.snrInDb else null,
            timeOffsetNanos = m.timeOffsetNanos,
        )
    }

    val agcCounter = HashMap<String, Int>(gnssAutomaticGainControls.size)
    val agcList = gnssAutomaticGainControls.map { agc ->
        val constellation = GnssConstellation.fromType(agc.constellationType)
        val baseKey = "${agc.constellationType}:${agc.carrierFrequencyHz}"
        val idx = agcCounter.getOrDefault(baseKey, 0)
        agcCounter[baseKey] = idx + 1
        GnssAgcInfo(
            agcKey = "$baseKey:$idx",
            constellationType = agc.constellationType,
            constellation = constellation,
            carrierFrequencyHz = agc.carrierFrequencyHz,
            levelDb = agc.levelDb,
        )
    }

    return RawMeasurementSnapshot(
        clock = clockSnapshot,
        measurements = items,
        agcList = agcList,
        updatedAtMillis = System.currentTimeMillis(),
    )
}

private fun GnssClock.toClockSnapshot(): GnssClockSnapshot = GnssClockSnapshot(
    timeNanos = timeNanos,
    fullBiasNanos = if (hasFullBiasNanos()) fullBiasNanos else null,
    biasNanos = if (hasBiasNanos()) biasNanos else null,
    biasUncertaintyNanos = if (hasBiasUncertaintyNanos()) biasUncertaintyNanos else null,
    driftNanosPerSecond = if (hasDriftNanosPerSecond()) driftNanosPerSecond else null,
    driftUncertaintyNanosPerSecond = if (hasDriftUncertaintyNanosPerSecond()) {
        driftUncertaintyNanosPerSecond
    } else {
        null
    },
    hardwareClockDiscontinuityCount = hardwareClockDiscontinuityCount,
    leapSecond = if (hasLeapSecond()) leapSecond else null,
    timeUncertaintyNanos = if (hasTimeUncertaintyNanos()) timeUncertaintyNanos else null,
    elapsedRealtimeNanos = if (hasElapsedRealtimeNanos()) elapsedRealtimeNanos else null,
)
