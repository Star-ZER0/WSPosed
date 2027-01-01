package org.lsposed.manager.data.repository

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import org.lsposed.manager.data.model.RepositoryNetworkSettings

internal const val MAX_DOWNLOAD_BYTES = 256L * 1024 * 1024

internal class SizeLimitException(val limit: Long) : IOException()

internal class DownloadVerificationException(message: String) : IOException(message)

internal class RepositoryHttpClient(
    private val rateLimitText: Regex,
    private val clientBuilder: () -> OkHttpClient.Builder,
) {
    private data class Transport(val settings: RepositoryNetworkSettings, val client: OkHttpClient)

    private val lock = Any()
    private var transport: Transport? = null

    fun invalidate() {
        synchronized(lock) {
            // Already-running transfers keep their client; the next request uses the new settings.
            transport = null
        }
    }

    /** Built lazily on an IO operation and reused until the persisted network settings change. */
    fun clientFor(settings: RepositoryNetworkSettings): OkHttpClient = synchronized(lock) {
        transport?.takeIf { it.settings == settings }?.client
            ?: buildClient(settings).also { transport = Transport(settings, it) }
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

    class Connection(private val response: Response, private val cancellation: Job) : Closeable {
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

    suspend fun fetchBytes(client: OkHttpClient, url: String, limit: Long, deadline: Long): ByteArray = connect(client, httpsUrl(url), "application/json", deadline).use { connection ->
        val output = ByteArrayOutputStream()
        copyLimited(connection.inputStream, output, limit, connection.contentLengthLong, deadline)
        output.toByteArray()
    }

    /** Redirects are handled manually so no hop can downgrade TLS or use another URL scheme. */
    suspend fun connect(client: OkHttpClient, initial: URL, accept: String, deadline: Long): Connection {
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

    companion object {
        const val USER_AGENT = "WSPosed"
        const val METADATA_TIMEOUT_MS = 45_000L
        const val DOWNLOAD_TIMEOUT_MS = 15L * 60 * 1000
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 20_000
        const val MAX_REDIRECTS = 5
        const val BUFFER_BYTES = 32 * 1024
        const val ERROR_BYTES = 4096
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        fun deadlineAfter(milliseconds: Long): Long = System.nanoTime() + milliseconds * 1_000_000

        fun checkDeadline(deadline: Long) {
            if (System.nanoTime() - deadline >= 0) throw SocketTimeoutException("Repository operation timed out")
        }

        fun safeHttps(value: String): String? = try {
            httpsUrl(value).toExternalForm()
        } catch (_: IOException) {
            null
        }

        fun httpsUrl(value: String): URL {
            val uri = try {
                URI(value)
            } catch (error: Exception) {
                throw IOException("Invalid HTTPS URL", error)
            }
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() ||
                uri.rawUserInfo != null || uri.rawFragment != null || uri.port !in listOf(-1, 443)
            ) {
                throw IOException("Only HTTPS URLs without credentials or a custom port are allowed")
            }
            return uri.toURL()
        }

        fun supportedExtension(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("apk", "zip")

        fun safeFileName(name: String): String {
            require(supportedExtension(name)) { "Only APK and ZIP downloads are supported" }
            val extension = name.substringAfterLast('.').lowercase(Locale.ROOT)
            val stem = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('.', '_', '-').take(100).ifBlank { "module" }
            return "$stem.$extension"
        }

        suspend fun copyLimited(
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
    }
}
