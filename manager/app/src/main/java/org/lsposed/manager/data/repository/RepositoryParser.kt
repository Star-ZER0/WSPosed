package org.lsposed.manager.data.repository

import android.text.Html
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.lsposed.manager.data.model.RepoAsset
import org.lsposed.manager.data.model.RepoAuthor
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.model.RepoRelease

internal object RepositoryParser {
    private val SHA256 = Regex("[0-9a-f]{64}")
    private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
    private val HTML_HIDDEN = Regex(
        "<(script|style)\\b[^>]*>.*?</\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val ICON_URL = Regex(
        """(?:src=["']|!\[[^]]*]\()([^"'\s)]+assets/icon[^"'\s)]*)""",
        RegexOption.IGNORE_CASE,
    )
    private val GITHUB_LOGIN = Regex("[A-Za-z0-9-]{1,39}")

    fun validPackageName(value: String): Boolean = value.length <= 255 && PACKAGE_NAME.matches(value)

    fun parseIndex(body: String): List<RepoModule> {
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

    fun parseModule(item: JSONObject): RepoModule {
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
                releases[key] = if (previous == null) {
                    release
                } else {
                    previous.copy(
                        description = previous.description.ifBlank { release.description },
                        prerelease = previous.prerelease || release.prerelease,
                        publishedAt = previous.publishedAt.ifBlank { release.publishedAt },
                        assets = previous.assets + release.assets,
                    )
                }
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
                .firstNotNullOfOrNull { field -> RepositoryHttpClient.safeHttps(item.text(field)) }.orEmpty(),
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
            readmeUrl = RepositoryHttpClient.safeHttps(item.text("readmeUrl")).orEmpty(),
            iconUrl = extractIconUrl(item.text("readmeHTML")),
            source = listOf("sourceUrl", "url").firstNotNullOfOrNull { RepositoryHttpClient.safeHttps(item.text(it)) }.orEmpty(),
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
            listOf("html_url", "url", "link").firstNotNullOfOrNull { RepositoryHttpClient.safeHttps(author.text(it)) }
        } else {
            null
        }
        val profile = url ?: login.takeIf(GITHUB_LOGIN::matches)?.let { "https://github.com/$it" }.orEmpty()
        val avatar = if (author != null) {
            listOf("avatar_url", "avatarUrl", "avatar").firstNotNullOfOrNull { RepositoryHttpClient.safeHttps(author.text(it)) }
        } else {
            null
        }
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
                .firstNotNullOfOrNull { field -> RepositoryHttpClient.safeHttps(item.text(field)) } ?: continue
            if (!RepositoryHttpClient.supportedExtension(name)) continue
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

    private fun plainHtml(html: String): String = if (html.isBlank()) {
        ""
    } else {
        Html.fromHtml(html.replace(HTML_HIDDEN, ""), Html.FROM_HTML_MODE_LEGACY).toString().trim()
    }

    private fun extractIconUrl(html: String): String {
        if (html.isBlank()) return ""
        val candidate = ICON_URL.find(html)?.groupValues?.getOrNull(1).orEmpty()
        return RepositoryHttpClient.safeHttps(candidate).orEmpty()
    }

    internal fun JSONObject.text(key: String): String = (opt(key) as? String)?.trim().orEmpty()
}
