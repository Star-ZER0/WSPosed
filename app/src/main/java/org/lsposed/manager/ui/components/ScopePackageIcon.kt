// Adapted from BakaSU PackageIcon, InstalledPackageCache and AppModules (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ButtonDefaults
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.appiconloader.coil.AppIconFetcher
import me.zhanghai.android.appiconloader.coil.AppIconKeyer
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.TargetApp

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

    fun findFallback(key: AppKey): NormalizedScopePackage? =
        loadedFallbacks[key] as? NormalizedScopePackage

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

// The parasitic manager must not replace the host's Coil singleton.
internal object ScopeIcons {
    @Volatile
    private var loader: ImageLoader? = null

    @Volatile
    private var cachedSnapshot: Pair<List<TargetApp>, InstalledPackageCache>? = null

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

    fun imageLoader(context: Context): ImageLoader {
        loader?.let { return it }
        return synchronized(this) {
            loader?.let { return it }
            val application = context.applicationContext
            val iconSize = application.resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
            ImageLoader.Builder(application)
                .memoryCache {
                    MemoryCache.Builder(application)
                        .maxSizePercent(0.25)
                        .strongReferencesEnabled(true)
                        .build()
                }
                .components {
                    add(AppIconKeyer())
                    add(AppIconFetcher.Factory(iconSize, false, application))
                }
                .build()
                .also { loader = it }
        }
    }

    fun request(context: Context, entry: NormalizedScopePackage): ImageRequest =
        ImageRequest.Builder(context)
            .data(entry.normalized)
            .setParameter("scope", entry.cacheParameter)
            .crossfade(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
}

@Composable
internal fun ScopePackageIcon(
    app: AppKey,
    updatedAt: Long?,
    cache: InstalledPackageCache,
    context: Context = LocalContext.current,
    imageLoader: ImageLoader = ScopeIcons.imageLoader(context),
) {
    val target = if (app.packageName == "system" && app.userId == 0) ANDROID_KEY else app
    if (target.userId < 0) {
        Box(Modifier.size(ButtonDefaults.LargeIconSize))
        return
    }
    val cached = cache.find(target)
    if (cached != null && !cached.matchesTarget) {
        Box(Modifier.size(ButtonDefaults.LargeIconSize))
        return
    }
    val ready = if (cached != null && cached.iconRes != 0) {
        cached
    } else {
        cache.findFallback(target)
    }
    val resolved = if (ready != null || cache.hasFallbackResult(target)) {
        ready
    } else {
        produceState<NormalizedScopePackage?>(null, cache, target, updatedAt, cached?.originalUid, context) {
            value = withContext(Dispatchers.IO) {
                cache.load(context, target, cached?.originalUid, updatedAt)
            }
        }.value
    }
    if (resolved == null) {
        Box(Modifier.size(ButtonDefaults.LargeIconSize))
        return
    }
    AsyncImage(
        model = remember(resolved, context) { ScopeIcons.request(context, resolved) },
        imageLoader = imageLoader,
        contentDescription = null,
        modifier = Modifier.size(ButtonDefaults.LargeIconSize),
    )
}

private val ANDROID_KEY = AppKey("android", 0)
