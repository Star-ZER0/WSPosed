package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToIndex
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
import org.lsposed.manager.ui.components.WearOperationsHost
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
    fun sectionsNavigateAndOpenOrShareEachVersionsOwnAttachments() = exerciseDetails("round")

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
                override fun installAsset(asset: RepoAsset) { error("Repository attachments must never install") }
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
            list.performScrollToNode(hasText(activity.getString(R.string.ui_share_asset, apk.name)))
            compose.onNodeWithText(activity.getString(R.string.ui_share_asset, apk.name)).performClick()
            list.performScrollToNode(hasText(archive.name))
            compose.onNodeWithText(archive.name).performClick()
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
                assertEquals(listOf(apk.url, archive.url, module.homepage, module.source), opened)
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
                        WearOperationsHost {
                            if (details) RepositoryDetailScreen(Destination("repo_detail", module.packageName), state, actions, UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }))
                            if (!details) RepositoryScreen(state, actions, {})
                        }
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
    fun readmeAnchorsStayOnTheirActualBlocksInsideContainers() {
        val blocks = parseDocument(RepoModule("test.anchors", "Anchors", readmeHtml = true, readme = """
            <div id="intro"><p>First paragraph</p><h2 id="usage">Usage</h2>
            <ul><li id="step">One step</li></ul><table><tr id="row"><td>Cell</td></tr></table></div>
        """.trimIndent()))
        assertEquals(0, blocks.indexOfFirst { "intro" in it.anchors })
        assertEquals(1, blocks.indexOfFirst { "usage" in it.anchors })
        assertEquals(2, blocks.indexOfFirst { "step" in it.anchors })
        assertEquals(3, blocks.indexOfFirst { "row" in it.anchors })
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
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
                    WearOperationsHost {
                        RepositoryScreen(state.copy(repositoryNetwork = RepositoryNetworkSettings(channel = channel)),
                            actions, navigate = { destination = it })
                    }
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
