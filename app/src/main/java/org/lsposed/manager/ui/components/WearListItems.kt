// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/**
 * @author Hanhan_awa
 * @date 2026/10/1.
 */

/** Compact rows retain a 48dp minimum touch target and grow for taller content. */
val WearCompactRowHeight = 48.dp

fun Modifier.wearCompactRow(compact: Boolean): Modifier = if (compact) heightIn(min = WearCompactRowHeight) else this

@Composable
fun WearBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onTertiaryContainer,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelSmall,
    horizontalPadding: androidx.compose.ui.unit.Dp = 6.dp,
    marquee: Boolean = false,
) {
    val badgeModifier = modifier
        .background(containerColor, CircleShape)
        .padding(horizontal = horizontalPadding, vertical = 1.dp)
    if (marquee) {
        WearAutoMarqueeText(text, modifier = badgeModifier, color = contentColor, style = style)
        return
    }
    Text(
        text,
        modifier = badgeModifier,
        color = contentColor,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun TransformingLazyColumnItemScope.WearEmptyState(
    transformationSpec: TransformationSpec,
    icon: ImageVector,
    text: String,
    hint: String? = null,
) {
    WearScaledItem(transformationSpec) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
            Text(
                text,
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            if (hint != null) {
                Text(
                    hint,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 8.dp, end = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// An empty item adds another 4dp gap, giving 8dp between groups at the default spacing.
fun TransformingLazyColumnScope.wearGroupGap(key: Any) {
    item(key = key, contentType = "wear-group-gap") { Box(Modifier) }
}

// Plain items need both layers: transformedHeight alone would move the next item over the text.
internal fun Modifier.scaledContent(scope: TransformingLazyColumnItemScope, spec: TransformationSpec?): Modifier {
    if (spec == null) return fillMaxWidth()
    return with(scope) {
        Modifier.graphicsLayer {
            with(spec) { applyContainerTransformation(scrollProgress) }
        }.then(this@scaledContent).fillMaxWidth().transformedHeight(scope, spec).graphicsLayer {
            with(spec) { applyContentTransformation(scrollProgress) }
        }
    }
}

/** Scale a custom or text-only item with the same height and visual spec as Wear Material items. */
@Composable
fun TransformingLazyColumnItemScope.WearScaledItem(
    transformationSpec: TransformationSpec,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.scaledContent(this, transformationSpec), content = content)
}

@Composable
fun TransformingLazyColumnItemScope.WearPageHeader(spec: TransformationSpec, title: String) {
    val side = maxOf(14.dp, LocalWindowInfo.current.containerDpSize.width * 0.073f)
    val defaults = ListHeaderDefaults.ContentPadding
    ListHeader(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
            .minimumVerticalContentPadding(
                ListHeaderDefaults.minimumTopListContentPadding,
                ListHeaderDefaults.minimumBottomListContentPadding,
            ),
        transformation = SurfaceTransformation(spec),
        contentPadding = PaddingValues(side, defaults.calculateTopPadding(), side, defaults.calculateBottomPadding()),
    ) { Text(title, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun TransformingLazyColumnItemScope.WearSectionHeader(
    spec: TransformationSpec,
    title: String,
    icon: ImageVector? = null,
) {
    ListSubHeader(
        modifier = Modifier.fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(
                ListHeaderDefaults.minimumTopListContentPadding,
                ListHeaderDefaults.minimumBottomListContentPadding,
            ),
        transformation = SurfaceTransformation(spec),
        icon = icon?.let {
            {
                Icon(
                    it,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        label = {
            Text(
                title,
                modifier = if (icon == null) Modifier.fillMaxWidth() else Modifier,
                textAlign = if (icon == null) TextAlign.Center else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

/** Read-only module card; [compact] matches the padding and height of compact action rows. */
@Composable
fun TransformingLazyColumnItemScope.WearModuleInfoCard(
    spec: TransformationSpec,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)) {
        Card(
            modifier = Modifier.fillMaxWidth().wearCompactRow(compact),
            transformation = SurfaceTransformation(spec),
            contentPadding = if (compact) ButtonDefaults.ContentPadding else CardDefaults.ContentPadding,
            content = content,
        )
    }
}
