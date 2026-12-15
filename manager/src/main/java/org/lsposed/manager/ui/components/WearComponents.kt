package org.lsposed.manager.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.Warning

import android.content.Context
import android.graphics.Bitmap
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.material3.ListSubHeader
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CheckboxButton
import androidx.wear.compose.material3.CheckboxButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R

class UiStrings(private val context: Context) {
    operator fun invoke(@StringRes resource: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(resource) else context.getString(resource, *args)
}

@Composable
fun uiStrings(): UiStrings {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { UiStrings(context.createConfigurationContext(configuration)) }
}

@Composable
fun Symbol(icon: ImageVector, modifier: Modifier = Modifier, description: String? = null) {
    Icon(icon, contentDescription = description, modifier = modifier.size(24.dp))
}

@Composable
fun PackageIcon(
    packageName: String,
    info: ApplicationInfo? = null,
    size: Dp = 34.dp,
    catalog: Boolean = false,
    active: Boolean = false,
    omitFallback: Boolean = false,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val icon by produceState<Bitmap?>(null, packageName, info, px) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            try {
                val drawable = info?.loadIcon(pm) ?: pm.getApplicationIcon(packageName)
                drawable.toBitmap(px, px)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    val image = icon
    if (image != null) {
        Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size))
        return
    }
    if (omitFallback) return
    if (catalog) {
        val colors = MaterialTheme.colorScheme
        val (background, foreground) = when {
            active -> colors.primary to colors.onPrimary
            else -> colors.primaryContainer to colors.onPrimaryContainer
        }
        Box(
            Modifier.size(size).background(background, RoundedCornerShape(size * (18f / 52f))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Extension, null, Modifier.size(size * .55f), tint = foreground)
        }
        return
    }
    Symbol(if (packageName == "system") Icons.Rounded.Android else Icons.Rounded.Extension, Modifier.size(size))
}

