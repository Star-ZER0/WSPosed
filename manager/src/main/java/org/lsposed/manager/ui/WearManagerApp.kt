package org.lsposed.manager.ui


import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.PagerScaffoldDefaults
import org.lsposed.manager.ui.components.WearHorizontalPageIndicator
import org.lsposed.manager.ui.components.WearHorizontalPager
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearOperationsState
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.components.WearToastHost
import org.lsposed.manager.ui.components.WearToastState
import org.lsposed.manager.ui.components.WearOperationsHintOverlay
import org.lsposed.manager.ui.components.interpolateHint
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.ui.components.WearNoticeDialog
import org.lsposed.manager.ui.components.rememberWearConfirmDialog
import org.lsposed.manager.ui.components.uiStrings
import org.lsposed.manager.ui.screens.AboutScreen
import org.lsposed.manager.ui.screens.DashboardScreen
import org.lsposed.manager.ui.screens.GlobalScopeScreen
import org.lsposed.manager.ui.screens.LogsScreen
import org.lsposed.manager.ui.screens.ModulesScreen
import org.lsposed.manager.ui.screens.RepositoryDetailScreen
import org.lsposed.manager.ui.screens.DownloadsRoute
import org.lsposed.manager.ui.screens.DownloadRoute
import org.lsposed.manager.ui.screens.DownloadsScreen
import org.lsposed.manager.ui.screens.DownloadDetailScreen
import org.lsposed.manager.ui.screens.RepositoryScreen
import org.lsposed.manager.ui.screens.ScopeScreen
import org.lsposed.manager.ui.screens.SearchInput
import org.lsposed.manager.ui.screens.SearchResults
import org.lsposed.manager.ui.screens.SearchScreen
import org.lsposed.manager.ui.screens.SettingsDetailScreen
import org.lsposed.manager.ui.screens.SettingsScreen
import org.lsposed.manager.ui.screens.ThemeScreen
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.lsposed.manager.ui.theme.readAppearance
import org.lsposed.manager.ui.theme.writeAppearance

private enum class HomePage { DASHBOARD, MODULES, REPOSITORY, SETTINGS }

// BakaSU Wear: keep the foreground opaque and reverse the same motion on Back or cancellation.
private val pageTransitions = run {
    val forward = (
        slideInHorizontally(tween(easing = LinearEasing)) { it } +
            scaleIn(tween(easing = LinearEasing), initialScale = .9f)
        ) togetherWith (
        slideOutHorizontally(tween(easing = LinearEasing)) { -it / 4 } +
            scaleOut(tween(easing = LinearEasing), targetScale = .9f) +
            fadeOut(tween(easing = LinearEasing), targetAlpha = .5f)
        )
    val back = (
        slideInHorizontally(tween(easing = LinearEasing)) { -it / 4 } +
            scaleIn(tween(easing = LinearEasing), initialScale = .9f) +
            fadeIn(tween(easing = LinearEasing), initialAlpha = .5f)
        ) togetherWith (
        slideOutHorizontally(tween(easing = LinearEasing)) { it } +
            scaleOut(tween(easing = LinearEasing), targetScale = .9f)
        )
    NavDisplay.transitionSpec { forward } +
        NavDisplay.popTransitionSpec { back } +
        NavDisplay.predictivePopTransitionSpec { back }
}

