package org.lsposed.manager.ui.component

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process
import android.os.UserHandle
import android.util.LruCache
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.appiconloader.AppIconLoader
import org.lsposed.manager.data.download.DownloadRepository
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.data.model.ModuleEntry
import org.lsposed.manager.ui.component.markdown.DocumentImageFrame
import org.lsposed.manager.ui.component.markdown.decodeDocumentImage
class UiStrings(private val context: Context) {
    operator fun invoke(@StringRes resource: Int, vararg args: Any): String = if (args.isEmpty()) context.getString(resource) else context.getString(resource, *args)

    fun html(@StringRes resource: Int): String = androidx.core.text.HtmlCompat.fromHtml(context.getString(resource), androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString()

    fun quantity(@PluralsRes resource: Int, count: Int): String = context.resources.getQuantityString(resource, count, count)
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

internal const val PER_USER_RANGE = 100_000

// Repository and download routes belong to the user running the manager, not the last module row.
internal val catalogUserId = Process.myUid() / PER_USER_RANGE

internal fun ManagerState.moduleApplication(module: ModuleEntry) = module.applicationInfo ?: apps.firstOrNull { it.key == module.key }?.applicationInfo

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

@Composable
internal fun RepositoryModuleIcon(
    packageName: String,
    icons: Map<String, ApplicationInfo>,
    size: Dp,
    remoteUrl: String = "",
) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        PackageIcon(AppKey(packageName, catalogUserId), icons[packageName], size) {
            if (remoteUrl.isNotBlank()) {
                RemoteImage(remoteUrl, null, size)
                return@PackageIcon
            }
            // BakaSU WearCatalogModuleIcon (GPL-3.0): same tile for pending and absent packages.
            val colors = MaterialTheme.colorScheme
            Box(
                Modifier.size(size).background(colors.primaryContainer, RoundedCornerShape(size * (18f / 52f))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Extension, null, Modifier.size(size * 0.55f), tint = colors.onPrimaryContainer)
            }
        }
    }
}

private object RemoteImageCache {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cache = object : LruCache<String, ImageBitmap>((maxMemoryKb / 24).coerceAtLeast(1024)) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun get(url: String): ImageBitmap? = cache.get(url)

    fun put(url: String, bitmap: ImageBitmap) {
        cache.put(url, bitmap)
    }
}

