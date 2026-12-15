// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.hierarchicalFocusGroup

internal class WearOperationsState {
    var visible by mutableStateOf(false)
    var closing by mutableStateOf(false)
    var atTop by mutableStateOf(false)
    var hintTarget by mutableFloatStateOf(0f)
    var hint by mutableStateOf<State<Float>?>(null)
    val hintAmount get() = hint?.value ?: 0f
    var progress by mutableFloatStateOf(0f)
    val displacement = mutableFloatStateOf(0f)
    val menuDisplacement = mutableFloatStateOf(0f)
    var key by mutableStateOf("")
    var afterClose: () -> Unit = {}
    var back: () -> Unit = {}
    var dismiss: () -> Unit = {}
    var menu by mutableStateOf<@Composable () -> Unit>({})
}

internal val LocalWearOperations = compositionLocalOf<WearOperationsState?> { null }
internal val LocalWearOperationsMenu = compositionLocalOf { false }
internal val LocalWearPagerHint = compositionLocalOf<State<Float>?> { null }

/** The menu owns Back and rejects a rightward edge gesture; its page keeps predictive Back. */
@Composable
internal fun WearOperationsBackHandler(enabled: Boolean, blockRightSwipe: Boolean, onBack: () -> Unit) {
    PredictiveBackHandler(enabled && !blockRightSwipe) { progress ->
        progress.collect { }
        onBack()
    }
    if (!enabled) return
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

internal class WearOperationsMenuBackHandler(private val onBack: () -> Unit) :
    NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = false) {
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
        if (!blocked) onBack()
    }
}

/** A menu shares its page's reveal, saved list position and crown focus. */
@Composable
internal fun WearOperationsHost(
    state: WearOperationsState = remember { WearOperationsState() },
    pagerHint: State<Float>? = null,
    hintActive: Boolean = true,
    content: @Composable () -> Unit,
) {
    val active = LocalScreenIsActive.current
    var height by remember { mutableFloatStateOf(1f) }
    val pixels = if (state.visible) state.menuDisplacement.floatValue else state.displacement.floatValue
    val progress by animateFloatAsState(
        targetValue = when {
            state.closing -> 0f
            state.visible -> (1f + pixels / height).coerceIn(0f, 1f)
            else -> (pixels / height).coerceIn(0f, 1f)
        },
        animationSpec = if (LocalReduceMotion.current || pixels != 0f) snap() else tween(180),
        label = "operationsReveal",
    )
    LaunchedEffect(state.closing, progress == 0f) {
        if (!state.closing || progress != 0f) return@LaunchedEffect
        state.dismiss()
        state.visible = false
        state.closing = false
        val action = state.afterClose
        state.afterClose = {}
        if (active) action()
    }
    SideEffect { state.progress = progress }
    // The menu must keep focus throughout a pull, even when it is only partially visible.
    val menuActive = active && state.visible && !state.closing
    WearOperationsBackHandler(menuActive, blockRightSwipe = true) { state.back() }
    CompositionLocalProvider(
        LocalWearOperations provides state,
        LocalWearPagerHint provides pagerHint,
        LocalWearHintPageActive provides hintActive,
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }) {
            Box(
                Modifier.fillMaxSize().hierarchicalFocusGroup(active && !state.visible)
                    .then(if (state.visible) Modifier.clearAndSetSemantics {} else Modifier),
            ) { content() }
            if (progress > 0f || state.visible) {
                val holder = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = progress)).clearAndSetSemantics {})
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { translationY = (progress - 1f) * height }
                        .hierarchicalFocusGroup(menuActive)
                        .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } }
                        .then(if (state.visible) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    CompositionLocalProvider(
                        LocalWearOperationsMenu provides true,
                        LocalScreenIsActive provides menuActive,
                    ) { holder.SaveableStateProvider(state.key) { state.menu() } }
                }
            }
            if (pagerHint == null) WearOperationsHintOverlay({ state.hintAmount }) { state.progress }
        }
    }
}

/** The list and native WebView use the same finger-following reveal and release animation. */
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
    menuKey: Any?,
    menuOpen: Boolean,
    menuActive: Boolean,
    menuContent: @Composable (onClosing: () -> Unit) -> Unit,
    showHint: Boolean = false,
    revealFromBottom: Boolean = false,
    pullState: MutableFloatState? = null,
    presentation: WearOperationsState? = null,
    pagerHint: State<Float>? = null,
    hintActive: Boolean = true,
    content: @Composable () -> Unit,
) {
    val localPull = remember { mutableFloatStateOf(if (menuOpen) 1f else 0f) }
    // A host outside this one (the scaffold's title hint) can observe the same reveal.
    val pull = pullState ?: localPull
    val hint = remember { WearOperationsHintState() }
    var dismissals by remember { mutableIntStateOf(0) }
    var wasOpen by remember { mutableStateOf(menuOpen) }
    val menuClosed = wasOpen && !menuOpen
    val currentDismissals = if (menuClosed) dismissals + 1 else dismissals
    LaunchedEffect(menuOpen) {
        if (wasOpen && !menuOpen) {
            pull.floatValue = 0f
            dismissals++
        }
        wasOpen = menuOpen
    }
    var height by remember { mutableFloatStateOf(1f) }
    val screenActive = LocalScreenIsActive.current
    SideEffect { presentation?.progress = pull.floatValue }
    CompositionLocalProvider(
        LocalWearPagePresentation provides presentation,
        LocalWearPagerHint provides pagerHint,
        LocalWearHintState provides hint,
        LocalWearHintPageActive provides hintActive,
        LocalWearPanelDismissals provides currentDismissals,
        LocalWearPanelHosted provides menuOpen,
        LocalWearPanelPull provides pull,
    ) {
        Box(Modifier.fillMaxSize()) {
            // A preview must leave crown focus on its page until the menu finishes opening.
            Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = screenActive && !menuOpen)) {
                content()
            }
            if (!menuClosed && menuKey != null && (menuOpen || pull.floatValue > 0f)) {
                // Keep position while a child page covers the menu, but discard it when the reveal ends.
                val stateHolder = rememberSaveableStateHolder()
                val dim = WearPanelMaxDim * (pull.floatValue / WearPanelDimReach).coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)).clearAndSetSemantics {})
                Box(
                    Modifier.fillMaxSize().hierarchicalFocusGroup(active = menuActive && screenActive)
                        // Keep horizontal back and its haptics local to the active menu.
                        .then(
                            if (menuActive && screenActive) {
                                Modifier.pointerInput(Unit) {
                                    detectHorizontalDragGestures { change, _ -> change.consume() }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .onSizeChanged { height = it.height.toFloat() }
                        .graphicsLayer {
                            translationY = if (menuOpen) 0f else (pull.floatValue - 1f) * height * if (revealFromBottom) -1f else 1f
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
            if (showHint) {
                val amount = animatedWearHintAmount(hint.visible && hintActive && screenActive && !menuOpen && menuKey != null)
                WearOperationsHintOverlay({ amount.value }) { pull.floatValue }
            }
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
internal val LocalWearHintPageActive = compositionLocalOf { true }


internal val LocalWearPagePresentation = compositionLocalOf<WearOperationsState?> { null }
