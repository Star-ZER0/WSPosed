package org.lsposed.manager.data.repository

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException

internal class RepositoryCache(private val repositoryDir: File) {
    val indexFile = File(repositoryDir, INDEX_PATH)

    fun detailFile(packageName: String): File = File(repositoryDir, "module-${digest(packageName.toByteArray())}.json")

    suspend fun <T> withLock(block: suspend () -> T): T = cacheMutex.withLock { block() }

    fun isFresh(file: File): Boolean = (System.currentTimeMillis() - file.lastModified()) in 0 until CACHE_MAX_AGE_MS

    suspend fun <T> read(file: File, limit: Long, parse: (String) -> T): T? {
        if (!file.isFile || file.length() !in 1..limit) return null
        return try {
            val body = ByteArrayOutputStream().use { output ->
                file.inputStream().use { input ->
                    RepositoryHttpClient.copyLimited(
                        input,
                        output,
                        limit,
                        file.length(),
                        RepositoryHttpClient.deadlineAfter(RepositoryHttpClient.METADATA_TIMEOUT_MS),
                    )
                }
                output.toString(Charsets.UTF_8.name())
            }
            parse(body.removePrefix("\uFEFF"))
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        }
    }

    /** Writes only validated JSON; an interrupted replacement leaves the previous index intact. */
    suspend fun write(body: ByteArray, target: File) {
        coroutineContext.ensureActive()
        var temporary: File? = null
        try {
            ensureDirectory(repositoryDir)
            val otherFiles = repositoryDir.listFiles().orEmpty().filter {
                it.isFile && it != target && (it.name == indexFile.name || DETAIL_FILE.matches(it.name))
            }
            var total = body.size.toLong() + otherFiles.sumOf { it.length() }
            for (file in otherFiles.filter { it != indexFile }.sortedBy { it.lastModified() }) {
                if (total <= MAX_METADATA_BYTES) break
                val length = file.length()
                if (file.delete()) total -= length
            }
            // Always retain the index, even when there is no remaining room for another detail.
            if (total > MAX_METADATA_BYTES) return
            temporary = File.createTempFile("repository-", ".part", repositoryDir)
            FileOutputStream(temporary).use { output ->
                output.write(body)
                output.fd.sync()
            }
            coroutineContext.ensureActive()
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (error: IOException) {
            // A full disk or unsupported atomic move must not hide successfully fetched metadata.
            Log.w(TAG, "Could not persist repository metadata", error)
        } finally {
            temporary?.delete()
        }
    }

    companion object {
        const val TAG = "ModuleRepository"
        const val INDEX_PATH = "modules.json"
        const val MAX_METADATA_BYTES = 20L * 1024 * 1024
        const val MAX_DETAIL_BYTES = 4L * 1024 * 1024
        private const val CACHE_MAX_AGE_MS = 60L * 60 * 1000
        private val DETAIL_FILE = Regex("module-[0-9a-f]{64}\\.json")

        // Multiple repository instances share the same persistent cache.
        private val cacheMutex = Mutex()

        fun ensureDirectory(directory: File) {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not create ${directory.name}")
        }

        fun digest(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

        fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
