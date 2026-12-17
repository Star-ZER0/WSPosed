// Adapted from tiann/KernelSU@a8beee035fe89e5a32c825fb33c75a578e68a980.
// Author: YuKongA. GNU GPL v3; see the repository LICENSE.

// BakaSU Wear adaptation: use Wear LSPosed list items and public web links.
package org.lsposed.manager.ui.components

import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.rememberCoroutineScope
import androidx.wear.compose.foundation.LocalReduceMotion
import kotlinx.coroutines.launch
import android.net.Uri
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup

import androidx.compose.material.icons.rounded.Description
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Xml
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import com.caverock.androidsvg.SVGParseException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import kotlin.math.roundToInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.sp
import org.lsposed.manager.data.ModuleRepository
import java.io.IOException
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.manager.R
import org.lsposed.manager.data.RepoModule
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private val markdownExtensions = listOf(
    TablesExtension.create(),
    StrikethroughExtension.builder().requireTwoTildes(true).build(),
    AutolinkExtension.create(),
    TaskListItemsExtension.create(),
)
private val markdownParser = Parser.builder().extensions(markdownExtensions).build()
private val markdownRenderer = HtmlRenderer.builder().extensions(markdownExtensions).sanitizeUrls(true).build()
private val blockTags = setOf(
    "address", "article", "aside", "blockquote", "center", "dd", "details", "div", "dl", "dt",
    "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "li",
    "main", "nav", "ol", "p", "pre", "section", "summary", "table", "ul",
)

internal fun documentBlocks(nodes: List<Node>): List<List<Node>> = buildList {
    var floated: MutableList<Node>? = null
    fun addDocumentBlock(block: List<Node>) {
        val element = block.singleOrNull() as? Element
        val paragraphs = floated
        if (paragraphs != null && element?.normalName() == "p") {
            paragraphs.add(element)
        } else {
            floated = floatImage(block)?.let { mutableListOf<Node>(it).also { group -> add(group) } }
            if (floated == null) add(block)
        }
    }
    var inlines = mutableListOf<Node>()
    fun flushInlines() {
        val first = inlines.indexOfFirst { it !is TextNode || it.wholeText.any { c -> !c.isDocumentSpace() } }
        if (first >= 0) {
            val last = inlines.indexOfLast { it !is TextNode || it.wholeText.any { c -> !c.isDocumentSpace() } }
            addDocumentBlock(inlines.subList(first, last + 1))
        }
        inlines = mutableListOf()
    }
    for (node in nodes) {
        when (node) {
            is Element if node.isDocumentBlock() -> {
                flushInlines()
                addDocumentBlock(listOf(node))
            }

            is Element, is TextNode -> inlines.add(node)
        }
    }
    flushInlines()
}

internal fun floatImage(nodes: List<Node>): Element? = (nodes.firstOrNull() as? Element)?.takeIf {
    it.normalName() == "img" && (it.attr("align") == "left" || it.attr("align") == "right") &&
        (1 until nodes.size).all { index -> (nodes[index] as? Element)?.normalName() == "p" }
}

internal fun Element.isDocumentBlock(): Boolean = normalName() in blockTags

internal fun Char.isDocumentSpace(): Boolean = this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000C'

internal data class DocumentListEntry(val element: Element, val marker: String)

internal fun documentListEntries(list: Element): List<DocumentListEntry> = documentListEntries(list, list.children().filter { it.normalName() == "li" })

private fun documentListEntries(list: Element, items: List<Element>): List<DocumentListEntry> {
    val ordered = list.normalName() == "ol"
    val reversed = list.hasAttr("reversed")
    val increment = if (reversed) -1 else 1
    var number = list.attr("start").toIntOrNull()?.toLong() ?: if (reversed) items.size.toLong() else 1L
    val type = list.attr("type")
    return items.map { item ->
        number = item.attr("value").toIntOrNull()?.toLong() ?: number
        val task = item.hasClass("task-list-item") || item.selectFirst("input[type=checkbox]")?.let {
            it.parent() === item || it.parent()?.let { parent -> parent.normalName() == "p" && parent.parent() === item } == true
        } == true
        val marker = when {
            task -> ""
            ordered -> orderedListMarker(number, type)
            else -> "\u2022"
        }
        number += increment
        DocumentListEntry(item, marker)
    }
}

