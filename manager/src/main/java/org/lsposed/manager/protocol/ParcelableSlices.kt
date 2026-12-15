package org.lsposed.manager.protocol

import android.os.BadParcelableException
import android.os.Parcel

/** LSPosed's slice protocol differs from Android ParceledListSlice and rikka's old version. */
internal object ParcelableSlices {
    private const val MAX_ITEMS = 100_000

    fun <T> read(parcel: Parcel, readItem: Parcel.() -> T): List<T> {
        if (parcel.readInt() == 0) return emptyList() // typed-object presence
        val total = parcel.readInt()
        if (total == -1) return emptyList()
        require(total in 0..MAX_ITEMS) { "框架返回的列表大小无效：$total" }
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
                check(retriever.transact(1, request, reply, 0)) { "框架未返回完整列表，请刷新重试" }
                chunk(reply)
            } finally {
                request.recycle()
                reply.recycle()
            }
        }
        return result
    }
}
