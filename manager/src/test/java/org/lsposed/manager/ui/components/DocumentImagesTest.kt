package org.lsposed.manager.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.junit.Test
import org.lsposed.manager.data.RepoModule

@RunWith(RobolectricTestRunner::class)
class DocumentImagesTest {
    @Test
    fun markdownAndHtmlImagesKeepTheirDocumentSourceAndAnchors() {
        val module = RepoModule(
            "test.images", "Images", readmeUrl = "https://example.org/docs/README.md",
            readme = "# Usage\n\n![Preview](images/watch.png)\n\n<img src='../badge.png' alt='Badge'>",
        )
        val blocks = parseDocument(module)
        val images = blocks.flatMap { documentImages(it.nodes) }
        assertEquals(listOf("https://example.org/docs/images/watch.png", "https://example.org/badge.png"),
            images.map { it.absUrl("src") })
        assertTrue("usage" in blocks.first().anchors)
    }

    @Test
    fun missingReadmeSourceNeverUsesTheProjectHomepage() {
        val blocks = parseDocument(RepoModule(
            "test.images", "Images", homepage = "https://unrelated.org/",
            source = "https://github.com/example/project", readme = "![Missing](relative.png)",
        ))
        assertEquals("", documentImages(blocks.flatMap { it.nodes }).single().absUrl("src"))
    }

    @Test
    fun malformedHtmlStillKeepsImagesAndTablesAndRemovesActiveContent() {
        val blocks = parseDocument(RepoModule(
            "test.images", "Images", readmeHtml = true,
            readme = "<script>bad()</script><p>Text<img src='bad url' width='NaN'><table><tr><td>Cell<img src='https://example.org/a.png'>",
        ))
        assertEquals(2, blocks.sumOf { documentImages(it.nodes).size })
        assertTrue(blocks.any { it.tag == "tr" })
        assertTrue(blocks.none { it.nodes.any { node -> node.outerHtml().contains("bad()") } })
    }

    @Test
    fun svgBadgeUsesNativeDecoderAndKeepsAspectRatio() {
        val bytes = """<svg xmlns="http://www.w3.org/2000/svg" width="100" height="20"><rect width="100" height="20" fill="#008000"/><text x="10" y="15">Build</text></svg>""".toByteArray()
        val bitmap = requireNotNull(decodeDocumentImage(bytes))
        assertEquals(200, bitmap.width)
        assertEquals(40, bitmap.height)
        bitmap.recycle()
    }

    @Test
    fun svgRasterSizeIsBounded() {
        val bitmap = requireNotNull(decodeDocumentImage(
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8000 4000"><path d="M0 0h8000v4000H0z"/></svg>""".toByteArray(),
        ))
        assertEquals(512, bitmap.width)
        assertEquals(256, bitmap.height)
        bitmap.recycle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun brokenOrActiveSvgUsesTheExistingUnavailableImageState() {
        for (svg in listOf(
            "<svg",
            """<svg xmlns="http://www.w3.org/2000/svg"><script>bad()</script></svg>""",
            """<svg xmlns="http://www.w3.org/2000/svg"><use href="https://example.org/a.svg#icon"/></svg>""",
            """<!DOCTYPE svg [<!ENTITY x "bad">]><svg xmlns="http://www.w3.org/2000/svg">&x;</svg>""",
            """<svg xmlns="http://www.w3.org/2000/svg"><g id="a"><use href="#a"/></g></svg>""",
        )) {
            assertNull(decodeDocumentImage(svg.toByteArray()))
        }
        assertNull(decodeDocumentImage(byteArrayOf(1, 2, 3)))
    }
}
