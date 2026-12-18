package org.lsposed.manager.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.ui.components.*
import org.lsposed.manager.ui.screens.SearchInput
import org.lsposed.manager.ui.screens.SearchResults
import org.lsposed.manager.ui.screens.SettingsDetailScreen
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-notround-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun onlyTheCurrentSourceMayPopOrReplaceSearchResults() {
        val home = Destination("home")
        val logs = Destination("logs")
        val input = SearchInput(logs, query = "first", level = "D")
        val stack = NavBackStack<NavKey>(home, logs, input)
        val editor = WearNavigation(stack, input)
        editor.back()
        editor.back()
        editor.navigate(SearchResults(input))
        assertEquals(listOf(home, logs), stack.toList())

        val reopened = input.copy()
        stack.add(reopened)
        editor.back()
        val current = WearNavigation(stack, reopened)
        val result = SearchResults(reopened.copy(query = "latest"))
        current.navigate(result)
        current.navigate(result)
        current.back()
        assertEquals(listOf(home, logs, result), stack.toList())

        val next = result.request
        stack.add(next)
        val edited = SearchResults(next.copy(query = "edited"))
        WearNavigation(stack, next).navigate(edited)
        assertEquals(listOf(home, logs, edited), stack.toList())
        WearNavigation(stack, edited).back()
        WearNavigation(stack, logs).back()
        WearNavigation(stack, home).back()
        assertEquals(listOf(home), stack.toList())
    }

    @Test
    fun menuBackCancelsOrCommitsOneLevelPerGesture() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val dispatcher = activity.onBackPressedDispatcher
            val edge = BackEventCompat(0f, 80f, .5f, BackEventCompat.EDGE_LEFT)
            var page by mutableStateOf("child")
            activity.setContent {
                AppScaffold {
                    WearOperationsHost(page, page.isNotEmpty(), page.isNotEmpty(), { closing ->
                        WearCommandPanel(
                            listOf(WearMenuCommand("search", page, Icons.Rounded.Search, {})),
                            { page = "" }, closing, onParent = if (page == "child") ({ page = "menu" }) else null,
                        )
                    }) { WearList {} }
                }
            }
            compose.runOnIdle {
                dispatcher.dispatchOnBackStarted(edge)
                dispatcher.dispatchOnBackProgressed(edge)
                dispatcher.dispatchOnBackCancelled()
            }
            compose.onNodeWithText("child").assertIsDisplayed()
            compose.runOnIdle {
                dispatcher.dispatchOnBackStarted(edge)
                dispatcher.onBackPressed()
            }
            compose.onNodeWithText("menu").assertIsDisplayed()
            compose.runOnIdle {
                dispatcher.onBackPressed()
                dispatcher.onBackPressed()
            }
            compose.runOnIdle { assertEquals("", page) }
        }
    }

    @Test
    fun channelIsARestorablePageAndSwipeReturnsWithoutChangingIt() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            fun show(owner: ComponentActivity) = owner.setContent {
                val actions = ViewModelProvider(owner)[ManagerViewModel::class.java]
                WearManagerTheme { AppScaffold {
                    SettingsDetailScreen("network", {}, UiAppearance(), ManagerState(), actions,
                        UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }), {}) {}
                } }
            }
            show(activity)
            val label = activity.getString(R.string.ui_repo_channel)
            compose.onNodeWithText(label).performClick()
            compose.waitForIdle()
            controller.recreate()
            show(controller.get())
            compose.onNodeWithText(label).assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText(activity.getString(R.string.ui_channel_stable)).assertIsSelected()
            compose.onRoot().performTouchInput { swipeRight() }
            compose.onNodeWithText(label).assertHasClickAction()
        }
    }
}
