// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
// Wear Material 3 1.7.2 lacks the Expressive loading animation. Keep its use in this adapter.
@file:Suppress("WearPhoneComponentBoundary")

package org.lsposed.manager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LoadingIndicator
import androidx.wear.compose.material3.MaterialTheme

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WearLoadingIndicator(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, contained: Boolean = false) {
    val surface = if (contained) modifier
        .shadow(6.dp, CircleShape)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
        .padding(6.dp) else modifier
    LoadingIndicator(modifier = surface, color = color)
}
