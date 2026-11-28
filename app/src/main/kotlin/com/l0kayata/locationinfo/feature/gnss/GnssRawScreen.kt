package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
import com.l0kayata.locationinfo.data.model.GnssClockSnapshot
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.RawMeasurementItem
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.model.formatAdrState
import com.l0kayata.locationinfo.data.model.formatCarrierFrequencyMhz
import com.l0kayata.locationinfo.data.model.formatGnssMeasurementState
import com.l0kayata.locationinfo.data.model.formatMultipathIndicator
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import java.util.Locale

@Composable
fun GnssRawRoute(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: GnssRawViewModel = viewModel(
        factory = GnssRawViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    GnssRawScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onTogglePause = viewModel::togglePause,
        modifier = modifier,
    )
}

@Composable
fun GnssRawScreen(
    uiState: GnssRawUiState,
    onNavigateBack: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_raw_title),
                onNavigateBack = onNavigateBack,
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
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.hardwareInfo.hasMeasurements) {
                item(key = "raw_unsupported") {
                    EmptyPermissionView(
                        title = stringResource(R.string.gnss_raw_unsupported_title),
                        description = stringResource(R.string.gnss_raw_unsupported_desc),
                    )
                }
            }

            val clock = uiState.snapshot.clock
            if (clock == null && uiState.snapshot.measurements.isEmpty()) {
                item(key = "raw_empty") {
                    EmptyPermissionView(
                        title = stringResource(R.string.gnss_raw_title),
                        description = stringResource(R.string.gnss_raw_empty),
                        iconRes = R.drawable.ic_nav_gnss,
                    )
                }
            } else {
                if (clock != null) {
                    item(key = "raw_clock") {
                        GnssClockCard(
                            clock = clock,
                            updatedAtMillis = uiState.snapshot.updatedAtMillis,
                        )
                    }
                }

                if (uiState.snapshot.agcList.isNotEmpty()) {
                    item(key = "raw_agc") {
                        InfoCard(
                            title = stringResource(R.string.gnss_raw_agc_title),
                            iconRes = R.drawable.ic_settings,
                        ) {
                            uiState.snapshot.agcList.forEach { agc ->
                                KeyValueRow(
                                    label = "${agc.constellation.shortName} ${
                                        String.format(Locale.US, "%.2f MHz", agc.carrierFrequencyHz / 1_000_000.0)
                                    }",
                                    value = String.format(Locale.US, "%.2f dB", agc.levelDb),
                                )
                            }
                        }
                    }
                }

                item(key = "raw_measurements_header") {
                    Text(
                        text = stringResource(
                            R.string.gnss_raw_measurements_title,
                            uiState.snapshot.measurements.size,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                items(
                    items = uiState.snapshot.measurements,
                    key = { it.measurementKey },
                ) { item ->
                    RawMeasurementCard(item = item)
                }
            }
        }
    }
}

@Composable
private fun GnssClockCard(
    clock: GnssClockSnapshot,
    updatedAtMillis: Long?,
) {
    InfoCard(
        title = stringResource(R.string.gnss_raw_clock_title),
        iconRes = R.drawable.ic_nav_gnss,
        trailing = {
            updatedAtMillis?.let(::formatEpochTime)?.let { timeText ->
                StatusBadge(text = timeText, tone = BadgeTone.INFO)
            }
        },
    ) {
        KeyValueRow(label = "TimeNanos", value = "${clock.timeNanos} ns")
        KeyValueRow(label = "FullBiasNanos", value = clock.fullBiasNanos?.let { "$it ns" })
        KeyValueRow(
            label = "BiasNanos",
            value = clock.biasNanos?.let { String.format(Locale.US, "%.3f ns", it) },
        )
        KeyValueRow(
            label = "BiasUncertainty",
            value = clock.biasUncertaintyNanos?.let { String.format(Locale.US, "±%.3f ns", it) },
        )
        KeyValueRow(
            label = "Drift (ns/s)",
            value = clock.driftNanosPerSecond?.let { String.format(Locale.US, "%.3f", it) },
        )
        KeyValueRow(
            label = "DiscontinuityCount",
            value = clock.hardwareClockDiscontinuityCount.toString(),
        )
        KeyValueRow(label = "LeapSecond", value = clock.leapSecond?.toString())
        clock.elapsedRealtimeNanos?.let { rtNanos ->
            KeyValueRow(label = "ElapsedRealtimeNanos", value = "$rtNanos ns")
        }
    }
}

