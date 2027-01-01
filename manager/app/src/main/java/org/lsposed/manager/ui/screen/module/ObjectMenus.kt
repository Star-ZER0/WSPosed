package org.lsposed.manager.ui.screen.module

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.StopCircle
import org.lsposed.manager.BuildConfig
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.data.model.PackageAction
import org.lsposed.manager.data.model.TargetApp
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.component.UiStrings
import org.lsposed.manager.ui.component.WearMenuCommand
import org.lsposed.manager.ui.navigation.Destination
import org.lsposed.manager.ui.viewmodel.ManagerActions

internal fun moduleCommands(
    module: ModuleEntry,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    s: UiStrings,
    navigate: (Destination) -> Unit,
): List<WearMenuCommand> = buildList {
    add(
        WearMenuCommand(
            "repository",
            s(R.string.ui_repository),
            Icons.Rounded.Cloud,
            { navigate(Destination("repo_detail", module.packageName)) },
        ),
    )
    add(
        WearMenuCommand(
            "info",
            s(R.string.ui_app_details),
            Icons.Rounded.Info,
            { actions.packageAction(module.key, PackageAction.SETTINGS) },
            state.canManage,
        ),
    )
    add(
        WearMenuCommand("compile", s(R.string.ui_compile), Icons.Rounded.Build, {
            services.confirm(
                s(R.string.ui_compile),
                s(R.string.ui_compile_consequence),
                subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
            ) {
                actions.packageAction(module.key, PackageAction.COMPILE)
            }
        }, state.canManage),
    )
    state.users.filter { it.id != module.userId && it.id !in module.availableUsers }.forEach { user ->
        add(
            WearMenuCommand("install:${user.id}", s(R.string.ui_install_for_user), Icons.Rounded.InstallMobile, {
                services.confirm(
                    s(R.string.ui_install_for_user),
                    s(R.string.ui_install_user_text, user.name),
                    subject = "${module.label} · ${s(R.string.ui_user, user.id)}",
                ) {
                    actions.installForUser(module, user.id)
                }
            }, state.canManage, description = s(R.string.ui_user, user.id)),
        )
    }
    if (module.packageName != "android" && module.packageName != BuildConfig.APPLICATION_ID) {
        add(
            WearMenuCommand("uninstall", s(R.string.ui_uninstall), Icons.Rounded.Delete, {
                services.confirm(
                    s(R.string.ui_uninstall),
                    s(R.string.ui_uninstall_consequence),
                    subject = "${module.label} · ${s(R.string.ui_user, module.userId)}",
                    destructive = true,
                ) {
                    actions.packageAction(module.key, PackageAction.UNINSTALL)
                }
            }, state.canManage),
        )
    }
}

internal fun appCommands(
    app: TargetApp,
    state: ManagerState,
    actions: ManagerActions,
    services: UiServices,
    s: UiStrings,
): List<WearMenuCommand> {
    if (app.key.packageName == "system") return emptyList()
    return buildList {
        if (app.launchable) {
            add(
                WearMenuCommand(
                    "launch",
                    s(R.string.ui_open_app),
                    Icons.AutoMirrored.Rounded.OpenInNew,
                    { actions.packageAction(app.key, PackageAction.LAUNCH) },
                    state.canManage,
                ),
            )
        }
        add(
            WearMenuCommand("force-stop", s(R.string.ui_force_stop), Icons.Rounded.StopCircle, {
                services.confirm(
                    s(R.string.ui_force_stop),
                    s(R.string.ui_force_stop_consequence),
                    subject = "${app.label} · ${s(R.string.ui_user, app.key.userId)}",
                    destructive = true,
                ) {
                    actions.packageAction(app.key, PackageAction.FORCE_STOP)
                }
            }, state.canManage),
        )
        add(
            WearMenuCommand("compile", s(R.string.ui_compile), Icons.Rounded.Build, {
                services.confirm(
                    s(R.string.ui_compile),
                    s(R.string.ui_compile_consequence),
                    subject = "${app.label} · ${s(R.string.ui_user, app.key.userId)}",
                ) {
                    actions.packageAction(app.key, PackageAction.COMPILE)
                }
            }, state.canManage),
        )
        val installedUsers = state.apps.filter { it.key.packageName == app.key.packageName }.map { it.key.userId }.toSet()
        state.users.filter { it.id !in installedUsers }.forEach { user ->
            add(
                WearMenuCommand("install:${user.id}", s(R.string.ui_install_for_user), Icons.Rounded.InstallMobile, {
                    services.confirm(
                        s(R.string.ui_install_for_user),
                        s(R.string.ui_install_user_text, user.name),
                        subject = "${app.label} · ${s(R.string.ui_user, user.id)}",
                    ) {
                        actions.installForUser(app.key, user.id)
                    }
                }, state.canManage, description = s(R.string.ui_user, user.id)),
            )
        }
    }
}
