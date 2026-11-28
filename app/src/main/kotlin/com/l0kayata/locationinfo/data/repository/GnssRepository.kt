package com.l0kayata.locationinfo.data.repository

import android.location.Location
import androidx.compose.runtime.Immutable
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.permission.PermissionRepository
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.formatLocationWithAccuracy
import com.l0kayata.locationinfo.data.source.FrameworkLocationDataSource
import com.l0kayata.locationinfo.data.source.GmsFusedLocationDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class GnssOverviewSummary(
    val frameworkGpsSummary: String? = null,
    val gmsFusedSummary: String? = null,
    val distanceDeltaMeters: Float? = null,
    val usedSatellites: Int = 0,
    val visibleSatellites: Int = 0,
    val trackedSignals: Int = 0,
    val isImplemented: Boolean = false,
)

interface GnssRepository {
    val overviewSummary: StateFlow<GnssOverviewSummary>
    val providerStates: StateFlow<Map<LocationSourceType, ProviderState>>
    val enabledSources: StateFlow<Set<LocationSourceType>>
    val isPaused: StateFlow<Boolean>
    val gnssStatus: StateFlow<GnssStatusSnapshot>
    val hardwareInfo: GnssHardwareInfo
    val frameworkGpsToGmsDistanceMeters: StateFlow<Float?>

    fun setSourceEnabled(source: LocationSourceType, enabled: Boolean)
    fun setPaused(paused: Boolean)
    fun togglePause()

