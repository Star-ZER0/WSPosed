package org.lsposed.manager.data.repository

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.lsposed.manager.R
import org.lsposed.manager.data.download.pruneDownloadFiles
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepositoryCdn
import org.lsposed.manager.data.model.RepositoryNetworkSettings
import org.lsposed.manager.data.repository.RepositoryParser.text

/**
 * The official LSPosed module repository. Construction never contacts the network or starts work.
 * Public suspend operations run blocking HTTPS, parsing and file work on [Dispatchers.IO].
 * Metadata has a one-hour cache lifetime; an older valid copy remains available when offline.
 */
class ModuleRepository internal constructor(context: Context, clientBuilder: () -> OkHttpClient.Builder) {
    constructor(context: Context) : this(context, { OkHttpClient.Builder() })

    private val http = RepositoryHttpClient(
        rateLimitText = Regex(context.getString(R.string.rate_limit_pattern), RegexOption.IGNORE_CASE),
        clientBuilder = clientBuilder,
    )
    private val preferences = context.applicationContext.getSharedPreferences("repository-network", Context.MODE_PRIVATE)
    private val cache = RepositoryCache(File(context.applicationContext.filesDir, "module-repository"))
    internal val downloadsDir = File(context.applicationContext.cacheDir, "downloads")
    private val downloadMutex = Mutex()
    private val networkLock = Any()

    /** Reading or changing settings never starts a connection. Defaults use system DNS and PRIMARY. */
    fun networkSettings(): RepositoryNetworkSettings {
        val stored = preferences.all
        return RepositoryNetworkSettings(
            cdn = RepositoryCdn.entries.firstOrNull { it != RepositoryCdn.AUTO && it.name == stored[PREF_CDN] } ?: RepositoryCdn.PRIMARY,
            channel = preferences.getString("channel", "stable").orEmpty(),
            dnsOverHttps = stored[PREF_DOH] as? Boolean ?: false,
        )
    }

    fun updateNetworkSettings(settings: RepositoryNetworkSettings) {
        synchronized(networkLock) {
            if (networkSettings() == settings) return
            preferences.edit {
                putString(PREF_CDN, settings.cdn.name)
                putBoolean(PREF_DOH, settings.dnsOverHttps)
                putString("channel", settings.channel)
            }
            http.invalidate()
        }
    }

    /** A forced refresh still falls back to the last valid index if the selected origins fail. */
    suspend fun modules(
        forceRefresh: Boolean = false,
        onRefreshFailure: (IOException) -> Unit = {},
    ): List<RepoModule> = withContext(Dispatchers.IO) {
        cache.withLock {
            val cached = cache.read(cache.indexFile, RepositoryCache.MAX_METADATA_BYTES, RepositoryParser::parseIndex)
            if (!forceRefresh && cached != null && cache.isFresh(cache.indexFile)) return@withLock cached
            try {
                val (body, modules) = fetchMetadata(
                    RepositoryCache.INDEX_PATH,
                    RepositoryCache.MAX_METADATA_BYTES,
                    RepositoryParser::parseIndex,
                )
                cache.write(body, cache.indexFile)
                modules
            } catch (error: IOException) {
                onRefreshFailure(error)
                cached ?: throw error
            }
        }
    }

    /** Fetches the full release history; a cached detail or index entry is the offline fallback. */
    suspend fun details(
        packageName: String,
        forceRefresh: Boolean = false,
        onRefreshFailure: (IOException) -> Unit = {},
    ): RepoModule = withContext(Dispatchers.IO) {
        require(RepositoryParser.validPackageName(packageName)) { "Invalid module package name" }
        cache.withLock {
            val detailFile = cache.detailFile(packageName)
            val parse: (String) -> RepoModule = { body ->
                RepositoryParser.parseModule(JSONObject(body)).also {
                    if (it.packageName != packageName) throw JSONException("Module package name mismatch")
                }
            }
            val cached = cache.read(detailFile, RepositoryCache.MAX_DETAIL_BYTES, parse)
            if (!forceRefresh && cached != null && cache.isFresh(detailFile)) return@withLock cached
            try {
                val (body, module) = fetchMetadata("module/$packageName.json", RepositoryCache.MAX_DETAIL_BYTES, parse)
                cache.write(body, detailFile)
                module
            } catch (error: IOException) {
                onRefreshFailure(error)
                cached ?: cache.read(cache.indexFile, RepositoryCache.MAX_METADATA_BYTES, RepositoryParser::parseIndex)
                    ?.firstOrNull { it.packageName == packageName } ?: throw error
            }
        }
    }