@Composable
internal fun RemoteImage(
    url: String,
    description: String?,
    size: Dp,
    circle: Boolean = false,
    fallbackIcon: ImageVector = Icons.Rounded.Extension,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val shape = if (circle) CircleShape else RoundedCornerShape(size * (18f / 52f))
    val cached = RemoteImageCache.get(url)
    val initiallyCached = remember(url) { cached != null }
    val (loaded, image) = if (cached != null) {
        true to cached
    } else {
        produceState<Pair<Boolean, ImageBitmap?>>(false to null, url, context) {
            val bitmap = withContext(Dispatchers.IO) {
                val repo = (context.applicationContext as? Application)?.let { DownloadRepository.get(it).repository }
                    ?: return@withContext null
                try {
                    val bytes = repo.documentImage(url)
                    (decodeDocumentImage(bytes) as? DocumentImageFrame.Raster)?.bitmap?.also {
                        RemoteImageCache.put(url, it)
                    }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            value = true to bitmap
        }.value
    }
    val imageAlpha by animateFloatAsState(
        targetValue = if (image != null) 1f else 0f,
        animationSpec = if (initiallyCached || reduceMotion) snap() else tween(IconFadeMillis),
        label = "remote-icon-fade",
    )
    Box(Modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        if (imageAlpha < 1f) {
            Box(
                Modifier.size(size)
                    .graphicsLayer { alpha = 1f - imageAlpha }
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (loaded && image == null) {
                    Icon(fallbackIcon, null, Modifier.size(size * 0.55f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = description,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).graphicsLayer { alpha = imageAlpha },
            )
        }
    }
}

private val iconPackageName = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")

internal fun Context.applicationFor(app: AppKey): ApplicationInfo? {
    val lookup = app.iconLookupKey()
    if (lookup.userId == catalogUserId) return packageManager.getApplicationInfo(lookup.packageName, 0)
    // The ordinary PackageManager only queries the calling user.
    val user = UserHandle.getUserHandleForUid(lookup.userId * PER_USER_RANGE)
    return getSystemService(LauncherApps::class.java)?.getApplicationInfo(lookup.packageName, 0, user)
}

private fun AppKey.iconLookupKey(): AppKey = if (packageName == "system" && userId == 0) copy(packageName = "android") else this

private fun ApplicationInfo.forIcon(app: AppKey): ApplicationInfo = ApplicationInfo(this).apply {
    if (app.packageName == "system" && app.userId == 0) packageName = "android"
}

internal fun ApplicationInfo.matches(app: AppKey): Boolean = packageName == app.packageName && uid >= 0 && uid / PER_USER_RANGE == app.userId &&
    flags and ApplicationInfo.FLAG_INSTALLED != 0

private object PackageIconLoaders {
    private val loaders = ConcurrentHashMap<Int, AppIconLoader>()
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cache = object : LruCache<String, ImageBitmap>((maxMemoryKb / 16).coerceAtLeast(2048)) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun get(context: Context, px: Int): AppIconLoader = loaders.getOrPut(px) { AppIconLoader(px, false, context.applicationContext) }

    fun getCached(key: String): ImageBitmap? = cache.get(key)

    fun putCached(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

private fun Context.loadPackageIcon(app: AppKey, info: ApplicationInfo?, px: Int, scope: Boolean): Bitmap? {
    try {
        val lookup = app.iconLookupKey()
        if (info != null) {
            val iconInfo = info.forIcon(app)
            if (!iconInfo.matches(lookup)) return null
            if (!scope) {
                return runCatching {
                    PackageIconLoaders.get(this, px).loadIcon(iconInfo.apply { uid %= PER_USER_RANGE })
                }.getOrNull()
            }
        }
        // A scope snapshot can predate the installed APK or omit its icon resource.
        val current = applicationFor(lookup) ?: return null
        if (!current.matches(lookup) || (info != null && current.uid != info.uid)) return null
        return PackageIconLoaders.get(this, px).loadIcon(ApplicationInfo(current).apply { uid %= PER_USER_RANGE })
    } catch (_: PackageManager.NameNotFoundException) {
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
    scopeUpdatedAt: Long? = null,
    placeholder: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val uiMode = LocalConfiguration.current.uiMode
    val reduceMotion = LocalReduceMotion.current
    val placeholderShape = RoundedCornerShape(size * (18f / 52f))
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val validPackage = app.packageName == "system" && app.userId == 0 || iconPackageName.matches(app.packageName)
        if (app.userId < 0 || px == 0 || !validPackage) {
            if (placeholder != null) {
                placeholder()
            } else {
                Box(
                    Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, placeholderShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Extension, null, Modifier.size(size * 0.55f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return@Box
        }
        val cacheKey = remember(
            app, scopeUpdatedAt, info?.packageName, info?.uid, info?.sourceDir,
            info?.publicSourceDir, info?.icon, info?.flags, px, uiMode,
        ) {
            "${app.packageName}:${app.userId}:$scopeUpdatedAt:${info?.uid}:${info?.sourceDir}:${info?.publicSourceDir}:${info?.icon}:${info?.flags}:$px:$uiMode"
        }
        val cached = PackageIconLoaders.getCached(cacheKey)
        val initiallyCached = remember(cacheKey) { cached != null }
        val (loaded, image) = if (cached != null) {
            true to cached
        } else {
            produceState<Pair<Boolean, ImageBitmap?>>(false to null, cacheKey, context) {
                val bitmap = withContext(Dispatchers.IO) {
                    context.loadPackageIcon(app, info, px, scopeUpdatedAt != null)?.let { bmp ->
                        bmp.prepareToDraw()
                        bmp.asImageBitmap().also { PackageIconLoaders.putCached(cacheKey, it) }
                    }
                }
                value = true to bitmap
            }.value
        }
        val imageAlpha by animateFloatAsState(
            targetValue = if (image != null) 1f else 0f,
            animationSpec = if (initiallyCached || reduceMotion) snap() else tween(IconFadeMillis),
            label = "package-icon-fade",
        )
        if (imageAlpha < 1f) {
            Box(
                Modifier.size(size).graphicsLayer { alpha = 1f - imageAlpha },
                contentAlignment = Alignment.Center,
            ) {
                if (placeholder != null) {
                    placeholder()
                } else {
                    Box(
                        Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, placeholderShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loaded && image == null) {
                            Icon(
                                Icons.Rounded.Extension,
                                null,
                                Modifier.size(size * 0.55f),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (image == null) return@Box
        if (!framed) {
            Image(image, null, Modifier.size(size).graphicsLayer { alpha = imageAlpha })
            return@Box
        }
        // BakaSU Wear CatalogModuleIcon (GPL-3.0), only for an actual application image.
        Box(
            Modifier.size(size)
                .graphicsLayer { alpha = imageAlpha }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, placeholderShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(image, null, Modifier.size(size * 0.8f), contentScale = ContentScale.Fit)
        }
    }
}

internal val WearRowShape = RoundedCornerShape(24.dp)

fun readableBytes(value: Long): String = when {
    value <= 0 -> ""
    value < 1024 -> "$value B"
    value < 1024 * 1024 -> "${value / 1024} KB"
    else -> "${value / (1024 * 1024)} MB"
}