private fun orderedListMarker(value: Long, type: String): String {
    val marker = when (type) {
        "a", "A" -> if (value > 0) alphabeticMarker(value) else value.toString()
        "i", "I" -> if (value in 1..3999) romanMarker(value.toInt()) else value.toString()
        else -> value.toString()
    }
    return (if (type == "a" || type == "i") marker.lowercase() else marker) + "."
}

private fun alphabeticMarker(value: Long): String = buildString {
    var remaining = value
    while (remaining > 0) {
        remaining--
        append('A' + (remaining % 26).toInt())
        remaining /= 26
    }
    reverse()
}

private val romanDigits = listOf(
    1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L",
    40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
)

private fun romanMarker(value: Int): String = buildString {
    var remaining = value
    for ((amount, digit) in romanDigits) {
        repeat(remaining / amount) { append(digit) }
        remaining %= amount
    }
}

internal class DocumentTable(val columns: Int)

internal data class DocumentBlock(
    val tag: String,
    val nodes: List<Node>,
    val marker: String = "",
    val anchors: Set<String> = emptySet(),
    val table: DocumentTable? = null,
)

private fun Element.documentAnchors(): Set<String> = getAllElements()
    .flatMap { listOf(it.id(), it.attr("name")) }.filter(String::isNotBlank).toSet()

private fun Element.ownAnchors() = setOf(id(), attr("name")).filter(String::isNotBlank).toSet()

internal fun parseDocument(module: RepoModule): List<DocumentBlock> {
    val html = if (module.readmeHtml) module.readme else markdownRenderer.render(markdownParser.parse(module.readme))
    val base = module.readmeUrl
    val body = Jsoup.parseBodyFragment(html, base).body()
    body.select("script,style,iframe,object,embed,form,textarea,select,button,math,audio,video,canvas,template,applet,noscript,dialog").remove()
    return buildList {
        fun appendBlocks(nodes: List<Node>, depth: Int) {
            for (block in documentBlocks(nodes)) {
                val element = block.singleOrNull() as? Element
                val tag = element?.normalName().orEmpty()
                val start = size
                when {
                    depth < 16 && tag in listOf("section", "div", "article", "details", "main") ->
                        appendBlocks(block.first().childNodes(), depth + 1)
                    element != null && tag in listOf("ul", "ol") -> documentListEntries(element).forEach {
                        add(DocumentBlock("li", it.element.childNodes(), it.marker, it.element.documentAnchors()))
                    }
                    element != null && tag == "table" -> {
                        val rows = element.select("tr")
                        val table = DocumentTable(rows.maxOfOrNull { it.childrenSize() } ?: 0)
                        for (row in rows) {
                            val group = row.parent()?.takeIf {
                                it.firstElementChild() === row && it.normalName() in listOf("thead", "tbody", "tfoot")
                            }
                            val anchors = row.documentAnchors() + group?.ownAnchors().orEmpty()
                            add(DocumentBlock("tr", row.children().toList(), anchors = anchors, table = table))
                        }
                    }
                    else -> add(DocumentBlock(tag, block))
                }
                if (element != null && size > start) {
                    val anchors = when (tag) {
                        "section", "div", "article", "details", "main", "ul", "ol", "table" -> element.ownAnchors()
                        else -> element.documentAnchors()
                    }
                    val heading = element.text().lowercase().replace(Regex("[^\\p{L}\\p{N}_ -]"), "").replace(' ', '-')
                    val ids = if (tag.matches(Regex("h[1-6]"))) anchors + heading else anchors
                    this[start] = this[start].copy(anchors = this[start].anchors + ids)
                }
            }
        }
        appendBlocks(body.childNodes(), 0)
    }
}

private fun Element.documentLink(): String? {
    val target = attr("href").trim()
    if (target.startsWith('#')) return target
    // Jsoup can strip credentials while resolving an absolute URL.
    if (Uri.parse(target).userInfo != null) return null
    val absolute = absUrl("href")
    val uri = Uri.parse(absolute)
    if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank() || uri.userInfo != null) return null
    return absolute
}

