// Adapted from BakaSU Wear's WearIconButtonGroup (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectableGroup
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.ButtonGroupDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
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
    if (actions.isEmpty()) return
    val surface = SurfaceTransformation(spec)
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
            .minimumVerticalContentPadding(ButtonGroupDefaults.minimumVerticalListContentPadding)
            .padding(ButtonGroupDefaults.fullWidthPaddings()),
    ) {
        // Both neighbours can press at once. Leave room for the icon even on narrow, scaled lists.
        val usable = maxWidth - ButtonGroupDefaults.Spacing * (actions.size - 1)
        val narrowest = usable / (actions.size * 1.25f)
        val expansion = ((narrowest - 24.dp) / 2).coerceIn(0.dp, ButtonGroupDefaults.ExpansionWidth)
        IconActions(actions, surface, expansion)
    }
}

@Composable
private fun IconActions(actions: List<WearIconAction>, surface: SurfaceTransformation, expansion: Dp) {
    val animatedShapes = IconButtonDefaults.animatedShapes()
    ButtonGroup(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(0.dp),
        expansionWidth = expansion,
        transformation = surface,
    ) {
        actions.forEach { action ->
            val interaction = remember { MutableInteractionSource() }
            val modifier = Modifier
                .then(if (action.primary && actions.size > 1) Modifier.weight(1.25f) else Modifier.weight(1f))
                .animateWidth(interaction)
                .semantics { selected = action.primary }
            val icon: @Composable BoxScope.() -> Unit = { Icon(action.icon, contentDescription = action.label) }
            if (action.primary) {
                FilledIconButton(
                    onClick = action.onClick,
                    modifier = modifier,
                    enabled = action.enabled,
                    shapes = animatedShapes,
                    interactionSource = interaction,
                    content = icon,
                )
            } else {
                FilledTonalIconButton(
                    onClick = action.onClick,
                    modifier = modifier,
                    enabled = action.enabled,
                    shapes = animatedShapes,
                    interactionSource = interaction,
                    content = icon,
                )
            }
        }
    }
}
