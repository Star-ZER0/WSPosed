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
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.wear.compose.material3.AppScaffold
import com.materialkolor.dynamiccolor.ColorSpec
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.*
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiConfirmation
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.WearManagerApp
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.theme.PaletteStyle
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch5ScreensTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val ready = ManagerState(connected = true,
        status = FrameworkStatus(supported = true, systemServerActive = true, apiVersion = 102, enabledModuleCount = 3),
        settings = FrameworkSettings(SettingKey.entries.associateWith { false }))
    private val services = UiServices({}, {}, {}, {}, {}, {}, { _, _ -> })

    @Test
    @Config(qualifiers = "zh-rCN-w227dp-h227dp-round-watch-mdpi")
    fun enabledLegacyModulePrecedesAlphabeticallyEarlierDisabledModule() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val state = ready.copy(modules = listOf(
                ModuleEntry("example.alpha", "Alpha", "1.0", 1, 0, false, false, targetApi = 102),
                ModuleEntry("example.zeta", "Zeta", "2.0", 2, 0, true, true, targetApi = 99),
            ))
            activity.setContent { WearManagerTheme { AppScaffold { ModulesScreen(state, actions, services, {}) } } }
            val first = compose.onNodeWithText("Zeta").fetchSemanticsNode()
            val second = compose.onNodeWithText("Alpha").fetchSemanticsNode()
            assertTrue(first.boundsInRoot.top < second.boundsInRoot.top)
            compose.onNodeWithText("API 已弃用").assertExists()
            compose.onNodeWithText(activity.getString(R.string.ui_legacy_warning)).assertDoesNotExist()
            capture("modules-legacy")
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w227dp-h227dp-round-watch-mdpi")
    fun logsOpenFromSettingsAboveAbout() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var target: Destination? = null
            activity.setContent { WearManagerTheme { AppScaffold {
                SettingsScreen(UiAppearance(), ready) { target = it }
            } } }
            scroll(activity.getString(R.string.ui_about))
            val logs = compose.onNodeWithText(activity.getString(R.string.ui_logs))
            val about = compose.onNodeWithText(activity.getString(R.string.ui_about))
            assertTrue(logs.fetchSemanticsNode().boundsInRoot.top < about.fetchSemanticsNode().boundsInRoot.top)
            capture("settings-logs")
            logs.performClick()
            compose.runOnIdle { assertEquals("logs", target?.page) }
        }
    }

    @Test
    fun categoriesNavigateToBackupAndReturnWithoutFlatteningAndRespectFrameworkGate() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready)
            activity.setContent { WearManagerTheme { AppScaffold {
                val stack = androidx.navigation3.runtime.rememberNavBackStack(Destination("settings"))
                androidx.navigation3.ui.NavDisplay(backStack = stack, onBack = { stack.removeLastOrNull() },
                    entryProvider = androidx.navigation3.runtime.entryProvider {
                        entry<Destination> { route ->
                            if (route.page == "settings") SettingsScreen(UiAppearance(), state, { stack.add(it) })
                            if (route.page == "preferences") SettingsDetailScreen(route.tag, { stack.removeLastOrNull() },
                                UiAppearance(), state, actions, services, { stack.add(it) }) {}
                        }
                    })
            } } }
            compose.onNodeWithText(activity.getString(R.string.ui_backup)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_verbose_off)).assertDoesNotExist()
            click(activity.getString(R.string.ui_backup_restore))
            scroll(activity.getString(R.string.ui_backup))
            compose.onNodeWithText(activity.getString(R.string.ui_backup)).assertExists()
            scroll(activity.getString(R.string.ui_restore))
            compose.onNodeWithText(activity.getString(R.string.ui_restore)).assertExists()
            compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
            scroll(activity.getString(R.string.ui_language))
            compose.onNodeWithText(activity.getString(R.string.ui_backup)).assertDoesNotExist()
            compose.runOnIdle { state = ManagerState() }
            for (label in listOf(R.string.ui_framework, R.string.ui_backup_restore, R.string.ui_debug)) {
                compose.onNodeWithText(activity.getString(label)).assertDoesNotExist()
            }
            scroll(activity.getString(R.string.ui_repo))
            scroll(activity.getString(R.string.ui_system))
            scroll(activity.getString(R.string.ui_about))
        }
    }

    @Test
    fun categoryPagesPreserveNegativeLogIconAndHookDebugSemantics() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val writes = mutableListOf<Pair<SettingKey, Boolean>>()
            val iconWrites = mutableListOf<Boolean>()
            var state by mutableStateOf(ready)
            var page by mutableStateOf("framework")
            var appearance by mutableStateOf(UiAppearance())
            val actions = object : ManagerActions by model {
                override fun setSetting(key: SettingKey, enabled: Boolean) { writes.add(key to enabled) }
                override fun setHiddenIcon(hidden: Boolean) { iconWrites.add(hidden) }
            }
            activity.setContent { WearManagerTheme { AppScaffold {
                androidx.compose.runtime.key(page) {
                    SettingsDetailScreen(page, {}, appearance, state, actions, services, {}) { appearance = it }
                }
            } } }
            scroll(activity.getString(R.string.ui_verbose_off))
            compose.onNodeWithText(activity.getString(R.string.ui_verbose_off)).assertIsOn().performClick()
            compose.runOnIdle {
                assertEquals(listOf(SettingKey.VERBOSE_LOG to true), writes)
                page = "system"
            }
            click(activity.getString(R.string.ui_force_icons))
            compose.runOnIdle {
                assertEquals(listOf(true), iconWrites)
                page = "debug"
            }
            scroll(activity.getString(R.string.ui_dump_hook))
            compose.onNodeWithText(activity.getString(R.string.ui_dump_hook)).assertIsNotEnabled()
            compose.runOnIdle { state = state.copy(settings = FrameworkSettings(state.settings.values + (SettingKey.HOOK_DEBUG to true))) }
            compose.onNodeWithText(activity.getString(R.string.ui_dump_hook)).assertIsEnabled()
            compose.runOnIdle { state = state.copy(busy = true) }
            scroll(activity.getString(R.string.ui_setting_hook_debug))
            compose.onNodeWithText(activity.getString(R.string.ui_setting_hook_debug)).assertIsNotEnabled()
            compose.runOnIdle { page = "system" }
            scroll(activity.getString(R.string.ui_tapjacking))
            compose.onNodeWithText(activity.getString(R.string.ui_tapjacking)).assertIsEnabled()
        }
    }

    @Test
    fun languagePageAndNetworkLocalChoicesUseRadioRows() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val networks = mutableListOf<RepositoryNetworkSettings>()
            val routes = mutableListOf<Destination>()
            var appearance by mutableStateOf(UiAppearance())
            val actions = object : ManagerActions by model {
                override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) { networks.add(settings) }
            }
            var page by mutableStateOf("language")
            activity.setContent { WearManagerTheme { AppScaffold {
                androidx.compose.runtime.key(page) {
                    SettingsDetailScreen(page, {}, appearance, ready, actions, services, routes::add) { appearance = it }
                }
            } } }
            val chinese = Locale.forLanguageTag("zh-CN").let { it.getDisplayName(it) }
            scroll(chinese)
            compose.onNode(hasText(chinese) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).assertExists()
            capture("settings-language-panel")
            scroll(activity.getString(R.string.ui_translate))
            compose.onNodeWithText(activity.getString(R.string.ui_translators)).assertDoesNotExist()
            click(chinese)
            compose.runOnIdle { assertEquals("zh-CN", appearance.language) }
            compose.runOnIdle { page = "network" }
            click(activity.getString(R.string.ui_repo_channel))
            click(activity.getString(R.string.ui_channel_nightly))
            compose.runOnIdle { assertEquals("nightly", networks.single().channel) }
            click(activity.getString(R.string.ui_repository_cdn))
            scroll(activity.getString(R.string.ui_cdn_backup))
            compose.onNode(hasText(activity.getString(R.string.ui_cdn_backup)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).assertExists()
            click(activity.getString(R.string.ui_cdn_backup))
            compose.runOnIdle {
                assertEquals(RepositoryCdn.BACKUP, networks.last().cdn)
                assertTrue(routes.isEmpty())
            }
        }
    }

    @Test
    fun chineseLanguagePanelShowsTranslatorAndTranslationEntry() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val appearance = UiAppearance(language = "zh-CN")
            activity.setContent { WearManagerTheme(appearance) { AppScaffold {
                SettingsDetailScreen("language", {}, appearance, ready, actions, services, {}) {}
            } } }
            scroll("译者")
            val title = compose.onNodeWithText("译者", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val names = compose.onNodeWithText("LSPosed", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(title.left, names.left, 0.5f)
            assertTrue(names.top >= title.bottom)
            capture("settings-chinese-translators")
            scroll("参与翻译")
            compose.onNodeWithText("参与翻译").assertHasClickAction()
            compose.onNodeWithText("帮助我们将 LSPosed 翻译成你的语言").assertExists()
        }
    }

    @Test
    fun themePaletteAndSpecStayInLocalRadioPanels() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var appearance by mutableStateOf(UiAppearance())
            var backs = 0
            activity.setContent { WearManagerTheme { AppScaffold { ThemeScreen(appearance, { backs++ }) { appearance = it } } } }
            click(activity.getString(R.string.ui_palette_style))
            scroll(PaletteStyle.Neutral.label)
            compose.onNode(hasText(PaletteStyle.Neutral.label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).assertExists()
            click(PaletteStyle.Neutral.label)
            compose.runOnIdle { assertEquals(PaletteStyle.Neutral, appearance.style) }
            click(activity.getString(R.string.ui_color_spec))
            click("Spec 2021")
            compose.runOnIdle {
                assertEquals(ColorSpec.SpecVersion.SPEC_2021, appearance.spec)
                assertEquals(0, backs)
            }
            capture("theme-local-choices")
        }
    }

    @Test
    fun globalInlinePageRetainsExcludedMissingAndSystemPackagesAndWritesImmediately() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val writes = mutableListOf<Pair<String, Boolean>>()
            val state = ready.copy(apps = listOf(
                TargetApp(AppKey("ordinary", 0), "Ordinary"),
                TargetApp(AppKey("excluded.system", 0), "Excluded System", system = true),
                TargetApp(AppKey("hidden.system", 0), "Hidden System", system = true)),
                inlineHookExclusions = setOf("missing.package", "excluded.system"))
            val actions = object : ManagerActions by model {
                override fun setInlineHooksDisabled(packageName: String, disabled: Boolean) { writes.add(packageName to disabled) }
            }
            activity.setContent { WearManagerTheme { AppScaffold { GlobalScopeScreen(state, actions, {}) } } }
            compose.onNodeWithText(activity.getString(R.string.ui_global_scope_help)).assertExists()
            scroll("Excluded System")
            compose.onNodeWithText("Excluded System").assertIsOn()
            scroll("missing.package")
            compose.onAllNodesWithText("missing.package").assertCountEquals(1)
            click("missing.package")
            compose.runOnIdle { assertEquals(listOf("missing.package" to false), writes) }
            click(activity.getString(R.string.ui_search_apps))
            click(activity.getString(R.string.ui_show_system))
            compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
            scroll("Hidden System")
            capture("global-inline-system")
            compose.onNodeWithText(activity.getString(R.string.ui_save)).assertDoesNotExist()
        }
    }

    @Test
    fun dashboardShowsSpecificWarningNoticesWithoutDuplicateAbout() = dashboard("round")

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun squareDashboardNoticesAndReadOnlyStatusRemainReachable() = dashboard("square")

    private fun dashboard(shape: String) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready)
            activity.setContent { WearManagerApp(state, model) }
            compose.onNodeWithText(activity.getString(R.string.ui_status_ok)).assertHasNoClickAction()
            capture("dashboard-$shape-active")
            scroll(activity.getString(R.string.ui_manager_version))
            compose.onNodeWithText(activity.getString(R.string.ui_manager_version)).assertIsDisplayed()
            capture("dashboard-$shape-versions")
            scroll(activity.getString(R.string.ui_architecture))
            compose.onNodeWithText(activity.getString(R.string.ui_architecture)).assertIsDisplayed()
            if (shape == "square") compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasContentDescription(activity.getString(R.string.ui_log_top)))
            if (shape == "round") compose.onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput { swipeUp() }
            capture("dashboard-$shape-info-footer")
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_log_top)).assertIsDisplayed().performClick()
            compose.waitForIdle()
            compose.runOnIdle { state = state.copy(status = state.status!!.copy(apiProtectionConfigured = true)) }
            compose.onNodeWithText(activity.getString(R.string.ui_status_ok)).assertHasNoClickAction()
            compose.runOnIdle { state = state.copy(status = state.status!!.copy(systemPropertiesIncorrect = true, hyperOsRuntimeStatus = 1)) }
            capture("dashboard-$shape-partial")
            fun checkNotice(title: Int, help: Int) {
                val label = activity.getString(title)
                click(label)
                val body = android.text.Html.fromHtml(activity.getString(help), android.text.Html.FROM_HTML_MODE_COMPACT)
                val message = compose.onNodeWithText(body.toString())
                compose.onNode(hasText(label) and hasAnyAncestor(isDialog())).assertExists()
                message.assertExists()
                if (title == R.string.ui_system_prop_error) capture("notice-$shape-system-property")
                compose.mainClock.advanceTimeBy(4000)
                message.assertExists()
                val done = activity.getString(R.string.ui_done)
                val action = if (shape == "square") {
                    compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasContentDescription(done))
                    compose.onNodeWithContentDescription(done)
                } else compose.onNodeWithText(done)
                action.assertIsEnabled().performClick()
                compose.waitForIdle()
                message.assertDoesNotExist()
            }
            checkNotice(R.string.ui_system_prop_error, R.string.ui_system_prop_help)
            checkNotice(R.string.ui_runtime_injection_failed, R.string.ui_runtime_injection_help)
            compose.runOnIdle { state = ManagerState() }
            compose.onNodeWithText(activity.getString(R.string.ui_about)).assertDoesNotExist()
            compose.onNodeWithText(activity.getString(R.string.ui_logs)).assertDoesNotExist()
        }
    }

    @Test
    fun moduleResultRowAndMenuEditTheCurrentUsersQuery() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val request = SearchInput(Destination("modules"), query = "example", user = 10)
            val routes = mutableListOf<androidx.navigation3.runtime.NavKey>()
            val state = ready.copy(modules = listOf(0, 10).map {
                ModuleEntry("example", "Example", "1", 1, it, true, false)
            })
            activity.setContent { WearManagerTheme { AppScaffold {
                ModulesScreen(state, actions, services, routes::add, request)
            } } }
            openOperations()
            click(activity.getString(R.string.ui_select_user))
            click(activity.getString(R.string.ui_user, 0))
            click(request.query)
            openOperations()
            click(activity.getString(R.string.ui_search_modules))
            compose.runOnIdle { assertEquals(List(2) { request.copy(user = 0) }, routes) }
        }
    }

    @Test
    fun scopeMenuKeepsTheQueryModuleUserAndAppFilters() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val module = ModuleEntry("example", "Example", "1", 1, 10, true, false)
            val request = SearchInput(Destination("scope", module.packageName, module.userId),
                query = "needle", user = 0, system = true, games = false, modules = false,
                order = R.string.ui_sort_updated, reverse = true)
            val routes = mutableListOf<androidx.navigation3.runtime.NavKey>()
            activity.setContent { WearManagerTheme { AppScaffold {
                ScopeScreen(request.target, ready.copy(modules = listOf(module)), actions, services, routes::add, request, {})
            } } }
            openOperations()
            click(activity.getString(R.string.ui_search_apps))
            compose.runOnIdle { assertEquals(listOf(request), routes) }
        }
    }

    private fun openOperations() {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        val action = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).onFirst()
            .fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        compose.runOnIdle { assertTrue(action.action()) }
        compose.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w240dp-h360dp-notround-watch-mdpi")
    fun deletingHistoryMovesTheFollowingRowAndKeepsOtherSearchAreas() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val preferences = activity.getSharedPreferences("wear_search_history", 0)
            preferences.edit().putString("modules", """["First","Second","Third"]""")
                .putString("logs", """["Log"]""").apply()
            val request = SearchInput(Destination("modules"), user = 10)
            val results = mutableListOf<SearchResults>()
            activity.setContent { WearManagerTheme { AppScaffold { SearchScreen(request, {}, results::add) } } }
            val second = compose.onNodeWithText("Second")
            val before = second.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
            val delete = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
                .onFirst().fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
            assertEquals(activity.getString(R.string.ui_delete_history), delete.label)
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { assertTrue(delete.action()) }
            compose.mainClock.advanceTimeBy(80)
            val during = second.fetchSemanticsNode().boundsInRoot.top
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.onNodeWithText("First").assertDoesNotExist()
            val after = second.fetchSemanticsNode().boundsInRoot.top
            assertTrue("Row positions: $before, $during, $after", before > during && during > after)
            compose.onNodeWithText("Third").performClick()
            compose.runOnIdle {
                assertEquals(listOf(SearchResults(request.copy(query = "Third"))), results)
                assertEquals("""["Third","Second"]""", preferences.getString("modules", null))
                assertEquals("""["Log"]""", preferences.getString("logs", null))
            }
        }
    }

    @Test
    fun searchImeUsesEditedQueryAndKeepsFilters() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val request = SearchInput(Destination("modules"), query = "old", user = 10, system = true)
            val results = mutableListOf<SearchResults>()
            activity.setContent { WearManagerTheme { AppScaffold { SearchScreen(request, {}, results::add) } } }
            compose.onNodeWithText(activity.getString(R.string.ui_search_advanced)).assertDoesNotExist()
            val field = compose.onNode(hasSetTextAction())
            field.performTextReplacement("   ")
            field.performImeAction()
            field.performTextReplacement("  new query  ")
            field.performImeAction()
            field.performImeAction()
            compose.runOnIdle { assertEquals(listOf(SearchResults(request.copy(query = "new query"))), results) }
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-watch-mdpi")
    fun aboutReportUsesMultilineDescriptionCallbackAndNeverOpensIssues() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val opened = mutableListOf<String>()
            val reports = mutableListOf<String>()
            val support = UiServices(opened::add, {}, {}, {}, {}, {}, { _, _ -> })
            var enabled by mutableStateOf(true)
            activity.setContent { WearManagerTheme { AppScaffold { AboutScreen(support, {}, enabled, reports::add) } } }
            click(activity.getString(R.string.ui_telegram))
            click(activity.getString(R.string.ui_report))
            scroll(activity.getString(R.string.ui_send_report))
            compose.onNodeWithText(activity.getString(R.string.ui_send_report)).assertIsNotEnabled()
            click(activity.getString(R.string.ui_problem_description))
            compose.onNode(hasSetTextAction()).performTextInput("First line\nSteps to reproduce")
            scroll(activity.getString(R.string.ui_send_report))
            capture("about-square-report")
            compose.runOnIdle { enabled = false }
            compose.onNodeWithText(activity.getString(R.string.ui_send_report)).assertIsNotEnabled()
            compose.runOnIdle { enabled = true }
            click(activity.getString(R.string.ui_send_report))
            compose.runOnIdle {
                assertEquals(listOf("First line\nSteps to reproduce"), reports)
                assertEquals(listOf("https://t.me/LSPosed"), opened)
            }
        }
    }

    @Test
    fun safeModeConfirmationIsDestructiveAndDisablesOnDisconnect() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready.copy(status = ready.status!!.copy(safeMode = true)))
            var submitted = 0
            val actions = object : ManagerActions by model {
                override fun disableAllModules() { submitted++ }
            }
            activity.setContent { WearManagerApp(state, actions) }
            click(activity.getString(R.string.ui_disable_all_modules))
            compose.onNodeWithText(activity.getString(R.string.ui_all_modules_users)).assertExists()
            capture("confirm-round-disable-all")
            compose.runOnIdle { state = state.copy(connected = false) }
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_confirm)).assertIsNotEnabled()
            compose.runOnIdle { state = state.copy(connected = true) }
            compose.onNodeWithContentDescription(activity.getString(R.string.ui_confirm)).performClick()
            compose.runOnIdle { assertEquals(1, submitted) }
        }
    }

    @Test
    fun channelChoiceKeepsNetworkChangesMadeDuringDismissal() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            var state by mutableStateOf(ready)
            val writes = mutableListOf<RepositoryNetworkSettings>()
            val actions = object : ManagerActions by model {
                override fun setRepositoryNetwork(settings: RepositoryNetworkSettings) { writes.add(settings) }
            }
            activity.setContent { WearManagerTheme { AppScaffold {
                SettingsDetailScreen("network", {}, UiAppearance(), state, actions, services, {}) {}
            } } }
            click(activity.getString(R.string.ui_repo_channel))
            val nightly = activity.getString(R.string.ui_channel_nightly)
            scroll(nightly)
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText(nightly).performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle {
                assertTrue(writes.isEmpty())
                state = state.copy(repositoryNetwork = state.repositoryNetwork.copy(dnsOverHttps = true))
            }
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(state.repositoryNetwork.copy(channel = "nightly"), writes.single()) }
        }
    }

    @Test
    fun paletteChoiceKeepsAppearanceChangesMadeDuringDismissal() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var appearance by mutableStateOf(UiAppearance())
            activity.setContent { WearManagerTheme { AppScaffold {
                ThemeScreen(appearance, {}) { appearance = it }
            } } }
            click(activity.getString(R.string.ui_palette_style))
            scroll(PaletteStyle.Neutral.label)
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText(PaletteStyle.Neutral.label).performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle {
                assertEquals(PaletteStyle.TonalSpot, appearance.style)
                appearance = appearance.copy(scale = 1.1f)
            }
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(UiAppearance(style = PaletteStyle.Neutral, scale = 1.1f), appearance) }
        }
    }

    private fun scroll(label: String) {
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(label))
    }

    private fun click(label: String) {
        scroll(label)
        compose.onAllNodesWithText(label).onLast().performClick()
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val directory = System.getenv("CEZ_ARTIFACTS_DIR") ?: return
        val root = if (compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()) compose.onRoot() else compose.onNode(isDialog())
        val bitmap = root.captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
