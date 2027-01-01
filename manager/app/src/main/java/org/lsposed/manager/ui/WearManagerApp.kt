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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import org.lsposed.manager.ui.component.WearOperationsState
import org.lsposed.manager.ui.component.WearToastHost
import org.lsposed.manager.ui.component.WearToastState
import org.lsposed.manager.ui.component.interpolateHint
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.Destination
import org.lsposed.manager.ui.navigation.DownloadRoute
import org.lsposed.manager.ui.navigation.DownloadsRoute
import org.lsposed.manager.ui.navigation.SearchInput
import org.lsposed.manager.ui.navigation.SearchResults
import org.lsposed.manager.ui.navigation.WearNavigationScaffold
import org.lsposed.manager.ui.navigation.WearPageDisplay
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

private enum class HomePage { DASHBOARD, MODULES, REPOSITORY, SETTINGS }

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
        val stack = rememberNavBackStack(Destination("home"))
        LaunchedEffect(state.frameworkAvailable, state.loading) {
            if (state.frameworkAvailable || state.loading) return@LaunchedEffect
            stack.removeAll { route ->
                val destination = when (route) {
                    is SearchInput -> route.target
                    is SearchResults -> route.request.target
                    is Destination -> route
                    else -> return@removeAll false
                }
                when (destination.page) {
                    "modules", "scope", "logs", "global_scope" -> true
                    "preferences" -> destination.tag in setOf("framework", "backup", "debug")
                    else -> false
                }
            }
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
        WearNavigationScaffold(stack.last()) { menuOpen ->
            WearPageDisplay(stack, menuOpen) { route, navigation ->
                val back = navigation::back
                val navigate = navigation::navigate
                when (route) {
                    is SearchInput -> SearchScreen(route, back, navigate)

                    is SearchResults -> {
                        val request = route.request
                        when (request.target.page) {
                            "modules" -> ModulesScreen(state, actions, services, navigate, request)
                            "scope" -> ScopeScreen(request.target, state, actions, services, navigate, request, back)
                            "logs" -> LogsScreen(state, actions, services, navigate, back, request)
                            "repository" -> RepositoryScreen(state, actions, navigate, request)
                        }
                    }

                    DownloadsRoute -> DownloadsScreen(state, back, navigate)

                    is DownloadRoute -> DownloadDetailScreen(route, state, actions, back)

                    is Destination -> when (route.page) {
                        "home" -> WearMainPages(state, actions, appearance, services, navigate)

                        "scope" -> ScopeScreen(route, state, actions, services, navigate, null, back)

                        "logs" -> LogsScreen(state, actions, services, navigate, back)

                        "log_detail" -> LogDetailScreen(state, route.tag, back)

                        "repo_detail", "repo_readme", "repo_releases", "repo_information" ->
                            RepositoryDetailScreen(route, state, actions, services, navigate)

                        "preferences" -> {
                            val update: (UiAppearance) -> Unit = { value ->
                                appearance = value
                                preferences.writeAppearance(value)
                            }
                            when (route.tag) {
                                "theme" -> ThemeScreen(appearance, back, update)
                                else -> SettingsDetailScreen(route.tag, back, appearance, state, actions, services, navigate, update)
                            }
                        }

                        "global_scope" -> GlobalScopeScreen(state, actions, back)

                        "about" -> AboutScreen(services, back, !state.busy, actions::sendBugReport)
                    }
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
    navigate: (NavKey) -> Unit,
) {
    val pages = remember(state.frameworkAvailable) {
        HomePage.entries.filter { it != HomePage.MODULES || state.frameworkAvailable }
    }
    val pageStates = rememberSaveableStateHolder()
    var selected by rememberSaveable { mutableStateOf(HomePage.DASHBOARD) }
    key(pages) {
        val menus = remember { pages.associateWith { WearOperationsState() } }
        val pager = rememberPagerState(initialPage = pages.indexOf(selected).coerceAtLeast(0), pageCount = { pages.size })
        SideEffect { selected = pages[pager.currentPage] }
        val hint = remember(pager) {
            val ordered = pages.map(menus::getValue)
            WearHintEntry(
                target = { pager.interpolateHint(ordered) { it.hintTarget } },
                pull = { pager.interpolateHint(ordered) { it.pull.floatValue } },
                menuOpen = { ordered[pager.currentPage].menuOpen },
            )
        }
        RegisterWearHint(hint)
        WearHorizontalPager(pager, pages, hint.pull) { page ->
            pageStates.SaveableStateProvider(page.name) {
                when (page) {
                    HomePage.DASHBOARD -> DashboardScreen(state, actions, services, navigate)
                    HomePage.MODULES -> ModulesScreen(state, actions, services, navigate, presentation = menus.getValue(page))
                    HomePage.REPOSITORY -> RepositoryScreen(state, actions, navigate, presentation = menus.getValue(page))
                    HomePage.SETTINGS -> SettingsScreen(appearance, state, navigate)
                }
            }
        }
    }
}
