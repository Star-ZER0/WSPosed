// Adapted from BakaSU Wear's PageBaseDecorator and WearPageTransitions (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.navigation

import android.os.Build
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import org.lsposed.manager.ui.component.LocalWearEntryKey
import org.lsposed.manager.ui.component.LocalWearHintRegistry
import org.lsposed.manager.ui.component.WearBackground
import org.lsposed.manager.ui.component.WearHintRegistry
import org.lsposed.manager.ui.component.WearOperationsHintOverlay
import org.lsposed.manager.ui.component.WearOperationsHintSpace
import org.lsposed.manager.ui.component.WearOperationsSceneStrategy
import org.lsposed.manager.ui.component.WearTimeText
import org.lsposed.manager.ui.component.animatedWearHintAmount

private val pageBaseDecorator = NavEntryDecorator<NavKey> { entry ->
    CompositionLocalProvider(LocalWearEntryKey provides entry.contentKey) {
        WearBackground { entry.Content() }
    }
}

private val reducedTransitions = run {
    val none = EnterTransition.None togetherWith ExitTransition.None
    NavDisplay.transitionSpec { none } +
        NavDisplay.popTransitionSpec { none } +
        NavDisplay.predictivePopTransitionSpec { none }
}

private val predictiveTransitions = run {
    val forward = (
        slideInHorizontally(tween(easing = LinearEasing)) { it } +
            scaleIn(tween(easing = LinearEasing), initialScale = .9f)
        ) togetherWith (
        slideOutHorizontally(tween(easing = LinearEasing)) { -it / 4 } +
            scaleOut(tween(easing = LinearEasing), targetScale = .9f) +
            fadeOut(tween(easing = LinearEasing), targetAlpha = .5f)
        )
    val back = (
        slideInHorizontally(tween(easing = LinearEasing)) { -it / 4 } +
            scaleIn(tween(easing = LinearEasing), initialScale = .9f) +
            fadeIn(tween(easing = LinearEasing), initialAlpha = .5f)
        ) togetherWith (
        slideOutHorizontally(tween(easing = LinearEasing)) { it } +
            scaleOut(tween(easing = LinearEasing), targetScale = .9f)
        )
    NavDisplay.transitionSpec { forward } +
        NavDisplay.popTransitionSpec { back } +
        NavDisplay.predictivePopTransitionSpec { back }
}

/** Only the entry that issued an action may change the stack, including during a pop. */
internal class WearNavigation(private val stack: NavBackStack<NavKey>, private val source: NavKey) {
    fun back() {
        if (stack.size > 1 && stack.last() === source) stack.removeAt(stack.lastIndex)
    }

    fun navigate(target: NavKey) {
        if (stack.last() !== source || source == target) return
        if (source is WearRoute.SearchInput && target is WearRoute.SearchResults) {
            stack.removeAt(stack.lastIndex)
            val previous = stack.last() as? WearRoute.SearchResults
            if (previous == target) return
            if (previous?.request?.target == source.target) stack.removeAt(stack.lastIndex)
        }
        stack.add(target)
    }
}

@Composable
internal fun WearPageDisplay(
    stack: NavBackStack<NavKey>,
    menuOpen: Boolean = false,
    content: @Composable (NavKey, WearNavigation) -> Unit,
) {
    val top = stack.last()
    val swipeEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA || !menuOpen
    val transitions = when {
        LocalReduceMotion.current -> reducedTransitions

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> predictiveTransitions

        // SwipeToDismissScene owns the transition on older watches.
        else -> emptyMap()
    }
    NavDisplay(
        backStack = stack,
        onBack = { if (!menuOpen) WearNavigation(stack, top).back() },
        sceneStrategies = listOf(remember(swipeEnabled) { WearOperationsSceneStrategy<NavKey>(swipeEnabled) }),
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), pageBaseDecorator),
        entryProvider = { key ->
            NavEntry(key, contentKey = key.toString(), metadata = transitions) { route ->
                content(route, remember(route) { WearNavigation(stack, route) })
            }
        },
    )
}

@Composable
internal fun WearNavigationScaffold(route: NavKey, content: @Composable (menuOpen: Boolean) -> Unit) {
    val registry = remember { WearHintRegistry() }
    val entry = registry[route.toString()]
    val menuOpen = entry?.menuOpen() == true
    val target = if (menuOpen || !LocalScreenIsActive.current) 0f else entry?.target() ?: 0f
    val amount = animatedWearHintAmount(target)
    val pull = remember(entry) { derivedStateOf { entry?.pull() ?: 0f } }
    CompositionLocalProvider(LocalWearHintRegistry provides registry) {
        AppScaffold(
            timeText = {
                Box(Modifier.offset { IntOffset(0, (WearOperationsHintSpace * amount.value).roundToPx()) }) {
                    WearTimeText()
                }
            },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            content(menuOpen)
            WearOperationsHintOverlay(amount::value, pull::value)
        }
    }
}
