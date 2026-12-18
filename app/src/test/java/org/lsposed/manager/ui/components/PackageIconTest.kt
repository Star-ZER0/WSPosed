package org.lsposed.manager.ui.components

import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.UserHandle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.data.TargetApp
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h220dp-notround-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PackageIconTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun blank(): Boolean {
        val image = compose.onNodeWithTag("slot").captureToImage().asAndroidBitmap()
        return (0 until image.width).all { x ->
            (0 until image.height).all { y -> image.getPixel(x, y) == android.graphics.Color.BLACK }
        }
    }

    @Test fun scopeAcceptsPublicIconsAndDropsRemovedOrMismatchedSnapshots() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val info = ApplicationInfo(activity.applicationInfo).apply {
                flags = flags or ApplicationInfo.FLAG_INSTALLED or ApplicationInfo.FLAG_SYSTEM
                icon = android.R.drawable.ic_dialog_info
            }
            val target = TargetApp(AppKey(info.packageName, 0), "Settings", system = true, applicationInfo = info)
            var snapshot by mutableStateOf(target)
            activity.setContent {
                val cache = androidx.compose.runtime.remember(snapshot) { InstalledPackageCache(listOf(snapshot)) }
                Box(Modifier.background(Color.Black).testTag("slot")) {
                    ScopePackageIcon(snapshot.key, snapshot.updatedAt, cache)
                }
            }
            compose.waitUntil(5_000) { !blank() }
            compose.runOnIdle {
                snapshot = target.copy(applicationInfo = ApplicationInfo(info).apply { uid += 100_000 })
            }
            assertTrue(blank())
            compose.runOnIdle { snapshot = target }
            compose.waitUntil(5_000) { !blank() }
            compose.runOnIdle {
                snapshot = target.copy(applicationInfo = ApplicationInfo(info).apply {
                    flags = flags and ApplicationInfo.FLAG_INSTALLED.inv()
                })
            }
            assertTrue(blank())
        }
    }

    @Test fun uncachedCatalogIconUsesTheCurrentPackageAndClearsOnChange() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            var name by mutableStateOf<String?>(activity.packageName)
            var framed by mutableStateOf(false)
            activity.setContent {
                WearManagerTheme {
                    Box(Modifier.size(34.dp).background(Color.Black).testTag("slot")) {
                        CatalogAppIcon(name, emptyMap(), 34.dp, framed)
                    }
                }
            }
            compose.waitUntil(5_000) { !blank() }
            val image = compose.onNodeWithTag("slot").captureToImage().asAndroidBitmap()
            assertEquals(activity.getColor(R.color.manager_icon_background), image.getPixel(17, 5))
            compose.runOnIdle { name = "missing.app" }
            assertTrue(blank())
            compose.runOnIdle {
                framed = true
                name = activity.packageName
            }
            compose.waitUntil(5_000) { !blank() }
            compose.runOnIdle { name = null }
            assertTrue(blank())
        }
    }

    @Test fun missingInfoUsesOnlyTheRequestedProfile() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val profile = ApplicationInfo(activity.applicationInfo).apply {
                uid += 1_000_000
                flags = flags or ApplicationInfo.FLAG_INSTALLED
            }
            val uid = profile.uid
            val launcher = requireNotNull(activity.getSystemService(LauncherApps::class.java))
            shadowOf(launcher).addApplicationInfo(UserHandle.getUserHandleForUid(uid), profile.packageName, profile)
            var key by mutableStateOf(AppKey(profile.packageName, 10))
            activity.setContent {
                WearManagerTheme {
                    Box(Modifier.size(34.dp).background(Color.Black).testTag("slot")) {
                        PackageIcon(key, null, 34.dp)
                    }
                }
            }
            compose.waitUntil(5_000) { !blank() }
            assertEquals(uid, profile.uid)
            compose.runOnIdle { key = key.copy(userId = 11) }
            assertTrue(blank())
        }
    }

    @Test fun scopeResolvesIncompleteProfileIconsAndKeepsTheSlotAcrossUpdates() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val profile = ApplicationInfo(activity.applicationInfo).apply {
                uid += 1_000_000
                flags = flags or ApplicationInfo.FLAG_INSTALLED
            }
            val launcher = requireNotNull(activity.getSystemService(LauncherApps::class.java))
            shadowOf(launcher).addApplicationInfo(UserHandle.getUserHandleForUid(profile.uid), profile.packageName, profile)
            val key = AppKey(profile.packageName, 10)
            var info by mutableStateOf<ApplicationInfo?>(ApplicationInfo(profile).apply { icon = 0 })
            var updatedAt by mutableStateOf(1L)
            activity.setContent {
                WearManagerTheme {
                    Row(Modifier.background(Color.Black).testTag("slot")) {
                        PackageIcon(key, info, 34.dp, scopeUpdatedAt = updatedAt)
                        Box(Modifier.size(8.dp).testTag("label"))
                    }
                }
            }
            fun labelStart() = compose.onNodeWithTag("label").fetchSemanticsNode().boundsInRoot.left
            compose.waitUntil(5_000) { !blank() }
            assertEquals(34f, labelStart(), 0f)
            compose.runOnIdle { info = activity.applicationInfo }
            assertTrue(blank())
            assertEquals(34f, labelStart(), 0f)
            compose.runOnIdle { info = null }
            compose.waitUntil(5_000) { !blank() }
            compose.runOnIdle {
                profile.icon = 0
                updatedAt++
            }
            assertTrue(blank())
            assertEquals(34f, labelStart(), 0f)
        }
    }

    @Test fun uninstalledModuleLeavesTheSlotBlank() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val info = ApplicationInfo(activity.applicationInfo).apply { flags = flags or ApplicationInfo.FLAG_INSTALLED }
            val own = ModuleEntry(activity.packageName, "Module", "1", 1, 0, true, false, applicationInfo = info)
            val other = own.copy(userId = 10, applicationInfo = ApplicationInfo(info).apply { uid += 1_000_000 })
            var modules by mutableStateOf(listOf(own, other))
            activity.setContent {
                WearManagerTheme {
                    val icons = ManagerState(modules = modules).rememberCatalogApps()
                    Box(Modifier.size(34.dp).background(Color.Black).testTag("slot")) {
                        CatalogAppIcon(activity.packageName, icons, 34.dp)
                    }
                }
            }
            compose.waitUntil(5_000) { !blank() }
            compose.runOnIdle {
                val registered = shadowOf(activity.packageManager).getInternalMutablePackageInfo(activity.packageName)
                registered.applicationInfo!!.flags = info.flags and ApplicationInfo.FLAG_INSTALLED.inv()
                modules = listOf(other)
            }
            assertTrue(blank())
            compose.runOnIdle { modules = emptyList() }
            assertTrue(blank())
        }
    }

    @Test fun onlyDeclaredResourcesSurviveIdentityAndLoadChanges() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val own = ApplicationInfo(activity.applicationInfo).apply { flags = flags or ApplicationInfo.FLAG_INSTALLED }
            val app = AppKey(activity.packageName, own.uid / 100_000)
            var key by mutableStateOf(app)
            var info by mutableStateOf(own)
            activity.setContent {
                WearManagerTheme {
                    Box(Modifier.size(34.dp).background(Color.Black).testTag("slot")) {
                        PackageIcon(key, info, 34.dp)
                    }
                }
            }
            fun awaitIcon() {
                compose.waitUntil(5_000) {
                    val image = compose.onNodeWithTag("slot").captureToImage().asAndroidBitmap()
                    image.getPixel(17, 5) == activity.getColor(R.color.manager_icon_background)
                }
            }
            awaitIcon()
            compose.runOnIdle { info = ApplicationInfo(own).apply { icon = 0x7fffffff } }
            assertTrue(blank())
            compose.runOnIdle { info = own }
            awaitIcon()
            compose.runOnIdle { key = app.copy(userId = 10) }
            assertTrue(blank())
            compose.runOnIdle { key = app.copy(packageName = "other.app") }
            assertTrue(blank())
            compose.runOnIdle {
                key = app
                info = ApplicationInfo(own).apply { icon = android.R.drawable.sym_def_app_icon }
            }
            assertTrue(blank())
            compose.runOnIdle { info = ApplicationInfo(own).apply { icon = 0 } }
            assertTrue(blank())
            compose.runOnIdle { info = ApplicationInfo(own).apply { flags = flags and ApplicationInfo.FLAG_INSTALLED.inv() } }
            assertTrue(blank())
            compose.runOnIdle { info = own }
            awaitIcon()
            compose.runOnIdle { info = ApplicationInfo(own).apply { uid += 1_000_000 } }
            assertTrue(blank())
        }
    }
}
