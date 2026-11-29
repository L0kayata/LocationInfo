package com.l0kayata.locationinfo.feature.cell

import androidx.compose.foundation.BorderStroke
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
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_NONE
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_PRIMARY_SERVING
import com.l0kayata.locationinfo.data.model.CELL_CONNECTION_SECONDARY_SERVING
import com.l0kayata.locationinfo.data.model.CellRatType
import com.l0kayata.locationinfo.data.model.CellRefreshStatus
import com.l0kayata.locationinfo.data.model.CellSubscriptionState
import com.l0kayata.locationinfo.data.model.CellTowerInfo
import com.l0kayata.locationinfo.data.model.SimSlotInfo
import com.l0kayata.locationinfo.data.model.formatBandwidthKhz
import com.l0kayata.locationinfo.data.model.formatCellBands
import com.l0kayata.locationinfo.data.model.formatCellPrimaryId
import com.l0kayata.locationinfo.data.model.formatSignalDb
import com.l0kayata.locationinfo.data.model.formatSignalDbm
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CELL_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

@Composable
fun CellRoute(
    permissionActions: PermissionActions,
    onOpenCellDetail: (subId: Int, cellKey: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: CellViewModel = viewModel(
        factory = CellViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CellScreen(
        uiState = uiState,
        permissionActions = permissionActions,
        onSelectSubscription = viewModel::selectSubscription,
        onTogglePause = viewModel::togglePause,
        onRefreshCellInfo = viewModel::refreshCellInfo,
        onSelectNeighborRatFilter = viewModel::selectNeighborRatFilter,
        onOpenCellDetail = onOpenCellDetail,
        modifier = modifier,
    )
}

@Composable
fun CellScreen(
    uiState: CellUiState,
    permissionActions: PermissionActions,
    onSelectSubscription: (Int) -> Unit,
    onTogglePause: () -> Unit,
    onRefreshCellInfo: () -> Unit,
    onSelectNeighborRatFilter: (CellRatType?) -> Unit,
    onOpenCellDetail: (subId: Int, cellKey: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.cell_title),
                actions = {
                    if (uiState.isPaused) {
                        StatusBadge(
                            text = stringResource(R.string.cell_status_paused),
                            tone = BadgeTone.WARNING,
                        )
                    }
                    IconButton(
                        onClick = onRefreshCellInfo,
                        enabled = uiState.canRefresh,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.cell_action_refresh),
                        )
                    }
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            painter = painterResource(
                                if (uiState.isPaused) R.drawable.ic_play else R.drawable.ic_pause,
                            ),
                            contentDescription = stringResource(
                                if (uiState.isPaused) R.string.cell_action_resume else R.string.cell_action_pause,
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

            if (uiState.isPaused) {
                item(key = "cell_paused") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_status_paused),
                        description = stringResource(R.string.cell_paused_notice),
                        iconRes = R.drawable.ic_nav_cell,
                        actionLabel = stringResource(R.string.cell_action_resume),
                        onAction = onTogglePause,
                    )
                }
                return@LazyColumn
            }

            if (!uiState.permissionState.hasReadPhoneState) {
                item(key = "cell_no_phone_perm") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_title),
                        description = stringResource(R.string.cell_missing_phone_notice),
                        iconRes = R.drawable.ic_nav_cell,
                    )
                }
                return@LazyColumn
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
            } else if (!uiState.permissionState.hasFineLocation) {
                item(key = "cell_missing_fine") {
                    EmptyPermissionView(
                        title = stringResource(R.string.perm_label_fine_location),
                        description = stringResource(R.string.cell_missing_fine_notice),
                        iconRes = R.drawable.ic_nav_cell,
                    )
                }
            }

            if (uiState.activeSims.isEmpty()) {
                item(key = "no_active_sim") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_no_sim_title),
                        description = stringResource(R.string.cell_no_sim_desc),
                        iconRes = R.drawable.ic_nav_cell,
                    )
                }
                return@LazyColumn
            }

            if (uiState.activeSims.size > 1) {
                item(key = "sim_selector") {
                    SimSlotSelectorBar(
                        sims = uiState.activeSims,
                        selectedSubId = uiState.selectedSubId,
                        onSelectSubscription = onSelectSubscription,
                    )
                }
            }

            uiState.selectedSim?.let { sim ->
                item(key = "sim_status_${sim.subscriptionId}") {
                    SimStatusCard(
                        sim = sim,
                        state = uiState.selectedState,
                        canRefresh = uiState.canRefresh,
                        onRefreshCellInfo = onRefreshCellInfo,
                    )
                }
            }

            val selectedSubId = uiState.selectedSubId
            val selectedState = uiState.selectedState
            val unavailableReason = selectedState?.unavailableReason

            if (unavailableReason != null) {
                item(key = "cell_unavailable") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_serving_section_title),
                        description = unavailableReason,
                        iconRes = R.drawable.ic_nav_cell,
                    )
                }
                return@LazyColumn
            }

            item(key = "serving_header") {
                SectionHeaderCard(
                    title = stringResource(R.string.cell_serving_section_title),
                    count = uiState.servingCells.size,
                    refreshStatus = selectedState?.refreshStatus ?: CellRefreshStatus.IDLE,
                    canRefresh = uiState.canRefresh,
                    onRefresh = onRefreshCellInfo,
                )
            }

            if (uiState.servingCells.isEmpty()) {
                item(key = "serving_empty") {
                    EmptyPermissionView(
                        title = stringResource(R.string.cell_serving_section_title),
                        description = stringResource(R.string.cell_serving_empty),
                        iconRes = R.drawable.ic_nav_cell,
                        actionLabel = if (uiState.canRefresh) {
                            stringResource(R.string.cell_action_refresh)
                        } else {
                            null
                        },
                        onAction = onRefreshCellInfo,
                    )
                }
            } else {
                items(
                    items = uiState.servingCells,
                    key = { "serving_${selectedSubId}_${it.cellKey}" },
                ) { cell ->
                    CellTowerCard(
                        cell = cell,
                        onClick = {
                            if (selectedSubId != null) {
                                onOpenCellDetail(selectedSubId, cell.cellKey)
                            }
                        },
                    )
                }
            }

            item(key = "neighbor_header") {
                NeighborHeaderCard(
                    totalNeighbors = uiState.allNeighbors.size,
                    selectedRat = uiState.selectedNeighborRatFilter,
                    ratCounts = uiState.neighborRatCounts,
                    onSelectRat = onSelectNeighborRatFilter,
                )
            }

            when {
                uiState.allNeighbors.isEmpty() -> {
                    item(key = "neighbor_empty") {
                        EmptyPermissionView(
                            title = stringResource(R.string.cell_neighbor_section_title),
                            description = stringResource(R.string.cell_neighbor_empty),
                            iconRes = R.drawable.ic_nav_cell,
                        )
                    }
                }
                uiState.filteredNeighbors.isEmpty() -> {
                    item(key = "neighbor_filter_empty") {
                        EmptyPermissionView(
                            title = stringResource(R.string.cell_neighbor_section_title),
                            description = stringResource(R.string.cell_neighbor_filter_empty),
                            iconRes = R.drawable.ic_nav_cell,
                        )
                    }
                }
                else -> {
                    items(
                        items = uiState.filteredNeighbors,
                        key = { "neighbor_${selectedSubId}_${it.cellKey}" },
                    ) { cell ->
                        CellTowerCard(
                            cell = cell,
                            onClick = {
                                if (selectedSubId != null) {
                                    onOpenCellDetail(selectedSubId, cell.cellKey)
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
private fun SimSlotSelectorBar(
    sims: List<SimSlotInfo>,
    selectedSubId: Int?,
    onSelectSubscription: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        sims.forEach { sim ->
            val selected = sim.subscriptionId == selectedSubId
            val containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
            val contentColor = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val border = if (selected) {
                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            }

            Surface(
                onClick = { onSelectSubscription(sim.subscriptionId) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = containerColor,
                contentColor = contentColor,
                border = border,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = sim.slotLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        if (sim.isDefaultData) {
                            StatusBadge(
                                text = stringResource(R.string.cell_sim_default_data_badge),
                                tone = if (selected) BadgeTone.INFO else BadgeTone.NEUTRAL,
                            )
                        }
                    }
                    Text(
                        text = sim.carrierName.ifBlank { sim.displayName },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = sim.overrideNetworkTypeLabel,
                        style = TelemetryMonoBodyStyle,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimStatusCard(
    sim: SimSlotInfo,
    state: CellSubscriptionState?,
    canRefresh: Boolean,
    onRefreshCellInfo: () -> Unit,
) {
    val networkBadgeTone = when {
        sim.overrideNetworkTypeLabel.startsWith("5G") -> BadgeTone.SUCCESS
        sim.overrideNetworkTypeLabel.contains("LTE") -> BadgeTone.INFO
        sim.serviceStateLabel == "无服务" || sim.serviceStateLabel == "射频关闭" -> BadgeTone.WARNING
        else -> BadgeTone.NEUTRAL
    }

    InfoCard(
        title = "${sim.slotLabel} · ${sim.carrierName.ifBlank { sim.displayName }}",
        iconRes = R.drawable.ic_nav_cell,
        trailing = {
            StatusBadge(
                text = sim.overrideNetworkTypeLabel,
                tone = networkBadgeTone,
            )
        },
    ) {
        val carrierDetail = buildList {
            val op = sim.operatorAlphaLong?.takeIf { it.isNotBlank() } ?: sim.carrierName
            if (op.isNotBlank()) add(op)
            if (sim.displayName.isNotBlank() && sim.displayName != op) {
                add(sim.displayName)
            }
        }.joinToString(" / ")

        KeyValueRow(
            label = stringResource(R.string.cell_sim_field_carrier),
            value = carrierDetail,
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.cell_sim_field_plmn),
            value = listOfNotNull(sim.mccMnc, sim.countryIso).joinToString(" · "),
        )
        KeyValueRow(
            label = stringResource(R.string.cell_sim_field_network),
            value = if (sim.overrideNetworkTypeLabel != sim.dataNetworkTypeLabel) {
                "${sim.overrideNetworkTypeLabel} (${sim.dataNetworkTypeLabel})"
            } else {
                sim.overrideNetworkTypeLabel
            },
            monospaceValue = false,
        )
        KeyValueRow(
            label = stringResource(R.string.cell_sim_field_service_state),
            value = buildString {
                append(sim.serviceStateLabel)
                if (sim.isRoaming) {
                    append(" · ")
                    append(stringResource(R.string.cell_sim_roaming_badge))
                }
            },
            monospaceValue = false,
        )
        if (sim.duplexModeLabel != null) {
            KeyValueRow(
                label = stringResource(R.string.cell_sim_field_duplex),
                value = sim.duplexModeLabel,
            )
        }
        val simTypeText = buildList {
            add(
                if (sim.isEmbedded) {
                    stringResource(R.string.cell_sim_esim_badge)
                } else {
                    stringResource(R.string.cell_sim_physical)
                },
            )
            if (sim.isDefaultData) {
                add(stringResource(R.string.cell_sim_default_data_badge))
            }
            add("subId=${sim.subscriptionId}")
        }.joinToString(" · ")
        KeyValueRow(
            label = stringResource(R.string.cell_sim_field_sim_type),
            value = simTypeText,
            monospaceValue = false,
        )
        state?.lastUpdatedAtMillis?.let { updated ->
            KeyValueRow(
                label = stringResource(R.string.cell_sim_field_updated),
                value = formatCellTime(updated),
            )
        }

        val refreshStatus = state?.refreshStatus ?: CellRefreshStatus.IDLE
        if (refreshStatus == CellRefreshStatus.REFRESHING || refreshStatus == CellRefreshStatus.FAILED) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    if (refreshStatus == CellRefreshStatus.REFRESHING) {
                        R.string.cell_refresh_status_refreshing
                    } else {
                        R.string.cell_refresh_status_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (refreshStatus == CellRefreshStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onRefreshCellInfo,
                enabled = canRefresh,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (refreshStatus == CellRefreshStatus.REFRESHING) {
                            R.string.cell_action_refreshing
                        } else {
                            R.string.cell_action_refresh
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun SectionHeaderCard(
    title: String,
    count: Int,
    refreshStatus: CellRefreshStatus,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatusBadge(
                text = stringResource(R.string.cell_count_badge, count),
                tone = BadgeTone.INFO,
            )
            TextButton(
                onClick = onRefresh,
                enabled = canRefresh,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (refreshStatus == CellRefreshStatus.REFRESHING) {
                            R.string.cell_action_refreshing
                        } else {
                            R.string.cell_action_refresh
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun NeighborHeaderCard(
    totalNeighbors: Int,
    selectedRat: CellRatType?,
    ratCounts: Map<CellRatType, Int>,
    onSelectRat: (CellRatType?) -> Unit,
) {
    InfoCard(
        title = stringResource(R.string.cell_neighbor_section_title),
        trailing = {
            StatusBadge(
                text = stringResource(R.string.cell_count_badge, totalNeighbors),
                tone = BadgeTone.NEUTRAL,
            )
        },
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "rat_all") {
                FilterChip(
                    selected = selectedRat == null,
                    onClick = { onSelectRat(null) },
                    label = {
                        Text(text = "${stringResource(R.string.cell_filter_all)} ($totalNeighbors)")
                    },
                )
            }
            val filterOptions = listOf(
                CellRatType.NR,
                CellRatType.LTE,
                CellRatType.WCDMA,
                CellRatType.GSM,
                CellRatType.OTHER,
            ).filter { rat ->
                (ratCounts[rat] ?: 0) > 0 || selectedRat == rat || rat == CellRatType.NR || rat == CellRatType.LTE
            }
            items(
                items = filterOptions,
                key = { it.name },
            ) { rat ->
                val count = ratCounts[rat] ?: 0
                FilterChip(
                    selected = selectedRat == rat,
                    onClick = { onSelectRat(if (selectedRat == rat) null else rat) },
                    label = {
                        Text(text = "${rat.shortLabel} ($count)")
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CellTowerCard(
    cell: CellTowerInfo,
    onClick: () -> Unit,
) {
    val signalLevel = resolveCellSignalLevel(cell)
    val signalBadgeText = cell.signalDbm?.let { "$it dBm" } ?: stringResource(R.string.value_placeholder)

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusBadge(
                    text = cell.rat.shortLabel,
                    tone = cell.rat.toBadgeTone(),
                )
                Text(
                    text = formatCellPrimaryId(cell),
                    style = TelemetryMonoBodyStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(
                    text = signalBadgeText,
                    tone = if (cell.signalDbm != null) signalLevel.toCellBadgeTone() else BadgeTone.NEUTRAL,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = stringResource(R.string.overview_tap_for_detail),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (cell.isServing) {
                    StatusBadge(
                        text = cell.connectionStatusLabel,
                        tone = if (cell.connectionStatus == CELL_CONNECTION_PRIMARY_SERVING) {
                            BadgeTone.SUCCESS
                        } else {
                            BadgeTone.INFO
                        },
                    )
                }
                formatCellBands(cell)?.let { bands ->
                    StatusBadge(text = bands, tone = BadgeTone.NEUTRAL)
                }
                if (cell is CellTowerInfo.Lte) {
                    formatBandwidthKhz(cell.bandwidthKhz)?.let { bw ->
                        StatusBadge(text = bw, tone = BadgeTone.NEUTRAL)
                    }
                }
                cell.plmn?.let { plmn ->
                    StatusBadge(text = plmn, tone = BadgeTone.NEUTRAL)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            when (cell) {
                is CellTowerInfo.Nr -> {
                    MetricSummaryRow(
                        leftLabel = "PCI / TAC",
                        leftValue = "${cell.pci ?: "—"} / ${cell.tac ?: "—"}",
                        rightLabel = "NRARFCN",
                        rightValue = cell.nrarfcn?.toString() ?: "—",
                    )
                    MetricSummaryRow(
                        leftLabel = "SS-RSRP / RSRQ",
                        leftValue = "${formatSignalDbm(cell.ssRsrpDbm)} / ${formatSignalDb(cell.ssRsrqDb)}",
                        rightLabel = "SS-SINR",
                        rightValue = formatSignalDb(cell.ssSinrDb),
                    )
                }

                is CellTowerInfo.Lte -> {
                    MetricSummaryRow(
                        leftLabel = "PCI / TAC",
                        leftValue = "${cell.pci ?: "—"} / ${cell.tac ?: "—"}",
                        rightLabel = "EARFCN",
                        rightValue = cell.earfcn?.toString() ?: "—",
                    )
                    MetricSummaryRow(
                        leftLabel = "RSRP / RSRQ",
                        leftValue = "${formatSignalDbm(cell.rsrpDbm)} / ${formatSignalDb(cell.rsrqDb)}",
                        rightLabel = "SNR",
                        rightValue = formatSignalDb(cell.rssnrDb),
                    )
                }

                is CellTowerInfo.Wcdma -> {
                    MetricSummaryRow(
                        leftLabel = "PSC / LAC",
                        leftValue = "${cell.psc ?: "—"} / ${cell.lac ?: "—"}",
                        rightLabel = "UARFCN",
                        rightValue = cell.uarfcn?.toString() ?: "—",
                    )
                    MetricSummaryRow(
                        leftLabel = "RSCP",
                        leftValue = formatSignalDbm(cell.rscpDbm),
                        rightLabel = "Ec/No",
                        rightValue = formatSignalDb(cell.ecNoDb),
                    )
                }

                is CellTowerInfo.Gsm -> {
                    MetricSummaryRow(
                        leftLabel = "BSIC / LAC",
                        leftValue = "${cell.bsic ?: "—"} / ${cell.lac ?: "—"}",
                        rightLabel = "ARFCN",
                        rightValue = cell.arfcn?.toString() ?: "—",
                    )
                    MetricSummaryRow(
                        leftLabel = "RSSI",
                        leftValue = formatSignalDbm(cell.rssiDbm),
                        rightLabel = "TA",
                        rightValue = cell.timingAdvance?.toString() ?: "—",
                    )
                }

                is CellTowerInfo.Other -> {
                    Text(
                        text = cell.summary.ifBlank { cell.typeName },
                        style = TelemetryMonoBodyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricSummaryRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1.3f)) {
            Text(
                text = leftLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = leftValue,
                style = TelemetryMonoBodyStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = rightLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = rightValue,
                style = TelemetryMonoBodyStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun resolveCellSignalLevel(cell: CellTowerInfo): SignalLevel =
    if (cell.signalLevel in 1..4) {
        SignalLevel.fromLevel(cell.signalLevel)
    } else {
        SignalLevel.fromCellRsrp(cell.signalDbm)
    }

internal fun SignalLevel.toCellBadgeTone(): BadgeTone = when (this) {
    SignalLevel.GREAT, SignalLevel.GOOD -> BadgeTone.SUCCESS
    SignalLevel.MODERATE -> BadgeTone.INFO
    SignalLevel.POOR -> BadgeTone.WARNING
    SignalLevel.NONE -> BadgeTone.ERROR
}

internal fun SignalLevel.cellLabelRes(): Int = when (this) {
    SignalLevel.GREAT -> R.string.cell_signal_great
    SignalLevel.GOOD -> R.string.cell_signal_good
    SignalLevel.MODERATE -> R.string.cell_signal_moderate
    SignalLevel.POOR -> R.string.cell_signal_poor
    SignalLevel.NONE -> R.string.cell_signal_none
}

internal fun CellRatType.toBadgeTone(): BadgeTone = when (this) {
    CellRatType.NR -> BadgeTone.SUCCESS
    CellRatType.LTE -> BadgeTone.INFO
    CellRatType.WCDMA -> BadgeTone.WARNING
    CellRatType.GSM -> BadgeTone.NEUTRAL
    CellRatType.OTHER -> BadgeTone.NEUTRAL
}

internal fun formatCellTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(CELL_TIME_FORMATTER)

@Preview(showBackground = true)
@Composable
private fun CellScreenPreview() {
    val sim1 = SimSlotInfo(
        subscriptionId = 1,
        slotIndex = 0,
        displayName = "中国移动",
        carrierName = "中国移动",
        mccMnc = "460-00",
        countryIso = "CN",
        isDefaultData = true,
        dataNetworkTypeLabel = "5G NR",
        overrideNetworkTypeLabel = "5G SA",
        serviceStateLabel = "服务中",
        duplexModeLabel = "TDD",
    )
    val sim2 = SimSlotInfo(
        subscriptionId = 2,
        slotIndex = 1,
        displayName = "中国联通",
        carrierName = "中国联通",
        mccMnc = "460-01",
        countryIso = "CN",
        dataNetworkTypeLabel = "4G LTE",
        overrideNetworkTypeLabel = "LTE+",
        serviceStateLabel = "服务中",
    )
    val servingNr = CellTowerInfo.Nr(
        cellKey = "nr:id:460_00:123456789:627264",
        isRegistered = true,
        isServing = true,
        connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
        connectionStatusLabel = "主服务 (Primary)",
        mcc = "460",
        mnc = "00",
        signalDbm = -86,
        signalLevel = 4,
        timestampMillis = 123456789L,
        nci = 123456789L,
        pci = 108,
        tac = 41234,
        nrarfcn = 627264,
        bands = listOf(78),
        ssRsrpDbm = -86,
        ssRsrqDb = -10,
        ssSinrDb = 22,
    )
    val neighborLte = CellTowerInfo.Lte(
        cellKey = "lte:phy:1850:215",
        isRegistered = false,
        isServing = false,
        connectionStatus = CELL_CONNECTION_NONE,
        connectionStatusLabel = "邻区",
        mcc = null,
        mnc = null,
        signalDbm = -98,
        signalLevel = 3,
        timestampMillis = 123456789L,
        ci = null,
        pci = 215,
        tac = null,
        earfcn = 1850,
        bandwidthKhz = 20_000,
        bands = listOf(3),
        rsrpDbm = -98,
        rsrqDb = -12,
        rssnrDb = 11,
    )
    val servingSecondary = CellTowerInfo.Lte(
        cellKey = "lte:id:460_00:26843545:38950",
        isRegistered = true,
        isServing = true,
        connectionStatus = CELL_CONNECTION_SECONDARY_SERVING,
        connectionStatusLabel = "辅服务 (Secondary)",
        mcc = "460",
        mnc = "00",
        signalDbm = -91,
        signalLevel = 3,
        timestampMillis = 123456789L,
        ci = 26843545,
        pci = 52,
        tac = 12345,
        earfcn = 38950,
        bandwidthKhz = 20_000,
        bands = listOf(40),
        rsrpDbm = -91,
        rsrqDb = -11,
        rssnrDb = 15,
    )

    LocationInfoTheme {
        CellScreen(
            uiState = CellUiState(
                permissionState = PermissionState(
                    hasFineLocation = true,
                    hasCoarseLocation = true,
                    hasReadPhoneState = true,
                    isLocationEnabled = true,
                    isWifiEnabled = true,
                    gmsStatus = GmsAvailabilityStatus.Available,
                ),
                activeSims = listOf(sim1, sim2),
                selectedSubId = 1,
                selectedState = CellSubscriptionState(
                    subscriptionId = 1,
                    simSlot = sim1,
                    servingCells = listOf(servingNr, servingSecondary),
                    neighborCells = listOf(neighborLte),
                    lastUpdatedAtMillis = 1_730_000_000_000L,
                ),
                filteredNeighbors = listOf(neighborLte),
                neighborRatCounts = mapOf(CellRatType.LTE to 1),
            ),
            permissionActions = PermissionActions(
                isPermanentlyDenied = false,
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onOpenLocationSettings = {},
                onOpenWifiSettings = {},
            ),
            onSelectSubscription = {},
            onTogglePause = {},
            onRefreshCellInfo = {},
            onSelectNeighborRatFilter = {},
            onOpenCellDetail = { _, _ -> },
        )
    }
}