private fun AnnotatedString.Builder.inline(node: Node, accent: Color, open: (String) -> Unit, depth: Int = 0) {
    if (node is TextNode) {
        append(node.text())
        return
    }
    if (node !is Element || depth > 32) return
    fun children() = node.childNodes().forEach { inline(it, accent, open, depth + 1) }
    when (node.normalName()) {
        "strong", "b", "th", "summary" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
        "em", "i", "blockquote" -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
        "s", "del", "strike" -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { children() }
        "code" -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = accent)) { append(node.wholeText()) }
        "br" -> append('\n')
        "input" -> if (node.attr("type") == "checkbox") append(if (node.hasAttr("checked")) "☑ " else "☐ ")
        "img" -> appendInlineContent(imageKey(node), node.attr("alt").ifBlank { "▧" })
        "a" -> {
            val link = node.documentLink() ?: return children()
            val styles = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
            withLink(LinkAnnotation.Url(link, styles) { open(link) }) { children() }
        }
        "li" -> { append("\n• "); children() }
        else -> children()
    }
}

@Composable
private fun rememberWearDocument(module: RepoModule?): List<DocumentBlock>? {
    if (module == null || module.readme.isBlank()) return emptyList()
    val blocks by produceState<List<DocumentBlock>?>(null, module.readme, module.readmeUrl, module.readmeHtml) {
        value = withContext(Dispatchers.Default) { parseDocument(module) }
    }
    return blocks
}

@Composable
internal fun rememberWearDocumentContent(
    module: RepoModule?,
    list: TransformingLazyColumnState,
    openLink: (String) -> Unit,
): TransformingLazyColumnScope.(TransformationSpec) -> Unit {
    val document = rememberWearDocument(module)
    val tables = remember(document) { document.orEmpty().mapNotNull { it.table }.distinct() }
    val scrolls = tables.associateWith { rememberScrollState() }
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    return { spec ->
        if (document == null) item { WearLoadingIndicator() }
        if (document != null) wearDocument(spec, document, scrolls) { link ->
            val fragmentOnly = link.startsWith('#')
            if ('#' in link && (fragmentOnly || link.substringBefore('#') == module?.readmeUrl?.substringBefore('#'))) {
                val anchor = Uri.decode(link.substringAfter('#'))
                val index = document.indexOfFirst { anchor in it.anchors }
                if (index >= 0) {
                    scope.launch {
                        if (reduced) list.scrollToItem(index + 1) else list.animateScrollToItem(index + 1)
                    }
                    return@wearDocument
                }
            }
            if (!fragmentOnly) openLink(link)
        }
    }
}

