package org.lsposed.manager.protocol

import android.os.BadParcelableException
import android.os.IBinder
import android.os.Parcel
import org.lsposed.manager.R
import org.lsposed.manager.data.io.FrameworkRemoteError
import org.lsposed.manager.data.io.InputError
import org.lsposed.manager.data.model.AppKey
/** Blocking Binder transport. Call only from an IO dispatcher. Both parcels always recycle. */
internal class ParcelTransport(private val binder: IBinder) {
    fun <T> call(
        code: Int,
        write: Parcel.() -> Unit = {},
        read: Parcel.() -> T,
    ): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(Transactions.DESCRIPTOR)
            data.write()
            if (!binder.transact(code, data, reply, 0)) {
                throw FrameworkRemoteError(R.string.ui_unsupported_call, code)
            }
            reply.readException()
            return reply.read()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun oneway(code: Int, write: Parcel.() -> Unit) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(Transactions.DESCRIPTOR)
            data.write()
            if (!binder.transact(code, data, null, IBinder.FLAG_ONEWAY)) {
                throw FrameworkRemoteError(R.string.ui_unsupported_call, code)
            }
        } finally {
            data.recycle()
        }
    }
}

internal fun Parcel.readBooleanCompat(): Boolean = readInt() != 0
internal fun Parcel.writeBooleanCompat(value: Boolean) = writeInt(if (value) 1 else 0)

/** Application is a typed AIDL parcelable: String packageName, int userId. */
internal fun Parcel.readAppKeys(): List<AppKey> {
    val count = readInt()
    if (count < 0) return emptyList()
    if (count > 100_000) throw InputError(R.string.ui_large_list)
    return List(count) {
        if (readInt() == 0) throw InputError(R.string.ui_null_app)
        readStableObject { AppKey(requireNotNull(readString()), readInt()) }
    }
}

internal fun Parcel.writeAppKeys(values: Collection<AppKey>) {
    writeInt(values.size)
    values.forEach { app ->
        writeInt(1)
        writeStableObject {
            writeString(app.packageName)
            writeInt(app.userId)
        }
    }
}

/** Scope/Application/User objects use stable AIDL's byte-size prefix, unlike ModuleInfo. */
internal fun <T> Parcel.readStableObject(read: Parcel.() -> T): T {
    val start = dataPosition()
    val size = readInt()
    if (size < 4 || start > Int.MAX_VALUE - size || start + size > dataSize()) {
        throw BadParcelableException("Invalid stable parcelable size: $size")
    }
    val end = start + size
    try {
        val result = read()
        if (dataPosition() > end) throw BadParcelableException("Parcelable exceeded its declared size")
        return result
    } finally {
        setDataPosition(end)
    }
}

internal fun Parcel.writeStableObject(write: Parcel.() -> Unit) {
    val start = dataPosition()
    writeInt(0)
    write()
    val end = dataPosition()
    setDataPosition(start)
    writeInt(end - start)
    setDataPosition(end)
}
