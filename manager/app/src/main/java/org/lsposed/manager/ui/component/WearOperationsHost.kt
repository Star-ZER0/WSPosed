// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.hierarchicalFocusGroup

internal class WearOperationsState {
    var hintTarget by mutableFloatStateOf(0f)
    val pull = mutableFloatStateOf(0f)
    var menuOpen by mutableStateOf(false)
}

internal val LocalWearHintAmount = compositionLocalOf<State<Float>?> { null }

@Composable
internal fun rememberWearOperationsBackHandler(enabled: Boolean, onBack: () -> Unit): NavigationEventHandler<NavigationEventInfo> {
    val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
    val currentBack by rememberUpdatedState(onBack)
    val handler = remember {
        object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = false) {
            override fun onBackCompleted() {
                if (isBackEnabled) currentBack()
            }
        }
    }
    SideEffect { handler.isBackEnabled = enabled }
    LifecycleStartEffect(dispatcher, handler) {
        dispatcher.addHandler(handler)
        onStopOrDispose { handler.remove() }
    }
    return handler
}

@Composable
internal fun WearOperationsBackHandler(enabled: Boolean, blockRightSwipe: Boolean = false, onBack: () -> Unit) {
    PredictiveBackHandler(enabled && !blockRightSwipe) { progress ->
        progress.collect { }
        onBack()
    }
    val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
    val currentBack by rememberUpdatedState(onBack)
    val handler = remember { WearOperationsMenuBackHandler { currentBack() } }
    LifecycleStartEffect(enabled && blockRightSwipe, handler) {
        handler.setActive(enabled && blockRightSwipe)
        onStopOrDispose { handler.setActive(false) }
    }
    DisposableEffect(dispatcher, handler) {
        dispatcher.addHandler(handler)
        onDispose { handler.remove() }
    }
}

private class WearOperationsMenuBackHandler(private val onBack: () -> Unit) : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = false) {
    private var rightSwipe = false
    private var menuSession = 0
    private var gestureSession: Int? = null

    fun setActive(active: Boolean) {
        if (!active) menuSession++
        isBackEnabled = active
    }

    override fun onBackStarted(event: NavigationEvent) {
        gestureSession = menuSession
        rightSwipe = event.swipeEdge == NavigationEvent.EDGE_LEFT
    }

    override fun onBackCancelled() {
        gestureSession = null
        rightSwipe = false
    }

    override fun onBackCompleted() {
        val blocked = rightSwipe || !isBackEnabled || (gestureSession != null && gestureSession != menuSession)
        onBackCancelled()
        if (blocked) return
        onBack()
    }
}

