// Adapted from BakaSU PackageIcon, InstalledPackageCache and AppModules (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ButtonDefaults
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.appiconloader.coil.AppIconFetcher
import me.zhanghai.android.appiconloader.coil.AppIconKeyer
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.TargetApp

// A new framework snapshot replaces the entire index, including removed packages.
internal class InstalledPackageCache(apps: List<TargetApp>) {
    private val packages = buildMap {
        for (app in apps) {
            val info = app.applicationInfo ?: continue
            put(app.key, PackageInfo().apply {
                packageName = app.key.packageName
                applicationInfo = info
                longVersionCode = app.versionCode
                firstInstallTime = app.installedAt
                lastUpdateTime = app.updatedAt
            })
        }
    }

    fun find(key: AppKey) = packages[key]

    fun load(context: Context, key: AppKey, expectedUid: Int?): PackageInfo? {
        try {
            val result = when (key.userId) {
                catalogUserId -> context.packageManager.getPackageInfo(key.packageName, 0)
                else -> PackageInfo().apply {
                    packageName = key.packageName
                    applicationInfo = context.applicationFor(key)
                    longVersionCode = packages[key]?.longVersionCode ?: 0
                }
            }
            val info = result.applicationInfo ?: return null
            if (result.packageName != key.packageName || !info.matches(key)) return null
            if (expectedUid != null && info.uid != expectedUid) return null
            return result
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
    }
}

// The parasitic manager must not replace the host's Coil singleton.
internal object ScopeIcons {
    private var loader: ImageLoader? = null

    @Synchronized
    fun imageLoader(context: Context): ImageLoader {
        loader?.let { return it }
        val application = context.applicationContext
        val iconSize = application.resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
        return ImageLoader.Builder(application).components {
            add(AppIconKeyer())
            add(AppIconFetcher.Factory(iconSize, false, application))
        }.build().also { loader = it }
    }

    fun request(context: Context, pkg: PackageInfo, updatedAt: Long?): ImageRequest {
        val original = requireNotNull(pkg.applicationInfo)
        // Match LSPosed's AppIconModelLoader: AppIconLoader resolves the package through the
        // manager's profile, so the per-user portion of the UID must not be passed to it.
        val info = ApplicationInfo(original).apply { uid %= PER_USER_RANGE }
        val normalized = PackageInfo().apply {
            packageName = pkg.packageName
            applicationInfo = info
            versionCode = pkg.versionCode
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                longVersionCode = pkg.longVersionCode
            }
        }
        val revision = "${pkg.firstInstallTime}:${pkg.lastUpdateTime}:$updatedAt"
        return ImageRequest.Builder(context)
            .data(normalized)
            .setParameter("scope", "${original.uid}:${info.sourceDir}:${info.publicSourceDir}:${info.icon}:$revision")
            .crossfade(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
    }
}

@Composable
internal fun ScopePackageIcon(app: AppKey, updatedAt: Long?, cache: InstalledPackageCache) {
    val context = LocalContext.current
    val target = when (app) {
        AppKey("system", 0) -> AppKey("android", 0)
        else -> app
    }
    Box(Modifier.size(ButtonDefaults.LargeIconSize)) {
        if (target.userId < 0) return@Box
        val cached = cache.find(target)
        val info = cached?.applicationInfo
        if (info != null && !info.matches(target)) return@Box
        key(cache, target, updatedAt, info?.uid, info?.icon, info?.sourceDir, info?.publicSourceDir, context) {
            val pkg = produceState(cached?.takeUnless { info?.icon == 0 }) {
                if (value == null) value = withContext(Dispatchers.IO) { cache.load(context, target, info?.uid) }
            }.value
            if (pkg != null) AsyncImage(
                model = remember(pkg) { ScopeIcons.request(context, pkg, updatedAt) },
                imageLoader = ScopeIcons.imageLoader(context),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.LargeIconSize),
            )
        }
    }
}
