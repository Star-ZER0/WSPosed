// Adapted from BakaSU PackageIcon, InstalledPackageCache and AppModules (GPL-3.0), Hanhan_awa,
// and PianoEthan/Orbit UserAvatar crossfade loading (GPL-3.0).
package org.lsposed.manager.ui.component

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.appiconloader.AppIconLoader
import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.TargetApp

internal const val IconFadeMillis = 200

internal class NormalizedScopePackage(
    val normalized: PackageInfo,
    val originalUid: Int,
    val iconRes: Int,
    val cacheParameter: String,
    val matchesTarget: Boolean,
)

// A new framework snapshot replaces the entire index, including removed packages.
internal class InstalledPackageCache(apps: List<TargetApp>) {
    private val packages: Map<AppKey, NormalizedScopePackage> = buildMap(apps.size) {
        for (app in apps) {
            val info = app.applicationInfo ?: continue
            val normalized = normalizePackage(
                packageName = app.key.packageName,
                original = info,
                longVersionCode = app.versionCode,
                firstInstallTime = app.installedAt,
                lastUpdateTime = app.updatedAt,
                updatedAt = app.updatedAt,
                matchesTarget = info.matches(app.key),
            )
            put(app.key, normalized)
        }
    }

    // Cache fallback lookups (including negative hits) so scrolling back never re-queries PackageManager.
    private val loadedFallbacks = ConcurrentHashMap<AppKey, Any>()

    fun find(key: AppKey): NormalizedScopePackage? = packages[key]

    fun findFallback(key: AppKey): NormalizedScopePackage? = loadedFallbacks[key] as? NormalizedScopePackage

    fun hasFallbackResult(key: AppKey): Boolean = loadedFallbacks.containsKey(key)

    fun load(context: Context, key: AppKey, expectedUid: Int?, updatedAt: Long?): NormalizedScopePackage? {
        loadedFallbacks[key]?.let { return it as? NormalizedScopePackage }
        val loaded = loadUncached(context, key, expectedUid, updatedAt)
        loadedFallbacks[key] = loaded ?: MISSING
        return loaded
    }

    private fun loadUncached(
        context: Context,
        key: AppKey,
        expectedUid: Int?,
        updatedAt: Long?,
    ): NormalizedScopePackage? {
        try {
            val result = when (key.userId) {
                catalogUserId -> context.packageManager.getPackageInfo(key.packageName, 0)

                else -> PackageInfo().apply {
                    packageName = key.packageName
                    applicationInfo = context.applicationFor(key)
                    longVersionCode = packages[key]?.normalized?.longVersionCode ?: 0
                }
            }
            val info = result.applicationInfo ?: return null
            if (result.packageName != key.packageName || !info.matches(key)) return null
            if (expectedUid != null && info.uid != expectedUid) return null
            return normalizePackage(
                packageName = result.packageName,
                original = info,
                longVersionCode = result.longVersionCode,
                firstInstallTime = result.firstInstallTime,
                lastUpdateTime = result.lastUpdateTime,
                updatedAt = updatedAt,
                matchesTarget = true,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
    }

    private companion object {
        private val MISSING = Any()

        private fun normalizePackage(
            packageName: String,
            original: ApplicationInfo,
            longVersionCode: Long,
            firstInstallTime: Long,
            lastUpdateTime: Long,
            updatedAt: Long?,
            matchesTarget: Boolean,
        ): NormalizedScopePackage {
            // Match LSPosed's AppIconModelLoader: AppIconLoader resolves the package through the
            // manager's profile, so the per-user portion of the UID must not be passed to it.
            val info = ApplicationInfo(original).apply { uid %= PER_USER_RANGE }
            val normalized = PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = info
                this.longVersionCode = longVersionCode
            }
            val revision = "$firstInstallTime:$lastUpdateTime:$updatedAt"
            val cacheParameter = "${original.uid}:${info.sourceDir}:${info.publicSourceDir}:${info.icon}:$revision"
            return NormalizedScopePackage(
                normalized = normalized,
                originalUid = original.uid,
                iconRes = info.icon,
                cacheParameter = cacheParameter,
                matchesTarget = matchesTarget,
            )
        }
    }
}

internal object ScopeIcons {
    @Volatile
    private var iconLoader: AppIconLoader? = null