@Serializable
internal data class Destination(
    val page: String,
    val packageName: String = "",
    val userId: Int = 0,
    val tag: String = "",
) : NavKey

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
        val currentState by rememberUpdatedState(state)
        val currentActions by rememberUpdatedState(actions)
        val stack = rememberNavBackStack(Destination("home"))
        val backGuard = remember { BackGuard() }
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
                    requestConfirm(UiConfirmation(
                        s(R.string.ui_restore_confirm), s(R.string.ui_restore_text), true,
                        module?.let { s(R.string.ui_restore_single_subject, it.label, it.userId) } ?: s(R.string.ui_restore_all_subject), true,
                    ) {
                        currentActions.restoreBackup(uri, module)
                    })
                }
            }
        }
        fun pick(block: () -> Unit) {
            if (currentState.busy || !canWrite()) return
            try { block() } catch (_: ActivityNotFoundException) {
                toast.show(s(R.string.ui_file_picker_unavailable))
            } catch (_: SecurityException) {
                toast.show(s(R.string.ui_file_picker_unavailable))
            }
        }
        val services = UiServices(
            openLink = { url ->
                val uri = Uri.parse(url)
                if (uri.scheme in setOf("https", "http")) {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    catch (_: ActivityNotFoundException) { unavailableLink = url }
                    catch (_: SecurityException) { unavailableLink = url }
                } else unavailableLink = url
            },
            copy = { text ->
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("LSPosed", text))
                toast.show(s(R.string.ui_copied))
            },
            exportBackup = { module ->
                rememberModule(module)
                val name = "LSPosed-${module?.packageName ?: "backup"}.json.gz"
                pick { export.launch(name) }
            },
            restoreBackup = { module ->
                rememberModule(module)
                pick { restore.launch(arrayOf("application/gzip", "application/x-gzip", "application/json", "application/octet-stream")) }
            },
            shareLink = { url ->
                try {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }, null))
                } catch (_: ActivityNotFoundException) { toast.show(s(R.string.ui_launch_unavailable)) }
                catch (_: SecurityException) { toast.show(s(R.string.ui_launch_unavailable)) }
            },
            requestConfirmation = ::requestConfirm,
            notice = { title, text -> toast.show("$title\n$text") },
        )
        val navigate: (NavKey) -> Unit = { if (stack.lastOrNull() != it) stack.add(it) }
        val back: () -> Unit = {
            val intercepted = (stack.lastOrNull() as? Destination)?.page == "scope" && backGuard.intercept?.invoke() == true
            if (!intercepted && stack.size > 1) stack.removeLastOrNull()
        }
        val ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient

        AppScaffold(timeText = { WearTimeText() }, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            NavDisplay(
                backStack = stack,
                onBack = back,
                sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy()),
                entryProvider = entryProvider {
                    entry<SearchInput>(metadata = pageTransitions) { input ->
                        WearOperationsHost {
                            SearchScreen(input, back) { results ->
                                stack.removeLastOrNull()
                                if (stack.lastOrNull() is SearchResults) stack.removeLastOrNull()
                                stack.add(results)
                            }
                        }
                    }
                    entry<SearchResults>(metadata = pageTransitions) { results ->
                        val request = results.request
                        if (request.target.page == "modules") {
                            ModulesScreen(state, actions, services, navigate, request)
                            return@entry
                        }
                        if (request.target.page == "scope") {
                            ScopeScreen(request.target, state, actions, services, navigate, request, back)
                            return@entry
                        }
                        if (request.target.page == "logs") {
                            LogsScreen(state, actions, services, navigate, back, request)
                            return@entry
                        }
                        WearOperationsHost {
                            when (request.target.page) {
                                "repository" -> RepositoryScreen(state, actions, navigate, request)
                            }
                        }
                    }
                    entry<DownloadsRoute>(metadata = pageTransitions) {
                        DownloadsScreen(state, back, navigate)
                    }
                    entry<DownloadRoute>(metadata = pageTransitions) { route ->
                        DownloadDetailScreen(route, state, back)
                    }
                    entry<Destination>(metadata = pageTransitions) { destination ->
                        if (destination.page == "home") {
                            val pages = remember(state.frameworkAvailable) {
                                HomePage.entries.filter { it != HomePage.MODULES || state.frameworkAvailable }
                            }
                            val pageMenus = remember { HomePage.entries.associateWith { WearOperationsState() } }
                            val menus = remember(pages, pageMenus) { pages.map(pageMenus::getValue) }
                            val pageStates = rememberSaveableStateHolder()
                            var selectedPage by rememberSaveable { mutableStateOf(HomePage.DASHBOARD) }
                            // Recreate the item provider and its index-based state together when pages change.
                            key(pages) {
                                val pager = rememberPagerState(initialPage = pages.indexOf(selectedPage).coerceAtLeast(0), pageCount = { pages.size })
                                SideEffect { selectedPage = pages[pager.currentPage] }
                                val hintAmount = animateFloatAsState(
                                    pager.interpolateHint(menus) { it.hintTarget },
                                    animationSpec = if (LocalReduceMotion.current) snap() else tween(240, easing = LinearEasing),
                                    label = "root-operations-hint",
                                )
                                Box(Modifier.fillMaxSize()) {
                                    HorizontalPagerScaffold(
                                        pagerState = pager,
                                        pageIndicator = {
                                            Box(Modifier.graphicsLayer {
                                                alpha = 1f - pager.interpolateHint(menus) { it.progress }
                                            }) {
                                                WearHorizontalPageIndicator(pager)
                                            }
                                        },
                                    ) {
                                        WearHorizontalPager(
                                            state = pager, modifier = Modifier.fillMaxSize(), key = { pages[it].name },
                                            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(pager),
                                        ) { page ->
                                            pageStates.SaveableStateProvider(pages[page].name) {
                                                AnimatedPage(pageIndex = page, pagerState = pager) {
                                                    if (pages[page] == HomePage.MODULES) {
                                                        ModulesScreen(state, actions, services, navigate, presentation = menus[page], pagerHint = hintAmount)
                                                    }
                                                    if (pages[page] != HomePage.MODULES) WearOperationsHost(menus[page], pagerHint = hintAmount, hintActive = !state.busy && !state.loading) {
                                                        when (pages[page]) {
                                                            HomePage.DASHBOARD -> DashboardScreen(state, actions, services, navigate)
                                                            HomePage.MODULES -> Unit
                                                            HomePage.REPOSITORY -> RepositoryScreen(state, actions, navigate)
                                                            HomePage.SETTINGS -> SettingsScreen(appearance, state, navigate)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    WearOperationsHintOverlay({ hintAmount.value }) {
                                        pager.interpolateHint(menus) { it.progress }
                                    }
                                }
                            }
                            return@entry
                        }
                        if (destination.page == "scope") {
                            ScopeScreen(destination, state, actions, services, navigate, null, back)
                            return@entry
                        }
                        if (destination.page == "logs") {
                            LogsScreen(state, actions, services, navigate, back)
                            return@entry
                        }
                        WearOperationsHost {
                            when (destination.page) {
                                "repo_detail", "repo_readme", "repo_releases", "repo_information" -> RepositoryDetailScreen(destination, state, actions, services, navigate)
                                "preferences" -> if (destination.tag == "theme") ThemeScreen(appearance, back) { value ->
                                    appearance = value
                                    preferences.writeAppearance(value)
                                }
                                else SettingsDetailScreen(destination.tag, back, appearance, state, actions, services, navigate) { value ->
                                    appearance = value
                                    preferences.writeAppearance(value)
                                }
                                "global_scope" -> GlobalScopeScreen(state, actions, back)
                                "about" -> AboutScreen(services, back, !state.busy, actions::sendBugReport)
                            }
                        }
                    }
                },
            )
        }
        WearToastHost(toast)
        val pending = confirmation
        key(pending) {
            rememberWearConfirmDialog(
                title = pending?.title.orEmpty(), message = pending?.text.orEmpty(), subject = pending?.subject,
                destructive = pending?.destructive == true,
                visible = pending != null && !ambient,
                confirmEnabled = pending != null && (!pending.requiresConnection || state.canManage),
                onDismissRequest = { confirmation = null },
                onConfirm = { if (pending != null && (!pending.requiresConnection || canWrite())) pending.action() },
            )
        }
        // Unsupported protocol details remain readable until explicitly acknowledged.
        WearNoticeDialog(
            visible = state.error != null && state.status?.supported == false && pending == null && !ambient,
            onDismissRequest = actions::dismissMessage,
            title = { Text(s(R.string.ui_error)) },
            text = { Text(state.error.orEmpty()) },
            confirmLabel = s(R.string.ui_done),
        )
        WearNoticeDialog(
            visible = unavailableLink != null && pending == null && !ambient,
            onDismissRequest = { unavailableLink = null },
            title = { Text(s(R.string.ui_link_unavailable)) },
            text = { Text(s(R.string.ui_link_unavailable_text) + "\n\n" + unavailableLink.orEmpty()) },
            confirmLabel = s(R.string.ui_copy_link),
            onConfirm = { unavailableLink?.let(services.copy); unavailableLink = null },
        )
    }
}