@Composable
private fun RawMeasurementCard(item: RawMeasurementItem) {
    val headerTitle = buildString {
        append(item.constellation.shortName)
        append(" #")
        append(item.svid)
        item.frequencyBandLabel?.let { append(" · ").append(it) }
        item.codeType?.let { append(" (").append(it).append(")") }
    }

    InfoCard(
        title = headerTitle,
        trailing = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(
                    text = String.format(Locale.US, "%.1f dB-Hz", item.cn0DbHz),
                    tone = if (item.cn0DbHz >= 30.0) BadgeTone.SUCCESS else BadgeTone.INFO,
                )
            }
        },
    ) {
        KeyValueRow(
            label = "Baseband CN0",
            value = item.basebandCn0DbHz?.let { String.format(Locale.US, "%.1f dB-Hz", it) },
        )
        KeyValueRow(
            label = "Carrier Frequency",
            value = formatCarrierFrequencyMhz(item.carrierFrequencyHz),
        )
        KeyValueRow(
            label = "Pseudorange Rate",
            value = String.format(
                Locale.US,
                "%.3f ±%.3f m/s",
                item.pseudorangeRateMps,
                item.pseudorangeRateUncertaintyMps,
            ),
        )
        KeyValueRow(
            label = "ADR State",
            value = formatAdrState(item.accumulatedDeltaRangeState),
        )
        KeyValueRow(
            label = "ADR Meters",
            value = String.format(
                Locale.US,
                "%.3f ±%.4f m",
                item.accumulatedDeltaRangeMeters,
                item.accumulatedDeltaRangeUncertaintyMeters,
            ),
        )
        KeyValueRow(
            label = "ReceivedSvTime",
            value = "${item.receivedSvTimeNanos} ±${item.receivedSvTimeUncertaintyNanos} ns",
        )
        KeyValueRow(
            label = "Multipath",
            value = formatMultipathIndicator(item.multipathIndicator),
        )
        KeyValueRow(
            label = "Tracking State",
            value = formatGnssMeasurementState(item.state),
        )
        item.snrInDb?.let { snr ->
            KeyValueRow(
                label = "SNR",
                value = String.format(Locale.US, "%.2f dB", snr),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GnssRawScreenPreview() {
    LocationInfoTheme {
        GnssRawScreen(
            uiState = GnssRawUiState(
                hardwareInfo = GnssHardwareInfo(hasMeasurements = true),
                snapshot = RawMeasurementSnapshot(
                    clock = GnssClockSnapshot(
                        timeNanos = 123_456_789_000L,
                        fullBiasNanos = -1_400_000_000_000_000L,
                        biasNanos = 0.425,
                        biasUncertaintyNanos = 12.5,
                        driftNanosPerSecond = -4.12,
                        hardwareClockDiscontinuityCount = 1,
                        leapSecond = 18,
                    ),
                    measurements = listOf(
                        RawMeasurementItem(
                            measurementKey = "1:12:1575420:C:0",
                            constellationType = GnssConstellation.GPS.typeId,
                            constellation = GnssConstellation.GPS,
                            svid = 12,
                            codeType = "C",
                            cn0DbHz = 38.2,
                            basebandCn0DbHz = 34.0,
                            carrierFrequencyHz = 1_575_420_000f,
                            frequencyBandLabel = "L1",
                            pseudorangeRateMps = 412.512,
                            pseudorangeRateUncertaintyMps = 0.045,
                            accumulatedDeltaRangeState = 1,
                            accumulatedDeltaRangeMeters = 12345.678,
                            accumulatedDeltaRangeUncertaintyMeters = 0.0021,
                            state = 15,
                            receivedSvTimeNanos = 250_000_000_000L,
                            receivedSvTimeUncertaintyNanos = 18L,
                            multipathIndicator = 2,
                            timeOffsetNanos = 0.0,
                        ),
                    ),
                    updatedAtMillis = 1_764_288_000_000L,
                ),
            ),
            onNavigateBack = {},
            onTogglePause = {},
        )
    }
}
