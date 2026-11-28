package com.l0kayata.locationinfo.feature.overview

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.GmsAvailabilityStatus
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionActions
import com.l0kayata.locationinfo.ui.theme.LocationInfoTheme
import org.junit.Rule
import org.junit.Test

class OverviewScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun missingPermissions_showsPermissionBannerAndSummaryCards() {
        val activity = composeTestRule.activity
        composeTestRule.setContent {
            LocationInfoTheme {
                OverviewScreen(
                    uiState = OverviewUiState(
                        permissionState = PermissionState(
                            hasFineLocation = false,
                            hasCoarseLocation = false,
                            hasReadPhoneState = false,
                            isLocationEnabled = true,
                            isWifiEnabled = true,
                            gmsStatus = GmsAvailabilityStatus.Available,
                        ),
                    ),
                    permissionActions = PermissionActions(
                        isPermanentlyDenied = false,
                        onRequestPermissions = {},
                        onOpenAppSettings = {},
                        onOpenLocationSettings = {},
                        onOpenWifiSettings = {},
                    ),
                    onSelectTab = {},
                )
            }
        }

        composeTestRule.onNodeWithText(activity.getString(R.string.perm_banner_title)).assertExists()
        composeTestRule.onNodeWithText(activity.getString(R.string.overview_gnss_title)).assertExists()
        composeTestRule.onNodeWithText(activity.getString(R.string.overview_wifi_title)).assertExists()
        composeTestRule.onNodeWithText(activity.getString(R.string.overview_cell_title)).assertExists()
    }
}