@Composable
fun WearListScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    onOpenPanel: (() -> Unit)? = null,
    onClosePanel: (() -> Unit)? = null,
    isLoading: Boolean = false,
    isRefreshing: Boolean = false,
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    onConfirm: (() -> Unit)? = null,
    confirmLabel: String? = null,
    confirmIcon: ImageVector = Icons.Rounded.VerticalAlignTop,
    confirmEnabled: Boolean = true,
    content: WearListScope.() -> Unit,
) {
    val round = LocalConfiguration.current.isScreenRound
    val transformation = if (round) rememberTransformationSpec() else null
    val capture = LocalScrollCaptureInProgress.current
    val operations = LocalWearOperations.current
    val menu = LocalWearOperationsMenu.current
    val active = LocalScreenIsActive.current
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val showEdge = !menu || onBack != null
    val edgeLabel = confirmLabel.takeIf { onConfirm != null } ?: uiStrings()(if (onBack != null) R.string.ui_back else R.string.ui_log_top)
    val edgeIcon = if (onConfirm != null) confirmIcon else if (onBack != null) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.VerticalAlignTop
    val edgeEnabled = if (onConfirm != null) confirmEnabled else onBack != null || state.canScrollBackward
    val onEdge: () -> Unit = onConfirm ?: onBack ?: {
        coroutineScope.launch {
            if (reduceMotion) state.scrollToItem(0) else state.animateScrollToItem(0)
        }
    }
    val fling = ScrollableDefaults.flingBehavior()
    val rotary = RotaryScrollableDefaults.behavior(state, fling)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val rotaryBehavior = remember(state, fling, density, configuration) { rotary }
    val atTop = state.isAtWearListStart(with(density) { 2.dp.roundToPx() })
    val pagerHint = LocalWearPagerHint.current
    val hintActive = LocalWearHintPageActive.current
    val hintAvailable = hintActive && !isLoading && !isRefreshing && atTop && operations?.visible != true
    val pageHint = if (!menu && onOpenPanel != null) {
        animatedWearHintAmount(active && hintAvailable)
    } else null
    SideEffect {
        if (!menu && operations != null) {
            operations.hint = pageHint
            operations.atTop = atTop
            operations.hintTarget = if (onOpenPanel != null && hintAvailable) 1f else 0f
        }
    }
    val gesture = if (operations == null) Modifier else Modifier.wearRefreshGesture(
        state,
        if (menu) operations.menuDisplacement else operations.displacement,
        remember { mutableFloatStateOf(0f) },
        enabled = active && hintActive && !isLoading && !isRefreshing && !operations.closing && menu == operations.visible,
        onOpenPanel = onOpenPanel,
        onClosePanel = onClosePanel,
        panelLabel = uiStrings()(R.string.ui_operations),
        currentPanelPull = { (operations.progress - if (menu) 1f else 0f) * state.layoutInfo.viewportSize.height },
        onPullStart = { (operations.progress - if (menu) 1f else 0f) * state.layoutInfo.viewportSize.height },
    )
    val listContent: @Composable (PaddingValues) -> Unit = { padding ->
        val timeHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
        val direction = LocalLayoutDirection.current
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val list: @Composable () -> Unit = {
                TransformingLazyColumn(
                    state = state,
                    contentPadding = PaddingValues(
                        start = padding.calculateLeftPadding(direction),
                        end = padding.calculateRightPadding(direction),
                        top = maxOf(padding.calculateTopPadding(), timeHeight + if (round) 20.dp else 12.dp),
                        bottom = maxOf(padding.calculateBottomPadding(), 24.dp),
                    ),
                    modifier = Modifier.fillMaxSize(),
                    flingBehavior = fling,
                    rotaryScrollableBehavior = rotaryBehavior,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val scope = WearListScope(this, transformation, state)
                    if (title.isNotEmpty()) scope.pageHeader(title, onOpenPanel)
                    scope.content()
                    if (!round && showEdge) {
                        scope.action(edgeLabel, edgeIcon, enabled = edgeEnabled, onClick = onEdge)
                    }
                }
            }
            if (isRefreshing) {
                Box(Modifier.fillMaxSize()) {
                    list()
                    Box(
                        Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding() + 8.dp)
                            .size(48.dp).shadow(6.dp, CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(6.dp),
                    ) { CircularProgressIndicator(Modifier.fillMaxSize()) }
                }
            } else {
                list()
            }
        }
    }
    val indicator: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        if (!capture) Box(Modifier.align(Alignment.CenterEnd)) { WearScrollIndicator(state) }
    }
    val hintAmount = pagerHint ?: pageHint
    val timeText: (@Composable () -> Unit)? = if (menu || hintAmount == null) null else ({
        Box(Modifier.graphicsLayer { translationY = WearOperationsHintSpace.toPx() * hintAmount.value }) { WearTimeText() }
    })
    val pageModifier = gesture.graphicsLayer {
        if (!menu && operations != null) {
            val scale = 1f - .12f * operations.progress
            scaleX = scale
            scaleY = scale
        }
    }
    if (!round || !showEdge || isLoading) {
        ScreenScaffold(scrollState = state, modifier = pageModifier, timeText = timeText, scrollIndicator = indicator) { listContent(it) }
        return
    }
    ScreenScaffold(
        scrollState = state, modifier = pageModifier, timeText = timeText, scrollIndicator = indicator,
        edgeButton = {
            EdgeButton(
                onClick = onEdge, enabled = edgeEnabled,
                modifier = Modifier.scrollable(state, Orientation.Vertical, reverseDirection = true, overscrollEffect = rememberOverscrollEffect()),
            ) {
                Symbol(edgeIcon, description = edgeLabel)
            }
        },
    ) { listContent(it) }
}

@Composable
internal fun WearBadge(text: String, background: Color, foreground: Color) {
    WearBadge(text, containerColor = background, contentColor = foreground)
}

internal val WearRowShape = RoundedCornerShape(24.dp)

