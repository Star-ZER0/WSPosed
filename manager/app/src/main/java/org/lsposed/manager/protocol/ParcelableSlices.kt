package org.lsposed.manager.protocol

import android.os.BadParcelableException
import android.os.Parcel
import org.lsposed.manager.R
import org.lsposed.manager.data.io.FrameworkError
import org.lsposed.manager.data.io.InputError

/** LSPosed's slice protocol differs from Android ParceledListSlice and rikka's old version. */
internal object ParcelableSlices {
    private const val MAX_ITEMS = 100_000

    fun <T> read(parcel: Parcel, readItem: Parcel.() -> T): List<T> {
        if (parcel.readInt() == 0) return emptyList() // typed-object presence
        val total = parcel.readInt()
        if (total == -1) return emptyList()
        if (total !in 0..MAX_ITEMS) throw InputError(R.string.ui_invalid_list, total)
        val result = ArrayList<T>(minOf(total, 256))
        fun chunk(source: Parcel) {
            val size = source.readInt()
            if (size < 0 || size > total - result.size) throw BadParcelableException("Invalid slice chunk: $size")
            if (size == 0 && result.size < total) throw BadParcelableException("Empty incomplete slice chunk")
            repeat(size) { result += source.readItem() }
        }
        chunk(parcel)
        if (result.size == total) return result
        val retriever = parcel.readStrongBinder() ?: throw BadParcelableException("Incomplete slice without retriever")
        while (result.size < total) {
            val request = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                // The server retains an iterator. No interface token, offset, or exception header.
                if (!retriever.transact(1, request, reply, 0)) throw FrameworkError(R.string.ui_partial_list)
                chunk(reply)
            } finally {
                request.recycle()
                reply.recycle()
            }
        }
        return result
    }
}
