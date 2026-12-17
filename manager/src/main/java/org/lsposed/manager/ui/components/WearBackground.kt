// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme

@Composable
internal fun WearBackground(content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.background
    val alpha = if (Build.VERSION.SDK_INT >= 36 && !LocalReduceMotion.current) {
        val transition = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
            ?.transitionState?.collectAsStateWithLifecycle()?.value
        val back = (transition as? NavigationEventTransitionState.InProgress)
            ?.takeIf { it.direction == NavigationEventTransitionState.TRANSITIONING_BACK }
        val opacity by animateFloatAsState(
            targetValue = (1f - (back?.latestEvent?.progress ?: 0f)).coerceIn(0f, 1f),
            animationSpec = if (back != null) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "wear-back-background",
        )
        opacity
    } else 1f
    Box(Modifier.fillMaxSize().drawBehind { drawRect(color, alpha = alpha) }) {
        content()
    }
}
