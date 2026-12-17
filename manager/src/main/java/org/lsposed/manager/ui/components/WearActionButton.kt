// Adapted from BakaSU Wear's WearListItems (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.wear.compose.material3.ButtonColors
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec

@Composable
fun TransformingLazyColumnItemScope.WearActionButton(
    spec: TransformationSpec,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    secondaryText: String? = null,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.filledVariantButtonColors(),
) {
    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
        WearActionButton(icon, label, onClick, secondaryText, enabled, colors, SurfaceTransformation(spec))
    }
}

@Composable
internal fun WearActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    secondaryText: String? = null,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    transformation: SurfaceTransformation? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        transformation = transformation,
        colors = colors,
        icon = { Symbol(icon) },
        label = { WearAutoMarqueeText(label, maxLines = 3) },
        secondaryLabel = secondaryText?.let { { WearAutoMarqueeText(it, maxLines = 2) } },
    )
}
