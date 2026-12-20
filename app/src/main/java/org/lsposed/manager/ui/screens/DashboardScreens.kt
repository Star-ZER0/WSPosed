package org.lsposed.manager.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedCard
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.data.ManagerActions
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.components.LazySegmentedColumn
import org.lsposed.manager.ui.components.WearActionButton
import org.lsposed.manager.ui.components.WearAutoMarqueeText
import org.lsposed.manager.ui.components.WearBadge
import org.lsposed.manager.ui.components.WearDescriptionText
import org.lsposed.manager.ui.components.WearIconAction
import org.lsposed.manager.ui.components.WearIconButtonGroup
import org.lsposed.manager.ui.components.WearList
import org.lsposed.manager.ui.components.WearSectionHeader
import org.lsposed.manager.ui.components.uiStrings

@Composable
internal fun DashboardScreen(
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices?,
    navigate: (Destination) -> Unit,
) {
    val s = uiStrings()
    val status = state.status
    val issues = remember(status) {
        buildList {
            if (status?.supported == true) {
                if (!status.systemServerActive) add(R.string.ui_server_failed to R.string.ui_server_failed_help)
                if (status.systemPropertiesIncorrect) add(R.string.ui_system_prop_error to R.string.ui_system_prop_help)
                if (status.hyperOsRuntimeStatus == 1) add(R.string.ui_runtime_injection_failed to R.string.ui_runtime_injection_help)
                if (status.apiProtectionConfigured != status.apiProtectionRunning) {
                    add(R.string.ui_setting_api_protection to R.string.ui_api_protection_restart)
                }
            }
        }
    }
    val kernelVersion = remember { System.getProperty("os.version") }
    val primaryAbi = remember { Build.SUPPORTED_ABIS.firstOrNull().orEmpty() }

    WearList(
        pageTitle = s(R.string.ui_title),
        backToTop = true,
        isLoading = status == null && state.loading,
        isRefreshing = state.loading && status != null,
    ) { spec ->
        item("activation", contentType = "hero-status") {
            val colors = MaterialTheme.colorScheme
            when {
                status == null -> DashboardHeroCard(
                    spec = spec,
                    title = s(R.string.ui_status_no),
                    subtitle = s(R.string.ui_not_installed_summary),
                    icon = Icons.Rounded.RemoveCircleOutline,
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    secondaryColor = colors.onSurfaceVariant,
                )
                !status.supported -> DashboardHeroCard(
                    spec = spec,
                    title = s(R.string.ui_unsupported),
                    subtitle = s(R.string.ui_unsupported_protocol),
                    icon = Icons.Rounded.ErrorOutline,
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer,
                    secondaryColor = colors.onErrorContainer,
                )
                status.safeMode -> DashboardHeroCard(
                    spec = spec,
                    title = s(R.string.ui_safe_mode),
                    subtitle = s(R.string.ui_paused),
                    icon = Icons.Rounded.ErrorOutline,
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer,
                    secondaryColor = colors.onErrorContainer,
                )
                issues.any { it.first != R.string.ui_setting_api_protection } -> DashboardHeroCard(
                    spec = spec,
                    title = s(R.string.ui_status_partial),
                    subtitle = s(R.string.ui_partial_summary),
                    icon = Icons.Rounded.Warning,
                    containerColor = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    secondaryColor = colors.onTertiaryContainer,
                )
                else -> DashboardHeroCard(
                    spec = spec,
                    title = s(R.string.ui_status_ok),
                    subtitle = s.quantity(R.plurals.ui_active_count, status.enabledModuleCount),
                    icon = Icons.Rounded.CheckCircle,
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    secondaryColor = colors.onPrimaryContainer,
                    metric = status.enabledModuleCount.toString(),
                    badge = "${s(R.string.ui_api)} ${status.apiVersion}",
                    badgeContainerColor = colors.primary,
                    badgeContentColor = colors.onPrimary,
                )
            }
        }
        if (state.frameworkAvailable) {
            item("quick-actions", contentType = "button-group") {
                WearIconButtonGroup(
                    spec = spec,
                    actions = listOf(
                        WearIconAction(
                            icon = Icons.AutoMirrored.Rounded.Article,
                            label = s(R.string.ui_logs),
                            onClick = { navigate(Destination("logs")) },
                            primary = true,
                        ),
                        WearIconAction(
                            icon = Icons.Rounded.Refresh,
                            label = s(R.string.ui_refresh),
                            onClick = actions::refresh,
                            enabled = !state.loading,
                        ),
                        WearIconAction(
                            icon = Icons.Rounded.Settings,
                            label = s(R.string.ui_framework),
                            onClick = { navigate(Destination("preferences", tag = "framework")) },
                        ),
                    ),
                )
            }
        }
        if (status?.safeMode == true && status.supported) {
            item("safe-mode-help", contentType = "description") { WearDescriptionText(spec, s(R.string.ui_safe_mode_active)) }
            item("disable-all", contentType = "action") {
                WearActionButton(
                    spec = spec,
                    icon = Icons.Rounded.Extension,
                    label = s(R.string.ui_disable_all_modules),
                    onClick = {
                        services?.confirm(
                            s(R.string.ui_disable_all_modules),
                            s(R.string.ui_disable_all_modules_confirm),
                            subject = s(R.string.ui_all_modules_users),
                            destructive = true,
                            onConfirm = actions::disableAllModules,
                        )
                    },
                    enabled = state.canManage,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        secondaryContentColor = MaterialTheme.colorScheme.onErrorContainer,
                        iconColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                )
            }
        }
        LazySegmentedColumn(issues, { it.first }, contentType = { "issue-card" }) { (title, message) ->
            val colors = MaterialTheme.colorScheme
            val clickable = title != R.string.ui_setting_api_protection
            val subtitleText = s(if (title == R.string.ui_setting_api_protection) R.string.ui_api_protection_restart else R.string.ui_view_details)
            TitleCard(
                onClick = { if (clickable) services?.notice(s(title), s.html(message)) },
                enabled = clickable,
                modifier = Modifier.fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                colors = CardDefaults.cardColors(
                    containerColor = colors.errorContainer,
                    titleColor = colors.onErrorContainer,
                    subtitleColor = colors.onErrorContainer,
                    contentColor = colors.onErrorContainer,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Warning, null, Modifier.size(ButtonDefaults.IconSize), tint = colors.onErrorContainer)
                        Text(s(title), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                },
                subtitle = { Text(subtitleText, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
        item("versions-title", contentType = "section-header") {
            WearSectionHeader(spec, s(R.string.ui_version_info), icon = Icons.Rounded.Info)
        }
        item("device", contentType = "metric-card") {
            DashboardMetricCard(spec, Icons.Rounded.Watch, s(R.string.ui_device), Build.MODEL)
        }
        item("kernel", contentType = "metric-card") {
            DashboardMetricCard(spec, Icons.Rounded.DeveloperBoard, s(R.string.ui_kernel), kernelVersion ?: s(R.string.ui_unknown))
        }
        item("android", contentType = "metric-card") {
            DashboardMetricCard(spec, Icons.Rounded.Android, s(R.string.ui_android_version), "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        }
        if (status != null) {
            item("framework", contentType = "metric-card") {
                DashboardMetricCard(spec, Icons.Rounded.Memory, s(R.string.ui_framework_version), "${status.versionName} (${status.versionCode})")
            }
            item("api", contentType = "metric-card") {
                DashboardMetricCard(spec, Icons.Rounded.Code, s(R.string.ui_api), status.apiVersion.toString())
            }
        }
        item("manager", contentType = "metric-card") {
            DashboardMetricCard(spec, Icons.Rounded.Code, s(R.string.ui_manager_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        }
        item("status-title", contentType = "section-header") {
            WearSectionHeader(spec, s(R.string.ui_status_info), icon = Icons.Rounded.VerifiedUser)
        }
        if (status?.supported == true) {
            val dexStatus = when (status.dex2oatCompatibility) {
                0 -> R.string.ui_mounted
                1 -> R.string.ui_crashed
                2 -> R.string.ui_mount_failed
                3 -> R.string.ui_runtime_injected
                else -> R.string.ui_unknown
            }
            item("dex2oat", contentType = "metric-card-outlined") {
                DashboardMetricCard(spec, Icons.Rounded.FilterList, s(R.string.ui_dex2oat), s(dexStatus), outlined = true)
            }
            item("api-protection", contentType = "metric-card-outlined") {
                DashboardMetricCard(
                    spec,
                    Icons.Filled.Lock,
                    s(R.string.ui_setting_api_protection),
                    s(if (status.apiProtectionRunning) R.string.ui_enabled else R.string.ui_disabled),
                    outlined = true,
                )
            }
        }
        item("package", contentType = "metric-card-outlined") {
            DashboardMetricCard(spec, Icons.Rounded.Apps, s(R.string.ui_manager_package), BuildConfig.APPLICATION_ID, outlined = true)
        }
        item("architecture", contentType = "metric-card-outlined") {
            DashboardMetricCard(spec, Icons.Rounded.Memory, s(R.string.ui_architecture), primaryAbi.ifEmpty { s(R.string.ui_unknown) }, outlined = true)
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.DashboardHeroCard(
    spec: TransformationSpec,
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    secondaryColor: Color,
    metric: String? = null,
    badge: String? = null,
    badgeContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    badgeContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val verticalPadding = 12.dp
    Card(
        modifier = Modifier.fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
        transformation = SurfaceTransformation(spec),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = verticalPadding),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = (CardDefaults.Height - verticalPadding * 2).coerceAtLeast(0.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (metric != null) {
                Text(
                    metric,
                    style = MaterialTheme.typography.numeralMedium,
                    color = contentColor,
                    maxLines = 1,
                )
            } else {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.LargeIconSize),
                    tint = contentColor,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        title,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (badge != null) {
                        WearBadge(
                            badge,
                            containerColor = badgeContainerColor,
                            contentColor = badgeContentColor,
                        )
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.DashboardMetricCard(
    spec: TransformationSpec,
    icon: ImageVector,
    label: String,
    value: String,
    outlined: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val verticalPadding = 10.dp
    val cardModifier = Modifier.fillMaxWidth()
        .transformedHeight(this, spec)
        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = (CardDefaults.Height - verticalPadding * 2).coerceAtLeast(0.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
                tint = colors.primary,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WearAutoMarqueeText(
                    value,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
            }
        }
    }
    if (outlined) {
        OutlinedCard(
            modifier = cardModifier,
            transformation = SurfaceTransformation(spec),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = verticalPadding),
        ) { rowContent() }
    } else {
        Card(
            modifier = cardModifier,
            transformation = SurfaceTransformation(spec),
            colors = CardDefaults.cardColors(
                containerColor = colors.surfaceContainer,
                contentColor = colors.onSurface,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = verticalPadding),
        ) { rowContent() }
    }
}
