package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme

@Composable
fun GnssRoute(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
    onOpenNmeaStream: () -> Unit,
    onOpenGnssRaw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GnssScreen(
        permissionState = permissionState,
        permissionActions = permissionActions,
        onOpenNmeaStream = onOpenNmeaStream,
        onOpenGnssRaw = onOpenGnssRaw,
        modifier = modifier,
    )
}

@Composable
fun GnssScreen(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
    onOpenNmeaStream: () -> Unit,
    onOpenGnssRaw: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(title = stringResource(R.string.gnss_title))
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
            if (!permissionState.allRequiredPermissionsGranted) {
                item(key = "permission_banner") {
                    PermissionBanner(
                        permissionState = permissionState,
                        permissionActions = permissionActions,
                    )
                }
            }

            if (!permissionState.isLocationEnabled) {
                item(key = "location_disabled") {
                    EmptyPermissionView(
                        title = stringResource(R.string.env_location_switch_label),
                        description = stringResource(R.string.location_disabled_notice),
                        actionLabel = stringResource(R.string.env_action_open_location_settings),
                        onAction = permissionActions.onOpenLocationSettings,
                    )
                }
            }

            item(key = "gnss_phase_status") {
                InfoCard(
                    title = stringResource(R.string.overview_gnss_title),
                    iconRes = R.drawable.ic_nav_gnss,
                    trailing = {
                        StatusBadge(
                            text = stringResource(R.string.status_placeholder_phase),
                            tone = BadgeTone.INFO,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.gnss_phase_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "nmea_entry") {
                InfoCard(
                    title = stringResource(R.string.gnss_nmea_title),
                    iconRes = R.drawable.ic_nav_gnss,
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = onOpenNmeaStream,
                ) {
                    Text(
                        text = stringResource(R.string.gnss_nmea_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "raw_entry") {
                InfoCard(
                    title = stringResource(R.string.gnss_raw_title),
                    iconRes = R.drawable.ic_nav_gnss,
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = onOpenGnssRaw,
                ) {
                    Text(
                        text = stringResource(R.string.gnss_raw_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun NmeaStreamScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_nmea_title),
                onNavigateBack = onNavigateBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
        ) {
            item(key = "nmea_placeholder") {
                EmptyPermissionView(
                    title = stringResource(R.string.gnss_nmea_title),
                    description = stringResource(R.string.gnss_phase_notice),
                    iconRes = R.drawable.ic_nav_gnss,
                )
            }
        }
    }
}

@Composable
fun GnssRawScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_raw_title),
                onNavigateBack = onNavigateBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
        ) {
            item(key = "raw_placeholder") {
                EmptyPermissionView(
                    title = stringResource(R.string.gnss_raw_title),
                    description = stringResource(R.string.gnss_phase_notice),
                    iconRes = R.drawable.ic_nav_gnss,
                )
            }
        }
    }
}

@Composable
fun SatelliteDetailScreen(
    constellation: Int,
    svid: Int,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_satellite_detail_title),
                onNavigateBack = onNavigateBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "sat_id") {
                InfoCard(
                    title = "Constellation #$constellation / SVID $svid",
                    iconRes = R.drawable.ic_nav_gnss,
                ) {
                    KeyValueRow(label = "Constellation", value = constellation.toString())
                    KeyValueRow(label = "SVID", value = svid.toString())
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GnssScreenPreview() {
    LocationInfoTheme {
        GnssScreen(
            permissionState = PermissionState(
                hasFineLocation = true,
                hasCoarseLocation = true,
                hasReadPhoneState = true,
                isLocationEnabled = true,
                isWifiEnabled = true,
                gmsStatus = GmsAvailabilityStatus.Available,
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
            onOpenNmeaStream = {},
            onOpenGnssRaw = {},
        )
    }
}
