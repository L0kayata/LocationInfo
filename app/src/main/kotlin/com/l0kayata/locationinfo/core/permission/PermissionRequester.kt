package com.l0kayata.locationinfo.core.permission

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.l0kayata.locationinfo.core.model.PermissionState

private const val PERMISSION_PREFS_NAME = "location_info_permissions"
private const val KEY_HAS_REQUESTED_PERMISSIONS = "has_requested_runtime_permissions"

@Immutable
data class PermissionActions(
    val isPermanentlyDenied: Boolean,
    val onRequestPermissions: () -> Unit,
    val onOpenAppSettings: () -> Unit,
    val onOpenLocationSettings: () -> Unit,
    val onOpenWifiSettings: () -> Unit,
)

@Composable
fun rememberPermissionActions(
    permissionState: PermissionState,
    onPermissionsUpdated: () -> Unit,
): PermissionActions {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(PERMISSION_PREFS_NAME, Context.MODE_PRIVATE)
    }
    var hasRequestedBefore by remember(prefs) {
        mutableStateOf(prefs.getBoolean(KEY_HAS_REQUESTED_PERMISSIONS, false))
    }
    var evaluationTick by remember { mutableIntStateOf(0) }

    LifecycleResumeEffect(Unit) {
        evaluationTick++
        onPauseOrDispose {}
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        prefs.edit { putBoolean(KEY_HAS_REQUESTED_PERMISSIONS, true) }
        hasRequestedBefore = true
        evaluationTick++
        onPermissionsUpdated()
    }

    val missingPermissions = permissionState.missingRuntimePermissions
    val ungrantedRequiredPermissions = remember(permissionState) {
        buildList {
            if (!permissionState.hasFineLocation) add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            if (!permissionState.hasReadPhoneState) add(android.Manifest.permission.READ_PHONE_STATE)
        }
    }
    val isPermanentlyDenied = remember(ungrantedRequiredPermissions, hasRequestedBefore, activity, evaluationTick) {
        if (!hasRequestedBefore || ungrantedRequiredPermissions.isEmpty() || activity == null) {
            false
        } else {
            ungrantedRequiredPermissions.all { permission ->
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
            }
        }
    }

    return remember(isPermanentlyDenied, missingPermissions, context) {
        PermissionActions(
            isPermanentlyDenied = isPermanentlyDenied,
            onRequestPermissions = {
                if (missingPermissions.isNotEmpty()) {
                    launcher.launch(missingPermissions.toTypedArray())
                }
            },
            onOpenAppSettings = { context.openAppSettings() },
            onOpenLocationSettings = { context.openLocationSettings() },
            onOpenWifiSettings = { context.openWifiSettings() },
        )
    }
}

fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

fun Context.openLocationSettings() {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

fun Context.openWifiSettings() {
    val intent = Intent(Settings.ACTION_WIFI_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
