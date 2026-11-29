package com.l0kayata.locationinfo.feature.cell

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
import com.l0kayata.locationinfo.core.ui.AppTopBar
import com.l0kayata.locationinfo.core.ui.BadgeTone
import com.l0kayata.locationinfo.core.ui.EmptyPermissionView
import com.l0kayata.locationinfo.core.ui.InfoCard
import com.l0kayata.locationinfo.core.ui.KeyValueRow
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_PRIMARY_SERVING
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.model.formatBandwidthKhz
import com.l0kayata.locationinfo.data.model.formatBandwidthsKhz
import com.l0kayata.locationinfo.data.model.formatCellBands
import com.l0kayata.locationinfo.data.model.formatCellPrimaryId
import com.l0kayata.locationinfo.data.model.formatSignalDb
import com.l0kayata.locationinfo.data.model.formatSignalDbm
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle

@Composable
fun CellDetailRoute(
    subId: Int,
    cellKey: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: CellDetailViewModel = viewModel(
        key = "cell_detail_${subId}_$cellKey",
        factory = CellDetailViewModel.factory(
            container = container,
            subId = subId,
            cellKey = cellKey,
        ),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CellDetailScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Composable
fun CellDetailScreen(
    uiState: CellDetailUiState,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cell = uiState.cell
    val topTitle = if (cell != null) {
        "${cell.rat.shortLabel} · ${formatCellPrimaryId(cell)}"
    } else {
        stringResource(R.string.cell_detail_title)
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
            if (cell == null) {
                item(key = "cell_missing") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_detail_missing_title),
                        description = stringResource(R.string.cell_detail_missing_desc),
                        iconRes = R.drawable.ic_nav_cell,
                    )
                }
                item(key = "cell_missing_meta") {
                    InfoCard(
                        title = stringResource(R.string.cell_detail_meta_title),
                        iconRes = R.drawable.ic_nav_cell,
                    ) {
                        KeyValueRow(
                            label = stringResource(R.string.cell_field_sub_id),
                            value = uiState.subId.toString(),
                        )
                        KeyValueRow(
                            label = stringResource(R.string.cell_field_cell_key),
                            value = uiState.cellKey,
                        )
                    }
                }
                return@LazyColumn
            }

            if (!uiState.isCurrentlyPresent) {
                item(key = "cell_stale_notice") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.cell_detail_stale_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            item(key = "cell_basic") {
                CellBasicIdentityCard(
                    cell = cell,
                    simSlot = uiState.simSlot,
                    isCurrentlyPresent = uiState.isCurrentlyPresent,
                )
            }

            item(key = "cell_rf") {
                CellRfCard(
                    cell = cell,
                    simSlot = uiState.simSlot,
                )
            }

            item(key = "cell_signal") {
                CellSignalCard(cell = cell)
            }

            item(key = "cell_meta") {
                InfoCard(
                    title = stringResource(R.string.cell_detail_meta_title),
                ) {
                    KeyValueRow(
                        label = stringResource(R.string.cell_field_sub_id),
                        value = uiState.subId.toString(),
                    )
                    KeyValueRow(
                        label = stringResource(R.string.cell_field_cell_key),
                        value = cell.cellKey,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.cell_field_hw_timestamp),
                        value = cell.timestampMillis.takeIf { it > 0L }?.toString(),
                    )
                    uiState.lastUpdatedAtMillis?.let { updated ->
                        KeyValueRow(
                            label = stringResource(R.string.cell_sim_field_updated),
                            value = formatCellTime(updated),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CellBasicIdentityCard(
    cell: CellTowerInfo,
    simSlot: SimSlotInfo?,
    isCurrentlyPresent: Boolean,
) {
    val yesText = stringResource(R.string.cell_yes)
    val noText = stringResource(R.string.cell_no)

    InfoCard(
        title = stringResource(R.string.cell_detail_basic_title),
        iconRes = R.drawable.ic_nav_cell,
        trailing = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(
                    text = cell.rat.shortLabel,
                    tone = cell.rat.toBadgeTone(),
                )
                if (!isCurrentlyPresent) {
                    StatusBadge(
                        text = stringResource(R.string.cell_detail_stale_badge),
                        tone = BadgeTone.WARNING,
                    )
                }
            }
        },
    ) {
        if (simSlot != null) {
            KeyValueRow(
                label = stringResource(R.string.cell_field_sim),
                value = "${simSlot.slotLabel} · ${simSlot.carrierName.ifBlank { simSlot.displayName }}",
                monospaceValue = false,
            )
        }
        KeyValueRow(
            label = stringResource(R.string.cell_field_rat),
            value = cell.rat.label,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.cell_field_conn_status),
            value = cell.connectionStatusLabel,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.cell_field_registered),
            value = if (cell.isRegistered) yesText else noText,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.cell_field_plmn),
            value = cell.plmn,
        )
        val operatorName = listOfNotNull(
            cell.operatorAlphaLong,
            cell.operatorAlphaShort?.takeIf { it != cell.operatorAlphaLong },
        ).joinToString(" / ").takeIf { it.isNotBlank() }
        if (operatorName != null) {
            KeyValueRow(
                label = stringResource(R.string.cell_field_operator),
                value = operatorName,
                monospaceValue = false,
            )
        }
        if (cell.additionalPlmns.isNotEmpty()) {
            KeyValueRow(
                label = stringResource(R.string.cell_field_additional_plmns),
                value = cell.additionalPlmns.joinToString(", "),
            )
        }

        when (cell) {
            is CellTowerInfo.Nr -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_nci),
                    value = cell.nci?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_pci),
                    value = cell.pci?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_tac),
                    value = cell.tac?.toString(),
                )
            }

            is CellTowerInfo.Lte -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ci),
                    value = cell.ci?.toString(),
                )
                if (cell.enbId != null && cell.sectorId != null) {
                    KeyValueRow(
                        label = stringResource(R.string.cell_field_enb_sector),
                        value = "${cell.enbId} / ${cell.sectorId}",
                    )
                }
                KeyValueRow(
                    label = stringResource(R.string.cell_field_pci),
                    value = cell.pci?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_tac),
                    value = cell.tac?.toString(),
                )
            }

            is CellTowerInfo.Wcdma -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_cid),
                    value = cell.cid?.toString(),
                )
                if (cell.rncId != null && cell.shortCid != null) {
                    KeyValueRow(
                        label = stringResource(R.string.cell_field_rnc_short_cid),
                        value = "${cell.rncId} / ${cell.shortCid}",
                    )
                }
                KeyValueRow(
                    label = stringResource(R.string.cell_field_psc),
                    value = cell.psc?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_lac),
                    value = cell.lac?.toString(),
                )
            }

            is CellTowerInfo.Gsm -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_cid),
                    value = cell.cid?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_bsic),
                    value = cell.bsic?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_lac),
                    value = cell.lac?.toString(),
                )
            }

            is CellTowerInfo.Other -> {
                if (cell.summary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.cell_field_other_summary),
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
                            text = cell.summary,
                            style = TelemetryMonoBodyStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CellRfCard(
    cell: CellTowerInfo,
    simSlot: SimSlotInfo?,
) {
    InfoCard(
        title = stringResource(R.string.cell_detail_rf_title),
    ) {
        when (cell) {
            is CellTowerInfo.Nr -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_nrarfcn),
                    value = cell.nrarfcn?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_bands),
                    value = formatCellBands(cell),
                )
                if (cell.isServing) {
                    formatBandwidthsKhz(simSlot?.cellBandwidthsKhz.orEmpty())?.let { bw ->
                        KeyValueRow(
                            label = stringResource(R.string.cell_field_bandwidth),
                            value = bw,
                        )
                    }
                }
            }

            is CellTowerInfo.Lte -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_earfcn),
                    value = cell.earfcn?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_bands),
                    value = formatCellBands(cell),
                )
                val bandwidthDisplay = formatBandwidthKhz(cell.bandwidthKhz)
                    ?: if (cell.isServing) formatBandwidthsKhz(simSlot?.cellBandwidthsKhz.orEmpty()) else null
                KeyValueRow(
                    label = stringResource(R.string.cell_field_bandwidth),
                    value = bandwidthDisplay,
                )
            }

            is CellTowerInfo.Wcdma -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_uarfcn),
                    value = cell.uarfcn?.toString(),
                )
            }

            is CellTowerInfo.Gsm -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_arfcn),
                    value = cell.arfcn?.toString(),
                )
            }

            is CellTowerInfo.Other -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rat),
                    value = cell.typeName,
                )
            }
        }

        if (cell.isServing && simSlot?.duplexModeLabel != null) {
            KeyValueRow(
                label = stringResource(R.string.cell_sim_field_duplex),
                value = simSlot.duplexModeLabel,
            )
        }
    }
}

