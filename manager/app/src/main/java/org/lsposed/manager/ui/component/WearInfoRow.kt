// Adapted from BakaSU Wear's WearInfoRow and WearDetailField (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

@Composable
internal fun WearInfoRow(icon: ImageVector, label: String, value: String) {
    WearInfoRow(label, value) {
        Icon(icon, null, Modifier.size(ButtonDefaults.IconSize), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun WearInfoRow(
    label: String,
    value: String,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium,
    icon: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ButtonDefaults.IconSpacing),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(label, style = labelStyle)
            WearAutoMarqueeText(value, maxLines = 2, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
