package org.lsposed.manager.ui.components

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.CompositionLocalProvider
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearOperationsPanelTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun crownTransfersToMenuAndPageActionsReturnOnlyAfterClose() {
        var open by mutableStateOf(false)
        var clicks = 0
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    WearOperationsHost("commands", open, open, { onClosing ->
                        WearCommandPanel(listOf(
                            WearMenuCommand("command", "command", Icons.Rounded.Tune, { clicks++ }, closeBeforeAction = false),
                        ), { open = false }, onClosing)
                    }) {
                        WearList(onOpenPanel = { open = true }, hasOperationsPanel = true) { spec ->
                            item { WearSettingsSwitchWidget(spec, "page", false, { clicks++ }) }
                        }
                    }
                }
            }
            compose.onNodeWithText("page").assertIsDisplayed()
            compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-180f) }
            compose.onNodeWithText("command").assertIsDisplayed()
            compose.onNodeWithText("page").assertDoesNotExist()
            compose.onNodeWithText("command").performClick()
            compose.runOnIdle { assertEquals(1, clicks) }
            compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(180f) }
            compose.onNodeWithText("command").assertDoesNotExist()
            compose.onNodeWithText("page").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(2, clicks) }
        }
    }

    @Test
    fun edgeButtonReturnsToMenuAndUpwardSwipeClosesItOnlyPastThreshold() {
        var page by mutableStateOf("")
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            activity.setContent {
                AppScaffold {
                    WearOperationsHost(
                        menuKey = page.ifEmpty { "main" }, menuOpen = page.isNotEmpty(), menuActive = page.isNotEmpty(),
                        menuContent = { onClosing ->
                            val current = page.ifEmpty { "main" }
                            val count = if (current == "sort") 1 else 4
                            if (current == "main") WearCommandPanel(
                                listOf(
                                    WearMenuCommand("sort", "sort", Icons.Rounded.Tune, { page = "sort" }, closeBeforeAction = false),
                                    WearMenuCommand("filter", "filter", Icons.Rounded.FilterList, { page = "filter" }, closeBeforeAction = false),
                                ), { page = "" }, onClosing,
                            )
                            if (current != "main") WearMenuPanel(count, { page = "" }, onClosing, { page = "main" }) { spec, enabled, _ ->
                                repeat(count) { item("$current:$it") { WearSettingsSwitchWidget(spec, "$current $it", false, {}, enabled) } }
                            }
                        },
                    ) {
                        WearList(onOpenPanel = { page = "main" }, hasOperationsPanel = true) {}
                    }
                }
            }
            swipe(.05f, .8f)
            for (child in listOf("sort", "filter")) {
                compose.onNodeWithText(child).assertIsDisplayed().performTouchInput { click() }
                compose.onNodeWithContentDescription(activity.getString(R.string.ui_back))
                    .assertIsDisplayed().performTouchInput { click() }
                compose.runOnIdle { assertEquals("main", page) }
            }
            swipe(.8f, .65f)
            compose.runOnIdle { assertEquals("main", page) }
            swipe(.8f, .15f)
            compose.runOnIdle { assertEquals("", page) }
        }
    }

    @Test
    fun closingConsumesOnlyTheFirstCommandAfterTheAnimation() {
        var open by mutableStateOf(true)
        val executed = mutableListOf<String>()
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    WearOperationsHost("commands", open, open, { onClosing ->
                        WearCommandPanel(listOf(
                            WearMenuCommand("one", "one", Icons.Rounded.Tune, { executed.add("one") }),
                            WearMenuCommand("two", "two", Icons.Rounded.FilterList, { executed.add("two") }),
                        ), { open = false }, onClosing)
                    }) { WearList {} }
                }
            }
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("one").performTouchInput { click() }
            compose.mainClock.advanceTimeByFrame()
            assertEquals(emptyList<String>(), executed)
            compose.onNodeWithText("two").performTouchInput { click() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(listOf("one"), executed)
                assertEquals(false, open)
            }
        }
    }

    @Test
    fun inactiveOwnerDropsItsPendingCommand() {
        var active by mutableStateOf(true)
        var calls = 0
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    CompositionLocalProvider(LocalScreenIsActive provides active) {
                        WearOperationsHost("owner", true, true, { onClosing ->
                            WearCommandPanel(listOf(WearMenuCommand("execute", "execute", Icons.Rounded.Tune, { calls++ })), {}, onClosing)
                        }) { WearList {} }
                    }
                }
            }
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("execute").performTouchInput { click() }
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle { active = false }
            compose.mainClock.advanceTimeBy(32)
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.runOnIdle { active = true }
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(0, calls) }
        }
    }

    private fun swipe(from: Float, to: Float) {
        val root = compose.onRoot()
        root.performTouchInput { down(Offset(centerX, height * from)) }
        // Recompose mid-gesture so the partly revealed panel must keep receiving input.
        for (step in 1..8) {
            root.performTouchInput { moveTo(Offset(centerX, height * (from + (to - from) * step / 8))) }
            compose.mainClock.advanceTimeBy(32)
        }
        root.performTouchInput { up() }
    }
}
