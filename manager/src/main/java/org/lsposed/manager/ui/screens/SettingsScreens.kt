package org.lsposed.manager.ui.screens

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.LocalScreenIsActive
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.IconToggleButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.materialkolor.dynamiccolor.ColorSpec
import java.util.Locale
import kotlin.math.roundToInt
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.RepositoryCdn
import org.lsposed.manager.data.SettingKey
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.LazySegmentedColumn
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearChoicePage
import org.lsposed.manager.ui.components.WearDescriptionText
import org.lsposed.manager.ui.components.WearInfoCard
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearMenuPanel
import org.lsposed.manager.ui.components.WearOperationsHost
import org.lsposed.manager.ui.components.WearScaledItem
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.components.WearSettingsSwitchWidget
import org.lsposed.manager.ui.components.WearSliderCard
import org.lsposed.manager.ui.components.uiStrings
import org.lsposed.manager.ui.theme.PaletteStyle
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.UiScaleRange

@Composable
internal fun SettingsScreen(appearance: UiAppearance, state: ManagerState, navigate: (Destination) -> Unit) {
    val s = uiStrings()
    WearList(pageTitle = s(R.string.ui_settings), backToTop = true) { spec ->
        item("language") { WearSettingsJumpPageWidget(spec, s(R.string.ui_language), { navigate(Destination("preferences", tag = "language")) },
            icon = Icons.Filled.Language, description = languageName(appearance.language, s(R.string.ui_system_default))) }
        item("theme") { WearSettingsJumpPageWidget(spec, s(R.string.ui_theme), { navigate(Destination("preferences", tag = "theme")) },
            icon = Icons.Filled.Palette, description = appearance.style.label) }
        if (state.frameworkAvailable) item("framework") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_framework), { navigate(Destination("preferences", tag = "framework")) }, icon = Icons.Filled.Tune)
        }
        item("repository") { WearSettingsJumpPageWidget(spec, s(R.string.ui_repo), { navigate(Destination("preferences", tag = "network")) },
            icon = Icons.Filled.Cloud, description = s.channelLabel(state.repositoryNetwork.channel)) }
        if (state.frameworkAvailable) item("backup") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_backup_restore), { navigate(Destination("preferences", tag = "backup")) }, icon = Icons.Filled.SettingsBackupRestore)
        }
        item("system") { WearSettingsJumpPageWidget(spec, s(R.string.ui_system), { navigate(Destination("preferences", tag = "system")) }, icon = Icons.Filled.Security) }
        if (state.frameworkAvailable) item("debug") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_debug), { navigate(Destination("preferences", tag = "debug")) }, icon = Icons.Filled.BugReport)
        }
        if (state.frameworkAvailable) item("logs") {
            WearSettingsJumpPageWidget(spec, s(R.string.ui_logs), { navigate(Destination("logs")) }, icon = Icons.Filled.Description)
        }
        item("about") { WearSettingsJumpPageWidget(spec, s(R.string.ui_about), { navigate(Destination("about")) }, icon = Icons.Filled.Info) }
    }
}

