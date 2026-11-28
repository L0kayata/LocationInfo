package com.l0kayata.locationinfo.feature.wifi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.SignalLevel
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.EmptyPermissionView
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.ConnectedWifiInfo
import com.l0kayata.locationinfo.data.model.WifiApInfo
import com.l0kayata.locationinfo.data.model.WifiBand
import com.l0kayata.locationinfo.data.model.WifiMloLinkInfo
import com.l0kayata.locationinfo.data.model.formatFrequencyChannel
import com.l0kayata.locationinfo.data.model.formatLinkSpeed
import com.l0kayata.locationinfo.data.model.formatTxRxSpeed
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle

@Composable
fun WifiApDetailRoute(
    bssid: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: WifiApDetailViewModel = viewModel(
        key = "wifi_ap_${bssid.uppercase()}",
        factory = WifiApDetailViewModel.factory(
            container = container,
            bssid = bssid,
        ),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    WifiApDetailScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Composable
fun WifiApDetailScreen(
    uiState: WifiApDetailUiState,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ap = uiState.ap
    val connected = uiState.connectedInfo
    val yesLabel = stringResource(R.string.wifi_yes)
    val noLabel = stringResource(R.string.wifi_no)

    val titleName = ap?.ssid?.takeIf { it.isNotBlank() }
        ?: connected?.ssid?.takeIf { it.isNotBlank() }
    val topTitle = if (titleName != null) {
        "$titleName · ${stringResource(R.string.wifi_ap_detail_short_suffix)}"
    } else {
        stringResource(R.string.wifi_ap_detail_title)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = topTitle,
                onNavigateBack = onNavigateBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.hasAnyData) {
                item(key = "ap_missing") {
                    EmptyPermissionView(
                        title = stringResource(R.string.wifi_detail_missing_title),
                        description = stringResource(R.string.wifi_detail_missing_desc),
                        iconRes = R.drawable.ic_nav_wifi,
                    )
                }
                item(key = "ap_bssid_fallback") {
                    InfoCard(
                        title = stringResource(R.string.wifi_detail_basic_title),
                        iconRes = R.drawable.ic_nav_wifi,
                    ) {
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_bssid),
                            value = uiState.bssid,
                        )
                    }
                }
            } else {
                item(key = "ap_basic") {
                    val rssi = ap?.rssiDbm ?: connected?.rssiDbm
                    val displaySsid = when {
                        !ap?.ssid.isNullOrBlank() -> ap.ssid
                        !connected?.ssid.isNullOrBlank() -> connected.ssid
                        else -> stringResource(R.string.wifi_hidden_ssid)
                    }
                    InfoCard(
                        title = stringResource(R.string.wifi_detail_basic_title),
                        iconRes = R.drawable.ic_nav_wifi,
                        trailing = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (uiState.isConnectedAp) {
                                    StatusBadge(
                                        text = stringResource(R.string.wifi_status_connected),
                                        tone = BadgeTone.SUCCESS,
                                    )
                                }
                                if (ap != null && !uiState.isCurrentlyVisibleInScan) {
                                    StatusBadge(
                                        text = stringResource(R.string.wifi_detail_stale_badge),
                                        tone = BadgeTone.WARNING,
                                    )
                                }
                            }
                        },
                    ) {
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_ssid),
                            value = displaySsid,
                            monospaceValue = false,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_bssid),
                            value = uiState.bssid,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_rssi),
                            value = rssi?.let {
                                val level = SignalLevel.fromWifiRssi(it)
                                "$it dBm (${stringResource(level.labelRes())})"
                            },
                        )
                        if (ap != null) {
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_scan_timestamp),
                                value = ap.timestampMicros.takeIf { it > 0L }?.toString(),
                            )
                        }
                        uiState.scanUpdatedAtMillis?.let { updated ->
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_updated_time),
                                value = formatWifiTime(updated),
                            )
                        }
                    }
                }

                item(key = "ap_rf") {
                    val freqMhz = ap?.frequencyMhz ?: connected?.frequencyMhz ?: 0
                    val channel = ap?.channel ?: connected?.channel
                    val bandLabel = ap?.bandLabel ?: connected?.bandLabel
                    val standardLabel = ap?.wifiStandardLabel ?: connected?.wifiStandardLabel

                    InfoCard(
                        title = stringResource(R.string.wifi_detail_rf_title),
                    ) {
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_band),
                            value = bandLabel,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_freq_channel),
                            value = formatFrequencyChannel(freqMhz, channel),
                        )
                        if (ap != null) {
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_channel_width),
                                value = ap.channelWidthLabel,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_center_freq0),
                                value = ap.centerFreq0Mhz?.let { "$it MHz" },
                            )
                            if (ap.centerFreq1Mhz != null) {
                                KeyValueRow(
                                    label = stringResource(R.string.wifi_field_center_freq1),
                                    value = "${ap.centerFreq1Mhz} MHz",
                                )
                            }
                        }
                        KeyValueRow(
                            label = stringResource(R.string.wifi_field_standard),
                            value = standardLabel,
                            monospaceValue = false,
                        )
                    }
                }

                if (ap != null) {
                    item(key = "ap_capabilities") {
                        InfoCard(
                            title = stringResource(R.string.wifi_detail_capability_title),
                        ) {
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_security),
                                value = ap.securityTypeLabels.takeIf { it.isNotEmpty() }?.joinToString(" / "),
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_80211mc),
                                value = if (ap.supports80211mc) yesLabel else noLabel,
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_80211az),
                                value = if (ap.supports80211az) yesLabel else noLabel,
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_twt),
                                value = if (ap.isTwtResponder) yesLabel else noLabel,
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_passpoint),
                                value = if (ap.isPasspointNetwork) yesLabel else noLabel,
                                monospaceValue = false,
                            )
                            if (ap.capabilities.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.wifi_field_capabilities),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = ap.capabilities,
                                        style = TelemetryMonoBodyStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                val mldMac = ap?.mldMacAddress ?: connected?.mldMacAddress
                val mloLinkId = ap?.apMloLinkId ?: connected?.apMloLinkId
                val mloLinks = ap?.affiliatedLinks?.takeIf { it.isNotEmpty() }
                    ?: connected?.affiliatedLinks.orEmpty()

                if (mldMac != null || mloLinkId != null || mloLinks.isNotEmpty()) {
                    item(key = "ap_mlo") {
                        InfoCard(
                            title = stringResource(R.string.wifi_detail_mlo_title),
                        ) {
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_mld_mac),
                                value = mldMac,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_mlo_link_id),
                                value = mloLinkId?.toString(),
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_mlo_links),
                                value = mloLinks.size.toString(),
                            )
                            if (mloLinks.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(6.dp))
                                mloLinks.forEach { link ->
                                    MloLinkSummaryRow(link = link)
                                    if (link.apMacAddress != null) {
                                        KeyValueRow(
                                            label = "  AP MAC",
                                            value = link.apMacAddress,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (connected != null) {
                    item(key = "ap_connected_link") {
                        InfoCard(
                            title = stringResource(R.string.wifi_detail_connected_title),
                        ) {
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_link_speed),
                                value = formatLinkSpeed(connected.linkSpeedMbps),
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_tx_rx_speed),
                                value = formatTxRxSpeed(connected.txLinkSpeedMbps, connected.rxLinkSpeedMbps),
                            )
                            if (connected.maxSupportedTxLinkSpeedMbps != null ||
                                connected.maxSupportedRxLinkSpeedMbps != null
                            ) {
                                KeyValueRow(
                                    label = stringResource(R.string.wifi_field_max_tx_rx_speed),
                                    value = formatTxRxSpeed(
                                        connected.maxSupportedTxLinkSpeedMbps ?: -1,
                                        connected.maxSupportedRxLinkSpeedMbps ?: -1,
                                    ),
                                )
                            }
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_security),
                                value = connected.securityTypeLabel,
                                monospaceValue = false,
                            )
                            KeyValueRow(
                                label = stringResource(R.string.wifi_field_supplicant_state),
                                value = connected.supplicantStateLabel,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WifiApDetailScreenPreview() {
    LocationInfoTheme {
        WifiApDetailScreen(
            uiState = WifiApDetailUiState(
                bssid = "AA:BB:CC:DD:EE:01",
                ap = WifiApInfo(
                    apKey = "AA:BB:CC:DD:EE:01",
                    ssid = "Lab-WiFi7",
                    bssid = "AA:BB:CC:DD:EE:01",
                    rssiDbm = -51,
                    frequencyMhz = 5180,
                    channel = 36,
                    band = WifiBand.BAND_5_GHZ,
                    bandLabel = "5 GHz",
                    channelWidthLabel = "160 MHz",
                    centerFreq0Mhz = 5250,
                    wifiStandardLabel = "Wi-Fi 7",
                    capabilities = "[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS][MFPR][MFPC]",
                    securityTypeLabels = listOf("WPA3-SAE", "WPA/WPA2-PSK"),
                    timestampMicros = 890123456L,
                    supports80211mc = true,
                    supports80211az = true,
                    isTwtResponder = true,
                    mldMacAddress = "AA:BB:CC:DD:EE:00",
                    apMloLinkId = 1,
                    affiliatedLinks = listOf(
                        WifiMloLinkInfo(
                            linkId = 0,
                            band = WifiBand.BAND_2_4_GHZ,
                            channel = 6,
                            apMacAddress = "AA:BB:CC:DD:EE:02",
                            rssiDbm = -56,
                            txLinkSpeedMbps = 688,
                            rxLinkSpeedMbps = 688,
                            stateLabel = "ACTIVE",
                        ),
                        WifiMloLinkInfo(
                            linkId = 1,
                            band = WifiBand.BAND_5_GHZ,
                            channel = 36,
                            apMacAddress = "AA:BB:CC:DD:EE:01",
                            rssiDbm = -51,
                            txLinkSpeedMbps = 2401,
                            rxLinkSpeedMbps = 2401,
                            stateLabel = "ACTIVE",
                        ),
                    ),
                ),
                connectedInfo = ConnectedWifiInfo(
                    ssid = "Lab-WiFi7",
                    bssid = "AA:BB:CC:DD:EE:01",
                    rssiDbm = -51,
                    frequencyMhz = 5180,
                    channel = 36,
                    band = WifiBand.BAND_5_GHZ,
                    wifiStandardLabel = "Wi-Fi 7 (11be)",
                    linkSpeedMbps = 2401,
                    txLinkSpeedMbps = 2401,
                    rxLinkSpeedMbps = 2401,
                    securityTypeLabel = "WPA3-SAE",
                    supplicantStateLabel = "COMPLETED",
                ),
                isCurrentlyVisibleInScan = true,
                scanUpdatedAtMillis = 1_700_000_000_000L,
            ),
            onNavigateBack = {},
        )
    }
}
