package org.lsposed.manager.ui

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.FrameworkStatus
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepoRelease
import org.lsposed.manager.data.model.RepositoryNetworkSettings
import org.lsposed.manager.data.model.SettingKey
import org.lsposed.manager.data.model.TargetApp
import org.lsposed.manager.data.model.WearUser
import org.lsposed.manager.ui.screen.logs.parseLogEntries
import org.lsposed.manager.ui.viewmodel.ManagerActions
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OperationsNavigationTest {
    private val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(
        object : ExternalResource() {
            override fun before() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                Shadows.shadowOf(context.packageManager).addActivityIfNotPresent(
                    ComponentName(context, ComponentActivity::class.java),
                )
            }
        },
    ).around(rule)

    private fun connectedState(): ManagerState {
        val moduleKey = AppKey("com.example.mod", 0)
        val appKey = AppKey("com.example.target", 0)
        return ManagerState(
            loading = false,
            connected = true,
            status = FrameworkStatus(
                versionName = "1.10.0",
                versionCode = 7971,
                apiVersion = 102,
                systemServerActive = true,
                supported = true,
            ),
            users = listOf(WearUser(0, "Owner"), WearUser(10, "Work")),
            modules = listOf(
                ModuleEntry(
                    packageName = moduleKey.packageName,
                    label = "Demo Module",
                    versionName = "1.0",
                    versionCode = 1L,
                    description = "Demo",
                    userId = 0,
                    enabled = true,
                    targetApi = 100,
                    legacy = false,
                    launchable = true,
                    scope = setOf(appKey),
                ),
            ),
            apps = listOf(
                TargetApp(
                    key = appKey,
                    label = "Target App",
                    system = false,
                    module = false,
                    launchable = true,
                ),
            ),
            repositoryLoaded = true,
            logLoaded = true,
            logText = "01-01 00:00:00.000  1000  1000 I LSPosed : Ready",
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun operationsSubpagesAndLongPressMenusWorkWithoutCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opsLabel = context.getString(R.string.ui_operations)
        val backLabel = context.getString(R.string.ui_back)
        val selectUserLabel = context.getString(R.string.ui_select_user)
        val user0Label = context.getString(R.string.ui_user, 0)
        val moduleSettingsLabel = context.getString(R.string.ui_module_settings)
        val otherAppLabel = context.getString(R.string.ui_other_app)
        val appDetailsLabel = context.getString(R.string.ui_app_details)
        val resetScopeRequestLabel = context.getString(R.string.ui_reset_scope_request)
        val forceStopLabel = context.getString(R.string.ui_force_stop)
        val launchLabel = context.getString(R.string.ui_open_app)
        val filterLabel = context.getString(R.string.ui_filter)
        val sortLabel = context.getString(R.string.ui_sort)
        val scopeMenuLabel = context.getString(R.string.ui_scope_menu)
        val showSystemLabel = context.getString(R.string.ui_show_system)
        val reverseLabel = context.getString(R.string.ui_sort_reverse)
        val clearSelectedLabel = context.getString(R.string.ui_clear_selected)
        val downloadsLabel = context.getString(R.string.ui_downloads)
        val noDownloadsLabel = context.getString(R.string.ui_no_downloads)
        val starsFirstLabel = context.getString(R.string.ui_stars_first)

        val state = connectedState()
        rule.setContent { WearManagerApp(state, NoopActions) }
        rule.waitForIdle()

        // Dashboard shows framework version in activation status subtitle
        rule.onNodeWithText("1.10.0 (7971)").assertExists()

        // Swipe Dashboard -> Modules (controlled swipe so pager moves exactly 1 page)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .onFirst()
            .performTouchInput { swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 300) }
        rule.waitForIdle()

        // Open Operations menu on Modules -> enter Select user -> pick User 0 -> back to Operations -> close
        rule.onNode(hasCustomAction(opsLabel)).performCustomAccessibilityActionWithLabel(opsLabel)
        rule.waitForIdle()
        rule.onNodeWithText(selectUserLabel).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(user0Label).performClick()
        rule.waitForIdle()
        rule.onNode(hasCustomAction(backLabel)).performCustomAccessibilityActionWithLabel(backLabel)
        rule.waitForIdle()

        // Long-press module to open Orbit action menu
        rule.onNodeWithText("Demo Module").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText(moduleSettingsLabel).assertExists()
        rule.onNodeWithText(otherAppLabel).performScrollTo().assertExists()
        rule.onNodeWithText(appDetailsLabel).performScrollTo().assertExists()
        rule.onNodeWithText(resetScopeRequestLabel).performScrollTo().assertExists()
        rule.onNodeWithText(moduleSettingsLabel).performScrollTo().performClick()
        rule.waitForIdle()

        // Click module to enter Scope
        rule.onNodeWithText("Demo Module").performClick()
        rule.waitForIdle()

        // Long-press app in Scope to open Orbit action menu
        rule.onNodeWithText("Target App").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText(otherAppLabel).performScrollTo().assertExists()
        rule.onNodeWithText(appDetailsLabel).performScrollTo().assertExists()
        rule.onNodeWithText(forceStopLabel).performScrollTo().assertExists()
        rule.onNodeWithText(launchLabel).performScrollTo().performClick()
        rule.waitForIdle()

        // Open Operations menu on Scope -> test Filter, Sort, and Scope actions subpages
        rule.onNode(hasCustomAction(opsLabel)).performCustomAccessibilityActionWithLabel(opsLabel)
        rule.waitForIdle()

        rule.onNodeWithText(filterLabel).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(showSystemLabel).assertExists()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        rule.onNodeWithText(sortLabel).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(reverseLabel).assertExists()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        rule.onNodeWithText(scopeMenuLabel).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(clearSelectedLabel).assertExists()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        // Close Scope Operations and return to Home (Modules)
        rule.onNode(hasCustomAction(backLabel)).performCustomAccessibilityActionWithLabel(backLabel)
        rule.waitForIdle()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        // Swipe Modules -> Repository -> test Sort and Downloads subpages
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .onFirst()
            .performTouchInput { swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 300) }
        rule.waitForIdle()

        rule.onNode(hasCustomAction(opsLabel)).performCustomAccessibilityActionWithLabel(opsLabel)
        rule.waitForIdle()
        rule.onNodeWithText(sortLabel).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(starsFirstLabel).performClick()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        rule.onNodeWithText(downloadsLabel).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(noDownloadsLabel).assertExists()
    }

    @Test
    fun logParserRecognizesDashDelimitedMarkersAsSections() {
        val entries = parseLogEntries(
            """
            --------- beginning of main
            --part 1 start--
            [ 2027-01-01 00:00:00.000 1000:1000/1000 I/LSPosed ] Ready
            --part 1 end--
            """.trimIndent(),
            verbose = false,
        )
        assertEquals(4, entries.size)
        assertEquals("beginning of main", entries[0].section)
        assertEquals("--part 1 start--", entries[1].section)
        assertNull(entries[2].section)
        assertEquals("--part 1 end--", entries[3].section)
    }

    private fun hasCustomAction(label: String): SemanticsMatcher = SemanticsMatcher("hasCustomAction($label)") { node ->
        node.config.getOrElseNullable(SemanticsActions.CustomActions) { null }
            ?.any { it.label == label } == true
    }

    private object NoopActions : ManagerActions {
        override fun refresh() = Unit
        override fun dismissMessage() = Unit
        override fun setModuleEnabled(module: ModuleEntry, enabled: Boolean) = Unit
        override fun saveScope(module: ModuleEntry, scope: Set<AppKey>) = Unit
        override fun setSetting(key: SettingKey, enabled: Boolean) = Unit
        override fun setHiddenIcon(hidden: Boolean) = Unit
        override fun refreshLogs(verbose: Boolean) = Unit
        override fun clearLogs(verbose: Boolean) = Unit
        override fun shareLogs() = Unit
        override fun sendBugReport(description: String) = Unit
        override fun exportBackup(uri: Uri, module: ModuleEntry?) = Unit
        override fun restoreBackup(uri: Uri, module: ModuleEntry?) = Unit
        override fun refreshRepository(forceRefresh: Boolean) = Unit
        override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) = Unit
        override fun loadRepoModule(packageName: String) = Unit
        override fun downloadAsset(module: RepoModule, release: RepoRelease, asset: RepoAsset) = ""
        override fun cancelDownload(id: String) = Unit
        override fun retryDownload(id: String) = Unit
        override fun exportDownload(id: String) = Unit
        override fun packageAction(app: AppKey, action: PackageAction) = Unit
        override fun installForUser(module: ModuleEntry, userId: Int) = Unit
        override fun installForUser(app: AppKey, userId: Int) = Unit
        override fun setInlineHooksDisabled(packageName: String, disabled: Boolean) = Unit
        override fun resetScopeRequestBlock(module: ModuleEntry) = Unit
        override fun disableAllModules() = Unit
        override fun dumpHookDebugInfo() = Unit
        override fun saveExport(uri: Uri) = Unit
    }
}
