package org.lsposed.manager.ui.components

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowDialog
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearDialogsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun pressDialogBack() = compose.runOnIdle {
        val dialog = ShadowDialog.getLatestDialog()
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun confirmDismissesBeforeOneSubmissionAndBackSwipeCancelNeverSubmit() = confirmation("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareConfirmationKeepsSubjectAndDismissOnlyPaths() = confirmation("square")

    private fun confirmation(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var visible by mutableStateOf(true)
            var generation by mutableStateOf(0)
            var writable by mutableStateOf(false)
            var submitted = 0
            var cancelled = 0
            activity.setContent { WearManagerTheme { AppScaffold {
                key(generation) { WearConfirmDialog("Uninstall", "App data may be lost.", "Module · User 10", true,
                    visible = visible, confirmEnabled = writable, onCancel = { cancelled++ }, onDismissRequest = { visible = false }, onConfirm = {
                        assertFalse(visible)
                        submitted++
                    }) }
            } } }
            val confirm = activity.getString(R.string.ui_confirm)
            compose.onNodeWithText("Module · User 10").assertExists()
            compose.onNodeWithContentDescription(confirm).assertIsNotEnabled()
            compose.runOnIdle { writable = true }
            compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasContentDescription(confirm))
            capture("confirm-$shape-actions")
            val submit = compose.onNodeWithContentDescription(confirm).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
            compose.runOnIdle { submit(); submit() }
            compose.runOnIdle { assertEquals(1, submitted); assertEquals(0, cancelled); visible = true; generation++ }
            // The library's default DismissButton carries its localized cancellation label.
            compose.onNodeWithContentDescription("Cancel").performClick()
            compose.runOnIdle { assertFalse(visible); assertEquals(1, submitted); visible = true; generation++ }
            pressDialogBack()
            compose.runOnIdle { assertFalse(visible); assertEquals(1, submitted); visible = true; generation++ }
            compose.onAllNodes(isRoot()).onLast().performTouchInput { swipeRight() }
            compose.waitForIdle()
            compose.runOnIdle { assertFalse(visible); assertEquals(1, submitted); assertEquals(3, cancelled) }
        }
    }

    @Test
    fun roundNoticeHasOneEnabledEdgeActionAndCloseDoesNotCopy() = notice("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareNoticeScrollsToItsSingleFooterAndCloseDoesNotCopy() = notice("square")

    private fun notice(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var visible by mutableStateOf(true)
            var enabled by mutableStateOf(false)
            var copies = 0
            activity.setContent { WearManagerTheme { AppScaffold {
                WearNoticeDialog(visible, { visible = false }, title = { Text("Cannot open link") },
                    text = { Text("https://example.org/module") }, confirmLabel = "Copy link", confirmEnabled = enabled,
                    onConfirm = { copies++; visible = false })
            } } }
            val list = compose.onAllNodes(hasScrollToIndexAction()).onLast()
            if (shape == "square") list.performScrollToNode(hasText("Copy link"))
            compose.onAllNodesWithContentDescription("Copy link").assertCountEquals(if (shape == "square") 1 else 0)
            val action = if (shape == "square") compose.onNodeWithContentDescription("Copy link")
                else compose.onNodeWithText("Copy link")
            action.assertIsNotEnabled()
            compose.runOnIdle { enabled = true }
            capture("notice-$shape-footer")
            action.performClick()
            compose.runOnIdle { assertEquals(1, copies); visible = true }
            pressDialogBack()
            compose.runOnIdle { assertFalse(visible); assertEquals(1, copies) }
        }
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val root = if (compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()) compose.onRoot() else compose.onNode(isDialog())
        val bitmap = root.captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
