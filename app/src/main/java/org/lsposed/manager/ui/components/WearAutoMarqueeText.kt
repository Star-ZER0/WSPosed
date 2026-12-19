// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.Text
import kotlin.math.ceil

private class MarqueeOverflow {
    var contentWidth: Int = 0
}

/** Interactive labels wrap up to [maxLines], then scroll in one line when motion is allowed. */
@Composable
fun WearAutoMarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textDecoration: TextDecoration? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val resolvedStyle = LocalTextStyle.current.merge(style)
    if (reduceMotion) {
        Text(
            text = text,
            modifier = modifier,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            color = color,
            style = resolvedStyle,
            textDecoration = textDecoration,
        )
        return
    }
    if (maxLines == 1) {
        val singleLine = remember(text) {
            if ('\n' in text || '\r' in text) text.replace('\n', ' ').replace('\r', ' ') else text
        }
        val overflow = remember { MarqueeOverflow() }
        val layerPaint = remember { Paint() }
        Text(
            text = singleLine,
            modifier = modifier
                .clipToBounds()
                .drawWithCache {
                    val fraction = minOf(4.dp.toPx() / size.width.coerceAtLeast(1f), 0.5f)
                    val brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        fraction to Color.Black,
                        1f - fraction to Color.Black,
                        1f to Color.Transparent,
                    )
                    onDrawWithContent {
                        if (overflow.contentWidth <= size.width) {
                            drawContent()
                        } else {
                            drawContext.canvas.saveLayer(size.toRect(), layerPaint)
                            drawContent()
                            drawRect(brush, blendMode = BlendMode.DstIn)
                            drawContext.canvas.restore()
                        }
                    }
                }
                .basicMarquee(iterations = Int.MAX_VALUE),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            color = color,
            style = resolvedStyle,
            textDecoration = textDecoration,
            onTextLayout = { overflow.contentWidth = it.size.width },
        )
        return
    }
    val measurer = rememberTextMeasurer()
    // Wear buttons query intrinsic sizes. Supply text metrics before the subcomposed layout,
    // whose own intrinsic measurements are unsupported, while keeping the same wrapping policy.
    val textIntrinsics = remember(measurer, text, resolvedStyle, maxLines) {
        object : LayoutModifier {
            private fun measure(width: Int = Constraints.Infinity) = measurer.measure(
                AnnotatedString(text),
                style = resolvedStyle,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = width),
            )

            private fun height(width: Int): Int {
                val wrapped = measure(width)
                return if (wrapped.hasVisualOverflow) {
                    measurer.measure(AnnotatedString(text.replace('\n', ' ').replace('\r', ' ')), style = resolvedStyle, maxLines = 1).size.height
                } else {
                    wrapped.size.height
                }
            }

            override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints) = measurable.measure(constraints).let {
                layout(it.width, it.height) { it.placeRelative(0, 0) }
            }

            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = ceil(measure().multiParagraph.minIntrinsicWidth).toInt()

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = ceil(measure().multiParagraph.maxIntrinsicWidth).toInt()

            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = height(width)

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = height(width)
        }
    }
    // Decide from the parent's bounded width before laying out Text. Measuring the rendered
    // marquee instead feeds its unbounded width back into the decision and toggles line counts.
    BoxWithConstraints(modifier.then(textIntrinsics).clipToBounds(), propagateMinConstraints = true) {
        val overflowing = constraints.hasBoundedWidth && measurer.measure(
            AnnotatedString(text),
            style = resolvedStyle,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = constraints.maxWidth),
        ).hasVisualOverflow
        Text(
            text = if (overflowing) text.replace('\n', ' ').replace('\r', ' ') else text,
            modifier = if (overflowing) {
                Modifier.marqueeEdgeFade().basicMarquee(iterations = Int.MAX_VALUE)
            } else {
                Modifier
            },
            maxLines = if (overflowing) 1 else maxLines,
            softWrap = !overflowing,
            overflow = TextOverflow.Ellipsis,
            color = color,
            style = resolvedStyle,
            textDecoration = textDecoration,
        )
    }
}

/**
 * Fades both horizontal ends of a scrolling row so content dissolves into the surface instead of
 * being cut off. Shared by this text marquee and the badge marquee in [WearChip] so their edges
 * match; the layer is offscreen, so only the drawn content is modulated and the card surface behind
 * it stays opaque.
 */
internal fun Modifier.marqueeEdgeFade(edge: Dp = 4.dp): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    val fraction = minOf(edge.toPx() / size.width.coerceAtLeast(1f), 0.5f)
    val brush = Brush.horizontalGradient(
        0f to Color.Transparent,
        fraction to Color.Black,
        1f - fraction to Color.Black,
        1f to Color.Transparent,
    )
    onDrawWithContent {
        drawContent()
        drawRect(brush, blendMode = BlendMode.DstIn)
    }
}
