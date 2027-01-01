// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component.settings

import androidx.compose.runtime.Composable
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme

@Composable
internal fun settingsRowColors() = ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = MaterialTheme.colorScheme.onSurface,
    secondaryContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Emits group items into the current Wear list without adding a nested scroller. */
@Suppress("ktlint:standard:function-naming")
fun <T> TransformingLazyColumnScope.LazySegmentedColumn(
    entries: List<T>,
    key: (T) -> Any,
    contentType: (T) -> Any? = { "segmented-item" },
    content: @Composable TransformingLazyColumnItemScope.(T) -> Unit,
) {
    items(
        count = entries.size,
        key = { key(entries[it]) },
        contentType = { contentType(entries[it]) },
    ) { index -> content(entries[index]) }
}
