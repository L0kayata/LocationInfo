package com.l0kayata.locationinfo.feature.wifi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.model.SignalLevel
import com.l0kayata.locationinfo.core.permission.PermissionActions
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.EmptyPermissionView
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.PermissionBanner
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiBand
import com.l0kayata.locationinfo.data.model.WifiConnectionState
import com.l0kayata.locationinfo.data.model.WifiHardwareInfo
import com.l0kayata.locationinfo.data.model.WifiMloLinkInfo
import com.l0kayata.locationinfo.data.model.WifiScanState
import com.l0kayata.locationinfo.data.model.WifiScanTriggerStatus
import com.l0kayata.locationinfo.data.model.formatFrequencyChannel
import com.l0kayata.locationinfo.data.model.formatLinkSpeed
import com.l0kayata.locationinfo.data.model.formatTxRxSpeed
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WIFI_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

@Composable
fun WifiRoute(
    permissionActions: PermissionActions,
    onOpenApDetail: (bssid: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: WifiViewModel = viewModel(
        factory = WifiViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    WifiScreen(
        uiState = uiState,
        permissionActions = permissionActions,
        onTogglePause = viewModel::togglePause,
        onTriggerManualScan = viewModel::triggerManualScan,
        onSelectBand = viewModel::selectBand,
        onSelectSortOrder = viewModel::setSortOrder,
        onOpenApDetail = onOpenApDetail,
        modifier = modifier,
    )
}

@Composable
fun WifiScreen(
    uiState: WifiUiState,
    permissionActions: PermissionActions,
    onTogglePause: () -> Unit,
    onTriggerManualScan: () -> Unit,
    onSelectBand: (WifiBand?) -> Unit,
    onSelectSortOrder: (WifiApSortOrder) -> Unit,
    onOpenApDetail: (bssid: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.wifi_title),
                actions = {
                    if (uiState.isPaused) {
                        StatusBadge(
                            text = stringResource(R.string.wifi_status_paused),
                            tone = BadgeTone.WARNING,
                        )
                    }
                    IconButton(
                        onClick = onTriggerManualScan,
                        enabled = uiState.canTriggerManualScan,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.wifi_action_scan),
                        )
                    }
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            painter = painterResource(
                                if (uiState.isPaused) R.drawable.ic_play else R.drawable.ic_pause,
                            ),
                            contentDescription = stringResource(
                                if (uiState.isPaused) R.string.wifi_action_resume else R.string.wifi_action_pause,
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

            if (!uiState.permissionState.isWifiEnabled) {
                item(key = "wifi_disabled") {
                    EmptyPermissionView(
                        title = stringResource(R.string.env_wifi_switch_label),
                        description = stringResource(R.string.wifi_disabled_notice),
                        iconRes = R.drawable.ic_nav_wifi,
                        actionLabel = stringResource(R.string.env_action_open_wifi_settings),
                        onAction = permissionActions.onOpenWifiSettings,
                    )
                }
            } else if (!uiState.permissionState.isLocationEnabled) {
                item(key = "location_disabled") {
                    EmptyPermissionView(
                        title = stringResource(R.string.env_location_switch_label),
                        description = stringResource(R.string.location_disabled_notice),
                        actionLabel = stringResource(R.string.env_action_open_location_settings),
                        onAction = permissionActions.onOpenLocationSettings,
                    )
                }
            }

            item(key = "connected_wifi") {
                ConnectedWifiCard(
                    connectionState = uiState.connectionState,
                    onOpenApDetail = onOpenApDetail,
                )
            }

            item(key = "wifi_hardware") {
                WifiHardwareCard(
                    hardwareInfo = uiState.hardwareInfo,
                    isScanThrottleEnabled = uiState.scanState.isScanThrottleEnabled
                        ?: uiState.hardwareInfo.isScanThrottleEnabled,
                )
            }

            item(key = "scan_header") {
                WifiScanHeaderCard(
                    scanState = uiState.scanState,
                    canTriggerManualScan = uiState.canTriggerManualScan,
                    selectedBand = uiState.selectedBand,
                    sortOrder = uiState.sortOrder,
                    bandCounts = uiState.bandCounts,
                    onTriggerManualScan = onTriggerManualScan,
                    onSelectBand = onSelectBand,
                    onSelectSortOrder = onSelectSortOrder,
                )
            }

            val unavailableReason = uiState.scanState.unavailableReason
            when {
                unavailableReason != null -> {
                    item(key = "scan_unavailable") {
                        EmptyPermissionView(
                            title = stringResource(R.string.wifi_scan_section_title),
                            description = unavailableReason,
                            iconRes = R.drawable.ic_nav_wifi,
                        )
                    }
                }
                uiState.scanState.accessPoints.isEmpty() -> {
                    item(key = "scan_empty") {
                        EmptyPermissionView(
                            title = stringResource(R.string.wifi_scan_section_title),
                            description = stringResource(R.string.wifi_scan_empty),
                            iconRes = R.drawable.ic_nav_wifi,
                            actionLabel = if (uiState.canTriggerManualScan) {
                                stringResource(R.string.wifi_action_scan)
                            } else {
                                null
                            },
                            onAction = onTriggerManualScan,
                        )
                    }
                }
                uiState.filteredAps.isEmpty() -> {
                    item(key = "scan_filter_empty") {
                        EmptyPermissionView(
                            title = stringResource(R.string.wifi_scan_section_title),
                            description = stringResource(R.string.wifi_scan_filter_empty),
                            iconRes = R.drawable.ic_nav_wifi,
                        )
                    }
                }
                else -> {
                    items(
                        items = uiState.filteredAps,
                        key = { it.apKey },
                    ) { ap ->
                        val isConnected = uiState.connectedBssid != null &&
                            ap.bssid.equals(uiState.connectedBssid, ignoreCase = true)
                        WifiApRowCard(
                            ap = ap,
                            isConnected = isConnected,
                            onClick = {
                                if (ap.bssid.isNotBlank()) {
                                    onOpenApDetail(ap.bssid)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedWifiCard(
    connectionState: WifiConnectionState,
    onOpenApDetail: (bssid: String) -> Unit,
) {
    val connectedInfo = (connectionState as? WifiConnectionState.Connected)?.info
    val cardClick = connectedInfo?.bssid?.let { bssid -> { onOpenApDetail(bssid) } }

    InfoCard(
        title = stringResource(R.string.wifi_connected_section_title),
        iconRes = R.drawable.ic_nav_wifi,
        onClick = cardClick,
        trailing = {
            when (connectionState) {
                is WifiConnectionState.Connected -> {
                    val signalLevel = SignalLevel.fromWifiRssi(connectionState.info.rssiDbm)
                    StatusBadge(
                        text = "${connectionState.info.rssiDbm} dBm · ${stringResource(signalLevel.labelRes())}",
                        tone = signalLevel.toBadgeTone(),
                    )
                }
                WifiConnectionState.Disconnected -> StatusBadge(
                    text = stringResource(R.string.wifi_status_disconnected),
                    tone = BadgeTone.NEUTRAL,
                )
                WifiConnectionState.WifiDisabled -> StatusBadge(
                    text = stringResource(R.string.wifi_status_disabled),
                    tone = BadgeTone.WARNING,
                )
                WifiConnectionState.Paused -> StatusBadge(
                    text = stringResource(R.string.wifi_status_paused),
                    tone = BadgeTone.WARNING,
                )
                is WifiConnectionState.Unavailable -> StatusBadge(
                    text = stringResource(R.string.wifi_status_unavailable),
                    tone = BadgeTone.ERROR,
                )
            }
        },
    ) {
        when (connectionState) {
            is WifiConnectionState.Connected -> {
                val info = connectionState.info
                val displaySsid = when {
                    !info.ssid.isNullOrBlank() -> info.ssid
                    info.isHiddenSsid -> stringResource(R.string.wifi_hidden_ssid)
                    info.isLocationRedacted -> stringResource(R.string.wifi_redacted_ssid)
                    else -> stringResource(R.string.value_placeholder)
                }

                KeyValueRow(
                    label = stringResource(R.string.wifi_field_ssid),
                    value = displaySsid,
                    monospaceValue = false,
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_bssid),
                    value = info.bssid,
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_freq_channel),
                    value = "${info.bandLabel} · ${formatFrequencyChannel(info.frequencyMhz, info.channel)}",
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_standard),
                    value = info.wifiStandardLabel,
                    monospaceValue = false,
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_link_speed),
                    value = formatLinkSpeed(info.linkSpeedMbps),
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_tx_rx_speed),
                    value = formatTxRxSpeed(info.txLinkSpeedMbps, info.rxLinkSpeedMbps),
                )
                KeyValueRow(
                    label = stringResource(R.string.wifi_field_security),
                    value = info.securityTypeLabel,
                    monospaceValue = false,
                )

                if (info.mldMacAddress != null || info.affiliatedLinkCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    KeyValueRow(
                        label = stringResource(R.string.wifi_field_mld_mac),
                        value = info.mldMacAddress,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.wifi_field_mlo_links),
                        value = info.affiliatedLinkCount.toString(),
                    )
                    info.affiliatedLinks.forEach { link ->
                        MloLinkSummaryRow(link = link)
                    }
                }

                if (info.updatedAtMillis > 0L) {
                    KeyValueRow(
                        label = stringResource(R.string.wifi_field_updated_time),
                        value = formatWifiTime(info.updatedAtMillis),
                    )
                }

                if (info.isLocationRedacted) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.wifi_connected_redacted_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            WifiConnectionState.Disconnected -> {
                Text(
                    text = stringResource(R.string.wifi_connected_none_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            WifiConnectionState.WifiDisabled -> {
                Text(
                    text = stringResource(R.string.wifi_disabled_notice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            WifiConnectionState.Paused -> {
                Text(
                    text = stringResource(R.string.wifi_connected_paused_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is WifiConnectionState.Unavailable -> {
                Text(
                    text = connectionState.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun MloLinkSummaryRow(link: WifiMloLinkInfo) {
    val detailParts = buildList {
        add(link.band.shortLabel)
        link.channel?.let { add("CH $it") }
        link.rssiDbm?.let { add("$it dBm") }
        if (link.txLinkSpeedMbps != null || link.rxLinkSpeedMbps != null) {
            add("TX ${link.txLinkSpeedMbps ?: "—"}/RX ${link.rxLinkSpeedMbps ?: "—"}")
        }
        add(link.stateLabel)
    }
    KeyValueRow(
        label = "MLO #${link.linkId}",
        value = detailParts.joinToString(" · "),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WifiHardwareCard(
    hardwareInfo: WifiHardwareInfo,
    isScanThrottleEnabled: Boolean?,
) {
    val supportedBands = buildList {
        if (hardwareInfo.supports24Ghz) add("2.4 GHz")
        if (hardwareInfo.supports5Ghz) add("5 GHz")
        if (hardwareInfo.supports6Ghz) add("6 GHz")
        if (hardwareInfo.supports60Ghz) add("60 GHz")
    }.takeIf { it.isNotEmpty() }?.joinToString(" / ")

    InfoCard(
        title = stringResource(R.string.wifi_hw_section_title),
        iconRes = R.drawable.ic_settings,
    ) {
        KeyValueRow(
            label = stringResource(R.string.wifi_hw_bands),
            value = supportedBands,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.wifi_hw_scan_throttle),
            value = when (isScanThrottleEnabled) {
                true -> stringResource(R.string.wifi_hw_throttle_on)
                false -> stringResource(R.string.wifi_hw_throttle_off)
                null -> null
            },
            monospaceValue = false,
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusBadge(
                text = "Wi-Fi 6",
                tone = if (hardwareInfo.supportsWifi6) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = "Wi-Fi 7",
                tone = if (hardwareInfo.supportsWifi7) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
            StatusBadge(
                text = "802.11mc RTT",
                tone = if (hardwareInfo.supportsRtt) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
            )
        }
    }
}

@Composable
private fun WifiScanHeaderCard(
    scanState: WifiScanState,
    canTriggerManualScan: Boolean,
    selectedBand: WifiBand?,
    sortOrder: WifiApSortOrder,
    bandCounts: Map<WifiBand, Int>,
    onTriggerManualScan: () -> Unit,
    onSelectBand: (WifiBand?) -> Unit,
    onSelectSortOrder: (WifiApSortOrder) -> Unit,
) {
    val bandFilterOptions = buildList {
        add(null)
        add(WifiBand.BAND_2_4_GHZ)
        add(WifiBand.BAND_5_GHZ)
        add(WifiBand.BAND_6_GHZ)
        if ((bandCounts[WifiBand.BAND_60_GHZ] ?: 0) > 0) {
            add(WifiBand.BAND_60_GHZ)
        }
    }

    InfoCard(
        title = stringResource(R.string.wifi_scan_section_title),
        iconRes = R.drawable.ic_nav_wifi,
        trailing = {
            StatusBadge(
                text = stringResource(R.string.wifi_scan_count_badge, scanState.accessPoints.size),
                tone = BadgeTone.INFO,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = scanState.lastScanUpdatedAtMillis?.let { timestamp ->
                    stringResource(R.string.wifi_scan_last_updated, formatWifiTime(timestamp))
                } ?: stringResource(R.string.value_placeholder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onTriggerManualScan,
                enabled = canTriggerManualScan,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (scanState.triggerStatus == WifiScanTriggerStatus.SCANNING) {
                            R.string.wifi_action_scanning
                        } else {
                            R.string.wifi_action_scan
                        },
                    ),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))

        when (scanState.triggerStatus) {
            WifiScanTriggerStatus.SCANNING -> {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.wifi_scan_status_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            WifiScanTriggerStatus.THROTTLED -> {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.wifi_scan_status_throttled),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            WifiScanTriggerStatus.IDLE,
            WifiScanTriggerStatus.UNAVAILABLE,
            -> Unit
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = bandFilterOptions,
                key = { it?.name ?: "ALL" },
            ) { band ->
                val count = if (band == null) {
                    scanState.accessPoints.size
                } else {
                    bandCounts[band] ?: 0
                }
                val label = if (band == null) {
                    "${stringResource(R.string.wifi_scan_filter_all)} ($count)"
                } else {
                    "${band.shortLabel} ($count)"
                }
                FilterChip(
                    selected = selectedBand == band,
                    onClick = { onSelectBand(band) },
                    label = { Text(text = label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = WifiApSortOrder.entries,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WifiApRowCard(
    ap: WifiApInfo,
    isConnected: Boolean,
    onClick: () -> Unit,
) {
    val signalLevel = SignalLevel.fromWifiRssi(ap.rssiDbm)
    val displaySsid = ap.ssid.ifBlank { stringResource(R.string.wifi_hidden_ssid) }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = displaySsid,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ap.ssid.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isConnected) {
                    StatusBadge(
                        text = stringResource(R.string.wifi_status_connected),
                        tone = BadgeTone.SUCCESS,
                    )
                }
                StatusBadge(
                    text = "${ap.rssiDbm} dBm",
                    tone = signalLevel.toBadgeTone(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ap.bssid.ifBlank { stringResource(R.string.value_placeholder) },
                        style = TelemetryMonoBodyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${ap.bandLabel} · ${formatFrequencyChannel(ap.frequencyMhz, ap.channel)} · ${ap.channelWidthLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = stringResource(R.string.overview_tap_for_detail),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (ap.wifiStandardLabel != "未知") {
                    StatusBadge(text = ap.wifiStandardLabel, tone = BadgeTone.INFO)
                }
                ap.securityTypeLabels.firstOrNull()?.let { security ->
                    StatusBadge(text = security, tone = BadgeTone.NEUTRAL)
                }
                if (ap.mldMacAddress != null || ap.affiliatedLinks.isNotEmpty()) {
                    StatusBadge(text = "MLO", tone = BadgeTone.SUCCESS)
                }
                if (ap.supports80211mc) {
                    StatusBadge(text = "802.11mc", tone = BadgeTone.NEUTRAL)
                }
                if (ap.supports80211az) {
                    StatusBadge(text = "802.11az", tone = BadgeTone.NEUTRAL)
                }
            }
        }
    }
}

internal fun SignalLevel.toBadgeTone(): BadgeTone = when (this) {
    SignalLevel.GREAT, SignalLevel.GOOD -> BadgeTone.SUCCESS
    SignalLevel.MODERATE -> BadgeTone.INFO
    SignalLevel.POOR -> BadgeTone.WARNING
    SignalLevel.NONE -> BadgeTone.ERROR
}

internal fun SignalLevel.labelRes(): Int = when (this) {
    SignalLevel.GREAT -> R.string.wifi_signal_great
    SignalLevel.GOOD -> R.string.wifi_signal_good
    SignalLevel.MODERATE -> R.string.wifi_signal_moderate
    SignalLevel.POOR -> R.string.wifi_signal_poor
    SignalLevel.NONE -> R.string.wifi_signal_none
}

private fun WifiApSortOrder.labelRes(): Int = when (this) {
    WifiApSortOrder.RSSI_DESC -> R.string.wifi_scan_sort_rssi
    WifiApSortOrder.FREQUENCY_ASC -> R.string.wifi_scan_sort_freq
    WifiApSortOrder.SSID_ASC -> R.string.wifi_scan_sort_ssid
}

internal fun formatWifiTime(timeMillis: Long): String =
    WIFI_TIME_FORMATTER.format(Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()))

@Preview(showBackground = true)
@Composable
private fun WifiScreenPreview() {
    val sampleAp1 = WifiApInfo(
        apKey = "AA:BB:CC:DD:EE:01",
        ssid = "Lab-WiFi7",
        bssid = "AA:BB:CC:DD:EE:01",
        rssiDbm = -48,
        frequencyMhz = 5180,
        channel = 36,
        band = WifiBand.BAND_5_GHZ,
        bandLabel = "5 GHz",
        channelWidthLabel = "160 MHz",
        wifiStandardLabel = "Wi-Fi 7",
        capabilities = "[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]",
        securityTypeLabels = listOf("WPA3-SAE"),
        timestampMicros = 123456789L,
        supports80211mc = true,
        supports80211az = true,
        mldMacAddress = "AA:BB:CC:DD:EE:00",
    )
    val sampleAp2 = WifiApInfo(
        apKey = "11:22:33:44:55:66",
        ssid = "",
        bssid = "11:22:33:44:55:66",
        rssiDbm = -76,
        frequencyMhz = 2437,
        channel = 6,
        band = WifiBand.BAND_2_4_GHZ,
        bandLabel = "2.4 GHz",
        channelWidthLabel = "20 MHz",
        wifiStandardLabel = "Wi-Fi 4",
        capabilities = "[WPA2-PSK-CCMP][ESS]",
        securityTypeLabels = listOf("WPA/WPA2-PSK"),
        timestampMicros = 123456700L,
    )

    LocationInfoTheme {
        WifiScreen(
            uiState = WifiUiState(
                permissionState = PermissionState(
                    hasFineLocation = true,
                    hasCoarseLocation = true,
                    hasReadPhoneState = true,
                    isLocationEnabled = true,
                    isWifiEnabled = true,
                    gmsStatus = GmsAvailabilityStatus.Available,
                ),
                connectionState = WifiConnectionState.Connected(
                    ConnectedWifiInfo(
                        ssid = "Lab-WiFi7",
                        bssid = "AA:BB:CC:DD:EE:01",
                        rssiDbm = -48,
                        frequencyMhz = 5180,
                        channel = 36,
                        band = WifiBand.BAND_5_GHZ,
                        bandLabel = "5 GHz",
                        wifiStandardLabel = "Wi-Fi 7 (11be)",
                        linkSpeedMbps = 2401,
                        txLinkSpeedMbps = 2401,
                        rxLinkSpeedMbps = 2401,
                        securityTypeLabel = "WPA3-SAE",
                        mldMacAddress = "AA:BB:CC:DD:EE:00",
                        affiliatedLinkCount = 2,
                    ),
                ),
                scanState = WifiScanState(
                    accessPoints = listOf(sampleAp1, sampleAp2),
                    lastScanUpdatedAtMillis = 1_700_000_000_000L,
                    isScanThrottleEnabled = true,
                ),
                hardwareInfo = WifiHardwareInfo(
                    supports24Ghz = true,
                    supports5Ghz = true,
                    supports6Ghz = true,
                    supportsWifi6 = true,
                    supportsWifi7 = true,
                    supportsRtt = true,
                    isScanThrottleEnabled = true,
                ),
                filteredAps = listOf(sampleAp1, sampleAp2),
                bandCounts = mapOf(
                    WifiBand.BAND_5_GHZ to 1,
                    WifiBand.BAND_2_4_GHZ to 1,
                ),
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
            onTogglePause = {},
            onTriggerManualScan = {},
            onSelectBand = {},
            onSelectSortOrder = {},
            onOpenApDetail = {},
        )
    }
}
