package com.l0kayata.locationinfo.feature.wifi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
fun WifiRoute(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
    modifier: Modifier = Modifier,
) {
    WifiScreen(
        permissionState = permissionState,
        permissionActions = permissionActions,
        modifier = modifier,
    )
}

@Composable
fun WifiScreen(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(title = stringResource(R.string.wifi_title))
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

            if (!permissionState.isWifiEnabled) {
                item(key = "wifi_disabled") {
                    EmptyPermissionView(
                        title = stringResource(R.string.env_wifi_switch_label),
                        description = stringResource(R.string.wifi_disabled_notice),
                        iconRes = R.drawable.ic_nav_wifi,
                        actionLabel = stringResource(R.string.env_action_open_wifi_settings),
                        onAction = permissionActions.onOpenWifiSettings,
                    )
                }
            }

            item(key = "wifi_phase_status") {
                InfoCard(
                    title = stringResource(R.string.overview_wifi_title),
                    iconRes = R.drawable.ic_nav_wifi,
                    trailing = {
                        StatusBadge(
                            text = stringResource(R.string.status_placeholder_phase),
                            tone = BadgeTone.INFO,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.wifi_phase_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun WifiApDetailScreen(
    bssid: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.wifi_ap_detail_title),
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
            item(key = "ap_info") {
                InfoCard(
                    title = stringResource(R.string.wifi_ap_detail_title),
                    iconRes = R.drawable.ic_nav_wifi,
                ) {
                    KeyValueRow(label = "BSSID", value = bssid)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WifiScreenPreview() {
    LocationInfoTheme {
        WifiScreen(
            permissionState = PermissionState(
                hasFineLocation = true,
                hasCoarseLocation = true,
                hasReadPhoneState = true,
                isLocationEnabled = true,
                isWifiEnabled = false,
                gmsStatus = GmsAvailabilityStatus.Available,
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
        )
    }
}
