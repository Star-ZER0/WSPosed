package org.lsposed.manager.ui.screen.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.RepositoryCdn
import org.lsposed.manager.data.model.SettingKey
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearDescriptionText
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.settings.WearSettingsJumpPageWidget
import org.lsposed.manager.ui.component.settings.WearSettingsSwitchWidget
import org.lsposed.manager.ui.component.settings.settingsRowColors
import org.lsposed.manager.ui.component.settings.wearChoicePage
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.SettingsPage
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.screen.repository.channelLabel
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun SettingsDetailScreen(
    page: SettingsPage,
    back: () -> Unit,
    appearance: UiAppearance,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    navigate: (WearRoute) -> Unit,
    onAppearance: (UiAppearance) -> Unit,
) {
    val s = uiStrings()
    val writable = state.canManage
    val network = state.repositoryNetwork
    val cdns = listOf(RepositoryCdn.PRIMARY, RepositoryCdn.BACKUP)
    fun cdnLabel(cdn: RepositoryCdn) = s(if (cdn == RepositoryCdn.BACKUP) R.string.ui_cdn_backup else R.string.ui_cdn_primary)
    val frameworkKeys = listOf(SettingKey.VERBOSE_LOG, SettingKey.LOG_TO_DAEMON, SettingKey.API_CALL_PROTECTION)
    val debugKeys = listOf(SettingKey.DEVELOPER_MODE, SettingKey.DISABLE_SAFE_MODE, SettingKey.HOOK_DEBUG)

    @Composable
    fun Detail(open: (SettingsChoice) -> Unit) {
        val title = when (page) {
            SettingsPage.LANGUAGE -> R.string.ui_language
            SettingsPage.FRAMEWORK -> R.string.ui_framework
            SettingsPage.NETWORK -> R.string.ui_repository_network
            SettingsPage.BACKUP -> R.string.ui_backup_restore
            SettingsPage.SYSTEM -> R.string.ui_system
            SettingsPage.DEBUG -> R.string.ui_debug
            SettingsPage.THEME -> R.string.ui_theme
        }
        WearList(pageTitle = s(title), onBack = back, tonalFooter = true) { spec ->
            @Composable
            fun TransformingLazyColumnItemScope.Setting(key: SettingKey) {
                val checked = state.settings.values.getValue(key)
                val (label, description, icon) = when (key) {
                    SettingKey.VERBOSE_LOG -> Triple(R.string.ui_verbose_off, R.string.ui_verbose_off_description, Icons.Filled.Description)
                    SettingKey.LOG_TO_DAEMON -> Triple(R.string.ui_setting_log_to_daemon, R.string.ui_setting_log_to_daemon_description, Icons.Filled.BugReport)
                    SettingKey.API_CALL_PROTECTION -> Triple(R.string.ui_setting_api_protection, R.string.ui_setting_api_protection_description, Icons.Filled.Lock)
                    SettingKey.STATUS_NOTIFICATION -> Triple(R.string.ui_setting_status_notification, R.string.wear_status_notification_description, Icons.Filled.Notifications)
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
            if (page == SettingsPage.LANGUAGE) {
                val names = s(R.string.ui_translator_names)
                val contributors = if ('<' in names) s.html(R.string.ui_translator_names) else names
                wearChoicePage(
                    spec,
                    languageTags,
                    { it },
                    appearance.language,
                    label = { languageName(it, s(R.string.ui_system_default)) },
                    leadingContent = {
                        if (contributors.isNotBlank() && contributors !in setOf("null", "невалидно")) {
                            item("translators") {
                                WearInfoCard(spec) {
                                    TranslationRow(Icons.Filled.Groups, s(R.string.ui_translators), contributors)
                                }
                            }
                        }
                        item("translate") {
                            Card(
                                onClick = { services.openLink("https://github.com/LSPosed/LSPosed_translations") },
                                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                                contentPadding = PaddingValues(10.dp),
                                shape = MaterialTheme.shapes.large,
                            ) {
                                TranslationRow(
                                    Icons.Filled.Translate,
                                    s(R.string.ui_translate),
                                    s(R.string.wear_translation_destination),
                                    showArrow = true,
                                )
                            }
                        }
                    },
                ) { onAppearance(appearance.copy(language = it)) }
            }
            if (page == SettingsPage.FRAMEWORK && state.frameworkAvailable) {
                LazySegmentedColumn(frameworkKeys.filter { it in state.settings.values }, { it.name }) { Setting(it) }
                if (state.status?.let { it.apiProtectionConfigured != it.apiProtectionRunning } == true) {
                    item("restart") { WearDescriptionText(spec, s(R.string.ui_api_protection_restart)) }
                }
                item("global-scope") {
                    WearSettingsJumpPageWidget(
                        spec,
                        s(R.string.ui_global_scope),
                        { navigate(WearRoute.GlobalScope) },
                        colors = settingsRowColors(),
                        icon = Icons.Filled.CleaningServices,
                        enabled = writable,
                    )
                }
                if (SettingKey.STATUS_NOTIFICATION in state.settings.values) {
                    item(SettingKey.STATUS_NOTIFICATION.name) {
                        Setting(SettingKey.STATUS_NOTIFICATION)
                    }
                }
            }
            if (page == SettingsPage.NETWORK) {
                item("channel") {
                    WearSettingsJumpPageWidget(
                        spec,
                        s(R.string.ui_repo_channel),
                        { open(SettingsChoice.Channel) },
                        colors = settingsRowColors(),
                        icon = Icons.Filled.Update,
                        description = s.channelLabel(network.channel),
                    )
                }
                item("cdn") {
                    WearSettingsJumpPageWidget(
                        spec,
                        s(R.string.ui_repository_cdn),
                        { open(SettingsChoice.Cdn) },
                        colors = settingsRowColors(),
                        icon = Icons.Filled.Cloud,
                        description = cdnLabel(network.cdn),
                    )
                }
                item("doh") {
                    WearSettingsSwitchWidget(
                        spec,
                        s(R.string.ui_dns_over_https),
                        network.dnsOverHttps,
                        { actions.setRepositoryNetwork(network.copy(dnsOverHttps = it)) },
                        icon = Icons.Filled.Cloud,
                        secondaryLabel = s(R.string.ui_dns_over_https_description),
                    )
                }
            }
            if (page == SettingsPage.BACKUP && state.frameworkAvailable) {
                item("backup") {
                    WearActionButton(
                        spec,
                        Icons.Rounded.Backup,
                        s(R.string.ui_backup),
                        { services.exportBackup(null) },
                        colors = settingsRowColors(),
                        secondaryText = s(R.string.ui_backup_description),
                        enabled = writable,
                    )
                }
                item("restore") {
                    WearActionButton(
                        spec,
                        Icons.Rounded.Restore,
                        s(R.string.ui_restore),
                        { services.restoreBackup(null) },
                        colors = settingsRowColors(),
                        secondaryText = s(R.string.ui_restore_description),
                        enabled = writable,
                    )
                }
            }
            if (page == SettingsPage.SYSTEM) {
                if (state.frameworkAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    item("icons") {
                        WearSettingsSwitchWidget(
                            spec,
                            s(R.string.ui_force_icons),
                            state.forceLauncherIcons,
                            { actions.setHiddenIcon(!it) },
                            enabled = writable,
                            icon = Icons.Filled.Visibility,
                            secondaryLabel = s(R.string.ui_force_icons_description),
                        )
                    }
                }
                item("tapjacking") {
                    WearSettingsSwitchWidget(
                        spec,
                        s(R.string.ui_tapjacking),
                        appearance.blockObscuredTouches,
                        { onAppearance(appearance.copy(blockObscuredTouches = it)) },
                        icon = Icons.Filled.Security,
                        secondaryLabel = s(R.string.ui_tapjacking_description),
                    )
                }
            }
            if (page == SettingsPage.DEBUG && state.frameworkAvailable && debugKeys.any { it in state.settings.values }) {
                LazySegmentedColumn(debugKeys.filter { it in state.settings.values }, { it.name }) { Setting(it) }
                if (SettingKey.HOOK_DEBUG in state.settings.values) {
                    item("dump") {
                        WearActionButton(
                            spec,
                            Icons.Filled.SettingsBackupRestore,
                            s(R.string.ui_dump_hook),
                            actions::dumpHookDebugInfo,
                            colors = settingsRowColors(),
                            secondaryText = s(R.string.ui_dump_hook_description),
                            enabled = writable && state.settings[SettingKey.HOOK_DEBUG],
                        )
                    }
                }
            }
        }
    }
    if (page != SettingsPage.NETWORK) {
        Detail {}
        return
    }
    SettingsChoicePages(
        onChoose = { key, value ->
            if (key == SettingsChoice.Channel) actions.setRepositoryNetwork(network.copy(channel = value))
            if (key == SettingsChoice.Cdn) actions.setRepositoryNetwork(network.copy(cdn = RepositoryCdn.valueOf(value)))
        },
        choices = { spec, key, choose ->
            if (key == SettingsChoice.Channel) {
                wearChoicePage(
                    spec,
                    listOf("stable", "beta", "nightly"),
                    { it },
                    network.channel,
                    label = { s.channelLabel(it) },
                    onChoose = choose,
                )
            }
            if (key == SettingsChoice.Cdn) {
                wearChoicePage(
                    spec,
                    cdns,
                    { it.name },
                    network.cdn,
                    label = ::cdnLabel,
                    onChoose = { choose(it.name) },
                )
            }
        },
    ) { Detail(it) }
}

@Composable
private fun TranslationRow(
    icon: ImageVector,
    title: String,
    description: String,
    showArrow: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
            Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (showArrow) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        }
    }
}