@Composable
private fun CellSignalCard(cell: CellTowerInfo) {
    val signalLevel = resolveCellSignalLevel(cell)
    val levelDesc = "${cell.signalLevel}/4 (${stringResource(signalLevel.cellLabelRes())})"

    InfoCard(
        title = stringResource(R.string.cell_detail_signal_title),
        trailing = {
            StatusBadge(
                text = formatSignalDbm(cell.signalDbm),
                tone = if (cell.signalDbm != null) signalLevel.toCellBadgeTone() else BadgeTone.NEUTRAL,
            )
        },
    ) {
        KeyValueRow(
            label = stringResource(R.string.cell_field_signal_level),
            value = levelDesc,
        )

        when (cell) {
            is CellTowerInfo.Nr -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ss_rsrp),
                    value = formatSignalDbm(cell.ssRsrpDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ss_rsrq),
                    value = formatSignalDb(cell.ssRsrqDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ss_sinr),
                    value = formatSignalDb(cell.ssSinrDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_csi_rsrp),
                    value = formatSignalDbm(cell.csiRsrpDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_csi_rsrq),
                    value = formatSignalDb(cell.csiRsrqDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_csi_sinr),
                    value = formatSignalDb(cell.csiSinrDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ta_micros),
                    value = cell.timingAdvanceMicros?.let { "$it μs" },
                )
            }

            is CellTowerInfo.Lte -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rsrp),
                    value = formatSignalDbm(cell.rsrpDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rsrq),
                    value = formatSignalDb(cell.rsrqDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rssnr),
                    value = formatSignalDb(cell.rssnrDb),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rssi),
                    value = formatSignalDbm(cell.rssiDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_cqi),
                    value = if (cell.cqi != null || cell.cqiTableIndex != null) {
                        "${cell.cqi ?: "—"} / T${cell.cqiTableIndex ?: "—"}"
                    } else {
                        null
                    },
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ta),
                    value = cell.timingAdvance?.toString(),
                )
            }

            is CellTowerInfo.Wcdma -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rscp),
                    value = formatSignalDbm(cell.rscpDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ecno),
                    value = formatSignalDb(cell.ecNoDb),
                )
            }

            is CellTowerInfo.Gsm -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rssi),
                    value = formatSignalDbm(cell.rssiDbm),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ber),
                    value = cell.bitErrorRate?.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.cell_field_ta),
                    value = cell.timingAdvance?.toString(),
                )
            }

            is CellTowerInfo.Other -> {
                KeyValueRow(
                    label = stringResource(R.string.cell_field_rssi),
                    value = formatSignalDbm(cell.signalDbm),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CellDetailScreenPreview() {
    LocationInfoTheme {
        CellDetailScreen(
            uiState = CellDetailUiState(
                subId = 1,
                cellKey = "nr:id:460_00:123456789:627264",
                simSlot = SimSlotInfo(
                    subscriptionId = 1,
                    slotIndex = 0,
                    displayName = "中国移动",
                    carrierName = "中国移动",
                    mccMnc = "460-00",
                    duplexModeLabel = "TDD",
                ),
                cell = CellTowerInfo.Nr(
                    cellKey = "nr:id:460_00:123456789:627264",
                    isRegistered = true,
                    isServing = true,
                    connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
                    connectionStatusLabel = "主服务 (Primary)",
                    mcc = "460",
                    mnc = "00",
                    operatorAlphaLong = "CHINA MOBILE",
                    signalDbm = -84,
                    signalLevel = 4,
                    timestampMillis = 987654321L,
                    nci = 123456789L,
                    pci = 108,
                    tac = 41234,
                    nrarfcn = 627264,
                    bands = listOf(78),
                    ssRsrpDbm = -84,
                    ssRsrqDb = -9,
                    ssSinrDb = 24,
                    timingAdvanceMicros = 12,
                ),
                isCurrentlyPresent = true,
                lastUpdatedAtMillis = 1_730_000_000_000L,
            ),
            onNavigateBack = {},
        )
    }
}