    @Volatile
    private var cachedSnapshot: Pair<List<TargetApp>, InstalledPackageCache>? = null

    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val bitmapCache = object : LruCache<String, ImageBitmap>((maxMemoryKb / 12).coerceAtLeast(3072)) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun packageCache(apps: List<TargetApp>): InstalledPackageCache {
        cachedSnapshot?.let { (source, cache) ->
            if (source === apps) return cache
        }
        return synchronized(this) {
            cachedSnapshot?.let { (source, cache) ->
                if (source === apps) return cache
            }
            InstalledPackageCache(apps).also { cachedSnapshot = apps to it }
        }
    }

    private fun loader(context: Context): AppIconLoader {
        iconLoader?.let { return it }
        return synchronized(this) {
            iconLoader?.let { return it }
            val application = context.applicationContext
            val iconSize = application.resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
            AppIconLoader(iconSize, false, application).also { iconLoader = it }
        }
    }

    fun getCached(entry: NormalizedScopePackage): ImageBitmap? = bitmapCache.get(entry.cacheParameter)

    fun loadBitmap(context: Context, entry: NormalizedScopePackage): ImageBitmap? {
        bitmapCache.get(entry.cacheParameter)?.let { return it }
        val info = entry.normalized.applicationInfo ?: return null
        val bitmap = runCatching { loader(context).loadIcon(info) }.getOrNull() ?: return null
        bitmap.prepareToDraw()
        return bitmap.asImageBitmap().also { bitmapCache.put(entry.cacheParameter, it) }
    }
}

@Composable
internal fun ScopePackageIcon(
    app: AppKey,
    updatedAt: Long?,
    cache: InstalledPackageCache,
    context: Context = LocalContext.current,
) {
    val size = ButtonDefaults.LargeIconSize
    val placeholderShape = RoundedCornerShape(size * (18f / 52f))
    val reduceMotion = LocalReduceMotion.current
    val target = if (app.packageName == "system" && app.userId == 0) ANDROID_KEY else app
    if (target.userId < 0) {
        IconPlaceholderTile(size, placeholderShape, showFallback = true)
        return
    }
    val cached = cache.find(target)
    if (cached != null && !cached.matchesTarget) {
        IconPlaceholderTile(size, placeholderShape, showFallback = true)
        return
    }
    val ready = if (cached != null && cached.iconRes != 0) {
        cached
    } else {
        cache.findFallback(target)
    }
    val hasResolved = ready != null || cache.hasFallbackResult(target)
    val (finishedLookup, resolved) = if (hasResolved) {
        true to ready
    } else {
        produceState<Pair<Boolean, NormalizedScopePackage?>>(false to null, cache, target, updatedAt, cached?.originalUid, context) {
            val loaded = withContext(Dispatchers.IO) {
                cache.load(context, target, cached?.originalUid, updatedAt)
            }
            value = true to loaded
        }.value
    }
    val cachedBitmap = resolved?.let(ScopeIcons::getCached)
    val initiallyCached = remember(resolved?.cacheParameter) { cachedBitmap != null }
    val (finishedBitmap, bitmap) = when {
        resolved == null -> finishedLookup to null

        cachedBitmap != null -> true to cachedBitmap

        else -> produceState<Pair<Boolean, ImageBitmap?>>(false to null, resolved.cacheParameter, context) {
            val loaded = withContext(Dispatchers.IO) { ScopeIcons.loadBitmap(context, resolved) }
            value = true to loaded
        }.value
    }
    val imageAlpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = if (initiallyCached || reduceMotion) snap() else tween(IconFadeMillis),
        label = "scope-icon-fade",
    )
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (imageAlpha < 1f) {
            IconPlaceholderTile(
                size = size,
                shape = placeholderShape,
                showFallback = finishedBitmap && bitmap == null,
                modifier = Modifier.graphicsLayer { alpha = 1f - imageAlpha },
            )
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size).graphicsLayer { alpha = imageAlpha },
            )
        }
    }
}

@Composable
private fun IconPlaceholderTile(
    size: Dp,
    shape: RoundedCornerShape,
    showFallback: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (showFallback) {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                modifier = Modifier.size(size * 0.55f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val ANDROID_KEY = AppKey("android", 0)
