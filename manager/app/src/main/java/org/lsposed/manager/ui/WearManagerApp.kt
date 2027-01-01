package org.lsposed.manager.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.ui.component.RegisterWearHint
import org.lsposed.manager.ui.component.WearConfirmDialog
import org.lsposed.manager.ui.component.WearDialogIcon
import org.lsposed.manager.ui.component.WearFeedbackEffect
import org.lsposed.manager.ui.component.WearHintEntry
import org.lsposed.manager.ui.component.WearHorizontalPager
import org.lsposed.manager.ui.component.WearNoticeDialog
import org.lsposed.manager.ui.component.WearOperationsHost
import org.lsposed.manager.ui.component.WearOperationsState
import org.lsposed.manager.ui.component.WearToastHost
import org.lsposed.manager.ui.component.WearToastState
import org.lsposed.manager.ui.component.interpolateHint
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.LogDisplayScreen
import org.lsposed.manager.ui.navigation.LogFilterScreen
import org.lsposed.manager.ui.navigation.ModuleUsersScreen
import org.lsposed.manager.ui.navigation.OperationsPage
import org.lsposed.manager.ui.navigation.RepositorySortScreen
import org.lsposed.manager.ui.navigation.ScopeActionsScreen
import org.lsposed.manager.ui.navigation.ScopeFilterScreen
import org.lsposed.manager.ui.navigation.ScopeSortScreen
import org.lsposed.manager.ui.navigation.SearchTarget
import org.lsposed.manager.ui.navigation.SettingsPage
import org.lsposed.manager.ui.navigation.WearNavigationScaffold
import org.lsposed.manager.ui.navigation.WearOperationsPanel
import org.lsposed.manager.ui.navigation.WearPageDisplay
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.navigation.WearUiOptions
import org.lsposed.manager.ui.navigation.operationsFor
import org.lsposed.manager.ui.navigation.requiresFramework
import org.lsposed.manager.ui.screen.download.DownloadDetailScreen
import org.lsposed.manager.ui.screen.download.DownloadsScreen
import org.lsposed.manager.ui.screen.logs.LogDetailScreen
import org.lsposed.manager.ui.screen.logs.LogsScreen
import org.lsposed.manager.ui.screen.main.DashboardScreen
import org.lsposed.manager.ui.screen.main.ModulesScreen
import org.lsposed.manager.ui.screen.repository.RepositoryDetailScreen
import org.lsposed.manager.ui.screen.repository.RepositoryScreen
import org.lsposed.manager.ui.screen.scope.GlobalScopeScreen
import org.lsposed.manager.ui.screen.scope.ScopeScreen
import org.lsposed.manager.ui.screen.search.SearchScreen
import org.lsposed.manager.ui.screen.settings.AboutScreen
import org.lsposed.manager.ui.screen.settings.SettingsDetailScreen
import org.lsposed.manager.ui.screen.settings.SettingsScreen
import org.lsposed.manager.ui.screen.settings.ThemeScreen
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.lsposed.manager.ui.theme.readAppearance
import org.lsposed.manager.ui.theme.writeAppearance
import org.lsposed.manager.ui.viewmodel.ManagerActions

private enum class HomePage(val operations: OperationsPage? = null) {
    DASHBOARD,
    MODULES(OperationsPage.Modules),
    REPOSITORY(OperationsPage.Repository),
    SETTINGS,
}

