package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.EmptyPermissionView
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.model.formatCarrierFrequencyMhz
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import java.util.Locale

@Composable
fun SatelliteDetailRoute(
    constellation: Int,
    svid: Int,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: SatelliteDetailViewModel = viewModel(
        key = "sat_${constellation}_$svid",
        factory = SatelliteDetailViewModel.factory(
            container = container,
            constellationType = constellation,
            svid = svid,
        ),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SatelliteDetailScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Composable
fun SatelliteDetailScreen(
    uiState: SatelliteDetailUiState,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = "${uiState.constellation.shortName} #${uiState.svid} · ${stringResource(R.string.gnss_satellite_detail_title)}"
    val yesLabel = stringResource(R.string.gnss_yes)
    val noLabel = stringResource(R.string.gnss_no)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = title,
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
            val primary = uiState.primarySignal
            if (primary == null) {
                item(key = "sat_missing") {
                    EmptyPermissionView(
                        title = stringResource(R.string.gnss_sat_detail_missing_title),
                        description = stringResource(R.string.gnss_sat_detail_missing_desc),
                        iconRes = R.drawable.ic_nav_gnss,
                    )
                }
            } else {
                item(key = "sat_common") {
                    InfoCard(
                        title = stringResource(R.string.gnss_sat_detail_common_title),
                        iconRes = R.drawable.ic_nav_gnss,
                        trailing = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!uiState.isCurrentlyVisible) {
                                    StatusBadge(
                                        text = stringResource(R.string.gnss_sat_detail_missing_title),
                                        tone = BadgeTone.WARNING,
                                    )
                                } else if (uiState.anyUsedInFix) {
                                    StatusBadge(
                                        text = stringResource(R.string.gnss_sat_used_badge),
                                        tone = BadgeTone.SUCCESS,
                                    )
                                }
                            }
                        },
                    ) {
                        KeyValueRow(
                            label = stringResource(R.string.gnss_sat_detail_constellation),
                            value = "${uiState.constellation.displayName} (${uiState.constellationType})",
                            monospaceValue = false,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.gnss_sat_detail_svid),
                            value = uiState.svid.toString(),
                        )
                        KeyValueRow(
                            label = stringResource(R.string.gnss_sat_detail_elevation_azimuth),
                            value = String.format(
                                Locale.US,
                                "%.1f° / %.1f°",
                                primary.elevationDegrees,
                                primary.azimuthDegrees,
                            ),
                        )
                        KeyValueRow(
                            label = stringResource(R.string.gnss_sat_detail_ephemeris_almanac),
                            value = "${if (uiState.hasEphemeris) yesLabel else noLabel} / ${
                                if (uiState.hasAlmanac) yesLabel else noLabel
                            }",
                            monospaceValue = false,
                        )
                        KeyValueRow(
                            label = stringResource(R.string.gnss_sat_detail_carrier_count),
                            value = uiState.signals.size.toString(),
                        )
                    }
                }

                item(key = "sat_carriers_title") {
                    Text(
                        text = stringResource(R.string.gnss_sat_detail_carriers_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                items(
                    items = uiState.signals,
                    key = { it.signalKey },
                ) { signal ->
                    CarrierSignalDetailCard(
                        signal = signal,
                        yesLabel = yesLabel,
                        noLabel = noLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun CarrierSignalDetailCard(
    signal: SatelliteSignalInfo,
    yesLabel: String,
    noLabel: String,
) {
    val carrierTitle = signal.frequencyBandLabel
        ?: formatCarrierFrequencyMhz(signal.carrierFrequencyHz)
        ?: stringResource(R.string.value_placeholder)

    InfoCard(
        title = carrierTitle,
        trailing = {
            if (signal.usedInFix) {
                StatusBadge(
                    text = stringResource(R.string.gnss_sat_used_badge),
                    tone = BadgeTone.SUCCESS,
                )
            }
        },
    ) {
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_detail_cn0),
            value = String.format(Locale.US, "%.1f dB-Hz", signal.cn0DbHz),
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_detail_baseband_cn0),
            value = signal.basebandCn0DbHz?.let { String.format(Locale.US, "%.1f dB-Hz", it) },
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_detail_carrier_freq),
            value = formatCarrierFrequencyMhz(signal.carrierFrequencyHz),
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_detail_used_in_fix),
            value = if (signal.usedInFix) yesLabel else noLabel,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.gnss_sat_detail_ephemeris_almanac),
            value = "${if (signal.hasEphemeris) yesLabel else noLabel} / ${
                if (signal.hasAlmanac) yesLabel else noLabel
            }",
            monospaceValue = false,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SatelliteDetailScreenPreview() {
    LocationInfoTheme {
        SatelliteDetailScreen(
            uiState = SatelliteDetailUiState(
                constellationType = GnssConstellation.GPS.typeId,
                svid = 12,
                isCurrentlyVisible = true,
                signals = listOf(
                    SatelliteSignalInfo(
                        signalKey = "1:12:1575420:0",
                        constellationType = GnssConstellation.GPS.typeId,
                        constellation = GnssConstellation.GPS,
                        svid = 12,
                        cn0DbHz = 38.4f,
                        basebandCn0DbHz = 34.2f,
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
                        basebandCn0DbHz = 31.8f,
                        elevationDegrees = 62.5f,
                        azimuthDegrees = 144.0f,
                        carrierFrequencyHz = 1_176_450_000f,
                        frequencyBandLabel = "L5",
                        hasEphemeris = true,
                        hasAlmanac = true,
                        usedInFix = true,
                    ),
                ),
            ),
            onNavigateBack = {},
        )
    }
}
