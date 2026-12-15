package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.AppScaffold
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.FrameworkStatus
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiConfirmation
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LogsScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val ready = ManagerState(connected = true, status = FrameworkStatus(supported = true), logLoaded = true)
    private val line = "[2026-12-13 12:34:56 I/Original] " + "Full original message with details. ".repeat(6) + "END"
    private val services = UiServices({}, { error("Logs must not copy") }, {}, {}, {}, {}, { _, _ -> })

    @Test
    fun inlineExpansionUsesModeOccurrenceAndOriginalLineAcrossRefreshAndClear() = expandAndRefresh("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareScreenKeepsExpandedTextAndReturnReachable() = expandAndRefresh("square")

    private fun expandAndRefresh(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready.copy(logText = "$line\n$line"))
            val navigations = mutableListOf<NavKey>()
            var backs = 0
            activity.setContent {
                WearManagerTheme {
                    AppScaffold(timeText = { WearTimeText() }) {
                        LogsScreen(state, actions, services, navigations::add, { backs++ })
                    }
                }
            }
            capture("logs-$shape-parsed")
            compose.onAllNodesWithText("Original")[0].performClick()
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(1)
            capture("logs-$shape-expanded")
            compose.onNodeWithText(line, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(getLayout(layouts))
                    assertEquals(Int.MAX_VALUE, layouts.single().layoutInput.maxLines)
                    assertFalse(layouts.single().isLineEllipsized(layouts.single().lineCount - 1))
                }
            val result = compose.onNodeWithText(line, useUnmergedTree = true).fetchSemanticsNode()
            val text = result.config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            assertTrue(text.endsWith("END"))
            compose.runOnIdle {
                state = state.copy(logText = "[I/Older] Earlier\n$line\n$line\n[I/Newer] Fresh")
            }
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(1)
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(line))
            compose.onAllNodesWithText("Original")[0].performClick()
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(0)
            compose.onAllNodesWithText("Original")[0].performClick()
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(1)
            compose.runOnIdle { state = state.copy(logVerbose = true) }
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(0)
            compose.runOnIdle { state = state.copy(logText = "") }
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertExists()
            compose.runOnIdle { state = state.copy(logText = "[I/Replacement] Different") }
            compose.onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(0)
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
            capture("logs-$shape-collapsed")
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_back)).performClick()
            compose.runOnIdle {
                assertTrue(navigations.isEmpty())
                assertEquals(1, backs)
            }
        }
    }

    @Test
    fun loadingRefreshingCommandBusyAndThreeEmptyBranchesRemainDistinct() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready.copy(logLoading = true, logLoaded = false))
            var search by mutableStateOf<SearchInput?>(null)
            activity.setContent {
                WearManagerTheme { AppScaffold { LogsScreen(state, actions, services, {}, {}, search) } }
            }
            val working = activity.getString(R.string.ui_working)
            compose.onAllNodesWithContentDescription(working).assertCountEquals(1)
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertDoesNotExist()
            compose.runOnIdle { state = state.copy(logLoaded = true, logText = "[I/Existing] Retained") }
            compose.onNodeWithText("Existing").assertExists()
            compose.onAllNodesWithContentDescription(working).assertCountEquals(1)
            compose.runOnIdle { state = state.copy(logLoading = false, busy = true) }
            compose.onNodeWithText("Existing").assertExists()
            compose.onAllNodesWithContentDescription(working).assertCountEquals(0)
            compose.runOnIdle { state = state.copy(busy = false, logText = "", logFailure = "Read denied") }
            compose.onNodeWithText("Read denied").assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_log_read_failed)).assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_no_results)).assertDoesNotExist()
            capture("logs-read-failure")
            compose.runOnIdle { state = state.copy(logFailure = null) }
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertExists()
            compose.runOnIdle {
                state = state.copy(logText = "[I/Existing] Retained")
                search = SearchInput(Destination("logs"), query = "no matching text")
            }
            compose.onNodeWithText(activity.getString(R.string.ui_no_results)).assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertDoesNotExist()
        }
    }

    @Test
    fun filterRetainsAssertAndUnparsedLinesButOnlyOffersAllVdiwefAndSavesRatherThanShares() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val requests = mutableListOf<String>()
            var confirmation: UiConfirmation? = null
            var state by mutableStateOf(ready.copy(logText = "[A/Assert] Assertion\nUnparsed line\n[E/Error] Failure"))
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun refreshLogs(verbose: Boolean) { requests.add("refresh:$verbose") }
                override fun clearLogs(verbose: Boolean) { requests.add("clear:$verbose") }
                override fun shareLogs() { requests.add("save") }
            }
            val services = UiServices({}, { error("No log copy") }, {}, {}, { confirmation = it }, {}, { _, _ -> })
            activity.setContent {
                WearManagerTheme { AppScaffold { LogsScreen(state, actions, services, {}, {}) } }
            }
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText("Assert"))
            compose.onNodeWithText("Assert").assertExists()
            compose.onNodeWithText("Unparsed line").assertExists()
            openMenu()
            clickMenu(activity.getString(R.string.ui_filter))
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
            capture("logs-filter-mode")
            for (level in listOf("V", "D", "I", "W", "E", "F")) {
                compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(level))
                compose.onNode(hasText(level) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertExists()
            }
            compose.onNode(hasText("A") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertDoesNotExist()
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(activity.getString(R.string.ui_all_channels)))
            compose.onNodeWithText(activity.getString(R.string.ui_all_channels)).assertIsSelected()
            clickMenu("E")
            compose.onNodeWithText("Error").assertExists()
            compose.onNodeWithText("Assert").assertDoesNotExist()
            compose.onNodeWithText("Unparsed line").assertDoesNotExist()
            openMenu()
            compose.onNodeWithText(activity.getString(R.string.ui_copy_log)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_share_log)).assertDoesNotExist()
            clickMenu(activity.getString(R.string.ui_save_log))
            compose.runOnIdle { assertEquals(listOf("save"), requests) }
            openMenu()
            clickMenu(activity.getString(R.string.ui_clear_log))
            compose.runOnIdle {
                assertEquals(activity.getString(R.string.ui_clear_log_consequence), confirmation?.text)
                assertEquals(activity.getString(R.string.ui_normal_log), confirmation?.subject)
                assertTrue(confirmation!!.destructive)
                confirmation!!.action()
                assertEquals(listOf("save", "clear:false"), requests)
                state = state.copy(logVerbose = true)
            }
            openMenu()
            clickMenu(activity.getString(R.string.ui_refresh))
            compose.runOnIdle { assertEquals("refresh:true", requests.last()) }
        }
    }

    @Test
    fun rawModeIsReadOnlyWrapsByDefaultAndLocatesAfterClosingTheMenu() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            activity.setContent {
                WearManagerTheme { AppScaffold { LogsScreen(ready.copy(logText = line), actions, services, {}, {}) } }
            }
            openMenu()
            clickMenu(activity.getString(R.string.ui_log_view))
            clickMenu(activity.getString(R.string.ui_log_raw))
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(activity.getString(R.string.ui_log_raw)))
            compose.onNodeWithText(activity.getString(R.string.ui_log_raw)).assertIsSelected()
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(activity.getString(R.string.ui_log_wrap)))
            compose.onNodeWithText(activity.getString(R.string.ui_log_wrap)).assertIsOn()
            capture("logs-display-menu")
            clickMenu(activity.getString(R.string.ui_log_top))
            compose.onNodeWithText(line).assertHasNoClickAction().assertIsDisplayed()
            compose.onNodeWithText(activity.getString(R.string.ui_logs)).assertIsDisplayed()
            capture("logs-raw-wrapped")
            openMenu()
            clickMenu(activity.getString(R.string.ui_log_view))
            clickMenu(activity.getString(R.string.ui_log_wrap))
            clickMenu(activity.getString(R.string.ui_log_top))
            compose.onNodeWithText(line).assertHasNoClickAction()
            compose.onNodeWithText(activity.getString(R.string.ui_logs)).assertIsDisplayed()
            capture("logs-raw-unwrapped")
        }
    }

    @Test
    fun firstVisitReadsOnceButReopeningDoesNotReloadAnEmptyOrAlreadyLoadingLog() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val reads = mutableListOf<Boolean>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun refreshLogs(verbose: Boolean) { reads.add(verbose) }
            }
            var state by mutableStateOf(ready.copy(logLoaded = false))
            var visit by mutableStateOf(0)
            activity.setContent {
                WearManagerTheme { AppScaffold { key(visit) { LogsScreen(state, actions, services, {}, {}) } } }
            }
            compose.runOnIdle {
                assertEquals(listOf(false), reads)
                state = state.copy(logLoading = true)
                visit++
            }
            compose.runOnIdle {
                assertEquals(listOf(false), reads)
                state = state.copy(logLoading = false, logLoaded = true)
                visit++
            }
            compose.onNodeWithText(activity.getString(R.string.ui_log_empty)).assertExists()
            compose.runOnIdle { assertEquals(listOf(false), reads) }
        }
    }

    @Test
    fun newRecordsFollowOnlyWhileTheListRemainsAtTheTop() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready.copy(logText = (0..19).joinToString("\n") { "[I/Entry-$it] Message-$it" }))
            activity.setContent {
                WearManagerTheme { AppScaffold { LogsScreen(state, actions, services, {}, {}) } }
            }
            compose.onNodeWithText("Entry-19").assertIsDisplayed()
            compose.runOnIdle { state = state.copy(logText = state.logText + "\n[I/Entry-20] Message-20") }
            compose.onNodeWithText("Entry-20").assertIsDisplayed()
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText("Entry-10"))
            compose.onNodeWithText("Entry-10").assertIsDisplayed()
            compose.runOnIdle { state = state.copy(logText = state.logText + "\n[I/Entry-21] Message-21") }
            compose.onNodeWithText("Entry-10").assertIsDisplayed()
            compose.onNodeWithText("Entry-21").assertDoesNotExist()
        }
    }

    private fun openMenu() {
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
        val action = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        compose.runOnIdle { assertTrue(action.action()) }
        compose.waitForIdle()
    }

    private fun clickMenu(label: String) {
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(label))
        compose.onAllNodesWithText(label).onLast().performClick()
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