class WearListScope(
    private val list: TransformingLazyColumnScope,
    private val spec: TransformationSpec?,
    private val state: TransformingLazyColumnState,
) {
    private val TransformingLazyColumnItemScope.transformation: SurfaceTransformation?
        @Composable get() = spec?.let { SurfaceTransformation(it) }

    private fun Modifier.scaled(scope: TransformingLazyColumnItemScope) =
        if (spec == null) this else transformedHeight(scope, spec)

    @Composable
    private fun Modifier.listItem(scope: TransformingLazyColumnItemScope) = with(scope) {
        this@listItem.fillMaxWidth().scaled(scope)
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
    }

    fun pageHeader(title: String, menu: (() -> Unit)?) {
        list.item(key = "screen_header") {
            val side = maxOf(14.dp, (LocalConfiguration.current.screenWidthDp * .073f).dp)
            val padding = ListHeaderDefaults.ContentPadding
            val modifier = Modifier.fillMaxWidth().scaled(this)
                .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding)
            ListHeader(
                modifier = modifier,
                transformation = transformation,
                contentPadding = PaddingValues(side, padding.calculateTopPadding(), side, padding.calculateBottomPadding()),
            ) { Text(title, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }

    fun header(text: String, key: String? = null) {
        list.item(key = key) {
            ListSubHeader(modifier = Modifier.fillMaxWidth().scaled(this), transformation = transformation) {
                Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
    }

    // Plain items need both layers: transformedHeight alone would move the next item over the text.
    private fun TransformingLazyColumnItemScope.scaledContent(): Modifier {
        if (spec == null) return Modifier.fillMaxWidth()
        return Modifier.graphicsLayer {
            with(spec) { applyContainerTransformation(scrollProgress) }
        }.fillMaxWidth().transformedHeight(this, spec).graphicsLayer {
            with(spec) { applyContentTransformation(scrollProgress) }
        }
    }

    fun document(count: Int, block: @Composable (Int) -> Unit) {
        list.items(count) { index ->
            Column(scaledContent().padding(horizontal = 8.dp, vertical = 3.dp)) {
                block(index)
            }
        }
    }

    fun centered(key: String? = null, expansion: Float = 1f, content: @Composable () -> Unit) {
        list.item(key) {
            val reveal = if (expansion == 1f) Modifier else Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, (placeable.height * expansion).roundToInt()) {
                    placeable.placeRelativeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(.5f, 0f)
                        scaleY = expansion
                        alpha = expansion
                        clip = true
                    }
                }
            }
            Column(scaledContent().then(reveal), horizontalAlignment = Alignment.CenterHorizontally) { content() }
        }
    }

    fun emptyState(icon: ImageVector, text: String, hint: String? = null) {
        list.item {
            Column(
                scaledContent().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.LargeIconSize))
                Text(
                    text,
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                if (hint != null) {
                    Text(
                        hint,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 8.dp, end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    fun failureState(reason: String, title: String) {
        list.item { WearLoadFailureContent(spec ?: rememberWearTransformationSpec(), reason, title) }
    }

    fun chip(label: String, value: String, icon: ImageVector) {
        list.item {
            WearInfoCard(
                spec, shape = WearRowShape, contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ButtonDefaults.IconSpacing)) {
                    Icon(icon, null, Modifier.size(ButtonDefaults.IconSize), tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    fun status(label: String, value: String, icon: ImageVector, background: Color, foreground: Color, onClick: () -> Unit, badge: String? = null) {
        list.item {
            Button(
                onClick = onClick, shape = WearRowShape, modifier = Modifier.listItem(this).heightIn(min = 60.dp), transformation = transformation,
                colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = foreground, secondaryContentColor = foreground, iconColor = foreground),
                icon = { Symbol(icon) },
                label = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        if (badge != null) WearBadge(badge, foreground, background)
                    }
                },
                secondaryLabel = { Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
    }

    fun <T> segmented(entries: List<T>, content: WearListScope.(T) -> Unit) {
        entries.forEach { content(it) }
    }

    fun gap(key: String) {
        list.item(key) { Box(Modifier) }
    }

    fun repositoryModule(key: String, label: String, enabled: Boolean, description: String?, onClick: () -> Unit) {
        list.item(key) {
            Button(
                onClick = onClick,
                modifier = Modifier.listItem(this), transformation = transformation,
                shape = WearRowShape,
                colors = if (enabled) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
                label = { WearAutoMarqueeText(label) },
                secondaryLabel = description?.let { summary ->
                    { WearAutoMarqueeText(summary, maxLines = 2) }
                },
            )
        }
    }

    fun action(
        label: String,
        icon: ImageVector,
        secondary: String? = null,
        enabled: Boolean = true,
        primary: Boolean = false,
        key: String? = null,
        artwork: (@Composable BoxScope.() -> Unit)? = null,
        onClick: () -> Unit,
    ) {
        list.item(key = key) {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.listItem(this),
                colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                transformation = transformation,
                shape = WearRowShape,
                icon = artwork ?: { Symbol(icon) },
                secondaryLabel = secondary?.let { text ->
                    { Text(text, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                },
                label = { Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            )
        }
    }

    fun toggle(
        label: String,
        checked: Boolean,
        enabled: Boolean = true,
        secondary: String? = null,
        icon: ImageVector? = null,
        key: String? = null,
        artwork: (@Composable BoxScope.() -> Unit)? = null,
        onChange: (Boolean) -> Unit,
    ) {
        list.item(key = key) {
            SwitchButton(
                checked = checked,
                onCheckedChange = onChange,
                enabled = enabled,
                modifier = Modifier.listItem(this),
                transformation = transformation,
                shape = WearRowShape,
                icon = artwork ?: icon?.let { id -> { Symbol(id) } },
                secondaryLabel = secondary?.let { text -> { Text(text, maxLines = 3, overflow = TextOverflow.Ellipsis) } },
                label = { Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            )
        }
    }

    fun slider(
        icon: ImageVector,
        label: String,
        valueText: String,
        value: Float,
        valueRange: ClosedFloatingPointRange<Float>,
        steps: Int,
        onChange: (Float) -> Unit,
    ) {
        list.item { WearSliderCard(spec, icon, label, valueText, value, onChange, valueRange, steps) }
    }

    fun choice(label: String, selected: Boolean, onSelect: () -> Unit) {
        list.item {
            RadioButton(
                selected = selected, onSelect = onSelect, shape = WearRowShape,
                modifier = Modifier.listItem(this), transformation = transformation,
                label = { Text(label) },
            )
        }
    }

    fun items(
        count: Int,
        key: (Int) -> String,
        content: @Composable (Int, Modifier, SurfaceTransformation?) -> Unit,
    ) {
        list.items(count, key = key) { index ->
            content(index, Modifier.fillMaxWidth().scaled(this), transformation)
        }
    }

    fun check(
        label: String,
        checked: Boolean,
        secondary: String? = null,
        enabled: Boolean = true,
        key: String? = null,
        artwork: (@Composable BoxScope.() -> Unit)? = null,
        secondaryContent: (@Composable RowScope.() -> Unit)? = null,
        menu: String = "",
        onOpen: (() -> Unit)? = null,
        onChange: (Boolean) -> Unit,
    ) {
        list.item(key = key) {
            val row: @Composable () -> Unit = {
                CheckboxButton(
                    shape = WearRowShape, icon = artwork,
                    contentPadding = if (artwork == null) CheckboxButtonDefaults.ContentPadding else ButtonDefaults.ButtonWithLargeIconContentPadding,
                    checked = checked, onCheckedChange = onChange, enabled = enabled,
                    modifier = if (onOpen == null) Modifier.listItem(this) else Modifier.fillMaxWidth(),
                    transformation = if (onOpen == null) transformation else null,
                    secondaryLabel = secondaryContent ?: secondary?.let { text ->
                        { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    },
                    label = {
                        if (artwork != null) WearAutoMarqueeText(label)
                        else Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            if (onOpen == null) row() else WearModuleSwipeActions(spec, state.isScrollInProgress, menu, onOpen, content = row)
        }
    }

    fun card(key: String? = null, content: @Composable ColumnScope.() -> Unit) {
        list.item(key = key) {
            Card(
                shape = WearRowShape,
                modifier = Modifier.fillMaxWidth().scaled(this)
                    .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                transformation = transformation,
                content = content,
            )
        }
    }

    fun note(text: String, title: String? = null, key: String? = null) {
        card(key) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    fun searchHistory(query: String, delete: String, onDelete: () -> Unit, onSearch: () -> Unit) {
        list.item(key = "history:$query") {
            WearModuleSwipeActions(spec, state.isScrollInProgress, delete, onDelete, destructive = true) {
                Button(
                    onClick = onSearch, modifier = Modifier.fillMaxWidth(), shape = WearRowShape,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Symbol(Icons.Rounded.History) },
                    label = { WearAutoMarqueeText(query) },
                )
            }
        }
    }
}

fun readableBytes(value: Long): String = when {
    value <= 0 -> ""
    value < 1024 -> "$value B"
    value < 1024 * 1024 -> "${value / 1024} KB"
    else -> "${value / (1024 * 1024)} MB"
}

@Composable
internal fun WearPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    page: String = "",
    onParent: (() -> Unit)? = null,
    initialAnchorItemIndex: Int = 0,
    content: WearListScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val operations = requireNotNull(LocalWearOperations.current)
    SideEffect {
        operations.visible = visible
        operations.key = page
        operations.dismiss = onDismiss
        operations.back = onParent ?: { operations.closing = true }
        operations.menu = {
            val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = initialAnchorItemIndex)
            WearListScreen(
                "",
                onBack = onParent,
                onClosePanel = operations.back,
                state = listState,
            ) {
                content { action ->
                    if (!operations.closing) {
                        operations.afterClose = action
                        operations.closing = true
                    }
                }
            }
        }
    }
}

@Composable
internal fun WearTimeText() {
    if (LocalConfiguration.current.isScreenRound) {
        androidx.wear.compose.material3.TimeText()
        return
    }
    val time = TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
    val style = TimeTextDefaults.timeTextStyle()
    Text(
        time, Modifier.fillMaxWidth().padding(TimeTextDefaults.ContentPadding),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = style.fontSize, fontFamily = style.fontFamily, fontWeight = style.fontWeight,
            letterSpacing = style.letterSpacing, lineHeight = style.lineHeight,
        ),
        textAlign = TextAlign.Center,
    )
}
