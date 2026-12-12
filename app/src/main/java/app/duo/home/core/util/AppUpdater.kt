package app.duo.home.core.util

import app.duo.home.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

/**
 * Авто-обновление через GitHub Releases API (репозиторий `SirSoulCats/Duo`).
 * Список релизов, а не `/releases/latest`: релизы проекта помечены pre-release,
 * а скользящая сборка `test-latest` обновляется при каждом коммите.
 */
object AppUpdater {

    const val RELEASES_URL = "https://api.github.com/repos/SirSoulCats/Duo/releases?per_page=5"
    const val TAG_PREFIX = "v"

    data class Latest(val tagName: String, val htmlUrl: String, val body: String)

    /**
     * Новый тег новее текущей версии? Сравнение `MAJOR.MINOR.PATCH[.HOTFIX]` числом,
     * `v`-префикс и мусорные теги (`test-latest`) игнорируются.
     */
    fun isNewer(latestTag: String, currentVersion: String): Boolean {
        val latest = parseVersion(latestTag) ?: return false
        val current = parseVersion(currentVersion) ?: return false
        val size = maxOf(latest.size, current.size)
        for (i in 0 until size) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    /** `v0.8.3` / `0.8.3` → [0, 8, 3]; не-версионный тег → null. */
    fun parseVersion(tag: String): List<Int>? {
        val cleaned = tag.trim().removePrefix(TAG_PREFIX)
        if (cleaned.isEmpty() || !cleaned.all { it.isDigit() || it == '.' }) return null
        val parts = cleaned.split('.').map { it.toIntOrNull() ?: return null }
        return parts.takeIf { it.isNotEmpty() && it.all { p -> p >= 0 } }
    }

    /** Свежайший релиз с валидным тегом версии; null — нет сети/релизов. */
    suspend fun fetchLatest(): Latest? = withContext(Dispatchers.IO) {
        val raw = withTimeoutOrNull(8_000) { fetchReleases() } ?: return@withContext null
        runCatching {
            val array = Json.parseToJsonElement(raw) as? JsonArray ?: return@runCatching null
            array.filterIsInstance<JsonObject>()
                .filter { (it["draft"] as? JsonPrimitive)?.contentOrNull != "true" }
                .firstOrNull { parseVersion((it["tag_name"] as? JsonPrimitive)?.content.orEmpty()) != null }
                ?.let { rel ->
                    Latest(
                        tagName = (rel["tag_name"] as JsonPrimitive).content,
                        htmlUrl = (rel["html_url"] as? JsonPrimitive)?.content
                            ?: "https://github.com/SirSoulCats/Duo/releases",
                        body = (rel["body"] as? JsonPrimitive)?.content.orEmpty(),
                    )
                }
        }.getOrNull()
    }

    /** Есть ли обновление относительно текущей сборки. */
    suspend fun checkUpdate(): Latest? {
        val latest = fetchLatest() ?: return null
        return latest.takeIf { isNewer(latest.tagName, BuildConfig.VERSION_NAME) }
    }

    private fun fetchReleases(): String? {
        val conn = URL(RELEASES_URL).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Duo/${BuildConfig.VERSION_NAME}")
            if (conn.responseCode != 200) return null
            conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }
}
