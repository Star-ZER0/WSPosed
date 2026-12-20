// Adapted from BakaSU Wear (GPL-3.0), for WSPosed.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedCard
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/**
 * A non-interactive Material 3 Expressive card backed by Wear Compose [Card].
 */
@Composable
fun TransformingLazyColumnItemScope.WearInfoCard(
    transformationSpec: TransformationSpec?,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = CardDefaults.ContentPadding,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val transformation = transformationSpec?.let { SurfaceTransformation(it) }
    val cardModifier = if (transformationSpec != null) {
        modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
    } else {
        modifier.fillMaxWidth()
    }
    Card(
        modifier = cardModifier,
        transformation = transformation,
        shape = shape,
        colors = if (containerColor != null) {
            CardDefaults.cardColors(containerColor = containerColor)
        } else {
            CardDefaults.cardColors()
        },
        contentPadding = contentPadding,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

/**
 * A non-interactive Material 3 Expressive outlined card for secondary metadata and raw content.
 */
@Composable
fun TransformingLazyColumnItemScope.WearOutlinedInfoCard(
    transformationSpec: TransformationSpec?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = CardDefaults.ContentPadding,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val transformation = transformationSpec?.let { SurfaceTransformation(it) }
    val cardModifier = if (transformationSpec != null) {
        modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
    } else {
        modifier.fillMaxWidth()
    }
    OutlinedCard(
        modifier = cardModifier,
        transformation = transformation,
        shape = shape,
        contentPadding = contentPadding,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
