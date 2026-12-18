package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.RepoAsset
import org.lsposed.manager.data.DownloadState
import org.lsposed.manager.data.DownloadStatus
import org.lsposed.manager.data.ManagerViewModel
import androidx.lifecycle.ViewModelProvider
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadScreensTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun task(asset: RepoAsset, status: DownloadStatus = DownloadStatus.COMPLETED) =
        DownloadState(asset.url, asset, "test.module", "", "", 1L, status)

    @Test
    fun onlyMatchingUrlsAndVerificationCanShareDownloads() {
        val asset = RepoAsset("archive.apk", "https://example.org/a?version=1")
        val first = task(asset)
        assertTrue(first.matches(asset))
        assertFalse(first.matches(asset.copy(url = asset.url.dropLast(1) + "2")))
        assertFalse(first.matches(asset.copy(sha256 = "0".repeat(64))))
        assertFalse(first.matches(asset.copy(size = 100)))
        assertFalse(first.matches(asset.copy(name = "archive.zip")))
    }

    @Test
    fun activeRowShowsProgressAndOpensOnlyItsOwnTask() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val asset = RepoAsset("archive.apk", "https://example.org/a", 4096)
            val state = ManagerState(downloads = listOf(
                task(asset, DownloadStatus.DOWNLOADING).copy(downloadedBytes = 1024),
                task(asset.copy(url = "https://example.org/b")),
            ))
            var opened: DownloadRoute? = null
            controller.setup().get().setContent {
                WearManagerTheme { AppScaffold { DownloadsScreen(state, {}) { opened = it as DownloadRoute } } }
            }
            compose.onAllNodesWithText(asset.name).assertCountEquals(2)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertCountEquals(0)
            compose.onNodeWithText("Downloading · 25%").performClick()
            assertEquals(DownloadRoute(asset.url), opened)
            for (label in listOf("Clear all", "Delete", "Retry", "Install", "0%")) {
                compose.onNodeWithText(label).assertDoesNotExist()
            }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w192dp-h220dp-notround-watch-mdpi")
    fun unknownTotalShowsWrittenBytesAndKeepsIconSlotBlank() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val asset = RepoAsset("archive.apk", "https://example.org/a", 4096)
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val active = task(asset.copy(size = 0), DownloadStatus.DOWNLOADING).copy(downloadedBytes = 4096)
            activity.setContent {
                WearManagerTheme { AppScaffold {
                    DownloadDetailScreen(DownloadRoute(asset.url), ManagerState(downloads = listOf(active)), actions) {}
                } }
            }
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
                .assertIsDisplayed()
            compose.onNode(hasContentDescription(activity.getString(R.string.ui_cancel))).assertIsDisplayed()
            compose.onNodeWithText("4 KB").assertIsDisplayed()
            val title = compose.onNodeWithText(asset.name).fetchSemanticsNode().boundsInRoot
            val status = compose.onNodeWithText("正在下载").fetchSemanticsNode().boundsInRoot
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            assertEquals(image.width * .72f, title.width, 1f)
            assertEquals(title.center.x, status.center.x, 1f)
            assertEquals(title.bottom + 4f, status.top, 1f)
            val background = image.getPixel(30, 70)
            assertTrue((66..125).all { x -> (40 until title.top.toInt() - 4).all { y -> image.getPixel(x, y) == background } })
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareDetailReturnsToManager() = detailReturnsToManagerAndTracksCompletionOrMissingRecord()

    @Test
    fun detailReturnsToManagerAndTracksCompletionOrMissingRecord() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            fun goBack() {
                val back = hasContentDescription(activity.getString(R.string.ui_back))
                if (activity.resources.configuration.isScreenRound) {
                    compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
                } else {
                    compose.onNode(hasScrollToIndexAction()).performScrollToNode(back)
                }
                compose.onNode(back).assertIsDisplayed().performClick()
            }
            val asset = RepoAsset("target.apk", "https://example.org/target")
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val history = (1..20).map { task(RepoAsset("file-$it.apk", "https://example.org/$it")) }
            val state = mutableStateOf(ManagerState(downloads = history + task(asset)))
            activity.setContent {
                WearManagerTheme {
                    AppScaffold {
                        val stack = rememberNavBackStack(DownloadsRoute)
                        val back: () -> Unit = { stack.removeLastOrNull() }
                        NavDisplay(backStack = stack, onBack = back, entryProvider = entryProvider {
                            entry<DownloadsRoute> { DownloadsScreen(state.value, back) { stack.add(it) } }
                            entry<DownloadRoute> { DownloadDetailScreen(it, state.value, actions, back) }
                        })
                    }
                }
            }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(asset.name))
            val row = compose.onNode(hasText(asset.name) and hasClickAction())
            val rowTop = row.fetchSemanticsNode().boundsInRoot.top
            row.performClick()
            goBack()
            row.assertIsDisplayed()
            assertEquals(rowTop, row.fetchSemanticsNode().boundsInRoot.top)
            row.performClick()
            compose.runOnIdle { state.value = ManagerState(downloads = listOf(task(asset, DownloadStatus.DOWNLOADING)) + history) }
            compose.onNodeWithText(asset.name).assertIsDisplayed()
            compose.onNodeWithText("Downloading").assertIsDisplayed()
            compose.runOnIdle { state.value = ManagerState(downloads = listOf(task(asset))) }
            compose.onNodeWithText(activity.getString(R.string.ui_downloaded)).assertIsDisplayed()
            compose.onNodeWithText("0%").assertDoesNotExist()
            compose.onNodeWithText("Install").assertDoesNotExist()
            compose.onNodeWithText("Retry").assertDoesNotExist()
            compose.runOnIdle { state.value = ManagerState() }
            compose.onNodeWithText(activity.getString(R.string.ui_download_record_missing)).assertIsDisplayed()
            goBack()
            compose.onNodeWithText(activity.getString(R.string.ui_no_downloads)).assertIsDisplayed()
        }
    }
}
