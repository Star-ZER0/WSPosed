// Adapted from BakaSU Wear's PageBaseDecorator, Navigator, and WearPageTransitions (GPL-3.0), Hanhan_awa.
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
import org.lsposed.manager.ui.component.WearOperationsBackHandler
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

internal fun NavBackStack<NavKey>.operationsFor(route: NavKey): WearRoute.Operations? {
    val index = indexOf(route)
    return if (index >= 0) getOrNull(index + 1) as? WearRoute.Operations else null
}

internal fun NavBackStack<NavKey>.contentTop(): NavKey = lastOrNull { it !is WearRoute.Operations } ?: last()

/** Only the entry that issued an action (or its hosted operations panel) may change the stack. */
internal class WearNavigation(private val stack: NavBackStack<NavKey>, private val source: NavKey) {
    private fun ownsTop(): Boolean {
        val top = stack.lastOrNull() ?: return false
        return top === source || stack.operationsFor(source) === top
    }

    fun back() {
        if (stack.size > 1 && ownsTop()) stack.removeAt(stack.lastIndex)
    }

    fun closeOperations() {
        val menu = stack.operationsFor(source) ?: return
        if (stack.lastOrNull() === menu) stack.removeAt(stack.lastIndex)
    }

    fun popTo(target: NavKey) {
        if (!ownsTop()) return
        val index = stack.lastIndexOf(target)
        if (index >= 0) {
            while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)
        }
    }

    fun navigate(target: NavKey) {
        if (!ownsTop() || stack.lastOrNull() == target) return
        if (target is WearRoute.SearchInput) {
            val previous = stack.indexOfLast { it is WearRoute.SearchInput && it.target == target.target }
            if (previous >= 0) {
                while (stack.lastIndex > previous) stack.removeAt(stack.lastIndex)
                return
            }
        }
        if (source is WearRoute.SearchInput && target is WearRoute.SearchResults) {
            stack.removeAt(stack.lastIndex)
            val previous = stack.lastOrNull() as? WearRoute.SearchResults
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
    pageWrapper: @Composable (NavKey, WearNavigation, @Composable () -> Unit) -> Unit = { _, _, inner -> inner() },
    content: @Composable (NavKey, WearNavigation) -> Unit,
) {
    val operationsOnTop = stack.lastOrNull() is WearRoute.Operations
    val effectiveMenuOpen = menuOpen || operationsOnTop
    val swipeEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA || !effectiveMenuOpen
    val transitions = when {
        LocalReduceMotion.current -> reducedTransitions

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> predictiveTransitions

        // SwipeToDismissScene owns the transition on older watches.
        else -> emptyMap()
    }
    NavDisplay(
        backStack = stack.filterNot { it is WearRoute.Operations },
        onBack = {
            if (!effectiveMenuOpen && stack.size > 1) {
                stack.removeAt(stack.lastIndex)
            }
        },
        sceneStrategies = listOf(remember(swipeEnabled) { WearOperationsSceneStrategy<NavKey>(swipeEnabled) }),
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), pageBaseDecorator),
        entryProvider = { key ->
            NavEntry(key, contentKey = key.toString(), metadata = transitions) { route ->
                val navigation = remember(route) { WearNavigation(stack, route) }
                pageWrapper(route, navigation) {
                    content(route, navigation)
                }
            }
        },
    )
    WearOperationsBackHandler(operationsOnTop, blockRightSwipe = true) {
        if (stack.size > 1 && stack.lastOrNull() is WearRoute.Operations) {
            stack.removeAt(stack.lastIndex)
        }
    }
}

@Composable
internal fun WearNavigationScaffold(stack: NavBackStack<NavKey>, content: @Composable (menuOpen: Boolean) -> Unit) {
    val registry = remember { WearHintRegistry() }
    val contentRoute = stack.contentTop()
    val operationsOnTop = stack.lastOrNull() is WearRoute.Operations
    val entry = registry[contentRoute.toString()]
    val menuOpen = operationsOnTop || entry?.menuOpen() == true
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
