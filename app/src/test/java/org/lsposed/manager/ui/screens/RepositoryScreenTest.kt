package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToIndex
import org.lsposed.manager.ui.components.DocumentLazyItem
import org.lsposed.manager.ui.components.parseDocument
import androidx.compose.ui.test.performScrollToNode
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.RepoRelease
import org.lsposed.manager.data.RepoModule
import org.lsposed.manager.data.RepoDetailState
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.theme.WearManagerTheme
import java.io.File
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.AppScaffold
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.ModuleRepository
import org.lsposed.manager.data.RepositoryNetworkSettings
import org.lsposed.manager.ui.Destination
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RepositoryScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    @Config(qualifiers = "w192dp-h220dp-notround-watch-mdpi")
    fun repositoryIconReservesItsSlotBeforeAndAfterInstallation() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val info = android.content.pm.ApplicationInfo(activity.applicationInfo)
            val registered = org.robolectric.Shadows.shadowOf(activity.packageManager)
                .getInternalMutablePackageInfo(activity.packageName).applicationInfo!!
            registered.flags = info.flags and android.content.pm.ApplicationInfo.FLAG_INSTALLED.inv()
            val entry = RepoModule(activity.packageName, "Sample")
            val installed = ModuleEntry(entry.packageName, entry.name, "1", 1, 0, true, false, applicationInfo = info)
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var detail by mutableStateOf(false)
            var state by mutableStateOf(ManagerState(repository = listOf(entry), repositoryLoaded = true,
                repositoryDetails = mapOf(entry.packageName to RepoDetailState(entry))))
            var placeholder = 0
            activity.setContent { WearManagerTheme { AppScaffold {
                placeholder = androidx.wear.compose.material3.MaterialTheme.colorScheme.primaryContainer.toArgb()
                if (!detail) RepositoryScreen(state, actions, {})
                if (detail) RepositoryDetailScreen(Destination("repo_detail", entry.packageName), state, actions,
                    UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }))
            } } }
            fun title() = compose.onNodeWithText(entry.name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            fun hasColor(color: Int): Boolean {
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                return (0 until image.width).any { x -> (0 until image.height).any { y -> image.getPixel(x, y) == color } }
            }
            val color = activity.getColor(R.color.manager_icon_background)
            for (page in listOf("list", "identity")) {
                compose.runOnIdle { detail = page == "identity" }
                compose.mainClock.advanceTimeBy(500)
                val initial = title()
                assertTrue("Missing repository icon: $page", hasColor(placeholder))
                capture("repo-$page-default")
                compose.runOnIdle { state = state.copy(modules = listOf(installed)) }
                compose.waitUntil(5000) { hasColor(color) }
                capture("repo-$page-installed")
                assertEquals(initial, title())
                compose.runOnIdle { state = state.copy(modules = emptyList()) }
                compose.waitUntil(5000) { hasColor(placeholder) && !hasColor(color) }
                assertEquals(initial, title())
            }
        }
    }

    @Test
    fun readmeRendersInlineSvgAndFencedSyntaxAndRevealsCollapsedAnchor() {
        val code = "val value = 42  "
        val module = RepoModule("sample", "Sample", readme = """
            [Jump](#inside)

            <svg width="50" height="14"><rect width="50" height="14" fill="#12ab34"/></svg>

            ~~~kotlin
            $code
            ~~~

            <details><summary>More</summary><p id="inside">Hidden</p></details>
        """.trimIndent())
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val state = ManagerState(repositoryDetails = mapOf(module.packageName to RepoDetailState(module)))
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryDetailScreen(Destination("repo_readme", module.packageName), state, actions,
                    UiServices({ error("Unexpected link: $it") }, {}, {}, {}, {}, {}, { _, _ -> }))
            } } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Jump").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Hidden").assertDoesNotExist()
            compose.waitUntil(5000) {
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                (0 until image.width).any { x -> (0 until image.height).any { y -> image.getPixel(x, y) == 0xff12ab34.toInt() } }
            }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToNode(hasText(code))
            compose.waitUntil(5000) {
                compose.onNodeWithText(code).fetchSemanticsNode().config[SemanticsProperties.Text].single()
                    .spanStyles.any { it.item.color == androidx.compose.ui.graphics.Color(0xffea4a5a) }
            }
            capture("repo-code")
            list.performScrollToIndex(0)
            compose.onNodeWithText("Jump").performClick()
            compose.onNodeWithText("Hidden").assertIsDisplayed()
        }
    }

    @Test
    fun catalogPrefillsOnlyMatchingPackageUntilRealDetailsArrive() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val entry = RepoModule("example", "Catalog")
            val calls = mutableListOf<String>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun loadRepoModule(packageName: String) { calls.add(packageName) }
            }
            var state by mutableStateOf(ManagerState(repository = listOf(RepoModule("other", "Other"), entry)))
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryDetailScreen(Destination("repo_detail", entry.packageName), state, actions,
                    UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }))
            } } }
            compose.onNodeWithText(entry.name).assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(listOf("example"), calls)
                state = state.copy(repositoryDetails = mapOf("example" to RepoDetailState(loading = true)))
            }
            compose.onNodeWithText(entry.name).assertExists()
            compose.runOnIdle {
                state = state.copy(repositoryDetails = mapOf("example" to RepoDetailState(failure = "HTTP 503")))
            }
            compose.onNodeWithText(entry.name).assertExists()
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToNode(hasText(activity.getString(R.string.ui_repo_failed)))
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).performClick()
            compose.runOnIdle {
                assertEquals(listOf("example", "example"), calls)
                state = state.copy(repositoryDetails = mapOf("example" to RepoDetailState(entry.copy(name = "Full"))))
            }
            list.performScrollToIndex(0)
            compose.onNodeWithText("Full").assertIsDisplayed()
            compose.onNodeWithText(entry.name).assertDoesNotExist()
        }
    }

    @Test
    fun tableSpansReserveColumnsWithinTheirGroupAndExposeColumnAnchors() {
        val document = parseDocument(RepoModule("test", "Table", readmeHtml = true, readme = """
            <table><colgroup id="group"><col span="2"><col id="third"></colgroup>
            <tbody><tr><td rowspan="0" colspan="2">A</td><td>B</td></tr>
            <tr><td colspan="2">C</td></tr></tbody><tbody id="next"><tr><td>D</td></tr></tbody></table>
        """.trimIndent()))
        val plan = requireNotNull((document.lazyItems.single() as DocumentLazyItem.Block).tablePlan)
        assertEquals(4, plan.columns)
        assertEquals(2, plan.itemCount)
        assertEquals(0, document.itemIndexFor(document.anchors.getValue("group")))
        assertEquals(0, document.itemIndexFor(document.anchors.getValue("third")))
        assertEquals(1, document.itemIndexFor(document.anchors.getValue("next")))
    }

    @Test
    fun sectionsConfirmOrShareEachVersionsOwnAttachments() = exerciseDetails("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareDetailsKeepLongNotesAndLabelledActionsReachable() = exerciseDetails("square")

    private fun exerciseDetails(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val notes = "Complete release notes. ".repeat(16) + "THE END OF THE OLD RELEASE"
            val apk = RepoAsset("old.apk", "https://example.org/v1/old.apk", 2048)
            val archive = RepoAsset("old.zip", "https://example.org/v1/old.zip", 4096)
            val module = RepoModule("test.detail", "Example module", "Useful summary",
                homepage = "https://example.org/home", source = "https://example.org/source",
                latestRelease = "v2", authors = listOf("Alice"), additionalAuthors = listOf("Alice", "Bob"),
                readme = "# Readme title\n\n[Jump to usage](#usage)\n\n" + "Paragraph.\n\n".repeat(5) + "## Usage\n\nReadme end.",
                releases = listOf(
                    RepoRelease("Version 1", "v1", notes, publishedAt = "2026-01-01", assets = listOf(apk, archive)),
                    RepoRelease("Version 1 beta", "v1", "Beta notes", prerelease = true, channel = "beta"),
                ))
            val opened = mutableListOf<String>()
            val shared = mutableListOf<String>()
            val requests = mutableListOf<String>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset): String = error("Cancelled")
                override fun loadRepoModule(packageName: String) { requests.add(packageName) }
            }
            val services = UiServices(opened::add, {}, {}, {}, { error("No confirmation belongs in repository details") }, shared::add, { _, _ -> })
            val state = ManagerState(busy = true, repositoryFailure = "HTTP 429",
                repositoryDetails = mapOf(module.packageName to RepoDetailState(module = module)))
            var destination by mutableStateOf(Destination("repo_detail", module.packageName))
            activity.setContent {
                WearManagerTheme {
                    AppScaffold(timeText = { WearTimeText() }) {
                        RepositoryDetailScreen(destination, state, actions, services, { destination = it as Destination })
                    }
                }
            }
            compose.onNodeWithText(module.name).assertIsDisplayed()
            capture("repo-$shape-identity")
            compose.onNodeWithText(activity.getString(R.string.ui_repository_error, "mirror: HTTP 429")).assertDoesNotExist()
            compose.onNodeWithText("No modules available").assertDoesNotExist()
            val list = compose.onNode(hasScrollToIndexAction())
            fun tab(label: Int) {
                compose.runOnIdle { destination = Destination("repo_detail", module.packageName) }
                list.performScrollToNode(hasText(activity.getString(label)))
                compose.onNodeWithText(activity.getString(label)).performClick()
                compose.runOnIdle {
                    assertEquals(module.packageName, destination.packageName)
                    assertEquals(RepositorySection.entries.first { it.label == label }.page, destination.page)
                }
            }
            tab(R.string.ui_readme)
            compose.waitUntil(5_000) {
                list.fetchSemanticsNode().config[SemanticsProperties.CollectionInfo].rowCount > 2
            }
            list.performScrollToNode(hasText("Jump to usage"))
            compose.onNodeWithText("Jump to usage").performClick()
            compose.onNodeWithText("Usage").assertIsDisplayed()
            tab(R.string.ui_releases)
            list.performScrollToNode(hasText(activity.getString(R.string.ui_release_notes)))
            compose.onNodeWithText(activity.getString(R.string.ui_release_notes)).performClick()
            list.performScrollToNode(hasText(notes))
            compose.onNodeWithText(notes).assertExists()
            capture("repo-$shape-long-notes")
            list.performScrollToNode(hasText(activity.getString(R.string.ui_collapse_release_notes)))
            capture("repo-$shape-notes-end")
            list.performScrollToNode(hasText(apk.name))
            compose.onNodeWithText(apk.name).assertIsEnabled().performClick()
            assertTrue("Attachment opened externally: $opened", opened.isEmpty())
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_cancel)).performClick()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_share_asset, apk.name)))
            compose.onNodeWithText(activity.getString(R.string.ui_share_asset, apk.name)).performClick()
            list.performScrollToNode(hasText(archive.name))
            compose.onNodeWithText(archive.name).performClick()
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_cancel)).performClick()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_share_asset, archive.name)))
            compose.onNodeWithText(activity.getString(R.string.ui_share_asset, archive.name)).performClick()
            capture("repo-$shape-assets")
            list.performScrollToNode(hasText(activity.getString(R.string.ui_no_assets)))
            compose.onNodeWithText(activity.getString(R.string.ui_no_assets)).assertExists()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_release_notes)))
            compose.onNodeWithText(activity.getString(R.string.ui_release_notes)).performClick()
            list.performScrollToNode(hasText("Beta notes"))
            compose.onNodeWithText("Beta notes").assertIsDisplayed()
            tab(R.string.ui_repo_info)
            list.performScrollToNode(hasText(module.packageName))
            compose.onNodeWithText("Alice, Bob").assertExists()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_homepage)))
            compose.onNodeWithText(activity.getString(R.string.ui_homepage)).performClick()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_source)))
            compose.onNodeWithText(activity.getString(R.string.ui_source)).performClick()
            capture("repo-$shape-information")
            tab(R.string.ui_releases)
            list.performScrollToNode(hasText(notes))
            compose.onNodeWithText(notes).assertExists()
            compose.runOnIdle {
                assertEquals(listOf(module.homepage, module.source), opened)
                assertEquals(listOf(apk.url, archive.url), shared)
                assertTrue(requests.isEmpty())
            }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w227dp-h227dp-round-watch-mdpi")
    fun indexAndPackageFailuresKeepTheirOwnDataReasonsAndRetryTargets() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val module = RepoModule("test.cached", "Cached module", readme = "Cached readme")
            var details by mutableStateOf(false)
            var state by mutableStateOf(ManagerState(repository = listOf(module), repositoryLoaded = true,
                repositoryFailure = "mirror: HTTP 429",
                repositoryDetails = mapOf(module.packageName to RepoDetailState(module, failure = "origin: HTTP 503"))))
            val calls = mutableListOf<String>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun refreshRepository(forceRefresh: Boolean) { calls.add("index") }
                override fun loadRepoModule(packageName: String) { calls.add(packageName) }
            }
            activity.setContent {
                WearManagerTheme {
                    AppScaffold {
                        if (details) RepositoryDetailScreen(Destination("repo_detail", module.packageName), state, actions, UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }))
                        if (!details) RepositoryScreen(state, actions, {})
                    }
                }
            }
            compose.onNodeWithText(module.name).assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).assertExists()
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToNode(hasText(activity.getString(R.string.ui_repository_error, "mirror: HTTP 429")))
            capture("repo-index-refresh-failure")
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).performClick()
            compose.runOnIdle { details = true }
            compose.onNodeWithText(module.name).assertExists()
            list.performScrollToNode(hasText(activity.getString(R.string.ui_repository_error, "origin: HTTP 503")))
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).assertExists()
            capture("repo-detail-refresh-failure")
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).performClick()
            compose.runOnIdle {
                assertEquals(listOf("index", module.packageName), calls)
                state = state.copy(repositoryDetails = mapOf(module.packageName to RepoDetailState(failure = "HTTP 404")))
            }
            list.performScrollToNode(hasText(activity.getString(R.string.ui_repository_error, "HTTP 404")))
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_repository_empty)).assertDoesNotExist()
            capture("repo-detail-initial-failure")
            compose.runOnIdle { state = state.copy(repositoryDetails = emptyMap()) }
            compose.onNodeWithText(activity.getString(R.string.ui_repository_empty)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_repo_failed)).assertDoesNotExist()
        }
    }

    @Test
    fun emptySectionsDoNotInventAttachmentsOrLinks() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val module = RepoModule("test.empty", "Empty module")
            val state = ManagerState(repositoryDetails = mapOf(module.packageName to RepoDetailState(module)))
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun loadRepoModule(packageName: String) { error("Already loaded") }
            }
            var destination by mutableStateOf(Destination("repo_readme", module.packageName))
            activity.setContent {
                WearManagerTheme {
                    AppScaffold {
                        RepositoryDetailScreen(destination, state, actions, UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }), { destination = it as Destination })
                    }
                }
            }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(0)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(activity.getString(R.string.ui_no_readme)).fetchSemanticsNodes().isNotEmpty()
            }
            list.performScrollToNode(hasText(activity.getString(R.string.ui_no_readme)))
            compose.onNodeWithText(activity.getString(R.string.ui_no_readme)).assertExists()
            compose.runOnIdle { destination = Destination("repo_releases", module.packageName) }
            list.performScrollToNode(hasText(activity.getString(R.string.ui_no_releases)))
            compose.onNodeWithText(activity.getString(R.string.ui_no_releases)).assertExists()
            compose.runOnIdle { destination = Destination("repo_information", module.packageName) }
            list.performScrollToNode(hasText(module.packageName))
            compose.onNodeWithText(activity.getString(R.string.ui_homepage)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_source)).assertDoesNotExist()
            capture("repo-empty-information")
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h240dp-notround-watch-mdpi")
    fun readmeRowsScrollTogetherOnlyWithinTheirOwnTable() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val module = RepoModule("test.tables", "Tables", readmeHtml = true, readme = """
                <table width="380"><tr><td>A</td><td>B</td><td>C</td></tr><tr><td>D</td><td>E</td><td>F</td></tr></table>
                <table width="380"><tr><td>G</td><td>H</td><td>I</td></tr><tr><td>J</td><td>K</td><td>L</td></tr></table>
            """.trimIndent())
            val state = ManagerState(repositoryDetails = mapOf(module.packageName to RepoDetailState(module)))
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryDetailScreen(Destination("repo_readme", module.packageName), state, actions,
                    UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }))
            } } }
            val axis = SemanticsProperties.HorizontalScrollAxisRange
            val rows = compose.onAllNodes(SemanticsMatcher.keyIsDefined(axis))
            compose.waitUntil(5_000) { rows.fetchSemanticsNodes().size == 4 }
            fun offset(index: Int) = rows[index].fetchSemanticsNode().config[axis].value()
            rows[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(80f, 0f) }
            compose.waitForIdle()
            val moved = offset(0)
            assertTrue(moved > 0f)
            assertEquals(moved, offset(1), 0f)
            assertEquals(0f, offset(2), 0f)
            rows[3].performSemanticsAction(SemanticsActions.ScrollBy) { it(40f, 0f) }
            compose.waitForIdle()
            assertTrue(offset(3) > 0f)
            assertEquals(offset(3), offset(2), 0f)
            assertEquals(moved, offset(0), 0f)
            capture("repo-independent-tables")
        }
    }

    @Test
    fun readmeAnchorsStayOnTheirActualBlocksInsideContainers() {
        val document = parseDocument(RepoModule("test.anchors", "Anchors", readmeHtml = true, readme = """
            <div id="intro"><p>First paragraph</p><h2 id="usage">Usage</h2>
            <ul><li id="step">One step</li></ul><table><tr id="row"><td>Cell</td></tr></table></div>
        """.trimIndent()))
        assertEquals(0, document.itemIndexFor(document.anchors.getValue("intro")))
        assertEquals(1, document.itemIndexFor(document.anchors.getValue("usage")))
        assertEquals(2, document.itemIndexFor(document.anchors.getValue("step")))
        assertEquals(3, document.itemIndexFor(document.anchors.getValue("row")))
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun refreshingKeepsTheScrolledListAndCachedRows() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ManagerState(repositoryLoaded = true,
                repository = List(30) { RepoModule("test.$it", "Module $it") }))
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryScreen(state, actions, {})
            } } }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(12)
            val id = list.fetchSemanticsNode().id
            val row = compose.onNodeWithText("Module 11")
            val top = row.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
            compose.runOnIdle { state = state.copy(repositoryLoading = true) }
            assertEquals(id, list.fetchSemanticsNode().id)
            assertEquals(top, row.fetchSemanticsNode().boundsInRoot.top, 1f)
            capture("repo-refresh")
            compose.runOnIdle { state = state.copy(repositoryLoading = false, repositoryFailure = "HTTP 429") }
            assertEquals(id, list.fetchSemanticsNode().id)
            row.assertIsDisplayed()
        }
    }

    @Test
    fun repositoryMenuKeepsSortAndDispatchesSearchDownloadsAndRefreshOnce() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val routes = mutableListOf<NavKey>()
            val refreshes = mutableListOf<Boolean>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun refreshRepository(forceRefresh: Boolean) { refreshes.add(forceRefresh) }
            }
            val state = ManagerState(repositoryLoaded = true, repository = listOf(RepoModule("test", "Example")))
            activity.setContent { WearManagerTheme { AppScaffold {
                RepositoryScreen(state, actions, routes::add)
            } } }
            fun command(label: Int) {
                val action = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
                    .fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
                compose.runOnIdle { assertTrue(action.action()) }
                val text = activity.getString(label)
                compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(text))
                compose.onAllNodesWithText(text).onLast().performClick()
                compose.waitForIdle()
            }
            command(R.string.ui_sort)
            compose.onNodeWithText(activity.getString(R.string.ui_stars_first)).performClick()
            compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
            command(R.string.ui_search_repository)
            command(R.string.ui_downloads)
            command(R.string.ui_refresh)
            compose.runOnIdle {
                assertEquals(listOf(SearchInput(Destination("repository"), repositorySort = RepositorySort.STARS), DownloadsRoute), routes)
                assertEquals(listOf(true), refreshes)
            }
        }
    }

    @Test
    fun rowsShowOnlyNameAndSummaryAndFollowTheSelectedReleaseChannel() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val repository = ModuleRepository(activity)
            val alpha = repository.parseModule(JSONObject("""{
                "name":"test.alpha", "description":"Alpha", "latestRelease":"1-1.0",
                "latestReleaseTime":"2026-01-01T00:00:00Z", "updatedAt":"2026-04-01T00:00:00Z",
                "latestBetaReleaseTime":"2026-03-01T00:00:00Z", "stargazerCount":100
            }"""))
            val zeta = repository.parseModule(JSONObject("""{
                "name":"test.zeta", "description":"Zeta", "summary":"Short summary",
                "latestRelease":"2-2.0", "latestReleaseTime":"2026-02-01T00:00:00Z",
                "latestSnapshotReleaseTime":"2026-05-01T00:00:00Z"
            }"""))
            val installed = ModuleEntry("test.zeta", "Zeta", "1.0", 1, 0, true, false, targetApi = 102)
            val state = ManagerState(repository = listOf(alpha, zeta), modules = listOf(installed))
            var channel by mutableStateOf("stable")
            var destination: NavKey? = null
            activity.setContent {
                AppScaffold {
                    RepositoryScreen(state.copy(repositoryNetwork = RepositoryNetworkSettings(channel = channel)),
                        actions, navigate = { destination = it })
                }
            }
            val first = compose.onNodeWithText("Zeta").assertIsDisplayed().assertTextEquals("Zeta", "Short summary")
            val second = compose.onNodeWithText("Alpha").assertTextEquals("Alpha")
            fun zetaFirst() = first.fetchSemanticsNode().boundsInRoot.top < second.fetchSemanticsNode().boundsInRoot.top
            assertTrue(zetaFirst())
            first.performClick()
            compose.runOnIdle {
                assertEquals(Destination("repo_detail", "test.zeta"), destination)
                channel = "beta"
            }
            assertTrue(!zetaFirst())
            compose.runOnIdle { channel = "nightly" }
            assertTrue(zetaFirst())
        }
    }
}