@Composable
fun WearManagerApp(state: ManagerState, actions: ManagerActions, toast: WearToastState = remember { WearToastState() }) {
    val appContext = LocalContext.current
    val preferences = remember(appContext) { appContext.getSharedPreferences("wear_ui_appearance", Context.MODE_PRIVATE) }
    var appearance by remember(preferences) { mutableStateOf(preferences.readAppearance()) }
    val view = LocalView.current
    SideEffect { view.filterTouchesWhenObscured = appearance.blockObscuredTouches }
    WearManagerTheme(appearance) {
        val context = LocalContext.current
        val s = uiStrings()
        WearFeedbackEffect(toast)
        val localNotice = remember { WearToastState() }
        val currentState by rememberUpdatedState(state)
        val currentActions by rememberUpdatedState(actions)
        val stack = rememberNavBackStack(WearRoute.Home)
        val options = remember { WearUiOptions() }
        var selectedHomePage by rememberSaveable { mutableStateOf(HomePage.DASHBOARD) }
        val mainPanelPull = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(state.frameworkAvailable, state.loading) {
            if (state.frameworkAvailable || state.loading) return@LaunchedEffect
            stack.removeAll { route -> route is WearRoute && route.requiresFramework() }
        }
        var confirmation by remember { mutableStateOf<UiConfirmation?>(null) }
        var notice by remember { mutableStateOf<UiNotice?>(null) }
        var unavailableLink by rememberSaveable { mutableStateOf<String?>(null) }
        var pendingModule by rememberSaveable { mutableStateOf<String?>(null) }
        var pendingUser by rememberSaveable { mutableIntStateOf(0) }

        fun resolvePendingModule(): ModuleEntry? = currentState.modules.find {
            it.packageName == pendingModule && it.userId == pendingUser
        }
        fun canWrite() = currentState.canManage
        fun rememberModule(module: ModuleEntry?) {
            pendingModule = module?.packageName
            pendingUser = module?.userId ?: 0
        }
        fun requestConfirm(request: UiConfirmation) {
            confirmation = request
        }
        val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { uri ->
            if (uri != null && canWrite()) {
                val module = resolvePendingModule()
                if (pendingModule == null || module != null) currentActions.exportBackup(uri, module)
            }
        }
        val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && canWrite()) {
                val module = resolvePendingModule()
                if (pendingModule == null || module != null) {
                    requestConfirm(
                        UiConfirmation(
                            s(R.string.ui_restore_confirm),
                            s(R.string.ui_restore_text),
                            true,
                            module?.let { s(R.string.ui_restore_single_subject, it.label, it.userId) } ?: s(R.string.ui_restore_all_subject),
                            true,
                        ) {
                            currentActions.restoreBackup(uri, module)
                        },
                    )
                }
            }
        }
        fun pick(block: () -> Unit) {
            if (currentState.busy || !canWrite()) return
            try {
                block()
            } catch (_: ActivityNotFoundException) {
                localNotice.show(s(R.string.ui_file_picker_unavailable))
            } catch (_: SecurityException) {
                localNotice.show(s(R.string.ui_file_picker_unavailable))
            }
        }
        val services = remember(context, s, toast, export, restore) {
            UiServices(
                openLink = { url ->
                    val uri = url.toUri()
                    if (uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                        } catch (_: ActivityNotFoundException) {
                            unavailableLink = url
                        } catch (_: SecurityException) {
                            unavailableLink = url
                        }
                    } else {
                        unavailableLink = url
                    }
                },
                copy = { text ->
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText(s(R.string.app_name), text))
                    toast.show(s(R.string.ui_copied))
                },
                exportBackup = { module ->
                    rememberModule(module)
                    val name = "WSPosed-${module?.packageName ?: "backup"}.json.gz"
                    pick { export.launch(name) }
                },
                restoreBackup = { module ->
                    rememberModule(module)
                    pick { restore.launch(arrayOf("application/gzip", "application/x-gzip", "application/json", "application/octet-stream")) }
                },
                requestConfirmation = ::requestConfirm,
                notice = { title, text -> notice = UiNotice(title, text) },
            )
        }
        val ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient
        WearNavigationScaffold(stack) { menuOpen ->
            WearPageDisplay(
                stack = stack,
                menuOpen = menuOpen,
                pageWrapper = { route, navigation, inner ->
                    val pageOperations = when (route) {
                        WearRoute.Home -> selectedHomePage.operations

                        is WearRoute.Scope -> if (state.modules.any { it.packageName == route.packageName && it.userId == route.userId }) {
                            OperationsPage.Scope(route.packageName, route.userId)
                        } else {
                            null
                        }

                        WearRoute.Logs -> OperationsPage.Logs

                        WearRoute.GlobalScope -> OperationsPage.GlobalScope

                        else -> null
                    }
                    val menu = stack.operationsFor(route)
                    val operationsPage = menu?.page ?: pageOperations
                    if (route != WearRoute.Home && operationsPage == null) {
                        inner()
                    } else {
                        WearOperationsHost(
                            menuKey = operationsPage?.toString(),
                            menuOpen = menu != null,
                            menuActive = menu != null && stack.lastOrNull() === menu,
                            showHint = route != WearRoute.Home,
                            pullState = mainPanelPull.takeIf { route == WearRoute.Home },
                            registerHint = route != WearRoute.Home,
                            menuContent = { onClosing ->
                                if (operationsPage != null) {
                                    WearOperationsPanel(
                                        page = operationsPage,
                                        state = state,
                                        actions = actions,
                                        services = services,
                                        options = options,
                                        onClose = navigation::closeOperations,
                                        onClosing = onClosing,
                                        onOpen = navigation::navigate,
                                    )
                                }
                            },
                            content = inner,
                        )
                    }
                },
            ) { route, navigation ->
                val back = navigation::back
                val navigate = navigation::navigate
                when (route) {
                    WearRoute.Home -> WearMainPages(
                        state = state,
                        actions = actions,
                        appearance = appearance,
                        services = services,
                        options = options,
                        selectedPage = selectedHomePage,
                        onSelectPage = { selectedHomePage = it },
                        panelPull = mainPanelPull,
                        menuOpen = stack.operationsFor(WearRoute.Home) != null,
                        navigate = navigate,
                    )

                    WearRoute.ModuleUsers -> ModuleUsersScreen(state, options, back)

                    WearRoute.RepositorySortPage -> RepositorySortScreen(options, back)

                    is WearRoute.Scope -> ScopeScreen(
                        destination = route,
                        state = state,
                        actions = actions,
                        services = services,
                        options = options.scope(route.packageName, route.userId),
                        navigate = navigate,
                        search = null,
                        back = back,
                    )

                    is WearRoute.ScopeFilter -> ScopeFilterScreen(route, state, options, back)

                    is WearRoute.ScopeSort -> ScopeSortScreen(route, options, back)

                    is WearRoute.ScopeActions -> ScopeActionsScreen(route, state, actions, services, options, back)

                    WearRoute.GlobalScope -> GlobalScopeScreen(state, actions, options.globalScope, navigate, back)

                    WearRoute.Logs -> LogsScreen(state, actions, options.logs, navigate, back)

                    WearRoute.LogFilter -> LogFilterScreen(state, actions, options, back)

                    WearRoute.LogDisplay -> LogDisplayScreen(state, options, back) { toBottom ->
                        options.logs.requestScroll(toBottom)
                        navigation.popTo(WearRoute.Logs)
                    }

                    is WearRoute.LogDetail -> LogDetailScreen(state, route.key, back)

                    is WearRoute.RepositoryDetail -> RepositoryDetailScreen(route, state, actions, services, navigate)

                    WearRoute.Downloads -> DownloadsScreen(state, actions, back, navigate)

                    is WearRoute.DownloadDetail -> DownloadDetailScreen(route, state, actions, back)

                    is WearRoute.Settings -> {
                        val update: (UiAppearance) -> Unit = { value ->
                            appearance = value
                            preferences.writeAppearance(value)
                        }
                        when (route.page) {
                            SettingsPage.THEME -> ThemeScreen(appearance, back, update)
                            else -> SettingsDetailScreen(route.page, back, appearance, state, actions, services, navigate, update)
                        }
                    }

                    WearRoute.About -> AboutScreen(services, back, !state.busy, actions::sendBugReport)

                    is WearRoute.SearchInput -> SearchScreen(route, back, navigate)

                    is WearRoute.SearchResults -> {
                        val request = route.request
                        when (val target = request.target) {
                            SearchTarget.Modules -> ModulesScreen(state, actions, services, options, navigate, request)

                            is SearchTarget.Scope -> ScopeScreen(
                                destination = WearRoute.Scope(target.packageName, target.userId),
                                state = state,
                                actions = actions,
                                services = services,
                                options = options.scope(target.packageName, target.userId),
                                navigate = navigate,
                                search = request,
                                back = back,
                            )

                            SearchTarget.Logs -> LogsScreen(state, actions, options.logs, navigate, back, request)

                            SearchTarget.Repository -> RepositoryScreen(state, actions, options, navigate, request)
                        }
                    }

                    is WearRoute.Operations -> Unit
                }
            }
        }
        WearToastHost(localNotice)
        val pending = confirmation
        key(pending) {
            WearConfirmDialog(
                title = pending?.title.orEmpty(),
                message = pending?.text.orEmpty(),
                subject = pending?.subject,
                destructive = pending?.destructive == true,
                visible = pending != null && !ambient,
                confirmEnabled = pending != null && (!pending.requiresConnection || state.canManage),
                onDismissRequest = { confirmation = null },
                onConfirm = { if (pending != null && (!pending.requiresConnection || canWrite())) pending.action() },
            )
        }
        WearNoticeDialog(
            visible = notice != null && pending == null && !ambient,
            onDismissRequest = { notice = null },
            title = { Text(notice?.title.orEmpty()) },
            text = { Text(notice?.text.orEmpty()) },
            confirmLabel = s(R.string.ui_done),
        )
        // Unsupported protocol details remain readable until explicitly acknowledged.
        WearNoticeDialog(
            visible = state.error != null && state.status?.supported == false && pending == null && !ambient,
            onDismissRequest = actions::dismissMessage,
            title = { Text(s(R.string.ui_error)) },
            icon = { WearDialogIcon(Icons.Rounded.Error, tint = MaterialTheme.colorScheme.error) },
            text = { Text(state.error.orEmpty()) },
            confirmLabel = s(R.string.ui_done),
        )
        WearNoticeDialog(
            visible = unavailableLink != null && pending == null && !ambient,
            onDismissRequest = { unavailableLink = null },
            title = { Text(s(R.string.ui_link_unavailable)) },
            text = { Text(s(R.string.ui_link_unavailable_text) + "\n\n" + unavailableLink.orEmpty()) },
            confirmLabel = s(R.string.ui_copy_link),
            onConfirm = {
                unavailableLink?.let(services.copy)
                unavailableLink = null
            },
        )
    }
}

