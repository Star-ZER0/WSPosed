package org.lsposed.manager.ui.components

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.os.Process
import android.os.UserHandle
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry

class UiStrings(private val context: Context) {
    operator fun invoke(@StringRes resource: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(resource) else context.getString(resource, *args)

    fun html(@StringRes resource: Int): String =
        androidx.core.text.HtmlCompat.fromHtml(context.getString(resource), androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString()

    fun quantity(@PluralsRes resource: Int, count: Int): String =
        context.resources.getQuantityString(resource, count, count)
}

@Composable
fun uiStrings(): UiStrings {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { UiStrings(context.createConfigurationContext(configuration)) }
}

@Composable
fun Symbol(icon: ImageVector, modifier: Modifier = Modifier, description: String? = null) {
    Icon(icon, contentDescription = description, modifier = modifier.size(24.dp))
}

private const val PER_USER_RANGE = 100_000

// Repository and download routes belong to the user running the manager, not the last module row.
private val catalogUserId = Process.myUid() / PER_USER_RANGE

internal fun ManagerState.moduleApplication(module: ModuleEntry) =
    module.applicationInfo ?: apps.firstOrNull { it.key == module.key }?.applicationInfo

@Composable
internal fun ManagerState.rememberCatalogApps(): Map<String, ApplicationInfo> = remember(modules, apps) {
    buildMap {
        for (app in apps) {
            if (app.key.userId == catalogUserId) app.applicationInfo?.let { put(app.key.packageName, it) }
        }
        for (module in modules) {
            if (module.userId == catalogUserId) module.applicationInfo?.let { put(module.packageName, it) }
        }
    }
}

@Composable
internal fun CatalogAppIcon(
    packageName: String?,
    icons: Map<String, ApplicationInfo>,
    size: Dp,
    framed: Boolean = false,
) {
    val info = icons[packageName]
    val icon: @Composable () -> Unit = {
        if (packageName != null) PackageIcon(AppKey(packageName, catalogUserId), info, size, framed)
    }
    if (!framed && info == null) return icon()
    Box(Modifier.size(size)) { icon() }
}

private fun Context.applicationFor(app: AppKey): ApplicationInfo? {
    if (app.userId == catalogUserId) return packageManager.getApplicationInfo(app.packageName, 0)
    // The ordinary PackageManager only queries the calling user.
    val user = UserHandle.getUserHandleForUid(app.userId * PER_USER_RANGE)
    return getSystemService(LauncherApps::class.java)?.getApplicationInfo(app.packageName, 0, user)
}

private fun Context.loadPackageIcon(app: AppKey, info: ApplicationInfo?, px: Int): Bitmap? {
    try {
        val application = info ?: applicationFor(app) ?: return null
        if (application.packageName != app.packageName) return null
        if (application.uid < 0 || application.uid / PER_USER_RANGE != app.userId) return null
        val resource = application.icon
        if (resource == 0 || application.flags and ApplicationInfo.FLAG_INSTALLED == 0) return null
        val resources = packageManager.getResourcesForApplication(application)
        if (resources.getResourcePackageName(resource) != app.packageName) return null
        return resources.getDrawable(resource, null).toBitmap(px, px)
    } catch (_: PackageManager.NameNotFoundException) {
        return null
    } catch (_: Resources.NotFoundException) {
        return null
    } catch (_: SecurityException) {
        return null
    }
}

@Composable
internal fun PackageIcon(
    app: AppKey,
    info: ApplicationInfo?,
    size: Dp,
    framed: Boolean = false,
) {
    if (app.packageName.isBlank() || app.userId < 0) return
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    if (px == 0) return
    // Restart the state itself: restarting only the producer keeps its last bitmap until IO finishes.
    val image = key(
        app, info, info?.uid, info?.sourceDir, info?.publicSourceDir, info?.icon, info?.flags,
        px, context, LocalConfiguration.current,
    ) {
        // Keep the list anchor stable while an uncached header icon is being resolved.
        val pending = remember { mutableStateOf(info == null && !framed) }
        val bitmap = produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.IO) { context.loadPackageIcon(app, info, px) }
            pending.value = false
        }
        if (pending.value) Spacer(Modifier.size(size))
        bitmap.value
    } ?: return
    if (!framed) {
        Image(image.asImageBitmap(), null, Modifier.size(size))
        return
    }
    // BakaSU Wear CatalogModuleIcon (GPL-3.0), only for an actual application image.
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(size * (18f / 52f))),
        contentAlignment = Alignment.Center,
    ) {
        Image(image.asImageBitmap(), null, Modifier.size(size * 0.8f), contentScale = ContentScale.Fit)
    }
}

internal val WearRowShape = RoundedCornerShape(24.dp)

fun readableBytes(value: Long): String = when {
    value <= 0 -> ""
    value < 1024 -> "$value B"
    value < 1024 * 1024 -> "${value / 1024} KB"
    else -> "${value / (1024 * 1024)} MB"
}
