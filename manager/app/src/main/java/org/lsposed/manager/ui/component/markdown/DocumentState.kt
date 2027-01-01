// Adapted from tiann/KernelSU@a8beee035fe89e5a32c825fb33c75a578e68a980.
// Author: YuKongA. GNU GPL v3; see the repository LICENSE.

// WSPosed adaptation of BakaSU 826956800 (GPL-3.0).
package org.lsposed.manager.ui.component.markdown

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.IdentityHashMap
import org.jsoup.nodes.Element

/** Shared lazy block/row plan; each form factor retains ownership of its scrolling list. */
internal class DocumentContentState(
    private val document: NativeDocument,
    private val renderer: DocumentRenderer,
) {
    private val offsets = document.offsets
    val itemCount: Int get() = offsets.last()
    private val markerWidths = IdentityHashMap<Element, Pair<TextStyle, Dp>>()

    @Composable
    fun Item(index: Int, modifier: Modifier = Modifier) {
        val search = offsets.binarySearch(index)
        val entryIndex = if (search >= 0) search else -search - 2
        val item = document.lazyItems[entryIndex]
        val localIndex = index - offsets[entryIndex]
        val style = item.containers.fold(renderer.palette.body) { style, element -> element.documentStyle(style) }
        val bottom = when {
            index == offsets.last() - 1 -> 16.dp
            item is DocumentLazyItem.ListRow && item.rowIndex < item.entries.lastIndex -> 4.dp
            index + 1 == offsets[entryIndex + 1] -> if (LocalConfiguration.current.isScreenRound) 12.dp else 8.dp
            else -> 0.dp
        }
        val padding = modifier.fillMaxWidth()
            .padding(top = if (index == 0) 4.dp else 0.dp, bottom = bottom)
        val itemModifier = if (localIndex == 0) padding.then(documentAnchor(renderer.itemStartRequest(entryIndex))) else padding
        val measure = rememberTextMeasurer()
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDocumentPalette provides renderer.palette) {
            BoxWithConstraints(itemModifier) {
                CompositionLocalProvider(LocalDocumentWidth provides maxWidth) {
                    when (item) {
                        is DocumentLazyItem.Block -> LazyDocumentBlock(item, localIndex, maxWidth, renderer, style, Modifier)

                        is DocumentLazyItem.ListRow -> {
                            val listStyle = item.list.documentStyle(style)
                            val markerStyle = listStyle.copy(fontFeatureSettings = "'kern' 0")
                            val width = markerWidths[item.list]?.takeIf { it.first == listStyle }?.second ?: with(density) {
                                val glyphWidths = mutableMapOf<Char, Int>()
                                item.markerColumns.sumOf { column ->
                                    column.maxOf { char ->
                                        glyphWidths.getOrPut(char) { measure.measure(char.toString(), style = markerStyle).size.width }
                                    }
                                }.toDp()
                            }.also { markerWidths[item.list] = listStyle to it }
                            DocumentListRow(item.entries[item.rowIndex], width, renderer, listStyle, Modifier, markerStyle)
                        }
                    }
                }
            }
        }
    }
}
