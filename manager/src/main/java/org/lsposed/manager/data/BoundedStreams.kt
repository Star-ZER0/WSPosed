package org.lsposed.manager.data

import org.lsposed.manager.R
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Streaming limits apply to bytes actually read, including providers with no reported size. */
internal object BoundedStreams {
    /** A display preview may stop at the limit while the source continues growing. */
    fun prefix(input: java.io.InputStream, limit: Int): ByteArray {
        require(limit >= 0)
        val output = java.io.ByteArrayOutputStream(minOf(limit, 32 * 1024))
        val buffer = ByteArray(minOf(maxOf(limit, 1), 16 * 1024))
        while (output.size() < limit) {
            val count = input.read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (count < 0) break
            if (count > 0) output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    fun copy(input: InputStream, output: OutputStream, maxBytes: Long): Long {
        require(maxBytes >= 0)
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return total
            if (count == 0) continue
            if (count > maxBytes - total) throw InputError(R.string.ui_size_limit, maxBytes / 1024 / 1024)
            output.write(buffer, 0, count)
            total += count
        }
    }

    fun bytes(input: InputStream, maxBytes: Int): ByteArray =
        ByteArrayOutputStream().use { output ->
            copy(input, output, maxBytes.toLong())
            output.toByteArray()
        }
}
