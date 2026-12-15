package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.RepoAsset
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

    @Test
    fun identitySurvivesReorderingAndActiveTaskUpdates() {
        val first = RepoAsset("same.apk", "https://example.org/1")
        val second = first.copy(url = "https://example.org/2")
        val state = ManagerState(downloads = listOf(second, first), downloading = first.copy(size = 500))
        assertEquals(500L, state.findDownload(first.url)?.size)
        assertEquals(second, state.findDownload(second.url))
        assertEquals(first, state.copy(downloading = null).findDownload(first.url))
        assertNull(state.findDownload("missing"))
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
            val history = (1..20).map { RepoAsset("file-$it.apk", "https://example.org/$it") }
            val state = mutableStateOf(ManagerState(downloads = history + asset))
            activity.setContent {
                WearManagerTheme {
                    AppScaffold {
                        val stack = rememberNavBackStack(DownloadsRoute)
                        val back: () -> Unit = { stack.removeLastOrNull() }
                        NavDisplay(backStack = stack, onBack = back, entryProvider = entryProvider {
                            entry<DownloadsRoute> { DownloadsScreen(state.value, back) { stack.add(it) } }
                            entry<DownloadRoute> { DownloadDetailScreen(it, state.value, back) }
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
            compose.runOnIdle { state.value = ManagerState(downloading = asset, downloads = history) }
            compose.onNodeWithText(asset.name).assertIsDisplayed()
            compose.onNodeWithText(activity.getString(R.string.ui_working)).assertIsDisplayed()
            compose.runOnIdle { state.value = ManagerState(downloads = listOf(asset)) }
            compose.onNodeWithText(activity.getString(R.string.ui_downloaded)).assertIsDisplayed()
            // No recorded byte count, timestamp, progress, or file actions are available.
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