@Composable
internal fun SettingsDetailScreen(
    page: String,
    back: () -> Unit,
    appearance: UiAppearance,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (Destination) -> Unit,
    onAppearance: (UiAppearance) -> Unit,
) {
    val s = uiStrings()
    val writable = state.canManage
    var panel by rememberSaveable { mutableStateOf("") }
    val active = LocalScreenIsActive.current
    val network = state.repositoryNetwork
    val cdns = listOf(RepositoryCdn.PRIMARY, RepositoryCdn.BACKUP)
    fun cdnLabel(cdn: RepositoryCdn) = s(if (cdn == RepositoryCdn.BACKUP) R.string.ui_cdn_backup else R.string.ui_cdn_primary)
    val frameworkKeys = listOf(SettingKey.VERBOSE_LOG, SettingKey.LOG_TO_DAEMON, SettingKey.API_CALL_PROTECTION)
    val debugKeys = listOf(SettingKey.DEVELOPER_MODE, SettingKey.DISABLE_SAFE_MODE, SettingKey.HOOK_DEBUG)
    WearOperationsHost(
        menuKey = listOf("settings", panel), menuOpen = panel.isNotEmpty(), menuActive = active && panel.isNotEmpty(),
        menuContent = { onClosing ->
            val choicePanel = panel
            val currentNetwork by rememberUpdatedState(network)
            val currentActions by rememberUpdatedState(actions)
            val choices = when (choicePanel) {
                "channel" -> listOf("stable", "beta", "nightly")
                "cdn" -> cdns.map { it.name }
                else -> emptyList()
            }
            WearMenuPanel(choices.size, { panel = "" }, onClosing) { spec, enabled, submit ->
                val selected = when (choicePanel) {
                    "channel" -> network.channel
                    "cdn" -> network.cdn.name
                    else -> ""
                }
                WearChoicePage(spec, choices, { it }, selected, label = { value ->
                    when (choicePanel) {
                        "channel" -> s.channelLabel(value)
                        else -> cdnLabel(RepositoryCdn.valueOf(value))
                    }
                }, enabled = enabled) { value ->
                    submit(true) {
                        when (choicePanel) {
                            "channel" -> currentActions.setRepositoryNetwork(currentNetwork.copy(channel = value))
                            "cdn" -> currentActions.setRepositoryNetwork(currentNetwork.copy(cdn = RepositoryCdn.valueOf(value)))
                        }
                    }
                }
            }
        },
    ) {
        val title = when (page) {
            "language" -> R.string.ui_language
            "framework" -> R.string.ui_framework
            "network" -> R.string.ui_repository_network
            "backup" -> R.string.ui_backup_restore
            "system" -> R.string.ui_system
            "debug" -> R.string.ui_debug
            else -> R.string.ui_settings
        }
        WearList(pageTitle = s(title), onBack = back) { spec ->
            @Composable
            fun TransformingLazyColumnItemScope.Setting(key: SettingKey) {
                val checked = state.settings.values.getValue(key)
                val (label, description, icon) = when (key) {
                    SettingKey.VERBOSE_LOG -> Triple(R.string.ui_verbose_off, R.string.ui_verbose_off_description, Icons.Filled.Description)
                    SettingKey.LOG_TO_DAEMON -> Triple(R.string.ui_setting_log_to_daemon, R.string.ui_setting_log_to_daemon_description, Icons.Filled.BugReport)
                    SettingKey.API_CALL_PROTECTION -> Triple(R.string.ui_setting_api_protection, R.string.ui_setting_api_protection_description, Icons.Filled.Lock)
                    SettingKey.STATUS_NOTIFICATION -> Triple(R.string.ui_setting_status_notification, R.string.ui_setting_status_notification_description, Icons.Filled.Notifications)
                    SettingKey.DEVELOPER_MODE -> Triple(R.string.ui_setting_developer_mode, R.string.ui_setting_developer_mode_description, Icons.Filled.Code)
                    SettingKey.DISABLE_SAFE_MODE -> Triple(R.string.ui_setting_disable_safe_mode, R.string.ui_setting_disable_safe_mode_description, Icons.Filled.Security)
                    SettingKey.HOOK_DEBUG -> Triple(R.string.ui_setting_hook_debug, R.string.ui_setting_hook_debug_description, Icons.Filled.Warning)
                }
                WearSettingsSwitchWidget(spec, s(label), checked xor (key == SettingKey.VERBOSE_LOG), { enabled ->
                    if (key == SettingKey.DISABLE_SAFE_MODE && enabled) {
                        services.confirm(s(label), s(R.string.ui_disable_safe_mode_confirm), subject = s(R.string.ui_framework), destructive = true) {
                            actions.setSetting(key, true)
                        }
                        return@WearSettingsSwitchWidget
                    }
                    actions.setSetting(key, enabled xor (key == SettingKey.VERBOSE_LOG))
                }, enabled = writable, secondaryLabel = s(description), icon = icon)
            }
            if (page == "language") {
                val contributors = s.html(R.string.ui_translator_names)
                WearChoicePage(spec, languageTags, { it }, appearance.language,
                    label = { languageName(it, s(R.string.ui_system_default)) }, leadingContent = {
                        if (contributors.isNotBlank() && contributors !in setOf("null", "невалидно")) {
                            item("translators-title") { WearSectionHeader(spec, s(R.string.ui_translators)) }
                            item("translators") { WearInfoCard(spec) { Text(contributors, style = MaterialTheme.typography.bodySmall) } }
                        }
                        item("translate") { WearActionButton(spec, Icons.Filled.Translate, s(R.string.ui_translate), {
                            services.openLink("https://github.com/LSPosed/LSPosed_translations")
                        }) }
                    }) { onAppearance(appearance.copy(language = it)) }
            }
            if (page == "framework" && state.frameworkAvailable) {
                LazySegmentedColumn(frameworkKeys.filter { it in state.settings.values }, { it.name }) { Setting(it) }
                if (state.status?.let { it.apiProtectionConfigured != it.apiProtectionRunning } == true) {
                    item("restart") { WearDescriptionText(spec, s(R.string.ui_api_protection_restart)) }
                }
                item("global-scope") { WearSettingsJumpPageWidget(spec, s(R.string.ui_global_scope), { navigate(Destination("global_scope")) },
                    icon = Icons.Filled.CleaningServices, enabled = writable) }
                if (SettingKey.STATUS_NOTIFICATION in state.settings.values) item(SettingKey.STATUS_NOTIFICATION.name) {
                    Setting(SettingKey.STATUS_NOTIFICATION)
                }
            }
            if (page == "network") {
                item("channel") { WearSettingsJumpPageWidget(spec, s(R.string.ui_repo_channel), { panel = "channel" },
                    icon = Icons.Filled.Update, description = s.channelLabel(network.channel)) }
                item("cdn") { WearSettingsJumpPageWidget(spec, s(R.string.ui_repository_cdn), { panel = "cdn" },
                    icon = Icons.Filled.Cloud, description = cdnLabel(network.cdn)) }
                item("doh") { WearSettingsSwitchWidget(spec, s(R.string.ui_dns_over_https), network.dnsOverHttps,
                    { actions.setRepositoryNetwork(network.copy(dnsOverHttps = it)) },
                    icon = Icons.Filled.Cloud, secondaryLabel = s(R.string.ui_dns_over_https_description)) }
            }
            if (page == "backup" && state.frameworkAvailable) {
                item("backup") { WearActionButton(spec, Icons.Filled.Save, s(R.string.ui_backup), { services.exportBackup(null) },
                    secondaryText = s(R.string.ui_backup_description), enabled = writable) }
                item("restore") { WearActionButton(spec, Icons.Filled.Restore, s(R.string.ui_restore), { services.restoreBackup(null) },
                    secondaryText = s(R.string.ui_restore_description), enabled = writable) }
            }
            if (page == "system") {
                if (state.frameworkAvailable && Build.VERSION.SDK_INT >= 29) {
                    item("icons") { WearSettingsSwitchWidget(spec, s(R.string.ui_force_icons), state.forceLauncherIcons,
                        { actions.setHiddenIcon(!it) }, enabled = writable, icon = Icons.Filled.Visibility,
                        secondaryLabel = s(R.string.ui_force_icons_description)) }
                }
                item("tapjacking") { WearSettingsSwitchWidget(spec, s(R.string.ui_tapjacking), appearance.blockObscuredTouches,
                    { onAppearance(appearance.copy(blockObscuredTouches = it)) }, icon = Icons.Filled.Security,
                    secondaryLabel = s(R.string.ui_tapjacking_description)) }
            }
            if (page == "debug" && state.frameworkAvailable && debugKeys.any { it in state.settings.values }) {
                LazySegmentedColumn(debugKeys.filter { it in state.settings.values }, { it.name }) { Setting(it) }
                if (SettingKey.HOOK_DEBUG in state.settings.values) item("dump") {
                    WearActionButton(spec, Icons.Filled.SettingsBackupRestore, s(R.string.ui_dump_hook), actions::dumpHookDebugInfo,
                        secondaryText = s(R.string.ui_dump_hook_description), enabled = writable && state.settings[SettingKey.HOOK_DEBUG])
                }
            }
        }
    }
}