    /**
     * Call only after the user chooses a file to download. Never installs or executes the result.
     * Transfers are serialized, capped at 256 MiB and 15 minutes, with at most five HTTPS redirects.
     * Published size and SHA-256, when supplied, must match before the file becomes visible.
     */
    suspend fun download(asset: RepoAsset): File = download(asset) { _, _ -> }.file

    internal data class DownloadedFile(val file: File, val sha256: String)

    internal suspend fun pruneDownloads(legacyNames: Set<String>, retainedNames: () -> Set<String>?) {
        downloadMutex.withLock {
            val retained = retainedNames() ?: return
            pruneDownloadFiles(downloadsDir, retained, legacyNames)
        }
    }

    internal suspend fun download(
        asset: RepoAsset,
        progress: (Long, Long) -> Unit,
    ): DownloadedFile = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            val source = RepositoryHttpClient.httpsUrl(asset.url)
            val fileName = RepositoryHttpClient.safeFileName(asset.name)
            if (asset.size > MAX_DOWNLOAD_BYTES) throw SizeLimitException(MAX_DOWNLOAD_BYTES)
            RepositoryCache.ensureDirectory(downloadsDir)
            // Keep earlier downloads even when different releases use the same file name.
            val temporary = File.createTempFile("wsposed-", ".part", downloadsDir)
            val deadline = RepositoryHttpClient.deadlineAfter(RepositoryHttpClient.DOWNLOAD_TIMEOUT_MS)
            val checksum = MessageDigest.getInstance("SHA-256")
            try {
                val client = http.clientFor(networkSettings())
                val received = http.connect(client, source, "application/octet-stream", deadline).use { connection ->
                    val length = connection.contentLengthLong
                    if (asset.size > 0 && length >= 0 && length != asset.size) {
                        throw DownloadVerificationException("HTTP length mismatch: expected ${asset.size} bytes, received $length")
                    }
                    val total = asset.size.takeIf { it > 0 } ?: length
                    progress(0, total)
                    FileOutputStream(temporary).use { output ->
                        val bytes = connection.inputStream.use { input ->
                            RepositoryHttpClient.copyLimited(input, output, MAX_DOWNLOAD_BYTES, total, deadline, checksum) {
                                progress(it, total)
                            }
                        }
                        output.fd.sync()
                        bytes
                    }
                }
                if (received == 0L) throw IOException("The downloaded file is empty")
                val actual = RepositoryCache.hex(checksum.digest())
                if (asset.sha256 != null && !actual.equals(asset.sha256, ignoreCase = true)) {
                    throw DownloadVerificationException("SHA-256 mismatch")
                }
                ZipFile(temporary).use { archive ->
                    if (archive.size() == 0) throw DownloadVerificationException("Empty ZIP archive")
                    if (fileName.endsWith(".apk") && archive.getEntry("AndroidManifest.xml") == null) {
                        throw DownloadVerificationException("Missing APK manifest")
                    }
                }
                coroutineContext.ensureActive()
                val suffix = temporary.name.removeSuffix(".part")
                val stem = fileName.substringBeforeLast('.')
                val extension = fileName.substringAfterLast('.')
                val destination = File(downloadsDir, "$stem-$suffix.$extension")
                if (destination.canonicalFile.parentFile != downloadsDir.canonicalFile) {
                    throw IOException("Invalid download destination")
                }
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                Log.i(RepositoryCache.TAG, "Downloaded ${destination.name}: $received bytes, SHA-256 $actual")
                DownloadedFile(destination, actual)
            } finally {
                // Only this invocation's unfinished transfer is removed, including on cancellation.
                temporary.delete()
            }
        }
    }

    /** Returns a file digest for display or sharing. It is not a signature verification result. */
    suspend fun sha256(file: File): String = withContext(Dispatchers.IO) {
        require(file.canonicalFile.parentFile == downloadsDir.canonicalFile) { "Not a repository download" }
        if (!file.isFile) throw IOException("Invalid downloaded file")
        if (file.length() > MAX_DOWNLOAD_BYTES) throw SizeLimitException(MAX_DOWNLOAD_BYTES)
        val checksum = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(RepositoryHttpClient.BUFFER_BYTES)
            var total = 0L
            while (true) {
                coroutineContext.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_DOWNLOAD_BYTES) throw SizeLimitException(MAX_DOWNLOAD_BYTES)
                checksum.update(buffer, 0, count)
            }
        }
        RepositoryCache.hex(checksum.digest())
    }

    suspend fun documentImage(url: String): ByteArray = withContext(Dispatchers.IO) {
        val deadline = RepositoryHttpClient.deadlineAfter(RepositoryHttpClient.METADATA_TIMEOUT_MS)
        val client = http.clientFor(networkSettings())
        http.connect(client, RepositoryHttpClient.httpsUrl(url), "image/*", deadline).use { connection ->
            val output = ByteArrayOutputStream()
            RepositoryHttpClient.copyLimited(connection.inputStream, output, 4L * 1024 * 1024, connection.contentLengthLong, deadline)
            output.toByteArray()
        }
    }

    private suspend fun <T> fetchMetadata(
        path: String,
        limit: Long,
        parse: (String) -> T,
    ): Pair<ByteArray, T> {
        val failures = mutableListOf<IOException>()
        val settings = networkSettings()
        val client = http.clientFor(settings)
        for (origin in origins(settings.cdn)) {
            coroutineContext.ensureActive()
            try {
                val deadline = RepositoryHttpClient.deadlineAfter(RepositoryHttpClient.METADATA_TIMEOUT_MS)
                val bytes = if (origin == PRIMARY && path == RepositoryCache.INDEX_PATH) {
                    fetchPagedIndex(client, deadline)
                } else {
                    http.fetchBytes(client, origin + path, limit, deadline)
                }
                val result = parse(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
                coroutineContext.ensureActive()
                return bytes to result
            } catch (error: JSONException) {
                failures += IOException("Invalid repository JSON from ${URI(origin).host}", error)
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                failures += error
            }
        }
        throw IOException("Repository unavailable: ${failures.joinToString("; ") { it.message.orEmpty() }}")
            .also { failure -> failures.forEach(failure::addSuppressed) }
    }

    // The main site publishes a paginated catalogue. Only the backup serves a public modules.json.
    private suspend fun fetchPagedIndex(client: OkHttpClient, deadline: Long): ByteArray = coroutineScope {
        suspend fun fetchPage(number: Int) = http.fetchBytes(
            client,
            "${PRIMARY}module-list/$number.json",
            MAX_PAGE_BYTES,
            deadline,
        )

        val first = fetchPage(1)
        val header = JSONObject(first.toString(Charsets.UTF_8))
        val pageCount = header.getInt("pageCount")
        val total = header.getInt("total")
        if (pageCount !in 1..MAX_PAGES || total < pageCount) throw JSONException("Invalid catalogue size")

        // Merge in page order, using the same array format as the backup and the on-disk cache.
        val modules = JSONArray()
        val packages = mutableSetOf<String>()
        fun appendPage(number: Int, page: JSONObject) {
            if (page.getInt("page") != number || page.getInt("pageCount") != pageCount || page.getInt("total") != total) {
                throw JSONException("Inconsistent catalogue page $number")
            }
            val entries = page.getJSONArray("modules")
            if (entries.length() == 0) throw JSONException("Empty catalogue page $number")
            for (index in 0 until entries.length()) {
                val entry = entries.getJSONObject(index)
                val name = entry.text("name")
                if (name.isBlank() || !packages.add(name)) throw JSONException("Invalid catalogue entry on page $number")
                modules.put(entry)
            }
        }
        appendPage(1, header)
        var received = first.size.toLong()
        for (batch in (2..pageCount).chunked(PAGE_CONCURRENCY)) {
            val pages = batch.map { number -> async { fetchPage(number) } }.awaitAll()
            for ((index, bytes) in pages.withIndex()) {
                received += bytes.size
                if (received > RepositoryCache.MAX_METADATA_BYTES) throw IOException("Repository index exceeds size limit")
                appendPage(batch[index], JSONObject(bytes.toString(Charsets.UTF_8)))
            }
        }
        if (modules.length() != total) throw JSONException("Incomplete catalogue")
        modules.toString().toByteArray()
    }

    private fun origins(cdn: RepositoryCdn): List<String> = when (cdn) {
        RepositoryCdn.AUTO -> listOf(PRIMARY, BACKUP)
        RepositoryCdn.PRIMARY -> listOf(PRIMARY)
        RepositoryCdn.BACKUP -> listOf(BACKUP)
    }

    private companion object {
        const val PREF_CDN = "cdn"
        const val PREF_DOH = "dns-over-https"
        const val PRIMARY = "https://modules.lsposed.org/"
        const val BACKUP = "https://backup.modules.lsposed.org/"
        const val PAGE_CONCURRENCY = 4
        const val MAX_PAGES = 256
        const val MAX_PAGE_BYTES = 1024L * 1024
    }
}
