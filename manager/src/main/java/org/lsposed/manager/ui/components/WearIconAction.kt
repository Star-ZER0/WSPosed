// Adapted from BakaSU Wear's WearIconButtonGroup (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.selection.selectableGroup
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.ButtonGroupDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/** An icon action whose label supplies its accessibility description. */
data class WearIconAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val primary: Boolean = false,
    val destructive: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val onLongClickLabel: String? = null,
)

@Composable
fun TransformingLazyColumnItemScope.WearIconButtonGroup(
    spec: TransformationSpec,
    actions: List<WearIconAction>,
) {
    ButtonGroup(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
            .minimumVerticalContentPadding(ButtonGroupDefaults.minimumVerticalListContentPadding)
            .selectableGroup(),
        transformation = SurfaceTransformation(spec),
    ) {
        actions.forEach { action ->
            val interaction = remember { MutableInteractionSource() }
            val modifier = Modifier.animateWidth(interaction).semantics { selected = action.primary }
            val icon: @Composable BoxScope.() -> Unit = { Icon(action.icon, contentDescription = action.label) }
            if (action.primary) {
                FilledIconButton(action.onClick, modifier, enabled = action.enabled, interactionSource = interaction, content = icon)
            }
            if (!action.primary) {
                FilledTonalIconButton(action.onClick, modifier, enabled = action.enabled, interactionSource = interaction, content = icon)
            }
        }
    }
}
