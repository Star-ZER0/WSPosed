package org.lsposed.manager.data

import android.content.Context
import android.text.Html
import android.util.Log
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.zip.ZipFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val MAX_DOWNLOAD_BYTES = 256L * 1024 * 1024

internal class SizeLimitException(val limit: Long) : IOException()

/**
 * The official LSPosed module repository. Construction never contacts the network or starts work.
 * Public suspend operations run blocking HTTPS, parsing and file work on [Dispatchers.IO].
 * Metadata has a one-hour cache lifetime; an older valid copy remains available when offline.
 */
class ModuleRepository internal constructor(context: Context, private val clientBuilder: () -> OkHttpClient.Builder) {
    constructor(context: Context) : this(context, { OkHttpClient.Builder() })

    private val rateLimitText = Regex(context.getString(org.lsposed.manager.R.string.rate_limit_pattern), RegexOption.IGNORE_CASE)
    private val preferences = context.applicationContext.getSharedPreferences("repository-network", Context.MODE_PRIVATE)
    private val repositoryDir = File(context.applicationContext.filesDir, "module-repository")
    internal val downloadsDir = File(context.applicationContext.cacheDir, "downloads")
    private val indexFile = File(repositoryDir, INDEX_PATH)
    private val downloadMutex = Mutex()
    private val networkLock = Any()
    private var transport: Transport? = null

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
            // Already-running transfers keep their client; the next request uses the new settings.
            transport = null
        }
    }

    /** A forced refresh still falls back to the last valid index if the selected origins fail. */
    suspend fun modules(
        forceRefresh: Boolean = false,
        onRefreshFailure: (IOException) -> Unit = {},
    ): List<RepoModule> = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            val cached = readCache(indexFile, MAX_METADATA_BYTES, ::parseIndex)
            if (!forceRefresh && cached != null && isFresh(indexFile)) return@withLock cached
            try {
                val (body, modules) = fetchMetadata(INDEX_PATH, MAX_METADATA_BYTES, ::parseIndex)
                cache(body, indexFile)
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
        require(validPackageName(packageName)) { "Invalid module package name" }
        cacheMutex.withLock {
            val detailFile = File(repositoryDir, "module-${digest(packageName.toByteArray())}.json")
            val parse: (String) -> RepoModule = { body ->
                parseModule(JSONObject(body)).also {
                    if (it.packageName != packageName) throw JSONException("Module package name mismatch")
                }
            }
            val cached = readCache(detailFile, MAX_DETAIL_BYTES, parse)
            if (!forceRefresh && cached != null && isFresh(detailFile)) return@withLock cached
            try {
                val (body, module) = fetchMetadata("module/$packageName.json", MAX_DETAIL_BYTES, parse)
                cache(body, detailFile)
                module
            } catch (error: IOException) {
                onRefreshFailure(error)
                cached ?: readCache(indexFile, MAX_METADATA_BYTES, ::parseIndex)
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
            val source = httpsUrl(asset.url)
            val fileName = safeFileName(asset.name)
            if (asset.size > MAX_DOWNLOAD_BYTES) throw SizeLimitException(MAX_DOWNLOAD_BYTES)
            ensureDirectory(downloadsDir)
            // Keep earlier downloads even when different releases use the same file name.
            val temporary = File.createTempFile("wsposed-", ".part", downloadsDir)
            val deadline = deadlineAfter(DOWNLOAD_TIMEOUT_MS)
            val checksum = MessageDigest.getInstance("SHA-256")
            try {
                val received = connect(transport().client, source, "application/octet-stream", deadline).use { connection ->
                    val length = connection.contentLengthLong
                    if (asset.size > 0 && length >= 0 && length != asset.size) {
                        throw IOException("HTTP length mismatch: expected ${asset.size} bytes, received $length")
                    }
                    val total = asset.size.takeIf { it > 0 } ?: length
                    progress(0, total)
                    FileOutputStream(temporary).use { output ->
                        val bytes = connection.inputStream.use { input ->
                            copyLimited(input, output, MAX_DOWNLOAD_BYTES, total, deadline, checksum) {
                                progress(it, total)
                            }
                        }
                        output.fd.sync()
                        bytes
                    }
                }
                if (received == 0L) throw IOException("The downloaded file is empty")
                val actual = hex(checksum.digest())
                if (asset.sha256 != null && !actual.equals(asset.sha256, ignoreCase = true)) {
                    throw IOException("SHA-256 mismatch")
                }
                ZipFile(temporary).use { archive ->
                    if (archive.size() == 0) throw IOException("Empty ZIP archive")
                    if (fileName.endsWith(".apk") && archive.getEntry("AndroidManifest.xml") == null) {
                        throw IOException("Missing APK manifest")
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
                Log.i(TAG, "Downloaded ${destination.name}: $received bytes, SHA-256 $actual")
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
            val buffer = ByteArray(BUFFER_BYTES)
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
        hex(checksum.digest())
    }

    private suspend fun <T> fetchMetadata(
        path: String,
        limit: Long,
        parse: (String) -> T,
    ): Pair<ByteArray, T> {
        val failures = mutableListOf<IOException>()
        val network = transport()
        for (origin in origins(network.settings.cdn)) {
            coroutineContext.ensureActive()
            try {
                val deadline = deadlineAfter(METADATA_TIMEOUT_MS)
                val bytes = if (origin == PRIMARY && path == INDEX_PATH) {
                    fetchPagedIndex(network.client, deadline)
                } else {
                    fetchBytes(network.client, origin + path, limit, deadline)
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

    suspend fun documentImage(url: String): ByteArray = withContext(Dispatchers.IO) {
        val deadline = deadlineAfter(METADATA_TIMEOUT_MS)
        connect(transport().client, httpsUrl(url), "image/*", deadline).use { connection ->
            val output = ByteArrayOutputStream()
            copyLimited(connection.inputStream, output, 4L * 1024 * 1024, connection.contentLengthLong, deadline)
            output.toByteArray()
        }
    }

    private suspend fun fetchBytes(client: OkHttpClient, url: String, limit: Long, deadline: Long): ByteArray =
        connect(client, httpsUrl(url), "application/json", deadline).use { connection ->
            val output = ByteArrayOutputStream()
            copyLimited(connection.inputStream, output, limit, connection.contentLengthLong, deadline)
            output.toByteArray()
        }

    // The main site publishes a paginated catalogue. Only the backup serves a public modules.json.
    private suspend fun fetchPagedIndex(client: OkHttpClient, deadline: Long): ByteArray = coroutineScope {
        suspend fun fetchPage(number: Int) = fetchBytes(
            client, "${PRIMARY}module-list/$number.json", MAX_PAGE_BYTES, deadline,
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
                if (received > MAX_METADATA_BYTES) throw IOException("Repository index exceeds size limit")
                appendPage(batch[index], JSONObject(bytes.toString(Charsets.UTF_8)))
            }
        }
        if (modules.length() != total) throw JSONException("Incomplete catalogue")
        modules.toString().toByteArray()
    }

    private data class Transport(val settings: RepositoryNetworkSettings, val client: OkHttpClient)

    /** Built lazily on an IO operation and reused until the persisted network settings change. */
    private fun transport(): Transport = synchronized(networkLock) {
        val settings = networkSettings()
        transport?.takeIf { it.settings == settings } ?: Transport(settings, buildClient(settings)).also {
            transport = it
        }
    }

    private fun buildClient(settings: RepositoryNetworkSettings): OkHttpClient {
        val bootstrap = clientBuilder()
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(METADATA_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        if (!settings.dnsOverHttps) return bootstrap
        val dns = DnsOverHttps.Builder()
            .client(bootstrap)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)),
                InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1)),
            )
            .build()
        // OkHttp keeps the URL hostname for TLS and performs normal certificate/hostname checks.
        return bootstrap.newBuilder().dns(dns).build()
    }

    private fun origins(cdn: RepositoryCdn): List<String> = when (cdn) {
        RepositoryCdn.AUTO -> listOf(PRIMARY, BACKUP)
        RepositoryCdn.PRIMARY -> listOf(PRIMARY)
        RepositoryCdn.BACKUP -> listOf(BACKUP)
    }

    private class Connection(private val response: Response, private val cancellation: Job) : Closeable {
        private val body = response.body ?: throw IOException("HTTPS response has no body")
        val inputStream: InputStream get() = body.byteStream()
        val contentLengthLong: Long get() = body.contentLength()
        override fun close() {
            try {
                response.close()
            } finally {
                cancellation.cancel()
            }
        }
    }

    /** Redirects are handled manually so no hop can downgrade TLS or use another URL scheme. */
    private suspend fun connect(client: OkHttpClient, initial: URL, accept: String, deadline: Long): Connection {
        var url = initial
        repeat(MAX_REDIRECTS + 1) { redirects ->
            coroutineContext.ensureActive()
            checkDeadline(deadline)
            val request = Request.Builder().url(url).get()
                .header("User-Agent", USER_AGENT).header("Accept", accept)
                // Allow OkHttp's transparent gzip for JSON, but keep exact byte counts for downloads.
                .apply { if (accept != "application/json") header("Accept-Encoding", "identity") }
                .build()
            val call = client.newCall(request)
            // One absolute deadline covers DNS, headers and body, including all redirect hops.
            call.timeout().clearTimeout().deadlineNanoTime(deadline)
            val cancellation = CoroutineScope(coroutineContext).launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            var response: Response? = null
            try {
                response = call.execute()
                val status = response.code
                if (status in REDIRECT_CODES) {
                    if (redirects == MAX_REDIRECTS) throw IOException("Too many HTTPS redirects")
                    val location = response.header("Location")
                        ?: throw IOException("HTTPS redirect has no Location")
                    url = httpsUrl(URL(url, location).toExternalForm())
                } else {
                    if (status !in 200..299) throw httpError(response, status)
                    // No Range was requested: accepting a 206 could silently hand off a partial APK.
                    if (status == 206) throw IOException("Unexpected partial HTTP response")
                    val encoding = response.header("Content-Encoding").orEmpty()
                    if (encoding.isNotBlank() && !encoding.equals("identity", ignoreCase = true)) {
                        throw IOException("Unsupported HTTP content encoding")
                    }
                    coroutineContext.ensureActive()
                    return Connection(response, cancellation)
                }
            } catch (error: Throwable) {
                response?.close()
                cancellation.cancel()
                call.cancel()
                coroutineContext.ensureActive()
                throw error
            }
            response.close()
            cancellation.cancel()
        }
        throw IOException("Too many HTTPS redirects")
    }

    private fun httpError(response: Response, status: Int): IOException {
        val text = try {
            response.body?.byteStream()?.use { input ->
                val buffer = ByteArray(ERROR_BYTES)
                val count = input.read(buffer)
                if (count <= 0) return@use ""
                String(buffer, 0, count, Charsets.UTF_8).takeUnless { body ->
                    body.any { it == '\uFFFD' || (it.isISOControl() && !it.isWhitespace()) }
                }
            }.orEmpty()
        } catch (_: IOException) {
            ""
        }
        val limited = status == 429 || response.header("X-RateLimit-Remaining") == "0" ||
            rateLimitText.containsMatchIn(text)
        val retry = response.header("Retry-After")?.filter { it >= ' ' }?.take(80)
        val explanation = if (limited) {
            "rate limit reached; retry later" + (retry?.let { " (Retry-After: $it)" } ?: "")
        } else {
            text.replace(Regex("<[^>]*>"), " ").replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim().take(200)
        }
        return IOException("${response.request.url.host}: HTTP $status${if (explanation.isBlank()) "" else ": $explanation"}")
    }

    private suspend fun copyLimited(
        input: InputStream,
        output: OutputStream,
        limit: Long,
        expected: Long,
        deadline: Long,
        checksum: MessageDigest? = null,
        progress: ((Long) -> Unit)? = null,
    ): Long {
        if (expected > limit) throw SizeLimitException(limit)
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        var reported = 0L
        while (true) {
            coroutineContext.ensureActive()
            checkDeadline(deadline)
            val count = try {
                input.read(buffer)
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                throw error
            }
            coroutineContext.ensureActive()
            checkDeadline(deadline)
            if (count < 0) break
            total += count
            if (total > limit) throw SizeLimitException(limit)
            if (expected >= 0 && total > expected) throw IOException("HTTP length exceeds $expected bytes")
            output.write(buffer, 0, count)
            checksum?.update(buffer, 0, count)
            if (progress != null && total - reported >= 64 * 1024) {
                progress(total)
                reported = total
            }
        }
        if (reported != total) progress?.invoke(total)
        if (expected >= 0 && expected != total) {
            throw IOException("HTTP length mismatch: expected $expected bytes, received $total")
        }
        return total
    }

    private suspend fun <T> readCache(file: File, limit: Long, parse: (String) -> T): T? {
        if (!file.isFile || file.length() !in 1..limit) return null
        return try {
            val body = ByteArrayOutputStream().use { output ->
                file.inputStream().use { input ->
                    copyLimited(input, output, limit, file.length(), deadlineAfter(METADATA_TIMEOUT_MS))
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
    private suspend fun cache(body: ByteArray, target: File) {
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
            Files.move(temporary.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (error: IOException) {
            // A full disk or unsupported atomic move must not hide successfully fetched metadata.
            Log.w(TAG, "Could not persist repository metadata", error)
        } finally {
            temporary?.delete()
        }
    }

    private fun parseIndex(body: String): List<RepoModule> {
        val array = JSONArray(body)
        val modules = linkedMapOf<String, RepoModule>()
        var validEntries = 0
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: throw JSONException("Invalid repository module")
            if (!validPackageName(item.text("name"))) continue
            validEntries++
            if (!item.optBoolean("hide", false)) {
                val module = parseModule(item)
                modules[module.packageName] = module
            }
        }
        if (validEntries == 0) throw JSONException("Repository has no valid modules")
        return modules.values.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    // The index uses the Unix epoch for modules without a stable release.
    private fun JSONObject.releaseTime(field: String): Instant? {
        val value = text(field)
        if (value.isBlank()) return null
        return try {
            Instant.parse(value).takeIf { it > Instant.EPOCH }
        } catch (_: DateTimeParseException) {
            null
        }
    }

    internal fun parseModule(item: JSONObject): RepoModule {
        val packageName = item.text("name")
        if (!validPackageName(packageName)) throw JSONException("Invalid module package name")
        val releases = linkedMapOf<Pair<String, String>, RepoRelease>()
        for ((field, channel) in listOf("releases" to "stable", "betaReleases" to "beta", "snapshotReleases" to "nightly")) {
            val entries = item.optJSONArray(field) ?: continue
            for (index in 0 until entries.length()) {
                val entry = entries.optJSONObject(index) ?: continue
                if (entry.optBoolean("isDraft") || entry.optBoolean("draft")) continue
                val tag = entry.text("tagName").ifBlank { entry.text("tag_name") }
                val name = entry.text("name").ifBlank { tag }
                val identity = tag.ifBlank { entry.text("id").ifBlank { entry.text("url").ifBlank { name } } }
                if (identity.isBlank()) continue
                val release = RepoRelease(
                    name = name,
                    tag = tag.ifBlank { identity },
                    description = entry.text("description").ifBlank {
                        entry.text("body").ifBlank { plainHtml(entry.text("descriptionHTML")) }
                    },
                    prerelease = channel != "stable" || entry.optBoolean("isPrerelease") ||
                        entry.optBoolean("prerelease"),
                    publishedAt = entry.text("publishedAt").ifBlank { entry.text("published_at") },
                    assets = parseAssets(entry.optJSONArray("releaseAssets")) + parseAssets(entry.optJSONArray("assets")),
                    channel = channel,
                )
                val key = channel to identity
                val previous = releases[key]
                releases[key] = if (previous == null) release else previous.copy(
                    description = previous.description.ifBlank { release.description },
                    prerelease = previous.prerelease || release.prerelease,
                    publishedAt = previous.publishedAt.ifBlank { release.publishedAt },
                    assets = previous.assets + release.assets,
                )
            }
        }
        val sorted = releases.values.sortedByDescending { it.publishedAt }.map { release ->
            // Duplicate entries can carry complementary constraints. Never drop a published hash.
            val assets = release.assets.groupBy { it.url }.values.mapNotNull { entries ->
                val hashes = entries.mapNotNull { it.sha256 }.distinct()
                val sizes = entries.map { it.size }.filter { it > 0 }.distinct()
                if (hashes.size > 1 || sizes.size > 1) return@mapNotNull null
                entries.first().copy(size = sizes.firstOrNull() ?: 0, sha256 = hashes.firstOrNull())
            }
            release.copy(assets = assets)
        }
        return RepoModule(
            packageName = packageName,
            name = item.text("description").ifBlank { packageName },
            description = item.text("summary").ifBlank { item.text("description") },
            homepage = listOf("homepageUrl", "sourceUrl", "url")
                .firstNotNullOfOrNull { field -> safeHttps(item.text(field)) }.orEmpty(),
            latestRelease = item.text("latestRelease").ifBlank {
                sorted.firstOrNull { !it.prerelease }?.tag
                    ?: item.text("latestBetaRelease").ifBlank { item.text("latestSnapshotRelease") }
            },
            latestReleases = mapOf(
                "stable" to item.text("latestRelease"),
                "beta" to item.text("latestBetaRelease"),
                "nightly" to item.text("latestSnapshotRelease"),
            ).filterValues(String::isNotBlank),
            latestReleaseTime = item.releaseTime("latestReleaseTime"),
            latestBetaReleaseTime = item.releaseTime("latestBetaReleaseTime"),
            latestSnapshotReleaseTime = item.releaseTime("latestSnapshotReleaseTime"),
            releases = sorted,
            readme = item.text("readme").ifBlank { item.text("readmeHTML") },
            readmeHtml = item.text("readme").isBlank(),
            readmeUrl = safeHttps(item.text("readmeUrl")).orEmpty(),
            iconUrl = extractIconUrl(item.text("readmeHTML")),
            source = listOf("sourceUrl", "url").firstNotNullOfOrNull { safeHttps(item.text(it)) }.orEmpty(),
            stars = item.optInt("stargazerCount", 0),
            authors = parseAuthors(item.optJSONArray("collaborators")),
            additionalAuthors = item.optJSONArray("additionalAuthors")?.let { entries ->
                buildList {
                    for (index in 0 until entries.length()) {
                        parseAuthor(entries.opt(index))?.let(::add)
                    }
                }.distinct()
            }.orEmpty(),
        )
    }

    private fun parseAuthors(entries: JSONArray?): List<RepoAuthor> {
        if (entries == null) return emptyList()
        return buildList {
            for (index in 0 until entries.length()) parseAuthor(entries.opt(index))?.let(::add)
        }.distinct()
    }

    private fun parseAuthor(value: Any?): RepoAuthor? {
        val author = value as? JSONObject
        val login = when (value) {
            is JSONObject -> value.text("login").ifBlank { value.text("username") }
            is String -> value.trim().takeIf { GITHUB_LOGIN.matches(it) }.orEmpty()
            else -> ""
        }
        val name = when (value) {
            is JSONObject -> value.text("name").ifBlank { login }
            is String -> value.trim()
            else -> ""
        }
        if (name.isBlank()) return null
        val url = if (author != null) {
            listOf("html_url", "url", "link").firstNotNullOfOrNull { safeHttps(author.text(it)) }
        } else null
        val profile = url ?: login.takeIf(GITHUB_LOGIN::matches)?.let { "https://github.com/$it" }.orEmpty()
        val avatar = if (author != null) {
            listOf("avatar_url", "avatarUrl", "avatar").firstNotNullOfOrNull { safeHttps(author.text(it)) }
        } else null
        return RepoAuthor(
            name = name,
            login = login,
            url = profile,
            avatarUrl = avatar ?: login.takeIf(GITHUB_LOGIN::matches)?.let { "https://github.com/$it.png?size=96" }.orEmpty(),
        )
    }

    private fun parseAssets(array: JSONArray?): List<RepoAsset> {
        if (array == null) return emptyList()
        val assets = mutableListOf<RepoAsset>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val name = item.text("name")
            // Signed CDN URLs expire while cached. Prefer the stable URL when supplied by the repo.
            val url = listOf("originalDownloadUrl", "downloadUrl", "browser_download_url")
                .firstNotNullOfOrNull { field -> safeHttps(item.text(field)) } ?: continue
            if (!supportedExtension(name)) continue
            val size = item.optString("size", "0").toLongOrNull() ?: continue
            if (size < 0) continue
            val checksums = listOf("sha256", "digest").filterNot(item::isNull).map {
                item.text(it).lowercase(Locale.ROOT).removePrefix("sha256:")
            }.distinct()
            if (checksums.size > 1 || checksums.any { !SHA256.matches(it) }) continue
            assets += RepoAsset(name, url, size, checksums.singleOrNull())
        }
        return assets
    }

    private fun safeFileName(name: String): String {
        require(supportedExtension(name)) { "Only APK and ZIP downloads are supported" }
        val extension = name.substringAfterLast('.').lowercase(Locale.ROOT)
        val stem = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_', '-').take(100).ifBlank { "module" }
        return "$stem.$extension"
    }

    private fun supportedExtension(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("apk", "zip")

    private fun safeHttps(value: String): String? = try {
        httpsUrl(value).toExternalForm()
    } catch (_: IOException) {
        null
    }

    private fun httpsUrl(value: String): URL {
        val uri = try {
            URI(value)
        } catch (error: Exception) {
            throw IOException("Invalid HTTPS URL", error)
        }
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null || uri.rawFragment != null || uri.port !in listOf(-1, 443)) {
            throw IOException("Only HTTPS URLs without credentials or a custom port are allowed")
        }
        return uri.toURL()
    }

    private fun validPackageName(value: String): Boolean = value.length <= 255 && PACKAGE_NAME.matches(value)

    private fun isFresh(file: File): Boolean =
        (System.currentTimeMillis() - file.lastModified()) in 0 until CACHE_MAX_AGE_MS

    private fun ensureDirectory(directory: File) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not create ${directory.name}")
    }

    private fun deadlineAfter(milliseconds: Long): Long = System.nanoTime() + milliseconds * 1_000_000

    private fun checkDeadline(deadline: Long) {
        if (System.nanoTime() - deadline >= 0) throw SocketTimeoutException("Repository operation timed out")
    }

    private fun plainHtml(html: String): String = if (html.isBlank()) "" else
        Html.fromHtml(html.replace(HTML_HIDDEN, ""), Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun extractIconUrl(html: String): String {
        if (html.isBlank()) return ""
        val candidate = ICON_URL.find(html)?.groupValues?.getOrNull(1).orEmpty()
        return safeHttps(candidate).orEmpty()
    }

    private fun JSONObject.text(key: String): String = (opt(key) as? String)?.trim().orEmpty()

    private fun digest(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private companion object {
        const val TAG = "ModuleRepository"
        const val USER_AGENT = "WSPosed"
        const val PREF_CDN = "cdn"
        const val PREF_DOH = "dns-over-https"
        const val PRIMARY = "https://modules.lsposed.org/"
        const val BACKUP = "https://backup.modules.lsposed.org/"
        const val INDEX_PATH = "modules.json"
        const val PAGE_CONCURRENCY = 4
        const val MAX_PAGES = 256
        const val MAX_PAGE_BYTES = 1024L * 1024
        const val MAX_METADATA_BYTES = 20L * 1024 * 1024
        const val MAX_DETAIL_BYTES = 4L * 1024 * 1024
        const val CACHE_MAX_AGE_MS = 60L * 60 * 1000
        const val METADATA_TIMEOUT_MS = 45_000L
        const val DOWNLOAD_TIMEOUT_MS = 15L * 60 * 1000
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 20_000
        const val MAX_REDIRECTS = 5
        const val BUFFER_BYTES = 32 * 1024
        const val ERROR_BYTES = 4096
        val SHA256 = Regex("[0-9a-f]{64}")
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
        val DETAIL_FILE = Regex("module-[0-9a-f]{64}\\.json")
        val HTML_HIDDEN = Regex("<(script|style)\\b[^>]*>.*?</\\1\\s*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val ICON_URL = Regex(
            """(?:src=[\"']|!\[[^]]*]\()([^\"'\s)]+assets/icon[^\"'\s)]*)""",
            RegexOption.IGNORE_CASE,
        )
        val GITHUB_LOGIN = Regex("[A-Za-z0-9-]{1,39}")
        // Multiple repository instances share the same persistent cache.
        val cacheMutex = Mutex()
    }
}
