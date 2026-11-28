package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.l0kayata.locationinfo.core.ui.StatusBadge
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import com.l0kayata.locationinfo.ui.theme.TelemetryMonoBodyStyle

@Composable
fun NmeaStreamRoute(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val viewModel: NmeaStreamViewModel = viewModel(
        factory = NmeaStreamViewModel.factory(container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    NmeaStreamScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onTogglePause = viewModel::togglePause,
        onClear = viewModel::clear,
        onSelectFilter = viewModel::selectFilter,
        modifier = modifier,
    )
}

@Composable
fun NmeaStreamScreen(
    uiState: NmeaStreamUiState,
    onNavigateBack: () -> Unit,
    onTogglePause: () -> Unit,
    onClear: () -> Unit,
    onSelectFilter: (NmeaSentenceFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.gnss_nmea_title),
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
                    IconButton(onClick = onClear) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.gnss_action_clear),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.gnss_nmea_buffer_info, uiState.totalBufferedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${uiState.visibleRecords.size}",
                    style = TelemetryMonoBodyStyle,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = NmeaSentenceFilter.entries,
                    key = { it.name },
                ) { filter ->
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = {
                            Text(
                                text = when (filter) {
                                    NmeaSentenceFilter.ALL -> stringResource(R.string.gnss_sat_filter_all)
                                    NmeaSentenceFilter.OTHER -> stringResource(R.string.gnss_nmea_filter_other)
                                    else -> filter.code.orEmpty()
                                },
                            )
                        },
                    )
                }
            }

            val listState = rememberLazyListState()
            val newestRecordId = uiState.visibleRecords.firstOrNull()?.id
            LaunchedEffect(newestRecordId, uiState.selectedFilter) {
                if (newestRecordId != null &&
                    !listState.isScrollInProgress &&
                    listState.firstVisibleItemIndex <= 1
                ) {
                    listState.scrollToItem(0)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.visibleRecords.isEmpty()) {
                    item(key = "nmea_empty") {
                        EmptyPermissionView(
                            title = stringResource(R.string.gnss_nmea_title),
                            description = stringResource(
                                if (uiState.isPaused) R.string.gnss_nmea_paused_empty else R.string.gnss_nmea_empty,
                            ),
                            iconRes = R.drawable.ic_nav_gnss,
                        )
                    }
                } else {
                    items(
                        items = uiState.visibleRecords,
                        key = { it.id },
                    ) { record ->
                        NmeaRecordCard(record = record)
                    }
                }
            }
        }
    }
}

@Composable
private fun NmeaRecordCard(record: NmeaRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val badgeText = if (record.talkerId.isNotEmpty()) {
                    "${record.talkerId}·${record.sentenceType}"
                } else {
                    record.sentenceType
                }
                StatusBadge(text = badgeText, tone = BadgeTone.INFO)
                Text(
                    text = formatEpochTime(record.timestampMillis) ?: "—",
                    style = TelemetryMonoBodyStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = record.rawMessage,
                style = TelemetryMonoBodyStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NmeaStreamScreenPreview() {
    LocationInfoTheme {
        NmeaStreamScreen(
            uiState = NmeaStreamUiState(
                totalBufferedCount = 2,
                visibleRecords = listOf(
                    NmeaRecord(
                        id = 2,
                        timestampMillis = 1_764_288_001_000L,
                        rawMessage = "\$GNGGA,001415.00,3113.8250,N,12128.4221,E,1,12,0.8,14.2,M,14.2,M,,*6A",
                        talkerId = "GN",
                        sentenceType = "GGA",
                    ),
                    NmeaRecord(
                        id = 1,
                        timestampMillis = 1_764_288_000_000L,
                        rawMessage = "\$GNRMC,001414.00,A,3113.8250,N,12128.4221,E,0.12,180.0,281126,,,A*71",
                        talkerId = "GN",
                        sentenceType = "RMC",
                    ),
                ),
            ),
            onNavigateBack = {},
            onTogglePause = {},
            onClear = {},
            onSelectFilter = {},
        )
    }
}
