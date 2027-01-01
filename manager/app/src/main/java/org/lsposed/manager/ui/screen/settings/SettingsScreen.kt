package org.lsposed.manager.ui.screen.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.lazy.TransformationSpec
import java.util.Locale
import kotlinx.serialization.Serializable
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.SettingsPage
import org.lsposed.manager.ui.navigation.WearPageDisplay
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.screen.repository.channelLabel
import org.lsposed.manager.ui.theme.UiAppearance

@Composable
internal fun SettingsScreen(appearance: UiAppearance, state: ManagerState, navigate: (WearRoute) -> Unit) {
    val s = uiStrings()
    WearList(pageTitle = s(R.string.ui_settings), backToTop = true) { spec ->
        item("language") {
            WearSettingsJumpPageWidget(
                spec,
                s(R.string.ui_language),
                { navigate(WearRoute.Settings(SettingsPage.LANGUAGE)) },
                icon = Icons.Filled.Language,
                description = languageName(appearance.language, s(R.string.ui_system_default)),
            )
        }
        item("theme") {
            WearSettingsJumpPageWidget(
                spec,
                s(R.string.ui_theme),
                { navigate(WearRoute.Settings(SettingsPage.THEME)) },
                icon = Icons.Filled.Palette,
                description = appearance.style.label,
            )
        }
        if (state.frameworkAvailable) {
            item("framework") {
                WearSettingsJumpPageWidget(spec, s(R.string.ui_framework), { navigate(WearRoute.Settings(SettingsPage.FRAMEWORK)) }, icon = Icons.Rounded.Settings)
            }
        }
        item("repository") {
            WearSettingsJumpPageWidget(
                spec,
                s(R.string.ui_repo),
                { navigate(WearRoute.Settings(SettingsPage.NETWORK)) },
                icon = Icons.Filled.Cloud,
                description = s.channelLabel(state.repositoryNetwork.channel),
            )
        }
        if (state.frameworkAvailable) {
            item("backup") {
                WearSettingsJumpPageWidget(spec, s(R.string.ui_backup_restore), { navigate(WearRoute.Settings(SettingsPage.BACKUP)) }, icon = Icons.Filled.SettingsBackupRestore)
            }
        }
        item("system") { WearSettingsJumpPageWidget(spec, s(R.string.ui_system), { navigate(WearRoute.Settings(SettingsPage.SYSTEM)) }, icon = Icons.Filled.Security) }
        if (state.frameworkAvailable) {
            item("debug") {
                WearSettingsJumpPageWidget(spec, s(R.string.ui_debug), { navigate(WearRoute.Settings(SettingsPage.DEBUG)) }, icon = Icons.Filled.BugReport)
            }
        }
        if (state.frameworkAvailable) {
            item("logs") {
                WearSettingsJumpPageWidget(spec, s(R.string.ui_logs), { navigate(WearRoute.Logs) }, icon = Icons.Filled.Description)
            }
        }
        item("about") { WearSettingsJumpPageWidget(spec, s(R.string.ui_about), { navigate(WearRoute.About) }, icon = Icons.Rounded.Info) }
    }
}

internal val languageTags = listOf(
    "", "af", "ar", "be", "bg", "bn", "ca", "cs", "da", "de", "el", "en", "es", "et", "fa", "fi", "fr",
    "hi", "hr", "hu", "in", "it", "iw", "ja", "ko", "ku", "lt", "nl", "no", "pl", "pt", "pt-BR", "ro",
    "ru", "si", "sk", "sv", "th", "tr", "ug", "uk", "ur", "vi", "zh-CN", "zh-HK", "zh-TW",
)

internal fun languageName(tag: String, system: String): String {
    if (tag.isEmpty()) return system
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale)
}

@Serializable
internal enum class SettingsChoice(val title: Int) : NavKey {
    Channel(R.string.ui_repo_channel),
    Cdn(R.string.ui_repository_cdn),
    Palette(R.string.ui_palette_style),
    Spec(R.string.ui_color_spec),
}

@Serializable
private data object SettingsChoiceRoot : NavKey

@Composable
internal fun SettingsChoicePages(
    onChoose: (SettingsChoice, String) -> Unit,
    choices: TransformingLazyColumnScope.(TransformationSpec, SettingsChoice, (String) -> Unit) -> Unit,
    parent: @Composable ((SettingsChoice) -> Unit) -> Unit,
) {
    val stack = rememberNavBackStack(SettingsChoiceRoot)
    val apply by rememberUpdatedState(onChoose)
    var selection by rememberSaveable { mutableStateOf<Pair<SettingsChoice, String>?>(null) }
    LaunchedEffect(selection) {
        val (key, value) = selection ?: return@LaunchedEffect
        // Merge just the chosen field with the state observed on the returning page.
        withFrameNanos { }
        apply(key, value)
        selection = null
    }
    WearPageDisplay(stack) { route, navigation ->
        if (route !is SettingsChoice) {
            parent(navigation::navigate)
            return@WearPageDisplay
        }
        WearList(pageTitle = uiStrings()(route.title), onBack = navigation::back, tonalFooter = true) { spec ->
            choices(spec, route) { value ->
                if (stack.last() === route) {
                    selection = route to value
                    navigation.back()
                }
            }
        }
    }
}
