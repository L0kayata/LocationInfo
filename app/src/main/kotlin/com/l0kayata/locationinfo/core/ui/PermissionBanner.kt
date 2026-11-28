package com.l0kayata.locationinfo.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.l0kayata.locationinfo.R
import com.l0kayata.locationinfo.core.model.LocationPermissionLevel
import com.l0kayata.locationinfo.core.model.PermissionState
import com.l0kayata.locationinfo.core.permission.PermissionActions

@Composable
fun PermissionBanner(
    permissionState: PermissionState,
    permissionActions: PermissionActions,
    modifier: Modifier = Modifier,
) {
    if (permissionState.allRequiredPermissionsGranted) return

    val description = when {
        permissionActions.isPermanentlyDenied -> stringResource(R.string.perm_banner_desc_denied)
        permissionState.locationPermissionLevel == LocationPermissionLevel.COARSE_ONLY ->
            stringResource(R.string.perm_banner_desc_coarse)
        permissionState.hasFineLocation && !permissionState.hasReadPhoneState ->
            stringResource(R.string.perm_banner_desc_phone)
        else -> stringResource(R.string.perm_banner_desc_all)
    }

    val primaryButtonText = when {
        permissionActions.isPermanentlyDenied -> stringResource(R.string.perm_action_open_settings)
        permissionState.locationPermissionLevel == LocationPermissionLevel.COARSE_ONLY &&
            permissionState.hasReadPhoneState -> stringResource(R.string.perm_action_upgrade_fine)
        else -> stringResource(R.string.perm_action_grant)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.perm_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusBadge(
                    text = stringResource(R.string.perm_label_fine_location),
                    tone = when (permissionState.locationPermissionLevel) {
                        LocationPermissionLevel.FINE -> BadgeTone.SUCCESS
                        LocationPermissionLevel.COARSE_ONLY -> BadgeTone.WARNING
                        LocationPermissionLevel.NONE -> BadgeTone.ERROR
                    },
                )
                StatusBadge(
                    text = stringResource(R.string.perm_label_phone_state),
                    tone = if (permissionState.hasReadPhoneState) BadgeTone.SUCCESS else BadgeTone.ERROR,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = if (permissionActions.isPermanentlyDenied) {
                        permissionActions.onOpenAppSettings
                    } else {
                        permissionActions.onRequestPermissions
                    },
                ) {
                    Text(text = primaryButtonText)
                }

                if (!permissionActions.isPermanentlyDenied) {
                    OutlinedButton(onClick = permissionActions.onOpenAppSettings) {
                        Text(text = stringResource(R.string.perm_action_open_settings))
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyPermissionView(
    title: String,
    description: String,
    @DrawableRes iconRes: Int = R.drawable.ic_warning,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onAction) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}
