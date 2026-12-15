package org.lsposed.manager.protocol

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.os.IBinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.SettingKey
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ManagerClientWireTest {
    @Test
    fun statusAndSettingsUseReadOnlyTransactionsAndSeparateConfiguredFromRunningProtection() {
        val service = Fake7954Service()
        val client = ManagerClient(service)
        for (bits in 0..3) {
            service.protectionFlags = bits
            val status = client.status()
            assertTrue(status.supported)
            assertEquals(7954, status.versionCode)
            assertEquals(102, status.apiVersion)
            assertEquals(bits and 1 != 0, status.apiProtectionConfigured)
            assertEquals(bits and 2 != 0, status.apiProtectionRunning)
            val settings = client.settings()
            assertEquals(bits and 1 != 0, settings[SettingKey.API_CALL_PROTECTION])
            assertFalse(settings[SettingKey.VERBOSE_LOG])
            assertTrue(settings[SettingKey.STATUS_NOTIFICATION])
            assertTrue(settings[SettingKey.HOOK_DEBUG])
            assertFalse(settings[SettingKey.LOG_TO_DAEMON])
            assertTrue(settings[SettingKey.DEVELOPER_MODE])
            assertFalse(settings[SettingKey.DISABLE_SAFE_MODE])
        }
        assertEquals(
            setOf(19, 20, 21, 43, 30, 45, 9, 67, 50, 12, 48, 58, 64, 68, 70),
            service.calls.toSet(),
        )
        assertFalse("51 is a destructive action, never a status getter", 51 in service.calls)
    }

    @Test
    fun mutationsRequireBothExactBuildAndExactApiBeforeSendingAnyRequest() {
        for ((version, api) in listOf(7920 to 102, 7921 to 101, 7922 to 102, 7953 to 102, 7954 to 101, 7955 to 102, 7970 to 102, 7971 to 101, 7972 to 102)) {
            val service = Fake7954Service(version, api)
            val client = ManagerClient(service)
            assertThrows(IllegalStateException::class.java) { client.setModuleEnabled(AppKey("example.module", 10), true) }
            assertFalse(client.status().supported)
            assertThrows(IllegalStateException::class.java) { client.setSetting(SettingKey.HOOK_DEBUG, true) }
            assertThrows(IllegalStateException::class.java) { client.disableAllModules() }
            assertThrows(IllegalStateException::class.java) { client.registerForChanges() }
            assertEquals(listOf(19, 20, 21), service.calls)
        }
    }

    @Test
    fun verifiedBuildsUseTheSameStatusSettingsAndModuleWireLayout() {
        for (version in listOf(7921, 7954, 7971)) {
        val service = Fake7954Service(version = version) { code, data, reply, _ ->
            assertEquals(54, code)
            assertEquals(-1, data.readInt())
            assertEquals(0, data.dataAvail())
            requireNotNull(reply).writeNoException()
            reply.writeInt(1)
            reply.writeInt(1)
            reply.writeInt(1)
            reply.moduleItem("example.module")
            true
        }
        val client = ManagerClient(service)
        assertTrue(client.status().supported)
        assertEquals(version, client.status().versionCode)
        assertTrue(client.settings()[SettingKey.STATUS_NOTIFICATION])
        assertEquals("example.module", client.modules().single().packageName)
        }
    }

    @Test
    fun enablePackageInfoAndModuleInventoryUseTheirDistinctArgumentOrders() {
        val moduleUsers = mutableListOf<Int>()
        val enabled = mutableListOf<Int>()
        val service = Fake7954Service { code, data, reply, flags ->
            assertEquals(0, flags)
            requireNotNull(reply).writeNoException()
            when (code) {
                5 -> {
                    assertEquals("example.module", data.readString())
                    assertEquals(10, data.readInt())
                    enabled += data.readInt()
                    assertEquals(0, data.dataAvail())
                    reply.writeInt(1)
                }
                54 -> {
                    moduleUsers += data.readInt()
                    assertEquals("54 takes only userId", 0, data.dataAvail())
                    reply.writeInt(1)
                    reply.writeInt(1)
                    reply.writeInt(1)
                    reply.moduleItem("example.module")
                }
                23 -> {
                    assertEquals("example.module", data.readString())
                    assertEquals(0x80, data.readInt()) // GET_META_DATA, before userId
                    assertEquals(10, data.readInt())
                    assertEquals(0, data.dataAvail())
                    reply.writeInt(1) // typed PackageInfo: no class-name string here
                    PackageInfo().apply { packageName = "example.module" }.writeToParcel(reply, 0)
                }
                else -> error("Unexpected transaction $code")
            }
            true
        }
        val client = ManagerClient(service)
        client.status()
        assertTrue(client.setModuleEnabled(AppKey("example.module", 10), true))
        assertTrue(client.setModuleEnabled(AppKey("example.module", 10), false))
        assertEquals(listOf(1, 0), enabled)
        assertEquals("example.module", client.modules().single().packageName)
        assertEquals("example.module", client.modules(10).single().packageName)
        assertEquals(listOf(-1, 10), moduleUsers)
        assertEquals("example.module", client.packageInfo(AppKey("example.module", 10))?.packageName)
    }

    @Test
    fun scopeRebootAndActivityRequestsMatchDaemonReadsWithoutExtraArguments() {
        var queryCount = 0
        var started = false
        var rebooted = false
        val service = Fake7954Service { code, data, reply, flags ->
            assertEquals(0, flags)
            requireNotNull(reply).writeNoException()
            when (code) {
                7 -> {
                    assertEquals("example.module", data.readString())
                    assertEquals(2, data.readInt())
                    assertEquals("system" to 0, data.readApplicationRequest())
                    assertEquals("example.target" to 10, data.readApplicationRequest())
                    reply.writeInt(0) // ensure the client actually reads the daemon's boolean
                }
                66 -> {
                    assertEquals("example.module", data.readString())
                    assertEquals(1, data.readInt()) // additions before removals
                    assertEquals("system" to 0, data.readApplicationRequest())
                    assertEquals(1, data.readInt())
                    assertEquals("example.target" to 10, data.readApplicationRequest())
                    reply.writeInt(1)
                }
                25 -> rebooted = true // no String reason, no boolean, no typed object
                32 -> {
                    assertEquals(1, data.readInt())
                    val intent = Intent.CREATOR.createFromParcel(data)
                    assertEquals(Intent.ACTION_MAIN, intent.action)
                    assertEquals("example.module", intent.`package`)
                    val expectedCategory = if (queryCount == 0) {
                        "de.robv.android.xposed.category.MODULE_SETTINGS"
                    } else Intent.CATEGORY_LAUNCHER
                    assertTrue(intent.hasCategory(expectedCategory))
                    assertEquals(0, data.readInt()) // query flags, then userId
                    assertEquals(10, data.readInt())
                    reply.writeInt(1)
                    reply.writeInt(if (queryCount == 0) 0 else 1)
                    reply.writeInt(if (queryCount == 0) 0 else 1)
                    if (queryCount++ != 0) {
                        reply.writeParcelable(ResolveInfo().apply {
                            activityInfo = ActivityInfo().apply {
                                packageName = "example.module"
                                name = "example.module.SettingsActivity"
                                applicationInfo = ApplicationInfo().apply { packageName = "example.module" }
                            }
                        }, 0)
                    }
                }
                31 -> {
                    assertEquals(1, data.readInt())
                    val intent = Intent.CREATOR.createFromParcel(data)
                    assertEquals("example.module.SettingsActivity", intent.component?.className)
                    assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
                    assertEquals(10, data.readInt())
                    reply.writeInt(0)
                    started = true
                }
                else -> error("Unexpected transaction $code")
            }
            assertEquals("Unexpected trailing arguments for $code", 0, data.dataAvail())
            true
        }
        val client = ManagerClient(service)
        client.status()
        assertFalse(client.setScope("example.module", linkedSetOf(AppKey("system", 0), AppKey("example.target", 10))))
        assertTrue(client.updateScope("example.module", setOf(AppKey("system", 0)), setOf(AppKey("example.target", 10))))
        client.reboot()
        client.launchPackage(AppKey("example.module", 10))
        assertTrue(rebooted)
        assertTrue(started)
        assertEquals(2, queryCount)
    }

    @Test
    fun callbackRegistrationAndUnregistrationReuseTheSameBinderAndAreOneWay() {
        val callbacks = mutableListOf<IBinder>()
        val registrations = mutableListOf<Int>()
        val service = Fake7954Service { code, data, reply, flags ->
            assertTrue(code == 52 || code == 53)
            assertEquals(IBinder.FLAG_ONEWAY, flags)
            assertNull(reply)
            val callback = data.readStrongBinder()
            assertNotNull(callback)
            callbacks += requireNotNull(callback)
            registrations += code
            assertEquals(0, data.dataAvail())
            true
        }
        val client = ManagerClient(service)
        client.status()
        repeat(2) {
            client.registerForChanges()
            client.registerForChanges()
            client.close()
            client.close()
        }
        assertEquals(listOf(52, 53, 52, 53), registrations)
        callbacks.forEach { assertSame(ManagerConnection.dispatchBinder, it) }
    }
}
