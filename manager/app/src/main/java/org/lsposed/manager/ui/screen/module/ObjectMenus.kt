package org.lsposed.manager.ui.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.data.model.TargetApp
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.UiStrings
import org.lsposed.manager.ui.component.WearActionMenuItem
import org.lsposed.manager.ui.navigation.WearRoute
import org.lsposed.manager.ui.viewmodel.ManagerActions

internal fun moduleCommands(
    module: ModuleEntry,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    s: UiStrings,
    navigate: (WearRoute) -> Unit,
): List<WearActionMenuItem> = buildList {
    if (module.launchable) {
        add(
            WearActionMenuItem(
                "settings",
                s(R.string.ui_module_settings),
                Icons.Rounded.Settings,
                { actions.packageAction(module.key, PackageAction.LAUNCH) },
                enabled = state.canManage,
            ),
        )
    }
    add(
        WearActionMenuItem(
            "other-app",
            s(R.string.ui_other_app),
            Icons.Rounded.Apps,
            { actions.packageAction(module.key, PackageAction.OTHER_APP) },
            enabled = state.canManage,
        ),
    )
    add(
        WearActionMenuItem(
            "repository",
            s(R.string.ui_repository),
            Icons.Rounded.Cloud,
            { navigate(WearRoute.RepositoryDetail(module.packageName)) },
        ),
    )
    add(
        WearActionMenuItem(
            "info",
            s(R.string.ui_app_details),
            Icons.Rounded.Info,
            { actions.packageAction(module.key, PackageAction.SETTINGS) },
            enabled = state.canManage,
        ),
    )
    add(
        WearActionMenuItem(
            "reset-request",
            s(R.string.ui_reset_scope_request),
            Icons.Rounded.LockReset,
            {
                services.confirm(
                    s(R.string.ui_reset_scope_request),
                    s(R.string.ui_reset_scope_request_consequence),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                ) {
                    actions.resetScopeRequestBlock(module)
                }
            },
            enabled = state.canManage,
        ),
    )
    add(
        WearActionMenuItem(
            "compile",
            s(R.string.ui_compile),
            Icons.Rounded.Build,
            {
                services.confirm(
                    s(R.string.ui_compile),
                    s(R.string.ui_compile_consequence),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                ) {
                    actions.packageAction(module.key, PackageAction.COMPILE)
                }
            },
            enabled = state.canManage,
        ),
    )
    state.users.filter { it.id != module.userId && it.id !in module.availableUsers }.forEach { user ->
        add(
            WearActionMenuItem(
                "install:${user.id}",
                s(R.string.ui_install_for_user),
                Icons.Rounded.InstallMobile,
                {
                    services.confirm(
                        s(R.string.ui_install_for_user),
                        s(R.string.ui_install_user_text, user.name),
                        subject = "${module.label} · ${s(R.string.ui_user, user.id)}",
                    ) {
                        actions.installForUser(module, user.id)
                    }
                },
                enabled = state.canManage,
                description = s(R.string.ui_user, user.id),
            ),
        )
    }
    if (module.packageName != "android" && module.packageName != BuildConfig.APPLICATION_ID) {
        add(
            WearActionMenuItem(
                "uninstall",
                s(R.string.ui_uninstall),
                Icons.Rounded.Delete,
                {
                    services.confirm(
                        s(R.string.ui_uninstall),
                        s(R.string.ui_uninstall_consequence),
                        subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                        destructive = true,
                    ) {
                        actions.packageAction(module.key, PackageAction.UNINSTALL)
                    }
                },
                enabled = state.canManage,
                destructive = true,
            ),
        )
    }
}

internal fun appCommands(
    app: TargetApp,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    s: UiStrings,
): List<WearActionMenuItem> {
    if (app.key.packageName == "system") return emptyList()
    return buildList {
        if (app.launchable) {
            add(
                WearActionMenuItem(
                    "launch",
                    s(R.string.ui_open_app),
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    { actions.packageAction(app.key, PackageAction.LAUNCH) },
                    enabled = state.canManage,
                ),
            )
        }
        add(
            WearActionMenuItem(
                "other-app",
                s(R.string.ui_other_app),
                Icons.Rounded.Apps,
                { actions.packageAction(app.key, PackageAction.OTHER_APP) },
                enabled = state.canManage,
            ),
        )
        add(
            WearActionMenuItem(
                "info",
                s(R.string.ui_app_details),
                Icons.Rounded.Info,
                { actions.packageAction(app.key, PackageAction.SETTINGS) },
                enabled = state.canManage,
            ),
        )
        add(
            WearActionMenuItem(
                "force-stop",
                s(R.string.ui_force_stop),
                Icons.Rounded.StopCircle,
                {
                    services.confirm(
                        s(R.string.ui_force_stop),
                        s(R.string.ui_force_stop_consequence),
                        subject = "${app.label} · ${s(R.string.ui_user, app.key.userId)}",
                        destructive = true,
                    ) {
                        actions.packageAction(app.key, PackageAction.FORCE_STOP)
                    }
                },
                enabled = state.canManage,
                destructive = true,
            ),
        )
        add(
            WearActionMenuItem(
                "compile",
                s(R.string.ui_compile),
                Icons.Rounded.Build,
                {
                    services.confirm(
                        s(R.string.ui_compile),
                        s(R.string.ui_compile_consequence),
                        subject = "${app.label} · ${s(R.string.ui_user, app.key.userId)}",
                    ) {
                        actions.packageAction(app.key, PackageAction.COMPILE)
                    }
                },
                enabled = state.canManage,
            ),
        )
        val installedUsers = state.apps.filter { it.key.packageName == app.key.packageName }.map { it.key.userId }.toSet()
        state.users.filter { it.id !in installedUsers }.forEach { user ->
            add(
                WearActionMenuItem(
                    "install:${user.id}",
                    s(R.string.ui_install_for_user),
                    Icons.Rounded.InstallMobile,
                    {
                        services.confirm(
                            s(R.string.ui_install_for_user),
                            s(R.string.ui_install_user_text, user.name),
                            subject = "${app.label} · ${s(R.string.ui_user, user.id)}",
                        ) {
                            actions.installForUser(app.key, user.id)
                        }
                    },
                    enabled = state.canManage,
                    description = s(R.string.ui_user, user.id),
                ),
            )
        }
    }
}
