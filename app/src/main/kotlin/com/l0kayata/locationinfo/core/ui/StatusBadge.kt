package com.l0kayata.locationinfo.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0kayata.locationinfo.ui.theme.statusOnSuccessContainerDark
import com.l0kayata.locationinfo.ui.theme.statusOnSuccessContainerLight
import com.l0kayata.locationinfo.ui.theme.statusOnWarningContainerDark
import com.l0kayata.locationinfo.ui.theme.statusOnWarningContainerLight
import com.l0kayata.locationinfo.ui.theme.statusSuccessContainerDark
import com.l0kayata.locationinfo.ui.theme.statusSuccessContainerLight
import com.l0kayata.locationinfo.ui.theme.statusWarningContainerDark
import com.l0kayata.locationinfo.ui.theme.statusWarningContainerLight

@Immutable
enum class BadgeTone {
    SUCCESS,
    WARNING,
    ERROR,
    INFO,
    NEUTRAL,
}

@Composable
fun StatusBadge(
    text: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val containerColor: Color
    val contentColor: Color

    when (tone) {
        BadgeTone.SUCCESS -> {
            containerColor = if (isDark) statusSuccessContainerDark else statusSuccessContainerLight
            contentColor = if (isDark) statusOnSuccessContainerDark else statusOnSuccessContainerLight
        }
        BadgeTone.WARNING -> {
            containerColor = if (isDark) statusWarningContainerDark else statusWarningContainerLight
            contentColor = if (isDark) statusOnWarningContainerDark else statusOnWarningContainerLight
        }
        BadgeTone.ERROR -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        }
        BadgeTone.INFO -> {
            containerColor = MaterialTheme.colorScheme.secondaryContainer
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        }
        BadgeTone.NEUTRAL -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