@Composable
private fun WearMainPages(
    state: ManagerState,
    actions: ManagerActions,
    appearance: UiAppearance,
    services: UiServices,
    options: WearUiOptions,
    selectedPage: HomePage,
    onSelectPage: (HomePage) -> Unit,
    panelPull: MutableFloatState,
    menuOpen: Boolean,
    navigate: (NavKey) -> Unit,
) {
    val pages = remember(state.frameworkAvailable) {
        HomePage.entries.filter { it != HomePage.MODULES || state.frameworkAvailable }
    }
    val pageStates = rememberSaveableStateHolder()
    val currentMenuOpen by rememberUpdatedState(menuOpen)
    key(pages) {
        val menus = remember { pages.associateWith { WearOperationsState() } }
        val pager = rememberPagerState(initialPage = pages.indexOf(selectedPage).coerceAtLeast(0), pageCount = { pages.size })
        SideEffect { onSelectPage(pages[pager.currentPage]) }
        val hint = remember(pager, panelPull) {
            val ordered = pages.map(menus::getValue)
            WearHintEntry(
                target = { pager.interpolateHint(ordered) { it.hintTarget } },
                pull = { panelPull.floatValue },
                menuOpen = { currentMenuOpen },
            )
        }
        RegisterWearHint(hint)
        WearHorizontalPager(pager, pages, hint.pull) { page ->
            pageStates.SaveableStateProvider(page.name) {
                when (page) {
                    HomePage.DASHBOARD -> DashboardScreen(state, actions, services, navigate)
                    HomePage.MODULES -> ModulesScreen(state, actions, services, options, navigate, presentation = menus.getValue(page))
                    HomePage.REPOSITORY -> RepositoryScreen(state, actions, options, navigate, presentation = menus.getValue(page))
                    HomePage.SETTINGS -> SettingsScreen(appearance, state, navigate)
                }
            }
        }
    }
}
