// Adapted from BakaSU Wear's WearChoicePage (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec

/** Choice rows can be embedded in a local panel without creating a navigation destination. */
internal fun <T> TransformingLazyColumnScope.WearChoicePage(
    spec: TransformationSpec,
    choices: List<T>,
    key: (T) -> Any,
    selected: T,
    label: (T) -> String,
    enabled: Boolean = true,
    leadingContent: TransformingLazyColumnScope.() -> Unit = {},
    onChoose: (T) -> Unit,
) {
    leadingContent()
    LazySegmentedColumn(choices, key) { value ->
        WearRefreshItem(spec, Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)) {
            RadioButton(
                selected = value == selected,
                onSelect = { onChoose(value) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                transformation = SurfaceTransformation(spec),
                label = { WearAutoMarqueeText(label(value)) },
            )
        }
    }
}
