package org.lsposed.manager.ui

import org.lsposed.manager.ui.components.WearFeedbackEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import org.lsposed.manager.ui.components.WearDialogIcon
import org.lsposed.manager.ui.theme.UiAppearance
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.wear.compose.foundation.LocalScreenIsActive
import org.lsposed.manager.ui.components.WearOperationsHintSpace
import org.lsposed.manager.ui.components.WearHintRegistry
import org.lsposed.manager.ui.components.WearHintEntry
import org.lsposed.manager.ui.components.LocalWearEntryKey
import org.lsposed.manager.ui.components.RegisterWearHint
import org.lsposed.manager.ui.components.LocalWearHintRegistry
import org.lsposed.manager.ui.components.WearOperationsSceneStrategy
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.foundation.pager.rememberPagerState
import org.lsposed.manager.ui.components.WearBackground
import org.lsposed.manager.ui.components.WearHorizontalPager
import org.lsposed.manager.ui.components.animatedWearHintAmount
import org.lsposed.manager.ui.components.WearOperationsState
import org.lsposed.manager.ui.components.WearTimeText
import org.lsposed.manager.ui.components.WearToastHost
import org.lsposed.manager.ui.components.WearToastState
import org.lsposed.manager.ui.components.WearOperationsHintOverlay
import org.lsposed.manager.ui.components.interpolateHint
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.ui.components.WearNoticeDialog
import org.lsposed.manager.ui.components.WearConfirmDialog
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

// Adapted from BakaSU Wear's PageBaseDecorator and WearPageTransitions (GPL-3.0), Hanhan_awa.
private val pageBaseDecorator = NavEntryDecorator<NavKey> { entry ->
    CompositionLocalProvider(LocalWearEntryKey provides entry.contentKey) {
        WearBackground { entry.Content() }
    }
}

private val reducedTransitions = run {
    val none = EnterTransition.None togetherWith ExitTransition.None
    NavDisplay.transitionSpec { none } +
        NavDisplay.popTransitionSpec { none } +
        NavDisplay.predictivePopTransitionSpec { none }
}

private val predictiveTransitions = run {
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

/** Only the entry that issued an action may change the stack, including during a pop. */
internal class WearNavigation(private val stack: NavBackStack<NavKey>, private val source: NavKey) {
    fun back() {
        if (stack.size > 1 && stack.last() === source) stack.removeAt(stack.lastIndex)
    }

    fun navigate(target: NavKey) {
        if (stack.last() !== source || source == target) return
        if (source is SearchInput && target is SearchResults) {
            stack.removeAt(stack.lastIndex)
            val previous = stack.last() as? SearchResults
            if (previous == target) return
            if (previous?.request?.target == source.target) stack.removeAt(stack.lastIndex)
        }
        stack.add(target)
    }
}

@Composable
internal fun WearPageDisplay(
    stack: NavBackStack<NavKey>,
    menuOpen: Boolean = false,
    content: @Composable (NavKey, WearNavigation) -> Unit,
) {
    val top = stack.last()
    val swipeEnabled = Build.VERSION.SDK_INT >= 36 || !menuOpen
    val transitions = when {
        LocalReduceMotion.current -> reducedTransitions
        Build.VERSION.SDK_INT >= 36 -> predictiveTransitions
        // SwipeToDismissScene owns the transition on older watches.
        else -> emptyMap()
    }
    NavDisplay(
        backStack = stack,
        onBack = { if (!menuOpen) WearNavigation(stack, top).back() },
        sceneStrategies = listOf(remember(swipeEnabled) { WearOperationsSceneStrategy<NavKey>(swipeEnabled) }),
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), pageBaseDecorator),
        entryProvider = { key ->
            NavEntry(key, contentKey = key.toString(), metadata = transitions) { route ->
                content(route, remember(route) { WearNavigation(stack, route) })
            }
        },
    )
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
                localNotice.show(s(R.string.ui_file_picker_unavailable))
            } catch (_: SecurityException) {
                localNotice.show(s(R.string.ui_file_picker_unavailable))
            }
        }
        val services = UiServices(
            openLink = { url ->
                val uri = url.toUri()
                if (uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null) {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    catch (_: ActivityNotFoundException) { unavailableLink = url }
                    catch (_: SecurityException) { unavailableLink = url }
                } else unavailableLink = url
            },
            copy = { text ->
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(s(R.string.app_name), text))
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
                } catch (_: ActivityNotFoundException) { localNotice.show(s(R.string.ui_launch_unavailable)) }
                catch (_: SecurityException) { localNotice.show(s(R.string.ui_launch_unavailable)) }
            },
            requestConfirmation = ::requestConfirm,
            notice = { title, text -> notice = UiNotice(title, text) },
        )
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
                title = pending?.title.orEmpty(), message = pending?.text.orEmpty(), subject = pending?.subject,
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
            onConfirm = { unavailableLink?.let(services.copy); unavailableLink = null },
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

@Composable
private fun WearNavigationScaffold(route: NavKey, content: @Composable (menuOpen: Boolean) -> Unit) {
    val registry = remember { WearHintRegistry() }
    val entry = registry[route.toString()]
    val menuOpen = entry?.menuOpen() == true
    val target = if (menuOpen || !LocalScreenIsActive.current) 0f else entry?.target() ?: 0f
    val amount = animatedWearHintAmount(target)
    val pull = remember(entry) { derivedStateOf { entry?.pull() ?: 0f } }
    CompositionLocalProvider(LocalWearHintRegistry provides registry) {
        AppScaffold(
            timeText = {
                Box(Modifier.offset { IntOffset(0, (WearOperationsHintSpace * amount.value).roundToPx()) }) {
                    WearTimeText()
                }
            },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            content(menuOpen)
            WearOperationsHintOverlay(amount, pull)
        }
    }
}
