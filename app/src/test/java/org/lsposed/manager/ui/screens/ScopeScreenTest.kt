package org.lsposed.manager.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import org.lsposed.manager.ui.components.WearTimeText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.FrameworkStatus
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.PackageAction
import org.lsposed.manager.data.WearUser
import org.lsposed.manager.ui.components.UiStrings
import org.lsposed.manager.data.TargetApp
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScopeScreenTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun nameDoesNotNavigateAndCheckboxImmediatelySaves() = editAndSave("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareScreenUsesImmediateCheckboxWrites() = editAndSave("square")

    private fun editAndSave(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val target = TargetApp(AppKey("test.target", 10), "Clock")
            val otherUser = target.key.copy(userId = 0)
            val unknown = AppKey("test.unknown", 10)
            val module = ModuleEntry("test.module", "Example", "1.0", 1, 10, true, false,
                description = "Module summary", targetApi = 102, recommendedScope = setOf(target.key.packageName),
                scope = setOf(otherUser, unknown))
            var state by mutableStateOf(ManagerState(connected = true, status = FrameworkStatus(supported = true),
                modules = listOf(module), apps = listOf(target)))
            val page = Destination("scope", module.packageName, module.userId)
            val services = UiServices({}, {}, {}, {}, {}, {}, { _, _ -> })
            val navigations = mutableListOf<NavKey>()
            val toggles = mutableListOf<Pair<AppKey, Boolean>>()
            val saves = mutableListOf<Pair<ModuleEntry, Set<AppKey>>>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) {
                    toggles.add(module.key to enabled)
                }
                override fun saveScope(module: ModuleEntry, scope: Set<AppKey>) {
                    saves.add(module to scope)
                    state = state.copy(modules = listOf(module.copy(scope = scope)))
                }
            }
            activity.setContent {
                WearManagerTheme {
                    AppScaffold(timeText = { WearTimeText() }) {
                        ScopeScreen(page, state, actions, services, { navigations.add(it) },
                            null) {}
                    }
                }
            }
            compose.onNodeWithText(module.label).assertIsDisplayed().performTouchInput { click() }
            capture("scope-$shape-header")
            val header = compose.onNodeWithText(module.label)
            header.performTouchInput { swipeLeft() }
            header.performTouchInput { swipeRight() }
            header.performTouchInput { longClick() }
            val menu = activity.getString(R.string.ui_module_menu)
            compose.onNodeWithContentDescription(menu).assertDoesNotExist()
            compose.onNodeWithText(menu).assertIsDisplayed()
            compose.onNodeWithText(activity.getString(R.string.ui_enable_module))
                .assertIsOn().performClick()
            compose.onNodeWithText(activity.getString(R.string.ui_save)).assertDoesNotExist()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(target.label))
            compose.onNodeWithText(target.label).assertIsOff().performClick().assertIsOn()
            compose.runOnIdle {
                assertEquals(listOf(module to (module.scope + target.key)), saves)
            }
            compose.onNodeWithText(target.label).performClick().assertIsOff()
            compose.onNodeWithText(activity.getString(R.string.ui_save)).assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(navigations.isEmpty())
                assertEquals(listOf(module.key to false), toggles)
                assertEquals(module.scope, saves.last().second)
                assertEquals(2, saves.size)
            }
            val longName = "World Clock Pro"
            compose.runOnIdle { state = state.copy(apps = listOf(target.copy(label = longName))) }
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(3)
            val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
            val row = compose.onNodeWithText(longName).assert(checkbox).assertHasClickAction().assertIsOff()
            row.assert(hasText(activity.getString(R.string.ui_recommended_badge)))
            val layout = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(longName, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            capture("scope-$shape-app")
            assertEquals(1, layout.single().lineCount)
            row.performTouchInput { click(percentOffset(.15f, .5f)) }
            row.assertIsOn()
            assertEquals(module.scope + target.key, saves.last().second)
            list.performScrollToNode(hasText(unknown.packageName))
            compose.onNodeWithText(unknown.packageName).assert(checkbox).assertIsOn()
                .performClick().assertIsOff()
            assertEquals(setOf(otherUser, target.key), saves.last().second)
            assertEquals(4, saves.size)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(menu))
            compose.onNodeWithText(menu).performClick()
            val repository = activity.getString(R.string.ui_repository)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(repository))
            compose.onNodeWithText(repository).performClick()
            compose.runOnIdle { assertEquals(listOf(Destination("repo_detail", module.packageName)), navigations) }
        }
    }

    @Test
    fun objectMenusKeepUserIdentityAndOnlyModulesOfferUninstall() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val app = TargetApp(AppKey("test.target", 10), "Clock", launchable = true)
            val module = ModuleEntry("test.module", "Example", "1.0", 1, 10, true, false, availableUsers = setOf(10))
            val state = ManagerState(connected = true, status = FrameworkStatus(supported = true),
                users = listOf(WearUser(0, "Owner"), WearUser(10, "Work")), modules = listOf(module), apps = listOf(app))
            val operations = mutableListOf<Pair<AppKey, PackageAction>>()
            val installs = mutableListOf<Pair<AppKey, Int>>()
            val actions = object : ManagerActions by ViewModelProvider(activity)[ManagerViewModel::class.java] {
                override fun packageAction(app: AppKey, action: PackageAction) { operations.add(app to action) }
                override fun installForUser(app: AppKey, userId: Int) { installs.add(app to userId) }
                override fun installForUser(module: ModuleEntry, userId: Int) { installs.add(module.key to userId) }
            }
            val services = UiServices({}, {}, {}, {}, { it.action() }, {}, { _, _ -> })
            val strings = UiStrings(activity)
            val commands = appCommands(app, state, actions, services, strings)
            assertEquals(listOf("launch", "force-stop", "compile", "install:0"), commands.map { it.id })
            commands.forEach { it.onClick() }
            assertEquals(listOf(app.key to PackageAction.LAUNCH, app.key to PackageAction.FORCE_STOP, app.key to PackageAction.COMPILE), operations)
            assertEquals(listOf(app.key to 0), installs)
            assertTrue(appCommands(app.copy(key = AppKey("system", 0)), state, actions, services, strings).isEmpty())
            assertTrue(appCommands(app.copy(launchable = false), state, actions, services, strings).none { it.id == "launch" })
            val moduleMenu = moduleCommands(module, state, actions, services, strings) {}
            assertEquals(listOf("repository", "info", "compile", "install:0", "uninstall"), moduleMenu.map { it.id })
            moduleMenu.last().onClick()
            assertEquals(module.key to PackageAction.UNINSTALL, operations.last())
        }
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
