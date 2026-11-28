package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionActions
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.EmptyPermissionView
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.PermissionBanner
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.CapabilitySupport
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.GnssStatusSnapshot
import com.l0kayata.locationinfo.data.model.LocationSnapshot
import com.l0kayata.locationinfo.data.model.LocationSourceType
import com.l0kayata.locationinfo.data.model.ProviderState
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.model.formatCoordinateSummary
import com.l0kayata.locationinfo.data.model.formatDistanceMeters
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoHeadlineStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)

@Composable
fun GnssRoute(
    permissionActions: PermissionActions,
    onOpenNmeaStream: () -> Unit,
    onOpenGnssRaw: () -> Unit,
    onOpenSatelliteDetail: (constellationType: Int, svid: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: GnssViewModel = viewModel(
        factory = GnssViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    GnssScreen(
        uiState = uiState,
        permissionActions = permissionActions,
        onTogglePause = viewModel::togglePause,
        onToggleSource = viewModel::setSourceEnabled,
        onToggleSecondarySources = viewModel::toggleSecondarySources,
        onSelectConstellation = viewModel::selectConstellation,
        onSelectSortOrder = viewModel::setSortOrder,
        onOpenNmeaStream = onOpenNmeaStream,
        onOpenGnssRaw = onOpenGnssRaw,
        onOpenSatelliteDetail = onOpenSatelliteDetail,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GnssScreen(
    uiState: GnssUiState,
    permissionActions: PermissionActions,
    onTogglePause: () -> Unit,
    onToggleSource: (LocationSourceType, Boolean) -> Unit,
    onToggleSecondarySources: () -> Unit,
    onSelectConstellation: (GnssConstellation?) -> Unit,
    onSelectSortOrder: (SatelliteSortOrder) -> Unit,
    onOpenNmeaStream: () -> Unit,
    onOpenGnssRaw: () -> Unit,
    onOpenSatelliteDetail: (constellationType: Int, svid: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleSources = if (uiState.showSecondarySources) {
        LocationSourceType.entries
    } else {
        LocationSourceType.entries.filter { it.isPrimaryDefault || it in uiState.enabledSources }
    }
    val activeSourcesToShow = LocationSourceType.entries.filter { it in uiState.enabledSources }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_title),
                actions = {
                    if (uiState.isPaused) {
                        StatusBadge(
                            text = stringResource(R.string.gnss_status_paused),
                            tone = BadgeTone.WARNING,
                        )
                    }
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            painter = painterResource(
                                if (uiState.isPaused) R.drawable.ic_play else R.drawable.ic_pause,
                            ),
                            contentDescription = stringResource(
                                if (uiState.isPaused) R.string.gnss_action_resume else R.string.gnss_action_pause,
                            ),
                        )
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets.statusBars,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.permissionState.allRequiredPermissionsGranted) {
                item(key = "permission_banner") {
                    PermissionBanner(
                        permissionState = uiState.permissionState,
                        permissionActions = permissionActions,
                    )
                }
            }

            if (!uiState.permissionState.isLocationEnabled) {
                item(key = "location_disabled") {
                    EmptyPermissionView(
                        title = stringResource(R.string.env_location_switch_label),
                        description = stringResource(R.string.location_disabled_notice),
                        actionLabel = stringResource(R.string.env_action_open_location_settings),
                        onAction = permissionActions.onOpenLocationSettings,
                    )
                }
            }

            item(key = "source_selector") {
                InfoCard(
                    title = stringResource(R.string.gnss_sources_section_title),
                    iconRes = R.drawable.ic_nav_gnss,
                    trailing = {
                        TextButton(
                            onClick = onToggleSecondarySources,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (uiState.showSecondarySources) {
                                        R.string.gnss_sources_expand_less
                                    } else {
                                        R.string.gnss_sources_expand_more
                                    },
                                ),
                            )
                            Icon(
                                painter = painterResource(
                                    if (uiState.showSecondarySources) {
                                        R.drawable.ic_expand_less
                                    } else {
                                        R.drawable.ic_expand_more
                                    },
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        visibleSources.forEach { source ->
                            val selected = source in uiState.enabledSources
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleSource(source, !selected) },
                                label = { Text(text = stringResource(source.labelRes())) },
                            )
                        }
                    }

                    uiState.frameworkGpsToGmsDistanceMeters?.let { delta ->
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.gnss_delta_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatDistanceMeters(delta),
                                style = TelemetryMonoHeadlineStyle,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (activeSourcesToShow.isEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.gnss_sources_none_enabled),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(
                items = activeSourcesToShow,
                key = { source -> "provider_${source.name}" },
            ) { source ->
                val state = uiState.providerStates[source] ?: ProviderState.Idle
                ProviderLocationCard(
                    source = source,
                    state = state,
                    isPaused = uiState.isPaused,
                )
            }

            item(key = "hardware_info") {
                GnssHardwareCard(
                    hardwareInfo = uiState.hardwareInfo,
                    ttffMillis = uiState.gnssStatus.ttffMillis,
                )
            }

            item(key = "detail_entries") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CompactEntryCard(
                        title = stringResource(R.string.gnss_nmea_title),
                        subtitle = stringResource(R.string.gnss_nmea_subtitle),
                        onClick = onOpenNmeaStream,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    CompactEntryCard(
                        title = stringResource(R.string.gnss_raw_entry_title),
                        subtitle = stringResource(R.string.gnss_raw_subtitle),
                        onClick = onOpenGnssRaw,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }

            item(key = "satellite_header") {
                SatelliteHeaderCard(
                    gnssStatus = uiState.gnssStatus,
                    availableConstellations = uiState.availableConstellations,
                    selectedConstellation = uiState.selectedConstellation,
                    sortOrder = uiState.sortOrder,
                    onSelectConstellation = onSelectConstellation,
                    onSelectSortOrder = onSelectSortOrder,
                )
            }

            if (uiState.filteredSignals.isEmpty()) {
                item(key = "satellite_empty") {
                    EmptyPermissionView(
                        title = stringResource(R.string.gnss_sat_section_title),
                        description = stringResource(
                            if (uiState.isPaused) R.string.gnss_sat_paused_notice else R.string.gnss_sat_empty,
                        ),
                        iconRes = R.drawable.ic_nav_gnss,
                    )
                }
            } else {
                items(
                    items = uiState.filteredSignals,
                    key = { it.signalKey },
                ) { signal ->
                    SatelliteSignalRowCard(
                        signal = signal,
                        onClick = { onOpenSatelliteDetail(signal.constellationType, signal.svid) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderLocationCard(
    source: LocationSourceType,
    state: ProviderState,
    isPaused: Boolean,
) {
    val (statusLabel, statusTone) = when (state) {
        is ProviderState.Active -> stringResource(R.string.gnss_status_active) to BadgeTone.SUCCESS
        ProviderState.Searching -> stringResource(R.string.gnss_status_searching) to BadgeTone.INFO
        is ProviderState.Unavailable -> stringResource(R.string.status_unavailable) to BadgeTone.WARNING
        ProviderState.Idle -> {
            if (isPaused) {
                stringResource(R.string.gnss_status_paused) to BadgeTone.WARNING
            } else {
                stringResource(R.string.gnss_status_idle) to BadgeTone.NEUTRAL
            }
        }
    }

    InfoCard(
        title = stringResource(source.labelRes()),
        trailing = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state is ProviderState.Active && state.location.isMock) {
                    StatusBadge(
                        text = stringResource(R.string.gnss_status_mock),
                        tone = BadgeTone.ERROR,
                    )
                }
                StatusBadge(text = statusLabel, tone = statusTone)
            }
        },
    ) {
        when (state) {
            is ProviderState.Active -> {
                val loc = state.location
                KeyValueRow(
                    label = stringResource(R.string.gnss_field_coords),
                    value = formatCoordinateSummary(loc),
                )
                KeyValueRow(
                    label = stringResource(R.string.gnss_field_accuracy),
                    value = loc.accuracyMeters?.let { String.format(Locale.US, "±%.2f m", it) },
                )
                KeyValueRow(
                    label = stringResource(R.string.gnss_field_altitude),
                    value = formatAltitudePair(loc.altitudeMeters, loc.mslAltitudeMeters),
                )
                if (loc.verticalAccuracyMeters != null) {
                    KeyValueRow(
                        label = stringResource(R.string.gnss_field_vertical_accuracy),
                        value = String.format(Locale.US, "±%.2f m", loc.verticalAccuracyMeters),
                    )
                }
                KeyValueRow(
                    label = stringResource(R.string.gnss_field_speed_bearing),
                    value = formatSpeedBearing(loc.speedMps, loc.bearingDegrees),
                )
                KeyValueRow(
                    label = stringResource(R.string.gnss_field_time),
                    value = formatEpochTime(loc.timeMillis),
                )
                if (loc.extrasSummary.isNotEmpty()) {
                    KeyValueRow(
                        label = stringResource(R.string.gnss_field_extras),
                        value = loc.extrasSummary.entries
                            .take(4)
                            .joinToString(" · ") { (k, v) -> "$k=$v" },
                    )
                }
            }
            is ProviderState.Unavailable -> {
                Text(
                    text = state.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ProviderState.Searching -> {
                Text(
                    text = stringResource(R.string.gnss_status_searching),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ProviderState.Idle -> {
                Text(
                    text = stringResource(
                        if (isPaused) R.string.gnss_sat_paused_notice else R.string.gnss_status_idle,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GnssHardwareCard(
    hardwareInfo: GnssHardwareInfo,
    ttffMillis: Int?,
) {
    InfoCard(
        title = stringResource(R.string.gnss_hw_section_title),
        iconRes = R.drawable.ic_settings,
    ) {
        KeyValueRow(
            label = stringResource(R.string.gnss_hw_model),
            value = hardwareInfo.hardwareModelName,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_hw_year),
            value = hardwareInfo.yearOfHardware.takeIf { it > 0 }?.toString(),
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_hw_ttff),
            value = ttffMillis?.let { String.format(Locale.US, "%.2f s (%d ms)", it / 1000.0, it) },
        )
        if (hardwareInfo.supportedSignalTypes.isNotEmpty()) {
            KeyValueRow(
                label = stringResource(R.string.gnss_hw_signals),
                value = hardwareInfo.supportedSignalTypes.take(6).joinToString(", "),
                monospaceValue = false,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusBadge(
                text = stringResource(R.string.gnss_cap_measurements),
                tone = if (hardwareInfo.hasMeasurements) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = stringResource(R.string.gnss_cap_nav_msg),
                tone = if (hardwareInfo.hasNavigationMessages) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = stringResource(R.string.gnss_cap_antenna),
                tone = if (hardwareInfo.hasGnssAntennaInfo) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = stringResource(R.string.gnss_cap_pvt),
                tone = if (hardwareInfo.hasSatellitePvt) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = stringResource(R.string.gnss_cap_corrections),
                tone = if (hardwareInfo.hasMeasurementCorrections) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = stringResource(R.string.gnss_cap_adr),
                tone = when (hardwareInfo.accumulatedDeltaRangeSupport) {
                    CapabilitySupport.SUPPORTED -> BadgeTone.SUCCESS
                    CapabilitySupport.UNSUPPORTED -> BadgeTone.NEUTRAL
                    CapabilitySupport.UNKNOWN -> BadgeTone.INFO
                },
            )
        }
    }
}

@Composable
private fun CompactEntryCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun SatelliteHeaderCard(
    gnssStatus: GnssStatusSnapshot,
    availableConstellations: List<GnssConstellation>,
    selectedConstellation: GnssConstellation?,
    sortOrder: SatelliteSortOrder,
    onSelectConstellation: (GnssConstellation?) -> Unit,
    onSelectSortOrder: (SatelliteSortOrder) -> Unit,
) {
    val filterConstellations = if (availableConstellations.isNotEmpty()) {
        availableConstellations
    } else {
        listOf(
            GnssConstellation.GPS,
            GnssConstellation.BEIDOU,
            GnssConstellation.GLONASS,
            GnssConstellation.GALILEO,
            GnssConstellation.QZSS,
            GnssConstellation.IRNSS,
            GnssConstellation.SBAS,
        )
    }

    InfoCard(
        title = stringResource(R.string.gnss_sat_section_title),
        iconRes = R.drawable.ic_nav_gnss,
    ) {
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_physical_label),
            value = "${gnssStatus.usedPhysicalSatelliteCount} / ${gnssStatus.visiblePhysicalSatelliteCount}",
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_signals_label),
            value = gnssStatus.trackedSignalCount.toString(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "constellation_all") {
                FilterChip(
                    selected = selectedConstellation == null,
                    onClick = { onSelectConstellation(null) },
                    label = { Text(text = stringResource(R.string.gnss_sat_filter_all)) },
                )
            }
            items(
                items = filterConstellations,
                key = { it.name },
            ) { constellation ->
                FilterChip(
                    selected = selectedConstellation == constellation,
                    onClick = {
                        onSelectConstellation(
                            if (selectedConstellation == constellation) null else constellation,
                        )
                    },
                    label = { Text(text = constellation.shortName) },
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = SatelliteSortOrder.entries,
                key = { it.name },
            ) { order ->
                FilterChip(
                    selected = sortOrder == order,
                    onClick = { onSelectSortOrder(order) },
                    label = { Text(text = stringResource(order.labelRes())) },
                )
            }
        }
    }
}

@Composable
private fun SatelliteSignalRowCard(
    signal: SatelliteSignalInfo,
    onClick: () -> Unit,
) {
    val cn0Tone = when {
        signal.cn0DbHz >= 35f -> BadgeTone.SUCCESS
        signal.cn0DbHz >= 22f -> BadgeTone.INFO
        signal.cn0DbHz >= 12f -> BadgeTone.WARNING
        else -> BadgeTone.NEUTRAL
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusBadge(
                        text = signal.constellation.shortName,
                        tone = BadgeTone.INFO,
                    )
                    Text(
                        text = "#${signal.svid}",
                        style = TelemetryMonoHeadlineStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    signal.frequencyBandLabel?.let { band ->
                        StatusBadge(text = band, tone = BadgeTone.NEUTRAL)
                    }
                    if (signal.usedInFix) {
                        StatusBadge(
                            text = stringResource(R.string.gnss_sat_used_badge),
                            tone = BadgeTone.SUCCESS,
                        )
                    }
                }
                Text(
                    text = String.format(
                        Locale.US,
                        "El %.1f° · Az %.1f°",
                        signal.elevationDegrees,
                        signal.azimuthDegrees,
                    ),
                    style = TelemetryMonoBodyStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StatusBadge(
                text = String.format(Locale.US, "%.1f dB-Hz", signal.cn0DbHz),
                tone = cn0Tone,
            )

            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun LocationSourceType.labelRes(): Int = when (this) {
    LocationSourceType.FRAMEWORK_GPS -> R.string.gnss_source_framework_gps
    LocationSourceType.FRAMEWORK_FUSED -> R.string.gnss_source_framework_fused
    LocationSourceType.GMS_FUSED -> R.string.gnss_source_gms_fused
    LocationSourceType.FRAMEWORK_NETWORK -> R.string.gnss_source_framework_network
    LocationSourceType.FRAMEWORK_PASSIVE -> R.string.gnss_source_framework_passive
}

private fun SatelliteSortOrder.labelRes(): Int = when (this) {
    SatelliteSortOrder.CN0_DESC -> R.string.gnss_sat_sort_cn0
    SatelliteSortOrder.USED_FIRST -> R.string.gnss_sat_sort_used
    SatelliteSortOrder.SVID_ASC -> R.string.gnss_sat_sort_svid
}

private fun formatAltitudePair(ellipsoidal: Double?, msl: Double?): String? {
    if (ellipsoidal == null && msl == null) return null
    val ellText = ellipsoidal?.let { String.format(Locale.US, "%.1f m", it) } ?: "—"
    val mslText = msl?.let { String.format(Locale.US, "%.1f m", it) } ?: "—"
    return "$ellText / $mslText"
}

private fun formatSpeedBearing(speedMps: Float?, bearingDeg: Float?): String? {
    if (speedMps == null && bearingDeg == null) return null
    val speedText = speedMps?.let { String.format(Locale.US, "%.2f m/s", it) } ?: "—"
    val bearingText = bearingDeg?.let { String.format(Locale.US, "%.1f°", it) } ?: "—"
    return "$speedText · $bearingText"
}

internal fun formatEpochTime(timeMillis: Long): String? {
    if (timeMillis <= 0L) return null
    return TIME_FORMATTER.format(
        Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()),
    )
}

@Preview(showBackground = true)
@Composable
private fun GnssScreenPreview() {
    val sampleSignals = listOf(
        SatelliteSignalInfo(
            signalKey = "1:12:1575420:0",
            constellationType = GnssConstellation.GPS.typeId,
            constellation = GnssConstellation.GPS,
            svid = 12,
            cn0DbHz = 38.4f,
            basebandCn0DbHz = 34.1f,
            elevationDegrees = 62.5f,
            azimuthDegrees = 144.0f,
            carrierFrequencyHz = 1_575_420_000f,
            frequencyBandLabel = "L1",
            hasEphemeris = true,
            hasAlmanac = true,
            usedInFix = true,
        ),
        SatelliteSignalInfo(
            signalKey = "1:12:1176450:0",
            constellationType = GnssConstellation.GPS.typeId,
            constellation = GnssConstellation.GPS,
            svid = 12,
            cn0DbHz = 36.1f,
            elevationDegrees = 62.5f,
            azimuthDegrees = 144.0f,
            carrierFrequencyHz = 1_176_450_000f,
            frequencyBandLabel = "L5",
            hasEphemeris = true,
            hasAlmanac = true,
            usedInFix = true,
        ),
        SatelliteSignalInfo(
            signalKey = "5:23:1575420:0",
            constellationType = GnssConstellation.BEIDOU.typeId,
            constellation = GnssConstellation.BEIDOU,
            svid = 23,
            cn0DbHz = 29.8f,
            elevationDegrees = 41.0f,
            azimuthDegrees = 265.0f,
            carrierFrequencyHz = 1_575_420_000f,
            frequencyBandLabel = "B1C",
            hasEphemeris = true,
            hasAlmanac = true,
            usedInFix = false,
        ),
    )

    LocationInfoTheme {
        GnssScreen(
            uiState = GnssUiState(
                permissionState = PermissionState(
                    hasFineLocation = true,
                    hasCoarseLocation = true,
                    hasReadPhoneState = true,
                    isLocationEnabled = true,
                    isWifiEnabled = true,
                    gmsStatus = GmsAvailabilityStatus.Available,
                ),
                providerStates = mapOf(
                    LocationSourceType.FRAMEWORK_GPS to ProviderState.Active(
                        LocationSnapshot(
                            source = LocationSourceType.FRAMEWORK_GPS,
                            latitude = 31.230416,
                            longitude = 121.473701,
                            altitudeMeters = 28.4,
                            mslAltitudeMeters = 14.2,
                            accuracyMeters = 3.2f,
                            verticalAccuracyMeters = 4.5f,
                            speedMps = 0.12f,
                            bearingDegrees = 180.0f,
                            timeMillis = 1_764_288_000_000L,
                            isMock = false,
                        ),
                    ),
                    LocationSourceType.FRAMEWORK_FUSED to ProviderState.Searching,
                    LocationSourceType.GMS_FUSED to ProviderState.Active(
                        LocationSnapshot(
                            source = LocationSourceType.GMS_FUSED,
                            latitude = 31.230430,
                            longitude = 121.473715,
                            altitudeMeters = 28.0,
                            accuracyMeters = 4.1f,
                            timeMillis = 1_764_288_000_000L,
                            isMock = false,
                        ),
                    ),
                ),
                frameworkGpsToGmsDistanceMeters = 2.04f,
                hardwareInfo = GnssHardwareInfo(
                    hardwareModelName = "Qualcomm Snapdragon GNSS",
                    yearOfHardware = 2024,
                    hasMeasurements = true,
                    hasNavigationMessages = true,
                    hasGnssAntennaInfo = true,
                    accumulatedDeltaRangeSupport = CapabilitySupport.SUPPORTED,
                ),
                gnssStatus = GnssStatusSnapshot(
                    isStarted = true,
                    ttffMillis = 1420,
                    signals = sampleSignals,
                ),
                filteredSignals = sampleSignals,
                availableConstellations = listOf(GnssConstellation.GPS, GnssConstellation.BEIDOU),
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
            onTogglePause = {},
            onToggleSource = { _, _ -> },
            onToggleSecondarySources = {},
            onSelectConstellation = {},
            onSelectSortOrder = {},
            onOpenNmeaStream = {},
            onOpenGnssRaw = {},
            onOpenSatelliteDetail = { _, _ -> },
        )
    }
}
