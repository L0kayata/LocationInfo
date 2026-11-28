package com.l0kayata.locationinfo.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.l0kayata.locationinfo.R

enum class TopLevelDestination(
    val navKey: TopLevelNavKey,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
) {
    OVERVIEW(
        navKey = OverviewKey,
        labelRes = R.string.nav_overview,
        iconRes = R.drawable.ic_nav_overview,
    ),
    GNSS(
        navKey = GnssKey,
        labelRes = R.string.nav_gnss,
        iconRes = R.drawable.ic_nav_gnss,
    ),
    WIFI(
        navKey = WifiKey,
        labelRes = R.string.nav_wifi,
        iconRes = R.drawable.ic_nav_wifi,
    ),
    CELL(
        navKey = CellKey,
        labelRes = R.string.nav_cell,
        iconRes = R.drawable.ic_nav_cell,
    ),
}
