package org.lsposed.manager.ui.screen.main

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.WearActionButton
import org.lsposed.manager.ui.component.WearChip
import org.lsposed.manager.ui.component.WearChipEmphasis
import org.lsposed.manager.ui.component.WearDescriptionText
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearSectionHeader
import org.lsposed.manager.ui.component.settings.LazySegmentedColumn
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.Destination
import org.lsposed.manager.ui.viewmodel.ManagerActions

@Composable
internal fun DashboardScreen(state: ManagerState, actions: ManagerActions, services: UiServices?, navigate: (Destination) -> Unit) {
    val s = uiStrings()
    val status = state.status
    val issues = buildList {
        if (status?.supported == true) {
            if (!status.systemServerActive) add(R.string.ui_server_failed to R.string.ui_server_failed_help)
            if (status.systemPropertiesIncorrect) add(R.string.ui_system_prop_error to R.string.ui_system_prop_help)
            if (status.hyperOsRuntimeStatus == 1) add(R.string.ui_runtime_injection_failed to R.string.ui_runtime_injection_help)
            if (status.apiProtectionConfigured != status.apiProtectionRunning) add(R.string.ui_setting_api_protection to R.string.ui_api_protection_restart)
        }
    }
    WearList(pageTitle = s(R.string.ui_title), backToTop = true, isLoading = status == null && state.loading) { spec ->
        item("activation") {
            when {
                status == null -> WearChip(spec, s(R.string.ui_status_no), secondaryLabel = s(R.string.ui_not_installed_summary), icon = Icons.Rounded.RemoveCircleOutline)

                !status.supported -> WearChip(
                    spec,
                    s(R.string.ui_unsupported),
                    secondaryLabel = s(R.string.ui_unsupported_protocol),
                    emphasis = WearChipEmphasis.ERROR,
                    icon = Icons.Rounded.ErrorOutline,
                )

                status.safeMode -> WearChip(
                    spec,
                    s(R.string.ui_safe_mode),
                    secondaryLabel = s(R.string.ui_paused),
                    emphasis = WearChipEmphasis.ERROR,
                    icon = Icons.Rounded.ErrorOutline,
                )

                issues.any { it.first != R.string.ui_setting_api_protection } -> WearChip(
                    spec,
                    s(R.string.ui_status_partial),
                    secondaryLabel = s(R.string.ui_partial_summary),
                    emphasis = WearChipEmphasis.MEDIUM,
                    icon = Icons.Rounded.ErrorOutline,
                )

                else -> WearChip(
                    spec,
                    s(R.string.ui_status_ok),
                    secondaryLabel = s.quantity(R.plurals.ui_active_count, status.enabledModuleCount),
                    emphasis = WearChipEmphasis.HIGH,
                    icon = Icons.Rounded.CheckCircleOutline,
                    headlineBadges = listOf("${s(R.string.ui_api)} ${status.apiVersion}"),
                )
            }
        }
        if (status?.safeMode == true && status.supported) {
            item("safe-mode-help") { WearDescriptionText(spec, s(R.string.ui_safe_mode_active)) }
            item("disable-all") {
                WearActionButton(spec, Icons.Rounded.Extension, s(R.string.ui_disable_all_modules), {
                    services?.confirm(
                        s(R.string.ui_disable_all_modules),
                        s(R.string.ui_disable_all_modules_confirm),
                        subject = s(R.string.ui_all_modules_users),
                        destructive = true,
                        onConfirm = actions::disableAllModules,
                    )
                }, enabled = state.canManage)
            }
        }
        LazySegmentedColumn(issues, { it.first }) { (title, message) ->
            WearChip(
                spec,
                s(title),
                secondaryLabel = s(if (title == R.string.ui_setting_api_protection) R.string.ui_api_protection_restart else R.string.ui_view_details),
                icon = Icons.Rounded.Warning,
                emphasis = WearChipEmphasis.ERROR,
                onClick = if (title == R.string.ui_setting_api_protection) null else ({ services?.notice(s(title), s.html(message)) }),
            )
        }
        item("versions-title") { WearSectionHeader(spec, s(R.string.ui_version_info)) }
        item("device") { WearChip(spec, s(R.string.ui_device), secondaryLabel = Build.MODEL, icon = Icons.Rounded.Watch) }
        item("kernel") { WearChip(spec, s(R.string.ui_kernel), secondaryLabel = System.getProperty("os.version") ?: s(R.string.ui_unknown), icon = Icons.Rounded.DeveloperBoard) }
        item("android") { WearChip(spec, s(R.string.ui_android_version), secondaryLabel = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", icon = Icons.Rounded.Android) }
        if (status != null) {
            item("framework") { WearChip(spec, s(R.string.ui_framework_version), secondaryLabel = "${status.versionName} (${status.versionCode})", icon = Icons.Rounded.Memory) }
            item("api") { WearChip(spec, s(R.string.ui_api), secondaryLabel = status.apiVersion.toString(), icon = Icons.Rounded.Code) }
        }
        item("manager") { WearChip(spec, s(R.string.ui_manager_version), secondaryLabel = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", icon = Icons.Rounded.Code) }
        item("status-title") { WearSectionHeader(spec, s(R.string.ui_status_info)) }
        if (status?.supported == true) {
            val dexStatus = when (status.dex2oatCompatibility) {
                0 -> R.string.ui_mounted
                1 -> R.string.ui_crashed
                2 -> R.string.ui_mount_failed
                3 -> R.string.ui_runtime_injected
                else -> R.string.ui_unknown
            }
            item("dex2oat") { WearChip(spec, s(R.string.ui_dex2oat), secondaryLabel = s(dexStatus), icon = Icons.Rounded.FilterList) }
            item("api-protection") { WearChip(spec, s(R.string.ui_setting_api_protection), secondaryLabel = s(if (status.apiProtectionRunning) R.string.ui_enabled else R.string.ui_disabled), icon = Icons.Filled.Lock) }
        }
        item("package") { WearChip(spec, s(R.string.ui_manager_package), secondaryLabel = BuildConfig.APPLICATION_ID, icon = Icons.Rounded.Apps) }
        item("architecture") { WearChip(spec, s(R.string.ui_architecture), secondaryLabel = Build.SUPPORTED_ABIS.first(), icon = Icons.Rounded.Memory) }
    }
}