private fun TransformingLazyColumnScope.wearDocument(
    spec: TransformationSpec,
    blocks: List<DocumentBlock>,
    tableScrolls: Map<DocumentTable, ScrollState>,
    openLink: (String) -> Unit,
) {
    if (blocks.isEmpty()) {
        item { WearEmptyState(spec, androidx.compose.material.icons.Icons.Rounded.Description, uiStrings()(R.string.ui_no_readme)) }
        return
    }
    items(blocks.size, key = { "readme:$it" }) { index ->
        val top = if (index == 0) 12.dp else 0.dp
        val bottom = if (index == blocks.lastIndex) 12.dp else 0.dp
        WearInfoCard(
            spec,
            shape = RoundedCornerShape(top, top, bottom, bottom),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                val block = blocks[index]
                val accent = MaterialTheme.colorScheme.primary
                val typography = MaterialTheme.typography
                val bodyStyle = typography.bodySmall.let { it.copy(fontSize = it.fontSize * 0.9f, lineHeight = it.lineHeight * 0.9f) }
                val images = documentImages(block.nodes)
                val imageContent = images.associate { element ->
                    imageKey(element) to InlineTextContent(
                        Placeholder(
                            (element.attr("width").toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(16f, 120f) ?: 120f).sp,
                            (element.attr("height").toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(16f, 160f) ?: 90f).sp,
                            PlaceholderVerticalAlign.Center,
                        ),
                    ) { DocumentImage(element, openLink) }
                }
                when {
                    block.table != null -> Row(
                        Modifier.horizontalScroll(tableScrolls.getValue(block.table)).width(126.dp * block.table.columns),
                    ) {
                        block.nodes.forEach { cell ->
                            val content = remember(cell, accent, openLink) { buildAnnotatedString { inline(cell, accent, openLink) } }
                            Text(content, Modifier.width(126.dp).padding(4.dp), style = bodyStyle, inlineContent = imageContent)
                        }
                    }
                    block.tag == "pre" -> Text(
                        (block.nodes.first() as Element).wholeText().trimEnd(),
                        Modifier.horizontalScroll(rememberScrollState()),
                        style = bodyStyle.copy(fontFamily = FontFamily.Monospace),
                    )
                    block.tag == "hr" -> Text("────", color = accent)
                    else -> {
                        val heading = block.tag in listOf("h1", "h2", "h3", "h4", "h5", "h6")
                        val content = remember(block, accent, openLink) {
                            buildAnnotatedString {
                                if (block.marker.isNotBlank()) append(block.marker + " ")
                                if (block.tag == "blockquote") append("│ ")
                                block.nodes.forEach { inline(it, accent, openLink) }
                            }
                        }
                        Text(
                            content, Modifier.fillMaxWidth(), inlineContent = imageContent,
                            style = when (block.tag) {
                                "h1" -> typography.titleMedium
                                "h2", "h3", "h4", "h5", "h6" -> typography.titleSmall
                                else -> bodyStyle
                            },
                            color = if (heading) accent else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

internal fun documentImages(nodes: List<Node>): List<Element> = nodes.flatMap { node ->
    (node as? Element)?.getAllElements()?.filter { it.normalName() == "img" }.orEmpty()
}

private fun imageKey(element: Element): String = "image:${System.identityHashCode(element)}"

@Composable
private fun DocumentImage(element: Element, openLink: (String) -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { ModuleRepository(context) }
    val url = element.absUrl("src")
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            try {
                val bytes = repository.documentImage(url)
                decodeDocumentImage(bytes)?.asImageBitmap()
            } catch (_: IOException) {
                null
            }
        }
    }
    val link = element.parents().firstOrNull { it.normalName() == "a" }?.documentLink()
    val modifier = Modifier.fillMaxSize().then(
        if (link.isNullOrBlank()) Modifier else Modifier.clickable { openLink(link) }
    )
    val loaded = bitmap
    if (loaded != null) {
        Image(loaded, element.attr("alt"), modifier)
        return
    }
    Text(element.attr("alt").ifBlank { "▧" }, modifier, style = MaterialTheme.typography.bodySmall)
}


// Raster decoding retains the existing watch-sized sampling path.
internal fun decodeDocumentImage(bytes: ByteArray): Bitmap? {
    val prefix = bytes.take(256).toByteArray().toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    if (prefix.startsWith("<")) return decodeDocumentSvg(bytes)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val options = BitmapFactory.Options().apply {
        // Decode only the resolution needed by the watch, not a full-size README photo.
        inSampleSize = Integer.highestOneBit((maxOf(bounds.outWidth, bounds.outHeight) / 512).coerceAtLeast(1))
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private const val SVG_NAMESPACE = "http://www.w3.org/2000/svg"
private const val XLINK_NAMESPACE = "http://www.w3.org/1999/xlink"
private const val MAX_SVG_ELEMENTS = 2_048
private const val MAX_SVG_DEPTH = 24
private const val MAX_SVG_REFERENCE_DEPTH = 48
private const val MAX_SVG_EXPANSION = 16_384
private val svgElements = setOf(
    "svg", "g", "defs", "title", "desc", "path", "rect", "circle", "ellipse", "line", "polyline", "polygon",
    "text", "tspan", "linearGradient", "radialGradient", "stop", "clipPath", "mask", "metadata", "symbol", "use", "pattern",
    "filter", "feGaussianBlur", "feOffset", "feMerge", "feMergeNode", "feColorMatrix", "feBlend", "feFlood",
    "feComposite", "feDropShadow",
)
private val svgGradients = setOf("linearGradient", "radialGradient")
private val svgHrefElements = svgGradients + setOf("use", "pattern")
private val svgPaintAttributes = setOf("fill", "stroke", "clip-path", "mask", "filter", "pattern")
private const val SVG_ID = "[^\\p{C}\\p{Z}\"'<>\\\\()]+"
private val localSvgHref = Regex("#($SVG_ID)")

// AndroidSVG parses the solid fallback separately from the local paint server.
private val localSvgPaint = Regex(
    "url\\(\\s*(['\"]?)#($SVG_ID)\\1\\s*\\)(?:\\s*([a-z]+|#[0-9a-f]+|(?:rgba?|hsla?)\\([0-9.,%+\\s-]+\\)))?",
    RegexOption.IGNORE_CASE,
)

private class SvgElement(val name: String) {
    val dependencies = ArrayList<SvgElement>()
    var depth = 0
    var expandedCount = 0
}

private data class SvgReference(val source: SvgElement, val attribute: String, val id: String)

private enum class SvgFeatures { Shapes, Patterns }

private fun inspectDocumentSvg(bytes: ByteArray): SvgFeatures? {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(bytes.inputStream(), null)
    val ids = HashMap<String, SvgElement>()
    val references = ArrayList<SvgReference>()
    val parents = ArrayList<SvgElement>(MAX_SVG_DEPTH)
    var root: SvgElement? = null
    var count = 0
    var features = SvgFeatures.Shapes
    while (true) {
        when (parser.nextToken()) {
            XmlPullParser.DOCDECL, XmlPullParser.PROCESSING_INSTRUCTION -> return null

            XmlPullParser.ENTITY_REF -> if (parser.text == null) return null

            XmlPullParser.END_DOCUMENT -> break

            XmlPullParser.END_TAG -> parents.removeAt(parents.lastIndex)

            XmlPullParser.START_TAG -> {
                val name = parser.name
                if (++count > MAX_SVG_ELEMENTS || parser.depth > MAX_SVG_DEPTH || parser.attributeCount > 64 ||
                    name !in svgElements || (parser.namespace.isNotEmpty() && parser.namespace != SVG_NAMESPACE)
                ) {
                    return null
                }
                if (name == "pattern") features = SvgFeatures.Patterns
                val node = SvgElement(name)
                val parent = parents.lastOrNull()
                if (parent == null) {
                    if (root != null || name != "svg") return null
                    root = node
                } else {
                    parent.dependencies.add(node)
                }
                parents.add(node)
                for (i in 0 until parser.attributeCount) {
                    val attr = parser.getAttributeName(i).lowercase()
                    val value = parser.getAttributeValue(i).trim()
                    if (attr == "style" || attr.startsWith("on") || value.length > 65_536) return null
                    when {
                        attr == "id" -> if (ids.put(value, node) != null) return null

                        attr == "href" -> {
                            val namespace = parser.getAttributeNamespace(i)
                            if (name !in svgHrefElements || (namespace.isNotEmpty() && namespace != XLINK_NAMESPACE)) return null
                            val id = localSvgHref.matchEntire(value)?.groupValues?.get(1) ?: return null
                            references.add(SvgReference(node, attr, id))
                        }

                        value.contains("url(", ignoreCase = true) -> {
                            if (attr !in svgPaintAttributes) return null
                            val paint = localSvgPaint.matchEntire(value) ?: return null
                            if (paint.groups[3] != null && attr != "fill" && attr != "stroke") return null
                            references.add(SvgReference(node, attr, paint.groupValues[2]))
                        }
                    }
                }
            }
        }
    }
    for ((source, attribute, id) in references) {
        val target = ids[id] ?: continue
        val validTarget = when (attribute) {
            "clip-path" -> target.name == "clipPath"

            "mask" -> target.name == "mask"

            "href" -> when (source.name) {
                "use" -> true
                "pattern" -> target.name == "pattern"
                else -> target.name in svgGradients
            }

            else -> true
        }
        if (!validTarget) return null
        source.dependencies.add(target)
    }
    return features.takeIf { root?.let { measureSvgExpansion(it, MAX_SVG_REFERENCE_DEPTH) } == true }
}

private fun measureSvgExpansion(node: SvgElement, remainingDepth: Int): Boolean {
    if (remainingDepth <= 0 || node.expandedCount < 0 || node.depth > remainingDepth) return false
    if (node.expandedCount > 0) return true
    node.expandedCount = -1
    var count = 1
    var depth = 1
    for (dependency in node.dependencies) {
        if (!measureSvgExpansion(dependency, remainingDepth - 1)) return false
        count += dependency.expandedCount
        if (count > MAX_SVG_EXPANSION) return false
        depth = maxOf(depth, dependency.depth + 1)
    }
    node.expandedCount = count
    node.depth = depth
    return true
}

private class DocumentSvgCanvas(bitmap: Bitmap, features: SvgFeatures) : Canvas(bitmap) {
    private val patternBounds = if (features == SvgFeatures.Patterns) RectF() else null
    private val layers = IntArray(8)
    private var layerCount = 0
    private var remainingSaves = MAX_SVG_EXPANSION

    // AndroidSVG saves state for every element and every pattern tile it draws.
    override fun save(): Int {
        checkBudget()
        return super.save()
    }

    @Deprecated("Canvas save flags are deprecated", ReplaceWith("saveLayer(bounds, paint)"))
    @Suppress("DEPRECATION")
    override fun saveLayer(bounds: RectF?, paint: Paint?, saveFlags: Int): Int {
        checkBudget(layer = true)
        return super.saveLayer(bounds, paint, saveFlags)
    }

    @Suppress("DEPRECATION")
    override fun clipPath(path: Path): Boolean {
        patternBounds?.let { bounds ->
            path.computeBounds(bounds, true)
            // AndroidSVG may keep iterating pattern rows when a collapsed path has no columns.
            if (bounds.isEmpty || !bounds.width().isFinite() || !bounds.height().isFinite()) {
                throw IOException("Invalid SVG pattern clip bounds")
            }
        }
        return super.clipPath(path)
    }

    @Deprecated("Canvas save flags are deprecated", ReplaceWith("saveLayerAlpha(bounds, alpha)"))
    @Suppress("DEPRECATION")
    override fun saveLayerAlpha(bounds: RectF?, alpha: Int, saveFlags: Int): Int {
        checkBudget(layer = true)
        return super.saveLayerAlpha(bounds, alpha, saveFlags)
    }

    override fun restore() {
        super.restore()
        if (layerCount > 0 && saveCount == layers[layerCount - 1]) layerCount--
    }

    private fun checkBudget(layer: Boolean = false) {
        if (--remainingSaves < 0 || saveCount >= 2 * MAX_SVG_REFERENCE_DEPTH || (layer && layerCount == layers.size)) {
            throw IOException("SVG render expansion exceeds limits")
        }
        if (layer) layers[layerCount++] = saveCount
    }
}

private val svgParser by lazy {
    SVG.setInternalEntitiesEnabled(false)
    SVG::getFromInputStream
}

internal fun decodeDocumentSvg(bytes: ByteArray): Bitmap? = try {
    val features = inspectDocumentSvg(bytes) ?: throw IOException("Unsupported or oversized SVG structure")
    val svg = svgParser(bytes.inputStream())
    val viewBox = svg.documentViewBox
    val width = svg.documentWidth.takeIf { it.isFinite() && it > 0f } ?: viewBox?.width() ?: 300f
    val height = svg.documentHeight.takeIf { it.isFinite() && it > 0f } ?: viewBox?.height() ?: 150f
    if (width !in 1f..8192f || height !in 1f..8192f) {
        throw IOException("Invalid SVG dimensions")
    }
    val scale = minOf(2f, 512f / maxOf(width, height))
    val bitmap = createBitmap(
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
    )
    if (viewBox == null) svg.setDocumentViewBox(0f, 0f, width, height)
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    try {
        svg.renderToCanvas(DocumentSvgCanvas(bitmap, features))
    } catch (failure: IOException) {
        bitmap.recycle()
        throw failure
    }
    bitmap
} catch (_: SVGParseException) {
    null
} catch (_: XmlPullParserException) {
    null
} catch (_: IOException) {
    null
}
