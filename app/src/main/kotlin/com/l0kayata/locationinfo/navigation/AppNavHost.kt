package com.l0kayata.locationinfo.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.l0kayata.locationinfo.core.permission.rememberPermissionActions
import com.l0kayata.locationinfo.di.LocalAppContainer
import com.l0kayata.locationinfo.feature.cell.CellDetailRoute
import com.l0kayata.locationinfo.feature.cell.CellRoute
import com.l0kayata.locationinfo.feature.gnss.GnssRawRoute
import com.l0kayata.locationinfo.feature.gnss.GnssRoute
import com.l0kayata.locationinfo.feature.gnss.NmeaStreamRoute
import com.l0kayata.locationinfo.feature.gnss.SatelliteDetailRoute
import com.l0kayata.locationinfo.feature.overview.OverviewRoute
import com.l0kayata.locationinfo.feature.wifi.WifiApDetailRoute
import com.l0kayata.locationinfo.feature.wifi.WifiRoute

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val permissionState by container.permissionRepository.permissionState.collectAsStateWithLifecycle()

    LifecycleResumeEffect(container.permissionRepository) {
        container.permissionRepository.refresh()
        onPauseOrDispose {}
    }

    val permissionActions = rememberPermissionActions(
        permissionState = permissionState,
        onPermissionsUpdated = { container.permissionRepository.refresh() },
    )

    val backStack = rememberNavBackStack(OverviewKey)
    val currentKey = backStack.lastOrNull()
    val showBottomBar = currentKey is TopLevelNavKey

    val navigateToTopLevel: (TopLevelNavKey) -> Unit = { target ->
        switchTopLevelDestination(backStack = backStack, target = target)
    }
    val navigateBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentKey == destination.navKey
                        val label = stringResource(destination.labelRes)
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTopLevel(destination.navKey) },
                            icon = {
                                Icon(
                                    painter = painterResource(destination.iconRes),
                                    contentDescription = label,
                                )
                            },
                            label = { Text(text = label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavDisplay(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            backStack = backStack,
            onBack = navigateBack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<OverviewKey> {
                    OverviewRoute(
                        permissionActions = permissionActions,
                        onSelectTab = navigateToTopLevel,
                    )
                }
                entry<GnssKey> {
                    GnssRoute(
                        permissionActions = permissionActions,
                        onOpenNmeaStream = { backStack.add(NmeaStreamKey) },
                        onOpenGnssRaw = { backStack.add(GnssRawKey) },
                        onOpenSatelliteDetail = { constellation, svid ->
                            backStack.add(SatelliteDetailKey(constellation = constellation, svid = svid))
                        },
                    )
                }
                entry<WifiKey> {
                    WifiRoute(
                        permissionActions = permissionActions,
                        onOpenApDetail = { bssid ->
                            backStack.add(WifiApDetailKey(bssid = bssid))
                        },
                    )
                }
                entry<CellKey> {
                    CellRoute(
                        permissionActions = permissionActions,
                        onOpenCellDetail = { subId, cellKey ->
                            backStack.add(CellDetailKey(subId = subId, cellKey = cellKey))
                        },
                    )
                }
                entry<NmeaStreamKey> {
                    NmeaStreamRoute(onNavigateBack = navigateBack)
                }
                entry<GnssRawKey> {
                    GnssRawRoute(onNavigateBack = navigateBack)
                }
                entry<SatelliteDetailKey> { key ->
                    SatelliteDetailRoute(
                        constellation = key.constellation,
                        svid = key.svid,
                        onNavigateBack = navigateBack,
                    )
                }
                entry<WifiApDetailKey> { key ->
                    WifiApDetailRoute(
                        bssid = key.bssid,
                        onNavigateBack = navigateBack,
                    )
                }
                entry<CellDetailKey> { key ->
                    CellDetailRoute(
                        subId = key.subId,
                        cellKey = key.cellKey,
                        onNavigateBack = navigateBack,
                    )
                }
            },
        )
    }
}

internal fun switchTopLevelDestination(
    backStack: MutableList<NavKey>,
    target: TopLevelNavKey,
) {
    if (backStack.lastOrNull() == target) return

    while (backStack.size > 1) {
        backStack.removeLastOrNull()
    }
    if (backStack.isEmpty()) {
        backStack.add(OverviewKey)
    }
    if (target != OverviewKey) {
        backStack.add(target)
    }
}
