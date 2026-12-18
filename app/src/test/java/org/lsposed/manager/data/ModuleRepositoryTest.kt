package org.lsposed.manager.data

import android.app.Application
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ModuleRepositoryTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val requests = ConcurrentLinkedQueue<String>()
    private val primary = "https://modules.lsposed.org/"
    private val backup = "https://backup.modules.lsposed.org/"

    private fun repository(respond: (String) -> String) = ModuleRepository(context) {
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url.toString()
            requests.add(url)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(respond(url).toResponseBody()).build()
        }
    }

    @Test
    fun primaryCombinesPagesAndReusesTheCompleteIndexOffline() = runBlocking {
        val repo = repository { url ->
            when (url) {
                "${primary}module-list/1.json" -> """{"page":1,"pageCount":2,"total":2,"modules":[{"name":"test.z","description":"Z"}]}"""
                "${primary}module-list/2.json" -> """{"page":2,"pageCount":2,"total":2,"modules":[{"name":"test.a","description":"A","latestRelease":"3-1.0","stargazerCount":8}]}"""
                else -> error("Unexpected URL $url")
            }
        }
        val modules = repo.modules()
        assertEquals(listOf("test.a", "test.z"), modules.map { it.packageName })
        assertEquals("3-1.0", modules.first().latestRelease)
        assertEquals(8, modules.first().stars)
        val offline = repository { error("A fresh cache must not need a connection") }
        assertEquals(modules, offline.modules())
        assertEquals(2, requests.size)
    }

    @Test
    fun inconsistentPagesRequireSelectingThePublicMirror() = runBlocking {
        context.getSharedPreferences("repository-network", 0).edit().putString("cdn", "BLOG").apply()
        val repo = repository { url ->
            when (url) {
                "${primary}module-list/1.json", "${primary}module-list/2.json" ->
                    """{"page":1,"pageCount":2,"total":2,"modules":[{"name":"test.partial"}]}"""
                "${backup}modules.json" -> """[{"name":"test.full"}]"""
                "${backup}module/test.full.json" -> """{"name":"test.full","readme":"Full details"}"""
                else -> error("Unexpected URL $url")
            }
        }
        assertEquals(RepositoryCdn.PRIMARY, repo.networkSettings().cdn)
        context.getSharedPreferences("repository-network", 0).edit().putString("cdn", "AUTO").apply()
        assertEquals(RepositoryCdn.PRIMARY, repo.networkSettings().cdn)
        assertTrue(runCatching { repo.modules() }.exceptionOrNull() is IOException)
        repo.updateNetworkSettings(RepositoryNetworkSettings(cdn = RepositoryCdn.BACKUP))
        assertEquals("test.full", repo.modules().single().packageName)
        assertEquals("Full details", repo.details("test.full").readme)
        assertEquals(4, requests.size)
    }

    @Test
    fun failedRefreshRetainsCachedIndexAndDetailsAndReportsTheHttpStatus() = runBlocking {
        val online = repository { url ->
            when (url) {
                "${backup}modules.json" -> """[{"name":"test.cached","description":"Cached"}]"""
                "${backup}module/test.cached.json" -> """{"name":"test.cached","readme":"Full cached readme"}"""
                else -> error("Unexpected URL $url")
            }
        }
        online.updateNetworkSettings(RepositoryNetworkSettings(cdn = RepositoryCdn.BACKUP))
        val index = online.modules()
        val detail = online.details("test.cached")
        val offline = ModuleRepository(context) {
            OkHttpClient.Builder().addInterceptor { chain ->
                requests.add(chain.request().url.toString())
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(503).message("Unavailable").body("Unavailable".toResponseBody()).build()
            }
        }
        val indexFailures = mutableListOf<String>()
        val detailFailures = mutableListOf<String>()
        assertEquals(index, offline.modules(forceRefresh = true) { indexFailures.add(it.message.orEmpty()) })
        assertEquals(detail, offline.details("test.cached", forceRefresh = true) { detailFailures.add(it.message.orEmpty()) })
        assertTrue(indexFailures.single().contains("HTTP 503"))
        assertTrue(detailFailures.single().contains("HTTP 503"))
        assertEquals(4, requests.size)
        assertEquals(detail, offline.details("test.cached"))
        assertEquals(4, requests.size)
    }

    @Test
    fun interruptedPrimaryRefreshKeepsTheLastCompleteIndex() = runBlocking {
        val repo = repository { url ->
            when (url) {
                "${primary}module-list/1.json" -> """{"page":1,"pageCount":2,"total":2,"modules":[{"name":"test.partial"}]}"""
                "${primary}module-list/2.json" -> throw IOException("Interrupted")
                "${backup}modules.json" -> if (requests.size == 1) """[{"name":"test.cached"}]""" else "[]"
                else -> error("Unexpected URL $url")
            }
        }
        repo.updateNetworkSettings(RepositoryNetworkSettings(cdn = RepositoryCdn.BACKUP))
        val cached = repo.modules()
        assertEquals("test.cached", cached.single().packageName)
        assertEquals(listOf("${backup}modules.json"), requests.toList())
        repo.updateNetworkSettings(RepositoryNetworkSettings())
        assertEquals(cached, repo.modules(forceRefresh = true))
        assertTrue(requests.contains("${primary}module-list/2.json"))
        assertEquals(3, requests.size)
        assertEquals(cached, repo.modules())
    }

    @Test
    fun releaseRejectsNonPackagesAndHonorsPublishedDigest() = runBlocking {
        val repo = repository { "not the published ZIP" }
        val module = repo.parseModule(org.json.JSONObject("""
            {"name":"test.repo","releases":[{"tag_name":"v1","assets":[
              {"name":"app.zip","downloadUrl":"https://example.org/file"},
              {"name":"app.zip","browser_download_url":"https://example.org/file","digest":"sha256:${"0".repeat(64)}"},
              {"name":"broken.zip","downloadUrl":"https://example.org/broken","sha256":"invalid"},
              {"name":"notes.txt","downloadUrl":"https://example.org/notes"}
            ]}]}
        """))
        val assets = module.releases.single().assets
        val error = runCatching { repo.download(assets.first()) }.exceptionOrNull()
        assertTrue("Expected published SHA-256 mismatch, got $error", error is IOException && "SHA-256" in error.message.orEmpty())
        assertEquals(listOf("app.zip"), assets.map { it.name })
    }

    @Test
    fun retryRetainsVerificationAndHistoryAfterCancellation() = runBlocking {
        val repo = repository { "wrong contents" }
        val module = RepoModule("test.repo", "Test")
        val asset = RepoAsset("app.zip", "https://example.org/file", sha256 = "0".repeat(64))
        val release = RepoRelease("1.2", "v1", assets = listOf(asset))
        val queue = DownloadRepository(context, repo)
        val id = queue.enqueue(module, release, asset)
        assertEquals(id, queue.enqueue(module, release, asset))
        queue.cancel(id)
        assertEquals(DownloadStatus.CANCELLED, queue.downloads.value.single().status)
        queue.retry(id)
        queue.retry(id)
        queue.runPending(this)
        val result = withTimeout(5000) { queue.downloads.first { !it.single().active }.single() }
        assertEquals(DownloadStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("SHA-256"))
        assertEquals(listOf(asset.url), requests.toList())
        assertEquals(asset, result.asset)
        assertEquals(result, DownloadRepository(context, repo).downloads.value.single())
        assertTrue(repo.downloadsDir.listFiles().isNullOrEmpty())
    }
}
