package org.lsposed.manager.ui.components

import android.content.Intent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import org.lsposed.manager.data.FrameworkStatus
import org.lsposed.manager.R
import org.lsposed.manager.ui.WearManagerApp
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.DownloadState
import org.lsposed.manager.data.RepoDetailState
import org.lsposed.manager.data.RepoModule
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.screens.DownloadDetailScreen
import org.lsposed.manager.ui.screens.DownloadRoute
import org.lsposed.manager.ui.screens.RepositoryDetailScreen
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h220dp-notround-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearPortTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun snapshot(name: String) = compose.onRoot().captureToImage().asAndroidBitmap().also { bitmap ->
        System.getenv("CEZ_ARTIFACTS_DIR")?.let { dir ->
            File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun activityFeedbackIsConsumedByTheSystemOncePerEvent() {
        val feedback = WearToastState()
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ManagerState(repositoryLoaded = true, repository = listOf(RepoModule("test", "Example"))))
            activity.setContent { WearManagerApp(state, model, feedback) }
            compose.runOnIdle { feedback.show("Updated") }
            compose.runOnIdle {
                assertEquals("Updated", ShadowToast.getTextOfLatestToast())
                assertEquals(null, feedback.message)
                state = state.copy(busy = true)
            }
            compose.runOnIdle {
                assertEquals(1, ShadowToast.shownToastCount())
                feedback.show("Updated")
            }
            compose.runOnIdle { assertEquals(2, ShadowToast.shownToastCount()) }
        }
    }

    @Test fun copyingUnavailableLinkShowsOneSystemToast() {
        val module = RepoModule("example", "Sample", homepage = "ftp://example.org/readme")
        val state = ManagerState(repository = listOf(module), repositoryLoaded = true,
            repositoryDetails = mapOf(module.packageName to RepoDetailState(module)))
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            activity.setContent { WearManagerApp(state, model) }
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.onNodeWithText(module.name).performClick()
            val label = activity.getString(R.string.ui_homepage)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(label))
            compose.onNodeWithContentDescription(label).performClick()
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_copy_link)).performClick()
            compose.runOnIdle {
                assertEquals(module.homepage, activity.getSystemService(android.content.ClipboardManager::class.java)
                    .primaryClip?.getItemAt(0)?.text.toString())
                assertEquals(activity.getString(R.string.ui_copied), ShadowToast.getTextOfLatestToast())
                assertEquals(1, ShadowToast.shownToastCount())
            }
        }
    }

    @Test fun repositoryLinksUseBrowsableWebIntents() {
        val module = RepoModule("example", "Sample", homepage = "https://example.org/readme#one")
        val state = ManagerState(
            repository = listOf(module), repositoryLoaded = true,
            repositoryDetails = mapOf(module.packageName to RepoDetailState(module)),
        )
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            activity.setContent { WearManagerApp(state, model) }
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.onNodeWithText(module.name).performClick()
            val label = activity.getString(R.string.ui_homepage)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(label))
            compose.onNodeWithContentDescription(label).performClick()
            val intent = shadowOf(activity).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(module.homepage, intent.dataString)
            assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        }
    }

    @Test fun moduleMenuBelongsToTheCurrentPageAcrossDisconnect() {
        var state by mutableStateOf(ManagerState(
            connected = true,
            status = FrameworkStatus(supported = true, systemServerActive = true, apiVersion = 102, enabledModuleCount = 0),
            repository = listOf(RepoModule("test", "Public")),
            repositoryLoaded = true,
        ))
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            activity.setContent { WearManagerApp(state, model) }
            compose.onRoot().performTouchInput { swipeLeft() }
            val title = activity.getString(R.string.ui_modules)
            compose.onNodeWithText(title).assertExists()
            val page = snapshot("module-hint")
            assertTrue((4..6).any { page.getPixel(page.width / 2, it) and 0xffffff != 0 })
            compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-180f) }
            compose.onNodeWithText(title).assertDoesNotExist()
            val search = activity.getString(R.string.ui_search_modules)
            compose.onNodeWithText(search).assertExists()
            snapshot("module-menu")
            compose.onRoot().performTouchInput { swipeRight() }
            compose.onNodeWithText(search).assertExists()
            compose.runOnIdle { state = state.copy(connected = false) }
            compose.onNodeWithText(search).assertDoesNotExist()
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.onNodeWithText("Public").assertExists()
            val repository = snapshot("repo-hint")
            assertTrue((4..6).any { repository.getPixel(repository.width / 2, it) and 0xffffff != 0 })
        }
    }

    @Test fun crownTimeoutAndReverseClearUncommittedPull() {
        var opened = 0
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold { WearList(onOpenPanel = { opened++ }) {} }
            }
            fun turn(pixels: Float) = compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(pixels) }
            turn(-100f)
            compose.mainClock.advanceTimeBy(240)
            turn(-80f)
            turn(12f)
            turn(-90f)
            compose.runOnIdle { assertEquals(0, opened) }
            turn(-60f)
            compose.runOnIdle { assertEquals(1, opened) }
        }
    }

    @Test fun hintMovesWithPullWithoutLosingItsTimeInset() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            var visibility = -1f
            controller.setup().get().setContent {
                val pull = remember { mutableFloatStateOf(.25f) }
                val amount = animatedWearHintAmount(1f)
                androidx.compose.runtime.SideEffect { visibility = amount.value }
                WearOperationsHintOverlay(amount, pull)
            }
            val frame = snapshot("partial-hint")
            assertEquals(1f, visibility, 0f)
            assertTrue((14..16).any { frame.getPixel(frame.width / 2, it) and 0xffffff != 0 })
        }
    }

    @Test fun sliderUsesStartEdgeAndAnnouncesTheFormattedValue() {
        var enabled by mutableStateOf(true)
        val sent = mutableListOf<Float>()
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        WearList { spec ->
                            item { WearSliderCard(spec, Icons.Rounded.Tune, "Scale", "50%", .5f, sent::add, 0f..1f, 3, enabled) }
                        }
                    }
                }
            }
            val track = compose.onNodeWithContentDescription("Scale")
            snapshot("rtl-scale")
            track.performTouchInput { click(Offset(2f, centerY)) }
            compose.runOnIdle { assertEquals(listOf(1f), sent) }
            assertEquals("50%", track.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
            track.performSemanticsAction(SemanticsActions.SetProgress) { assertFalse(it(.51f)) }
            compose.runOnIdle { enabled = false }
            track.assertIsNotEnabled()
            assertEquals(listOf(1f), sent)
        }
    }

    @Test fun passwordNeverAppearsInTheCollapsedSetting() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold { WearList { spec ->
                    item { WearSettingsTextFieldWidget(spec, "Private", rememberTextFieldState("abc"), keyboardType = KeyboardType.Password) }
                } }
            }
            compose.onNodeWithText("Private").assertExists()
            compose.onNodeWithText("abc", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithText("•••", useUnmergedTree = true).assertExists()
        }
    }

    @Test fun commandUsesLatestActionAndAvailabilityAfterClosing() {
        var revision by mutableStateOf(0)
        val sent = mutableListOf<Int>()
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    val current = revision
                    WearOperationsHost("menu", true, true, { closing ->
                        WearCommandPanel(listOf(WearMenuCommand("item", "Item", Icons.Rounded.Tune, { sent.add(current) })),
                            {}, closing)
                    }) { WearList {} }
                }
            }
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("Item").performTouchInput { click() }
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { revision++ }
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle { assertEquals(listOf(1), sent) }
        }
    }

    @Test fun aBoundaryDragCannotChangeOwnershipByReversing() {
        var opened = 0
        var closed = 0
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                Box(Modifier.fillMaxSize().wearRefreshGesture(
                    rememberTransformingLazyColumnState(), remember { mutableFloatStateOf(0f) },
                    remember { mutableFloatStateOf(0f) }, true, { opened++ }, { closed++ },
                ))
            }
            compose.onRoot().performTouchInput {
                down(center)
                moveBy(Offset(0f, 40f))
                moveBy(Offset(0f, -80f))
                up()
            }
            compose.runOnIdle { assertEquals(0, opened); assertEquals(0, closed) }
        }
    }

    @Test fun multiTouchDoesNotRevealOrTurnThePage() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    CompositionLocalProvider(LocalReduceMotion provides true) {
                        WearHorizontalPager(rememberPagerState { 2 }, Modifier.fillMaxSize()) { page ->
                            WearList { spec ->
                                item { WearModuleSwipeActions(spec, false, "action", { error("never submit") }) {
                                    Box(Modifier.fillMaxWidth().height(48.dp).testTag("row$page"))
                                } }
                            }
                        }
                    }
                }
            }
            val row = compose.onNodeWithTag("row0")
            fun right() = row.fetchSemanticsNode().boundsInRoot.right
            val start = right()
            row.performTouchInput {
                down(0, center)
                down(1, center + Offset(10f, 0f))
                moveBy(0, Offset(-24f, 0f))
                up(1)
                up(0)
            }
            assertEquals(start, right(), 1f)
            row.performTouchInput { down(center); advanceEventTime(440); up() }
            assertTrue(right() < start)
            row.performTouchInput { down(center); moveBy(Offset(32f, 0f)); up() }
            assertEquals(start, right(), 1f)
        }
    }

    private val readmeUrl = "https://example.org/docs/readme.html"

    private fun withReadme(html: String, check: (List<String>) -> Unit) {
        val opened = mutableListOf<String>()
        val module = RepoModule("test", "Module", readmeUrl = readmeUrl, readmeHtml = true, readme = html)
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val state = ManagerState(repositoryDetails = mapOf("test" to RepoDetailState(module)))
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryDetailScreen(Destination("repo_readme", "test"), state, actions,
                    UiServices(opened::add, {}, {}, {}, {}, {}, { _, _ -> }))
            } } }
            compose.waitUntil(5000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText("Jump")).fetchSemanticsNodes().isNotEmpty()
            }
            check(opened)
        }
    }

    private fun tapReadme(label: String) {
        compose.onNodeWithText(label).assertIsDisplayed().performTouchInput { click(Offset(10f, centerY)) }
        compose.waitForIdle()
    }

    @Test fun mixedCaseFragmentFindsPrefixedColumn() {
        withReadme("<p><a href='$readmeUrl#UsAge'>Jump</a></p>" + "<p>Other</p>".repeat(15) +
            "<table><colgroup><col id='user-content-usage'></colgroup><tr><td>Target</td></tr></table>") { opened ->
            tapReadme("Jump")
            assertTrue(opened.isEmpty())
            compose.onNodeWithText("Target").assertIsDisplayed()
        }
    }

    @Test fun absoluteReadmeFragmentNavigatesInsideTheList() {
        val html = "<a href='$readmeUrl#usage'>Jump</a>" + "<p>paragraph</p>".repeat(15) + "<p id='usage'>Target</p>"
        withReadme(html) { opened ->
            snapshot("document")
            tapReadme("Jump")
            assertTrue(opened.isEmpty())
            compose.onNodeWithText("Target").assertIsDisplayed()
        }
    }

    @Test fun absoluteReadmeFragmentScrollsToTheNamedTableGroup() {
        val rows = "<tr><td>Other row</td></tr>".repeat(15)
        withReadme("""
            <p><a href="$readmeUrl#notes">Jump</a></p>
            <table><thead><tr><th>Header</th></tr></thead>
            <tbody>$rows</tbody>
            <tbody id="notes"><tr><td>Notes start</td></tr>$rows</tbody></table>
        """.trimIndent()) { opened ->
            compose.onNodeWithText("Notes start").assertDoesNotExist()
            tapReadme("Jump")
            assertTrue(opened.isEmpty())
            compose.onNodeWithText("Notes start").assertIsDisplayed()
            snapshot("document-table-notes")
        }
    }

    @Test fun missingAbsoluteReadmeFragmentOpensTheOriginalUrlOnce() {
        val url = "$readmeUrl#missing%20notes"
        withReadme("""<p><a href="$url">Jump</a></p>""") { opened ->
            tapReadme("Jump")
            assertEquals(listOf(url), opened)
        }
    }

    @Test fun missingLocalFragmentAndUnsafeReadmeLinksNeverOpenExternally() {
        val external = "https://example.org/other#notes"
        withReadme("""
            <p><a href="#missing">Jump</a></p>
            <p><a href="ftp://example.org/docs/readme.html#notes">Scheme</a></p>
            <p><a href="http://:80/docs/readme.html#notes">Hostless</a></p>
            <p><a href="https://user@example.org/docs/readme.html#notes">Credentials</a></p>
            <p id="notes">Local notes</p>
            <p><a href="$external">External</a></p>
        """.trimIndent()) { opened ->
            snapshot("document-link-targets")
            tapReadme("Jump")
            assertTrue(opened.isEmpty())
            for (label in listOf("Scheme", "Hostless", "Credentials")) {
                val text = compose.onNodeWithText(label).fetchSemanticsNode().config[SemanticsProperties.Text].single()
                tapReadme(label)
                assertTrue("$label opened $opened", opened.isEmpty())
                assertTrue("$label must not be clickable", text.getLinkAnnotations(0, text.length).isEmpty())
            }
            tapReadme("External")
            assertEquals(listOf(external), opened)
        }
    }

    @Test fun squareEdgeShowsOnlyTheRequestedSegment() = verifyEdge("square")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-mdpi")
    fun roundEdgeShowsOnlyTheRequestedSegment() = verifyEdge("round")

    private fun verifyEdge(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            var progress by mutableFloatStateOf(0f)
            controller.setup().get().setContent {
                WearManagerTheme {
                    CompositionLocalProvider(LocalReduceMotion provides true) {
                        WearEdgeProgressIndicator({ progress }, indicatorColor = Color.Red)
                    }
                }
            }
            fun segmentPixels(name: String): Int {
                val image = snapshot(name)
                var count = 0
                for (y in 0 until image.height) for (x in 0 until image.width) {
                    if (image.getPixel(x, y) != Color.Red.toArgb()) continue
                    assertTrue(x > image.width / 2)
                    count++
                }
                return count
            }
            val start = segmentPixels("$shape-edge-zero")
            assertTrue(start < 30)
            compose.runOnIdle { progress = 0.25f }
            assertTrue(segmentPixels("$shape-edge-quarter") > start + 100)
        }
    }

    @Test fun squareTimeIsDecorativeAndDownloadFollowsThePerimeter() {
        val task = RepoAsset("archive.apk", "https://example.org/app")
        var indicator = Color.Unspecified
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val pending = DownloadState("id", task, "test.app", "", "", 1)
            activity.setContent {
                WearManagerTheme { AppScaffold {
                    indicator = MaterialTheme.colorScheme.primary
                    DownloadDetailScreen(DownloadRoute("id"), ManagerState(downloads = listOf(pending)), model) {}
                } }
            }
            val image = snapshot("square-progress")
            assertTrue((0 until 8).all { x ->
                (0 until image.height).all { y -> image.getPixel(x, y) != indicator.toArgb() }
            })
            assertTrue((1..12).any { x -> (10..35).any { y -> image.getPixel(x, y) and 0xffffff != 0 } })
            val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            assertEquals(3, texts.fetchSemanticsNodes().size)
        }
    }
}
