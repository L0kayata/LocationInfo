package com.l0kayata.locationinfo.feature.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.l0kayata.locationinfo.BuildConfig
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.LocationPermissionLevel
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionActions
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.PermissionBanner
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.formatDistanceMeters
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.navigation.CellKey
import com.l0kayata.locationinfo.navigation.GnssKey
import com.l0kayata.locationinfo.navigation.TopLevelNavKey
import com.l0kayata.locationinfo.navigation.WifiKey
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme

@Composable
fun OverviewRoute(
    permissionActions: PermissionActions,
    onSelectTab: (TopLevelNavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: OverviewViewModel = viewModel(
        factory = OverviewViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    OverviewScreen(
        uiState = uiState,
        permissionActions = permissionActions,
        onSelectTab = onSelectTab,
        modifier = modifier,
    )
}

@Composable
fun OverviewScreen(
    uiState: OverviewUiState,
    permissionActions: PermissionActions,
    onSelectTab: (TopLevelNavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(title = stringResource(R.string.app_name))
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

            item(key = "environment_status") {
                EnvironmentStatusCard(
                    permissionState = uiState.permissionState,
                    permissionActions = permissionActions,
                )
            }

            item(key = "gnss_summary") {
                InfoCard(
                    title = stringResource(R.string.overview_gnss_title),
                    iconRes = R.drawable.ic_nav_gnss,
                    trailing = {
                        SummaryCardTrailing(isImplemented = uiState.gnssSummary.isImplemented)
                    },
                    onClick = { onSelectTab(GnssKey) },
                ) {
                    KeyValueRow(
                        label = stringResource(R.string.overview_gnss_framework_label),
                        value = uiState.gnssSummary.frameworkGpsSummary,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.overview_gnss_gms_label),
                        value = uiState.gnssSummary.gmsFusedSummary,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.overview_gnss_delta_label),
                        value = uiState.gnssSummary.distanceDeltaMeters?.let(::formatDistanceMeters),
                    )
                    KeyValueRow(
                        label = stringResource(R.string.overview_gnss_sat_label),
                        value = if (uiState.gnssSummary.isImplemented) {
                            "${uiState.gnssSummary.usedSatellites}/${uiState.gnssSummary.visibleSatellites} (${uiState.gnssSummary.trackedSignals})"
                        } else {
                            null
                        },
                    )
                }
            }

            item(key = "wifi_summary") {
                InfoCard(
                    title = stringResource(R.string.overview_wifi_title),
                    iconRes = R.drawable.ic_nav_wifi,
                    trailing = {
                        SummaryCardTrailing(isImplemented = uiState.wifiSummary.isImplemented)
                    },
                    onClick = { onSelectTab(WifiKey) },
                ) {
                    KeyValueRow(
                        label = stringResource(R.string.overview_wifi_connected_label),
                        value = uiState.wifiSummary.connectedSummary,
                        monospaceValue = false,
                    )
                    if (uiState.wifiSummary.connectedBssid != null) {
                        KeyValueRow(
                            label = stringResource(R.string.overview_wifi_bssid_label),
                            value = uiState.wifiSummary.connectedBssid,
                        )
                    }
                    KeyValueRow(
                        label = stringResource(R.string.overview_wifi_scan_count_label),
                        value = if (uiState.wifiSummary.isImplemented) {
                            uiState.wifiSummary.scannedApCount.toString()
                        } else {
                            null
                        },
                    )
                }
            }

            item(key = "cell_summary") {
                InfoCard(
                    title = stringResource(R.string.overview_cell_title),
                    iconRes = R.drawable.ic_nav_cell,
                    trailing = {
                        SummaryCardTrailing(isImplemented = uiState.cellSummary.isImplemented)
                    },
                    onClick = { onSelectTab(CellKey) },
                ) {
                    val simSummaries = uiState.cellSummary.simSummaries
                    if (simSummaries.size > 1) {
                        simSummaries.forEachIndexed { index, sim ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                )
                            }
                            KeyValueRow(
                                label = sim.slotLabel,
                                value = sim.simSummary.removePrefix("${sim.slotLabel} · "),
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.overview_cell_sim_serving_label, sim.slotLabel),
                                value = sim.servingCellSummary,
                            )
                        }
                    } else {
                        KeyValueRow(
                            label = stringResource(R.string.overview_cell_sim_label),
                            value = uiState.cellSummary.activeSimSummary,
                            monospaceValue = false,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.overview_cell_serving_label),
                            value = uiState.cellSummary.servingCellSummary,
                        )
                    }
                }
            }

            item(key = "app_version_footer") {
                Text(
                    text = stringResource(R.string.app_version_footer, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun EnvironmentStatusCard(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
) {
    val (permLabel, permTone) = when {
        permissionState.allRequiredPermissionsGranted ->
            stringResource(R.string.status_ready) to BadgeTone.SUCCESS
        permissionState.locationPermissionLevel == LocationPermissionLevel.COARSE_ONLY ->
            stringResource(R.string.status_coarse_only) to BadgeTone.WARNING
        permissionState.hasAnyPermissionGranted ->
            stringResource(R.string.status_partial) to BadgeTone.WARNING
        else ->
            stringResource(R.string.status_missing) to BadgeTone.ERROR
    }

    val gmsText = when (val gms = permissionState.gmsStatus) {
        GmsAvailabilityStatus.Available -> stringResource(R.string.status_available)
        is GmsAvailabilityStatus.Unavailable -> "${stringResource(R.string.status_unavailable)} (${gms.reason})"
    }

    InfoCard(
        title = stringResource(R.string.env_section_title),
        iconRes = R.drawable.ic_settings,
    ) {
        EnvironmentStatusRow(
            label = stringResource(R.string.env_permission_label),
            badgeText = permLabel,
            tone = permTone,
        )
        EnvironmentStatusRow(
            label = stringResource(R.string.env_location_switch_label),
            badgeText = stringResource(
                if (permissionState.isLocationEnabled) R.string.status_enabled else R.string.status_disabled,
            ),
            tone = if (permissionState.isLocationEnabled) BadgeTone.SUCCESS else BadgeTone.WARNING,
            actionLabel = if (!permissionState.isLocationEnabled) {
                stringResource(R.string.env_action_open_location_settings)
            } else {
                null
            },
            onAction = permissionActions.onOpenLocationSettings,
        )
        EnvironmentStatusRow(
            label = stringResource(R.string.env_wifi_switch_label),
            badgeText = stringResource(
                if (permissionState.isWifiEnabled) R.string.status_enabled else R.string.status_disabled,
            ),
            tone = if (permissionState.isWifiEnabled) BadgeTone.SUCCESS else BadgeTone.WARNING,
            actionLabel = if (!permissionState.isWifiEnabled) {
                stringResource(R.string.env_action_open_wifi_settings)
            } else {
                null
            },
            onAction = permissionActions.onOpenWifiSettings,
        )
        EnvironmentStatusRow(
            label = stringResource(R.string.env_gms_status_label),
            badgeText = gmsText,
            tone = if (permissionState.gmsStatus is GmsAvailabilityStatus.Available) {
                BadgeTone.SUCCESS
            } else {
                BadgeTone.NEUTRAL
            },
        )
    }
}

@Composable
private fun EnvironmentStatusRow(
    label: String,
    badgeText: String,
    tone: BadgeTone,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(text = actionLabel)
            }
        }
        StatusBadge(text = badgeText, tone = tone)
    }
}

@Composable
private fun SummaryCardTrailing(isImplemented: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!isImplemented) {
            StatusBadge(
                text = stringResource(R.string.status_placeholder_phase),
                tone = BadgeTone.NEUTRAL,
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = stringResource(R.string.overview_tap_for_detail),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OverviewScreenPreview() {
    LocationInfoTheme {
        OverviewScreen(
            uiState = OverviewUiState(
                permissionState = PermissionState(
                    hasFineLocation = false,
                    hasCoarseLocation = true,
                    hasReadPhoneState = false,
                    isLocationEnabled = true,
                    isWifiEnabled = true,
                    gmsStatus = GmsAvailabilityStatus.Available,
                ),
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
            onSelectTab = {},
        )
    }
}
