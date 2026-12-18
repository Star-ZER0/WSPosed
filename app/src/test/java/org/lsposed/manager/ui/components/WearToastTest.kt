package org.lsposed.manager.ui.components

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-notround-watch-mdpi")
class WearToastTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun consumedFeedbackDoesNotReplayWhenHostReturns() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val toast = WearToastState()
            var host by mutableIntStateOf(0)
            activity.setContent {
                WearManagerTheme { key(host) { WearToastHost(toast) } }
            }
            compose.runOnIdle { toast.show("Scope write failed") }
            compose.onNodeWithText("Scope write failed").assertExists()
            compose.mainClock.advanceTimeBy(4000)
            compose.runOnIdle { assertNull(toast.message); host++ }
            compose.onNodeWithText("Scope write failed").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(1, toast.sequence)
                toast.show("Scope write failed")
                assertEquals(2, toast.sequence)
            }
            compose.onNodeWithText("Scope write failed").assertExists()
        }
    }
}