private val languageTags = listOf(
    "", "af", "ar", "be", "bg", "bn", "ca", "cs", "da", "de", "el", "en", "es", "et", "fa", "fi", "fr",
    "hi", "hr", "hu", "in", "it", "iw", "ja", "ko", "ku", "lt", "nl", "no", "pl", "pt", "pt-BR", "ro",
    "ru", "si", "sk", "sv", "th", "tr", "ug", "uk", "ur", "vi", "zh-CN", "zh-HK", "zh-TW",
)

private fun languageName(tag: String, system: String): String {
    if (tag.isEmpty()) return system
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale)
}

private val accentColors = listOf(
    0xFF4A672D, 0xFFB94073, 0xFFBA1A1A, 0xFF944A00, 0xFF8C5300, 0xFF795900,
    0xFF5E6400, 0xFF006D39, 0xFF006A64, 0xFF006874, 0xFF00639B, 0xFF335BBC,
    0xFF5355A9, 0xFF6750A4, 0xFF7E42A4, 0xFF575D7E, 0xFF7D524A,
).map(Long::toInt).chunked(3)

private val ColorSpec.SpecVersion.label: String
    get() = "Spec " + name.removePrefix("SPEC_")

@Composable
internal fun ThemeScreen(appearance: UiAppearance, back: () -> Unit, onAppearance: (UiAppearance) -> Unit) {
    val s = uiStrings()
    var panel by rememberSaveable { mutableStateOf("") }
    var pendingScale by rememberSaveable(appearance.scale) { mutableFloatStateOf(appearance.scale) }
    val active = LocalScreenIsActive.current
    val supportsDynamicColor = Build.VERSION.SDK_INT >= 31
    val expansion by animateFloatAsState(
        targetValue = if (supportsDynamicColor && appearance.dynamic) 0f else 1f,
        animationSpec = if (LocalReduceMotion.current) snap() else tween(240), label = "manual-accent",
    )
    WearOperationsHost(
        menuKey = listOf("theme", panel), menuOpen = panel.isNotEmpty(), menuActive = active && panel.isNotEmpty(),
        menuContent = { onClosing ->
            val choicePanel = panel
            val currentAppearance by rememberUpdatedState(appearance)
            val applyAppearance by rememberUpdatedState(onAppearance)
            val choices = if (choicePanel == "palette") PaletteStyle.entries.map { it.name } else ColorSpec.SpecVersion.entries.map { it.name }
            WearMenuPanel(choices.size, { panel = "" }, onClosing) { spec, enabled, submit ->
                WearChoicePage(spec, choices, { it }, if (choicePanel == "palette") appearance.style.name else appearance.spec.name,
                    label = { if (choicePanel == "palette") PaletteStyle.valueOf(it).label else ColorSpec.SpecVersion.valueOf(it).label },
                    enabled = enabled) { value ->
                    submit(true) {
                        when (choicePanel) {
                            "palette" -> applyAppearance(currentAppearance.copy(style = PaletteStyle.valueOf(value)))
                            "spec" -> applyAppearance(currentAppearance.copy(spec = ColorSpec.SpecVersion.valueOf(value)))
                        }
                    }
                }
            }
        },
    ) {
        WearList(pageTitle = s(R.string.ui_theme), onBack = back) { spec ->
            if (supportsDynamicColor) item("dynamic") { WearSettingsSwitchWidget(spec, s(R.string.ui_dynamic_color), appearance.dynamic,
                { onAppearance(appearance.copy(dynamic = it)) }, secondaryLabel = s(R.string.ui_dynamic_color_description), icon = Icons.Filled.Palette) }
            item("palette") { WearSettingsJumpPageWidget(spec, s(R.string.ui_palette_style), { panel = "palette" },
                icon = Icons.Filled.AutoAwesome, description = appearance.style.label) }
            item("spec") { WearSettingsJumpPageWidget(spec, s(R.string.ui_color_spec), { panel = "spec" },
                icon = Icons.Filled.Style, description = appearance.spec.label) }
            if (expansion > 0f) {
                item("accent-title") { WearSectionHeader(spec, s(R.string.ui_seed_palette)) }
                accentColors.forEachIndexed { index, row ->
                    item("accents-$index") {
                        WearScaledItem(spec) {
                            Row(Modifier.fillMaxWidth().layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, (placeable.height * expansion).roundToInt()) {
                                    placeable.placeRelativeWithLayer(0, 0) {
                                        transformOrigin = TransformOrigin(.5f, 0f)
                                        scaleY = expansion
                                        alpha = expansion
                                        clip = true
                                    }
                                }
                            }) {
                                row.forEach { seed ->
                                    val selected = appearance.seed == seed
                                    val color = Color(seed)
                                    val contrast = if (color.luminance() > .5f) Color.Black else Color.White
                                    Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                                        IconToggleButton(
                                            checked = selected, onCheckedChange = { onAppearance(appearance.copy(seed = seed)) },
                                            modifier = Modifier.fillMaxWidth(.9f).heightIn(min = 48.dp),
                                            colors = IconToggleButtonDefaults.colors(checkedContainerColor = color, uncheckedContainerColor = color),
                                            shapes = IconToggleButtonDefaults.variantAnimatedShapes(),
                                            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
                                        ) {
                                            Icon(Icons.Filled.Check, s(R.string.ui_seed_palette) + " #%06X".format(seed and 0xffffff),
                                                tint = if (selected) contrast else Color.Transparent)
                                        }
                                    }
                                }
                                if (row.size < 3) Spacer(Modifier.weight((3 - row.size).toFloat()))
                            }
                        }
                    }
                }
            }
            item("scale") { WearSliderCard(spec, Icons.Filled.Tune, s(R.string.ui_page_scale),
                s(R.string.ui_text_scale_value, (pendingScale * 100).roundToInt()), pendingScale, { pendingScale = it }, UiScaleRange, 14) }
            item("apply") { WearActionButton(spec, Icons.Filled.Check, s(R.string.ui_apply),
                { onAppearance(appearance.copy(scale = pendingScale)) }, enabled = pendingScale != appearance.scale) }
            item("reset") { WearActionButton(spec, Icons.Filled.Restore, s(R.string.ui_system_default), { pendingScale = 1f },
                secondaryText = s(R.string.ui_text_scale_value, 100), enabled = pendingScale != 1f) }
        }
    }
}
