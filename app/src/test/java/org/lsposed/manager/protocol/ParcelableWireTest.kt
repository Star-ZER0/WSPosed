package org.lsposed.manager.protocol

import android.content.pm.PackageInfo
import android.os.BadParcelableException
import android.os.Parcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.data.AppKey
import org.lsposed.manager.data.WearUser
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ParcelableWireTest {
    @Test
    fun moduleBodyHasNoSizeHeaderAndKeepsInstalledUsersSeparateFromEnabledUsers() {
        val info = PackageInfo().apply {
            packageName = "example.module"
            versionName = "fixture-7954"
            setLongVersionCode(73L)
        }
        withWireParcel({
            moduleBody(info = info)
            moduleBody("example.legacy", minimumApi = 100, targetApi = 99)
            writeInt(0x13572468)
        }) { parcel ->
            val modern = ModuleRecord.read(parcel)
            assertEquals("example.module", modern.packageName)
            assertEquals("/data/app/example.module/base.apk", modern.apkPath)
            assertEquals(10123, modern.uid)
            assertEquals(99, modern.minimumApi)
            assertEquals(102, modern.targetApi)
            assertFalse(modern.legacy) // minimumApi < 100 does not imply legacy
            assertEquals(setOf(0, 10), modern.installedUsers)
            assertTrue(modern.staticScope)
            assertTrue(modern.autoHotReload)
            assertTrue(modern.readableLegacyPreferences)
            assertEquals("fixture-7954", modern.packageInfo?.versionName)
            assertEquals(73L, modern.packageInfo?.longVersionCode)
            assertEquals(setOf("android", "example.target"), modern.recommendedScope)
            assertTrue(ModuleRecord.read(parcel).legacy) // targetApi, even when minApi == 100
            assertEquals(0x13572468, parcel.readInt())
            assertEquals(0, parcel.dataAvail())
        }

        val service = Fake7954Service { code, data, reply, _ ->
            assertEquals(4, code)
            assertEquals(0, data.dataAvail())
            requireNotNull(reply).writeNoException()
            reply.writeInt(2) // typed UserEnabledModules list, not String[]
            for (user in listOf(0, 10)) {
                reply.writeInt(1)
                reply.sizedFixture {
                    writeInt(user)
                    writeStringList(if (user == 10) listOf("example.module") else emptyList())
                }
            }
            true
        }
        assertEquals(setOf(AppKey("example.module", 10)), ManagerClient(service).enabledModules())
    }

    @Test
    fun typedApplicationAndUserListsSkipUnknownTrailingFieldsBetweenItems() {
        val service = Fake7954Service { code, data, reply, _ ->
            requireNotNull(reply).writeNoException()
            reply.writeInt(2)
            when (code) {
                8 -> {
                    assertEquals("example.module", data.readString())
                    reply.applicationFixture("system", 0, futureTail = true)
                    reply.applicationFixture("example.target", 10)
                }
                28 -> {
                    reply.userFixture(0, "Owner", futureTail = true)
                    reply.userFixture(10, "工作用户")
                }
                else -> error("Unexpected transaction $code")
            }
            assertEquals(0, data.dataAvail())
            true
        }
        val client = ManagerClient(service)
        assertEquals(setOf(AppKey("system", 0), AppKey("example.target", 10)), client.scope("example.module"))
        assertEquals(listOf(WearUser(0, "Owner"), WearUser(10, "工作用户")), client.users())
    }

    @Test
    fun stableApplicationAndUserObjectsRejectInvalidDeclaredBoundaries() {
        for (declaredSize in listOf(-1, 3, 4, 1024, Int.MAX_VALUE)) {
            for (code in listOf(8, 28)) {
                val service = Fake7954Service { actualCode, data, reply, _ ->
                    assertEquals(code, actualCode)
                    if (code == 8) assertEquals("example.module", data.readString())
                    assertEquals(0, data.dataAvail())
                    requireNotNull(reply).writeNoException()
                    reply.writeInt(1)
                    reply.writeInt(1)
                    reply.writeInt(declaredSize)
                    if (code == 8) {
                        reply.writeString("example.target")
                        reply.writeInt(10)
                    } else {
                        reply.writeInt(10)
                        reply.writeString("Work")
                    }
                    true
                }
                val client = ManagerClient(service)
                assertThrows("code=$code size=$declaredSize", BadParcelableException::class.java) {
                    if (code == 8) client.scope("example.module") else client.users()
                }
            }
        }
    }

    @Test
    fun moduleSliceReadsInitialAndMultipleRetrieverChunksWithoutAnExceptionHeader() {
        var chunks = 0
        val retriever = emptyRequestRetriever {
            writeInt(1) // directly chunkCount, NOT writeNoException()
            moduleItem(if (chunks++ == 0) "example.second" else "example.third")
        }
        val service = Fake7954Service { code, data, reply, flags ->
            assertEquals(54, code)
            assertEquals(0, flags)
            assertEquals(-1, data.readInt())
            assertEquals(0, data.dataAvail())
            requireNotNull(reply).writeNoException()
            reply.writeInt(1)
            reply.writeInt(3)
            reply.writeInt(1)
            reply.moduleItem("example.first")
            reply.writeStrongBinder(retriever)
            true
        }
        val modules = ManagerClient(service).modules()
        assertEquals(listOf("example.first", "example.second", "example.third"), modules.map { it.packageName })
        assertEquals(2, chunks)
        assertTrue(modules.all { it.targetApi == 102 && it.installedUsers == setOf(0, 10) })
    }

    @Test
    fun slicesRejectNoProgressExcessItemsAndAnAbsentRetriever() {
        val badSlices = listOf<Parcel.() -> Unit>(
            { writeInt(1); writeInt(1); writeInt(0) }, // initial zero progress
            { writeInt(1); writeInt(1); writeInt(2) }, // chunk exceeds total
            { writeInt(1); writeInt(1); writeInt(-1) },
            {
                writeInt(1); writeInt(2); writeInt(1)
                moduleItem("example.first")
                writeStrongBinder(null)
            },
            {
                writeInt(1); writeInt(2); writeInt(1)
                moduleItem("example.first")
                writeStrongBinder(emptyRequestRetriever { writeInt(0) })
            },
            {
                writeInt(1); writeInt(2); writeInt(1)
                moduleItem("example.first")
                writeStrongBinder(emptyRequestRetriever { writeInt(2) })
            },
        )
        for ((index, fixture) in badSlices.withIndex()) {
            val service = Fake7954Service { code, data, reply, _ ->
                assertEquals(54, code)
                assertEquals(-1, data.readInt())
                assertEquals(0, data.dataAvail())
                requireNotNull(reply).writeNoException()
                reply.fixture()
                true
            }
            assertThrows("Malformed slice $index", BadParcelableException::class.java) {
                ManagerClient(service).modules()
            }
        }
    }
}