@Composable
internal fun wearPanelReveal(
    pullPixels: Float,
    height: Float,
    opening: Boolean,
    dragging: Boolean,
    hosted: Boolean,
    dismissed: Boolean,
    active: Boolean,
    onOpen: () -> Unit,
): Float {
    val progress by animateFloatAsState(
        targetValue = when {
            dismissed -> 0f
            opening -> 1f
            else -> (pullPixels / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        },
        animationSpec = if (LocalReduceMotion.current || dragging || hosted || dismissed || (pullPixels > 0f && !opening)) snap() else tween(180),
        label = "wear-panel-reveal",
        finishedListener = { if (opening && it == 1f && active) onOpen() },
    )
    return progress
}

internal fun wearPanelPageScale(progress: Float): Float = 1f - 0.12f * progress.coerceIn(0f, 1.2f)

/** Keeps a menu in its owning navigation entry, including while that entry animates away. */
@Composable
internal fun WearOperationsHost(
    menuKey: String?,
    menuOpen: Boolean,
    menuActive: Boolean,
    menuContent: @Composable (onClosing: () -> Unit) -> Unit,
    showHint: Boolean = false,
    pullState: MutableFloatState? = null,
    presentation: WearOperationsState? = null,
    registerHint: Boolean = presentation == null,
    content: @Composable () -> Unit,
) {
    val localPull = remember { mutableFloatStateOf(if (menuOpen) 1f else 0f) }
    // A host outside this one (the scaffold's title hint) can observe the same reveal.
    val pull = pullState ?: presentation?.pull ?: localPull
    val hint = remember { WearOperationsHintState() }
    var dismissals by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(menuOpen) }
    val menuClosed = wasOpen && !menuOpen
    val currentDismissals = if (menuClosed) dismissals + 1 else dismissals
    SideEffect {
        if (wasOpen != menuOpen) {
            if (wasOpen && !menuOpen) {
                pull.floatValue = 0f
                dismissals++
            }
            wasOpen = menuOpen
        }
    }
    val screenActive = LocalScreenIsActive.current
    val standalone = LocalWearHintRegistry.current == null
    val currentOpen by rememberUpdatedState(menuOpen)
    val currentHint by rememberUpdatedState(showHint && screenActive && menuKey != null)
    if (registerHint && !standalone) {
        RegisterWearHint(
            remember(hint, pull) {
                WearHintEntry(
                    target = { if (currentHint && hint.visible) 1f else 0f },
                    pull = { pull.floatValue },
                    menuOpen = { currentOpen },
                )
            },
        )
    }
    val hintAmount = if (showHint && standalone) {
        val visible = hint.visible && screenActive && !menuOpen && menuKey != null
        animatedWearHintAmount(if (visible) 1f else 0f)
    } else {
        null
    }
    SideEffect { presentation?.menuOpen = menuOpen }
    CompositionLocalProvider(
        LocalWearPagePresentation provides presentation,
        LocalWearHintAmount provides (hintAmount ?: LocalWearHintAmount.current),
        LocalWearHintState provides hint,
        LocalWearPanelDismissals provides currentDismissals,
        LocalWearPanelHosted provides menuOpen,
        LocalWearPanelPull provides pull,
    ) {
        Box(Modifier.fillMaxSize()) {
            // A preview must leave crown focus on its page until the menu finishes opening.
            Box(
                Modifier.fillMaxSize().hierarchicalFocusGroup(active = screenActive && !menuOpen)
                    .then(if (menuOpen) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                content()
            }
            if (!menuClosed && menuKey != null && (menuOpen || pull.floatValue > 0f)) {
                // Keep position while a child page covers the menu, but discard it when the reveal ends.
                val stateHolder = rememberSaveableStateHolder()
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val dim = WearPanelMaxDim * (pull.floatValue / WearPanelDimReach).coerceIn(0f, 1f)
                        drawRect(Color.Black, alpha = dim)
                    }.clearAndSetSemantics {},
                )
                Box(
                    Modifier.fillMaxSize().hierarchicalFocusGroup(active = menuActive && screenActive)
                        .then(
                            if (menuActive && screenActive) {
                                Modifier.pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ -> change.consume() }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .graphicsLayer {
                            translationY = if (menuOpen) 0f else (pull.floatValue - 1f) * size.height
                        }
                        .clipToBounds().then(if (menuActive) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    CompositionLocalProvider(LocalWearHintState provides null, LocalScreenIsActive provides (menuActive && screenActive)) {
                        stateHolder.SaveableStateProvider(menuKey) {
                            menuContent { dismissals++ }
                        }
                    }
                }
            }
            if (hintAmount != null) WearOperationsHintOverlay(hintAmount::value, pull::floatValue)
        }
    }
}

/** A page owns its menu hint independently of outgoing lists and menu compositions. */
internal class WearOperationsHintState {
    private var owner: Any? = null
    var visible by mutableStateOf(false)
        private set
    var title by mutableStateOf<String?>(null)
        private set

    fun publish(owner: Any, available: Boolean, atTop: Boolean, busy: Boolean, active: Boolean, title: String?) {
        if (!active) {
            clear(owner)
            return
        }
        this.owner = owner
        this.title = title
        visible = available && atTop && !busy
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        visible = false
    }
}

internal val LocalWearHintState = compositionLocalOf<WearOperationsHintState?> { null }

internal val LocalWearPagePresentation = compositionLocalOf<WearOperationsState?> { null }
