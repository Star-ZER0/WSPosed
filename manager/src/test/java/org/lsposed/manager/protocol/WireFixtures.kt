package org.lsposed.manager.protocol

import android.content.pm.PackageInfo
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.SparseBooleanArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

/** Literal 7921/7954/7971 wire fixtures, independent of production parcel writers. */
internal const val MANAGER_DESCRIPTOR = "org.lsposed.lspd.ILSPManagerService"
internal const val MODULE_CLASS = "org.lsposed.lspd.models.ModuleInfo"

internal class Fake7954Service(
    var version: Int = 7954,
    var api: Int = 102,
    private val handle: (Int, Parcel, Parcel?, Int) -> Boolean = { _, _, _, _ -> false },
) : Binder() {
    val calls = mutableListOf<Int>()
    var protectionFlags = 2

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        data.enforceInterface(MANAGER_DESCRIPTOR)
        calls += code
        check(code != 51) { "A status/settings operation attempted to disable every module" }
        val value = when (code) {
            19 -> version
            21 -> api
            30 -> 1
            45 -> 0
            9 -> 2
            67 -> 2 // HyperOS Runtime injection status, not root availability.
            50 -> 0
            43 -> protectionFlags
            12 -> 0
            48 -> 1
            58 -> 1
            64 -> 0
            68 -> 1
            70 -> 0
            else -> null
        }
        if (value != null || code == 20) {
            assertEquals(0, flags)
            assertEquals("Unexpected getter arguments for transaction $code", 0, data.dataAvail())
            assertNotNull(reply)
            reply!!.writeNoException()
            if (code == 20) reply.writeString(if (version == 7921) "2.2.1-it" else "2.2.2") else reply.writeInt(value!!)
            return true
        }
        return handle(code, data, reply, flags)
    }
}

internal inline fun <T> withWireParcel(write: Parcel.() -> Unit, read: (Parcel) -> T): T {
    val parcel = Parcel.obtain()
    return try {
        parcel.write()
        parcel.setDataPosition(0)
        read(parcel)
    } finally {
        parcel.recycle()
    }
}

/** Smali ModuleInfo.writeToParcel: no size prefix; nested PackageInfo uses writeParcelable. */
internal fun Parcel.moduleBody(
    packageName: String = "example.module",
    minimumApi: Int = 99,
    targetApi: Int = 102,
    info: PackageInfo? = null,
) {
    writeString(packageName)
    writeString("/data/app/$packageName/base.apk")
    writeInt(10123)
    writeInt(minimumApi)
    writeInt(targetApi)
    writeByte(1.toByte())
    writeByte(1.toByte())
    writeSparseBooleanArray(SparseBooleanArray().apply {
        put(0, true)
        put(10, true)
        put(11, false)
    })
    writeByte(1.toByte())
    writeParcelable(info, 0)
    writeStringList(listOf("android", "example.target", "example.target"))
}

internal fun Parcel.moduleItem(packageName: String) {
    writeString(MODULE_CLASS)
    moduleBody(packageName)
}

/** Premeasure a separate body instead of using production writeStableObject/backpatching. */
internal fun Parcel.sizedFixture(body: Parcel.() -> Unit) {
    val payload = Parcel.obtain()
    try {
        payload.body()
        writeInt(4 + payload.dataSize())
        appendFrom(payload, 0, payload.dataSize())
    } finally {
        payload.recycle()
    }
}

internal fun Parcel.applicationFixture(packageName: String, userId: Int, futureTail: Boolean = false) {
    writeInt(1) // typed-list item presence, not a Parcelable class name
    sizedFixture {
        writeString(packageName)
        writeInt(userId)
        if (futureTail) writeLong(0x1122334455667788L)
    }
}

internal fun Parcel.userFixture(userId: Int, name: String, futureTail: Boolean = false) {
    writeInt(1)
    sizedFixture {
        writeInt(userId)
        writeString(name)
        if (futureTail) writeString("future field")
    }
}

internal fun Parcel.readApplicationRequest(): Pair<String?, Int> {
    assertEquals(1, readInt())
    val start = dataPosition()
    val size = readInt()
    val value = readString() to readInt()
    assertEquals("Application size must include its own prefix", start + size, dataPosition())
    return value
}

internal fun emptyRequestRetriever(writeReply: Parcel.() -> Unit): IBinder = object : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        assertEquals(1, code)
        assertEquals(0, flags)
        assertEquals("Slice continuation must have no token or offset", 0, data.dataSize())
        requireNotNull(reply).writeReply() // deliberately no writeNoException()
        return true
    }
}
