package org.lsposed.manager.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCodecTest {
    @Test
    fun frameworkGzipAndLegacyJsonRestoreToTheSameUtf8Bytes() {
        val json = """{"version":3,"modules":[{"package":"中文.模块","users":[]}]}""".toByteArray()
        val compressed = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(json) }
        }.toByteArray()
        assertArrayEquals(json, BackupCodec.expand(ByteArrayInputStream(compressed)))
        assertArrayEquals(json, BackupCodec.expand(ByteArrayInputStream(json)))
    }

    @Test
    fun decompressionBombIsRejectedByExpandedSize() {
        val compressed = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { output ->
                val chunk = ByteArray(64 * 1024)
                repeat(BackupCodec.MAX_JSON_BYTES / chunk.size + 1) { output.write(chunk) }
            }
        }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.expand(ByteArrayInputStream(compressed))
        }
    }

    @Test
    fun corruptGzipIsNotSilentlyAcceptedAsJson() {
        assertThrows(IOException::class.java) {
            BackupCodec.expand(ByteArrayInputStream(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0)))
        }
    }

    @Test
    fun copyAcceptsExactLimitAndRejectsUnknownLengthStreamBeyondIt() {
        val bytes = ByteArray(32) { it.toByte() }
        val output = ByteArrayOutputStream()
        assertEquals(32L, BoundedStreams.copy(ByteArrayInputStream(bytes), output, 32))
        assertArrayEquals(bytes, output.toByteArray())
        val unknownLength = object : InputStream() {
            override fun read(): Int = 1
            override fun available(): Int = 0
        }
        assertThrows(IllegalArgumentException::class.java) {
            BoundedStreams.copy(unknownLength, ByteArrayOutputStream(), 32)
        }
    }
}
