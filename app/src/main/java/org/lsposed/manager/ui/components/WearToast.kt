// Adapted from BakaSU Wear's WearToast (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.delay

class WearToastState {
    var message by mutableStateOf<String?>(null)
        private set
    var sequence by mutableIntStateOf(0)
        private set

    fun show(message: String) {
        this.message = message
        sequence++
    }

    internal fun dismiss() {
        message = null
    }
}

// Activity results arrive as one-shot events, including successive identical messages.
@Composable
internal fun WearFeedbackEffect(state: WearToastState) {
    val context = LocalContext.current
    LaunchedEffect(state, state.sequence, context) {
        val message = state.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        state.dismiss()
    }
}

@Composable
internal fun WearToastHost(state: WearToastState) {
    val accessibility = LocalAccessibilityManager.current
    val round = LocalConfiguration.current.isScreenRound
    val slide = round && !LocalReduceMotion.current
    var displayedMessage by remember { mutableStateOf("") }
    LaunchedEffect(state.sequence) {
        displayedMessage = state.message ?: return@LaunchedEffect
        delay(accessibility?.calculateRecommendedTimeoutMillis(2500L, containsText = true) ?: 2500L)
        state.dismiss()
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.message != null,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            enter = fadeIn(tween(220)) + slideInVertically(tween(400, easing = CubicBezierEasing(.2f, 1.4f, .4f, 1f))) {
                if (slide) 100 else 0
            },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(400)) { if (slide) 100 else 0 },
        ) {
            val density = LocalDensity.current
            val colors = MaterialTheme.colorScheme
            val textStyle = MaterialTheme.typography.bodySmall
            val paint = remember(density, textStyle, colors.onSurface) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = with(density) { textStyle.fontSize.toPx() }
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    color = colors.onSurface.toArgb()
                }
            }
            val window = LocalWindowInfo.current.containerSize
            val radius = minOf(window.width, window.height) / 2f - with(density) { 20.dp.toPx() }
            val fitsArc = !displayedMessage.contains('\n') &&
                paint.fontSpacing <= with(density) { 24.dp.toPx() } &&
                paint.measureText(displayedMessage) <= radius * Math.toRadians(140.0)
            if (round && fitsArc) {
                WearRoundToast(displayedMessage, paint)
                return@AnimatedVisibility
            }
            val inset = when {
                round -> with(density) { minOf(window.width, window.height).toDp() * .15f }
                else -> 12.dp
            }
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = .92f)),
                        endY = with(density) { 24.dp.toPx() },
                    ),
                ).padding(top = 24.dp, bottom = inset),
            ) {
                Text(
                    text = displayedMessage,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = maxOf(24.dp, inset))
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    style = textStyle,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun WearRoundToast(message: String, paint: Paint) {
    val colors = MaterialTheme.colorScheme
    val surfaceArgb = colors.surfaceContainer.copy(alpha = 0.9f).toArgb()
    val outlineArgb = colors.outlineVariant.toArgb()
    Spacer(
        Modifier.fillMaxSize()
            .semantics {
                contentDescription = message
                liveRegion = LiveRegionMode.Polite
            }
            .drawWithCache {
                val thickness = 24.dp.toPx()
                val radius = minOf(size.width, size.height) / 2 - 8.dp.toPx() - thickness / 2
                val textWidth = paint.measureText(message)
                val sweep = Math.toDegrees((textWidth / radius).toDouble()).toFloat().plus(12f).coerceIn(20f, 140f)
                val cx = size.width / 2
                val cy = size.height / 2
                val band = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
                val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = thickness
                    strokeCap = Paint.Cap.ROUND
                    color = surfaceArgb
                }
                val outline = Paint(background).apply {
                    strokeWidth = 0.8.dp.toPx()
                    color = outlineArgb
                }
                val outer = RectF(band).apply { inset(-thickness / 2, -thickness / 2) }
                val baseline = radius + paint.textSize / 3
                val path = Path().apply {
                    addArc(cx - baseline, cy - baseline, cx + baseline, cy + baseline, 90f + sweep / 2, -sweep)
                }
                val length = baseline * Math.toRadians(sweep.toDouble()).toFloat()
                val hOffset = (length - textWidth) / 2
                onDrawBehind {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawArc(band, 90f - sweep / 2, sweep, false, background)
                        canvas.nativeCanvas.drawArc(outer, 90f - sweep / 2, sweep, false, outline)
                        canvas.nativeCanvas.drawTextOnPath(message, path, hOffset, 0f, paint)
                    }
                }
            },
    )
}
