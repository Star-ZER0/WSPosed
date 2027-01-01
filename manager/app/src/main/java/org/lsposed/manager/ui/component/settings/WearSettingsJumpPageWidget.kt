// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import org.lsposed.manager.ui.component.WearAutoMarqueeText
import org.lsposed.manager.ui.component.WearBadge
import org.lsposed.manager.ui.component.WearRefreshItem

@Composable
fun TransformingLazyColumnItemScope.WearSettingsJumpPageWidget(
    spec: TransformationSpec,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    description: String? = null,
    transformed: Boolean = true,
    largeIcon: Boolean = false,
    titleBadge: String? = null,
    iconContent: (@Composable BoxScope.() -> Unit)? = null,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    secondaryLabelContent: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable BoxScope.() -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    transformSurface: Boolean = transformed,
    contentPadding: PaddingValues = if (largeIcon) ButtonDefaults.ButtonWithLargeIconContentPadding else ButtonDefaults.ContentPadding,
) {
    val button: @Composable () -> Unit = {
        if (trailingContent == null) {
            FilledTonalButton(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
                enabled = enabled,
                colors = colors,
                modifier = modifier.fillMaxWidth(),
                transformation = if (transformSurface) SurfaceTransformation(spec) else null,
                contentPadding = contentPadding,
                icon = iconContent ?: icon?.let {
                    {
                        Icon(it, contentDescription = null, modifier = Modifier.size(if (largeIcon) ButtonDefaults.LargeIconSize else ButtonDefaults.IconSize))
                    }
                },
                secondaryLabel = secondaryLabelContent ?: description?.let { text -> { WearAutoMarqueeText(text, maxLines = 2) } },
            ) {
                when {
                    titleContent != null -> titleContent()

                    titleBadge == null -> WearAutoMarqueeText(title)

                    else -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        WearAutoMarqueeText(title, Modifier.weight(1f, fill = false))
                        WearBadge(titleBadge)
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                    enabled = enabled,
                    colors = colors,
                    modifier = modifier.fillMaxWidth(),
                    transformation = if (transformSurface) SurfaceTransformation(spec) else null,
                    contentPadding = contentPadding,
                    icon = iconContent ?: icon?.let {
                        {
                            Icon(it, contentDescription = null, modifier = Modifier.size(if (largeIcon) ButtonDefaults.LargeIconSize else ButtonDefaults.IconSize))
                        }
                    },
                    secondaryLabel = secondaryLabelContent ?: description?.let { text -> { WearAutoMarqueeText(text, maxLines = 2) } },
                ) {
                    when {
                        titleContent != null -> titleContent()

                        titleBadge == null -> WearAutoMarqueeText(title)

                        else -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            WearAutoMarqueeText(title, Modifier.weight(1f, fill = false))
                            WearBadge(titleBadge)
                        }
                    }
                }
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), content = trailingContent)
            }
        }
    }

    if (!transformed) {
        // The swipe row already owns measurement, transformation and edge padding.
        button()
        return
    }
    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding), button)
}

@Composable
internal fun TransformingLazyColumnItemScope.WearRetryButton(
    spec: TransformationSpec,
    title: String,
    reason: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    WearSettingsJumpPageWidget(
        spec,
        title,
        onClick,
        icon = Icons.Rounded.Refresh,
        enabled = enabled,
        description = reason,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
            iconColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    )
}
