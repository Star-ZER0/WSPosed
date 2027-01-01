package org.lsposed.manager.data.io

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** The 7954 framework exports gzip, but its restore transaction accepts decompressed JSON. */
internal object BackupCodec {
    const val MAX_JSON_BYTES = 8 * 1024 * 1024

    fun expand(input: InputStream): ByteArray {
        val buffered = BufferedInputStream(input)
        buffered.mark(2)
        val first = buffered.read()
        val second = buffered.read()
        buffered.reset()
        val stream = if (first == 0x1f && second == 0x8b) GZIPInputStream(buffered) else buffered
        return stream.use { BoundedStreams.bytes(it, MAX_JSON_BYTES) }
    }
}