    fun observeNmeaStream(): Flow<NmeaRecord>
    fun observeRawMeasurements(): Flow<RawMeasurementSnapshot>
}

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultGnssRepository(
    private val frameworkDataSource: FrameworkLocationDataSource,
    private val gmsDataSource: GmsFusedLocationDataSource,
    private val permissionRepository: PermissionRepository,
    externalScope: CoroutineScope,
    private val distanceCalculator: (Double, Double, Double, Double) -> Float = ::androidDistanceBetween,
    private val rawThrottleIntervalMillis: Long = 250L,
) : GnssRepository {

    private val _enabledSources = MutableStateFlow(LocationSourceType.defaultEnabled)
    override val enabledSources: StateFlow<Set<LocationSourceType>> = _enabledSources.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    override val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    override val hardwareInfo: GnssHardwareInfo by lazy {
        frameworkDataSource.getHardwareInfo()
    }

    /**
     * Single shared GPS provider session backing both [LocationSourceType.FRAMEWORK_GPS]
     * and passive GNSS observers ([gnssStatus] & [observeNmeaStream]), because Android's
     * GnssStatus.Callback and OnNmeaMessageListener do not keep the GNSS receiver awake
     * without an active GPS location request.
     */
    private val gpsEngineFlow: SharedFlow<ProviderState> =
        permissionRepository.permissionState
            .map { it.hasFineLocation && it.isLocationEnabled }
            .distinctUntilChanged()
            .flatMapLatest { canRun ->
                if (canRun) {
                    frameworkDataSource.observeProvider(LocationSourceType.FRAMEWORK_GPS)
                } else {
                    emptyFlow()
                }
            }
            .shareIn(
                scope = externalScope,
                started = SharingStarted.WhileSubscribed(
                    stopTimeoutMillis = 0L,
                    replayExpirationMillis = 0L,
                ),
                replay = 1,
            )

    private val perSourceFlows: List<Flow<Pair<LocationSourceType, ProviderState>>> =
        LocationSourceType.entries.map { source ->
            observeSingleProvider(source).map { state -> source to state }
        }

    override val providerStates: StateFlow<Map<LocationSourceType, ProviderState>> =
        combine(perSourceFlows) { pairs ->
            pairs.toMap()
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = LocationSourceType.entries.associateWith { ProviderState.Idle },
        )

    override val gnssStatus: StateFlow<GnssStatusSnapshot> =
        combine(
            _isPaused,
            permissionRepository.permissionState
                .map { it.hasFineLocation to it.isLocationEnabled }
                .distinctUntilChanged(),
        ) { paused, (hasFine, locationEnabled) ->
            !paused && hasFine && locationEnabled
        }.distinctUntilChanged().flatMapLatest { canCollect ->
            if (canCollect) {
                frameworkDataSource.observeGnssStatus()
                    .withGpsEngineKeepAlive()
            } else {
                flowOf(GnssStatusSnapshot())
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(1_000),
            initialValue = GnssStatusSnapshot(),
        )

    override val frameworkGpsToGmsDistanceMeters: StateFlow<Float?> =
        providerStates.map { states ->
            val gps = (states[LocationSourceType.FRAMEWORK_GPS] as? ProviderState.Active)?.location
            val gms = (states[LocationSourceType.GMS_FUSED] as? ProviderState.Active)?.location
            if (gps != null && gms != null) {
                distanceCalculator(gps.latitude, gps.longitude, gms.latitude, gms.longitude)
            } else {
                null
            }
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = null,
        )

    override val overviewSummary: StateFlow<GnssOverviewSummary> =
        combine(
            providerStates,
            gnssStatus,
            frameworkGpsToGmsDistanceMeters,
        ) { states, status, deltaMeters ->
            val gpsState = states[LocationSourceType.FRAMEWORK_GPS]
            val gmsState = states[LocationSourceType.GMS_FUSED]

            GnssOverviewSummary(
                frameworkGpsSummary = when (gpsState) {
                    is ProviderState.Active -> formatLocationWithAccuracy(gpsState.location)
                    is ProviderState.Unavailable -> gpsState.reason
                    else -> null
                },
                gmsFusedSummary = when (gmsState) {
                    is ProviderState.Active -> formatLocationWithAccuracy(gmsState.location)
                    is ProviderState.Unavailable -> gmsState.reason
                    else -> null
                },
                distanceDeltaMeters = deltaMeters,
                usedSatellites = status.usedPhysicalSatelliteCount,
                visibleSatellites = status.visiblePhysicalSatelliteCount,
                trackedSignals = status.trackedSignalCount,
                isImplemented = true,
            )
        }.stateIn(
            scope = externalScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = GnssOverviewSummary(isImplemented = true),
        )

    override fun setSourceEnabled(source: LocationSourceType, enabled: Boolean) {
        _enabledSources.update { current ->
            if (enabled) current + source else current - source
        }
    }

    override fun setPaused(paused: Boolean) {
        _isPaused.value = paused
    }

    override fun togglePause() {
        _isPaused.update { !it }
    }

    override fun observeNmeaStream(): Flow<NmeaRecord> =
        permissionRepository.permissionState
            .map { it.hasFineLocation && it.isLocationEnabled }
            .distinctUntilChanged()
            .flatMapLatest { canCollect ->
                if (canCollect) {
                    frameworkDataSource.observeNmea()
                        .withGpsEngineKeepAlive()
                } else {
                    emptyFlow()
                }
            }

    override fun observeRawMeasurements(): Flow<RawMeasurementSnapshot> =
        permissionRepository.permissionState
            .map { it.hasFineLocation && it.isLocationEnabled }
            .distinctUntilChanged()
            .flatMapLatest { canCollect ->
                if (canCollect) {
                    frameworkDataSource.observeRawMeasurements()
                        .throttleLatest(rawThrottleIntervalMillis)
                } else {
                    flowOf(RawMeasurementSnapshot())
                }
            }

    private fun observeSingleProvider(source: LocationSourceType): Flow<ProviderState> =
        combine(
            _enabledSources.map { source in it }.distinctUntilChanged(),
            _isPaused,
            permissionRepository.permissionState,
        ) { enabled, paused, perm ->
            ProviderGate(
                enabled = enabled,
                isPaused = paused,
                hasFineLocation = perm.hasFineLocation,
                isLocationEnabled = perm.isLocationEnabled,
                gmsStatus = perm.gmsStatus,
            )
        }.distinctUntilChanged().flatMapLatest { gate ->
            when {
                !gate.enabled -> flowOf(ProviderState.Idle)
                gate.isPaused -> flowOf(ProviderState.Idle)
                source == LocationSourceType.GMS_FUSED &&
                    gate.gmsStatus is GmsAvailabilityStatus.Unavailable -> {
                    flowOf(ProviderState.Unavailable("GMS 不可用：${gate.gmsStatus.reason}"))
                }
                !gate.hasFineLocation -> flowOf(ProviderState.Unavailable("缺少精确位置权限"))
                !gate.isLocationEnabled -> flowOf(ProviderState.Unavailable("系统位置服务已关闭"))
                source == LocationSourceType.GMS_FUSED -> gmsDataSource.observeFusedLocation()
                source == LocationSourceType.FRAMEWORK_GPS -> gpsEngineFlow
                else -> frameworkDataSource.observeProvider(source)
            }
        }

    private fun <T> Flow<T>.withGpsEngineKeepAlive(): Flow<T> = channelFlow {
        val keepAliveJob = launch {
            gpsEngineFlow.collect {}
        }
        try {
            collect { value -> send(value) }
        } finally {
            keepAliveJob.cancel()
        }
    }

    private data class ProviderGate(
        val enabled: Boolean,
        val isPaused: Boolean,
        val hasFineLocation: Boolean,
        val isLocationEnabled: Boolean,
        val gmsStatus: GmsAvailabilityStatus,
    )
}

private fun <T> Flow<T>.throttleLatest(intervalMillis: Long): Flow<T> =
    if (intervalMillis <= 0L) {
        this
    } else {
        conflate().transform { value ->
            emit(value)
            delay(intervalMillis)
        }
    }

private fun androidDistanceBetween(
    startLatitude: Double,
    startLongitude: Double,
    endLatitude: Double,
    endLongitude: Double,
): Float {
    val results = FloatArray(1)
    Location.distanceBetween(startLatitude, startLongitude, endLatitude, endLongitude, results)
    return results[0]
}
