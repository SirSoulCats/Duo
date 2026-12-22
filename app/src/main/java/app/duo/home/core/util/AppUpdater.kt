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
import java.net.HttpURLConnection
import java.net.URL

/**
 * Авто-обновление через GitHub Releases API (репозиторий `SirSoulCats/Duo`).
 *
 * Два канала:
 *  1. **Скользящая сборка `test-latest`** — пересобирается на каждый push; в ней
 *     свежайшие изменения. Сравнивается по git SHA: статус `/compare/{sha}...{target}`
 *     (`ahead` = в релизе более новая сборка), при недоступности compare — простым
 *     «другой SHA ≠ моей».
 *  2. **Версионные теги `vX.Y.Z`** — официальные релизы фаз.
 *
 * Список релизов, а не `/releases/latest`: все релизы проекта помечены pre-release.
 */
object AppUpdater {

    const val RELEASES_URL = "https://api.github.com/repos/SirSoulCats/Duo/releases?per_page=10"
    const val COMPARE_URL = "https://api.github.com/repos/SirSoulCats/Duo/compare/%s...%s"
    const val TAG_PREFIX = "v"
    const val ROLLING_TAG = "test-latest"

    data class Latest(
        val tagName: String,
        val htmlUrl: String,
        val body: String,
        /** Что показывать человеку: «версия v0.8.3» или «сборка 21e4a2a». */
        val label: String = "версия $tagName",
    )

    /** Новый тег новее текущей версии? Сравнение `MAJOR.MINOR.PATCH[.HOTFIX]` числом,
     *  `v`-префикс и мусорные теги (`test-latest`) игнорируются. */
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

    /** Имя ассета `Duo-0.8.3-debug-21e4a2a.apk` → `21e4a2a`; иначе null. */
    fun extractBuildSha(assetName: String): String? =
        Regex("""-[0-9a-f]{7,40}\.apk$""").find(assetName)
            ?.value?.trimStart('-')?.removeSuffix(".apk")

    /** Одна и та же сборка? Короткий SHA (7, `BuildConfig.GIT_SHA`) — префикс полного (40). */
    fun isSameBuild(a: String, b: String): Boolean {
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return long.startsWith(short)
    }

    private val SHA_RE = Regex("^[0-9a-f]{7,40}$")

    /** Есть ли обновление относительно текущей сборки (скользящий канал, затем теги). */
    suspend fun checkUpdate(): Latest? = withContext(Dispatchers.IO) {
        val raw = withTimeoutOrNull(8_000) { fetchReleases() } ?: return@withContext null
        val releases = runCatching {
            (Json.parseToJsonElement(raw) as? JsonArray)?.filterIsInstance<JsonObject>()
        }.getOrNull() ?: return@withContext null

        // 1) скользящая сборка test-latest: SHA в релизе новее моего?
        val rolling = releases.firstOrNull {
            tagOf(it) == ROLLING_TAG && !isDraft(it)
        }
        val current = BuildConfig.GIT_SHA
        if (rolling != null && SHA_RE.matches(current)) {
            val target = targetSha(rolling)
            if (target != null) {
                val status = compareStatus(current, target)
                val newer = status?.let { it == "ahead" } ?: !isSameBuild(current, target)
                if (newer) {
                    return@withContext toLatest(rolling, label = "сборка ${target.take(7)}")
                }
            }
        }

        // 2) версионные теги
        releases.firstOrNull { tagOf(it)?.let { t -> parseVersion(t) } != null && !isDraft(it) }
            ?.takeIf { isNewer(tagOf(it)!!, BuildConfig.VERSION_NAME) }
            ?.let { return@withContext toLatest(it) }

        null
    }

    /** Свежайший релиз с валидным тегом версии; null — нет сети/релизов. */
    suspend fun fetchLatest(): Latest? = withContext(Dispatchers.IO) {
        val raw = withTimeoutOrNull(8_000) { fetchReleases() } ?: return@withContext null
        runCatching {
            (Json.parseToJsonElement(raw) as? JsonArray)?.filterIsInstance<JsonObject>()
                ?.firstOrNull { tagOf(it)?.let { t -> parseVersion(t) } != null && !isDraft(it) }
                ?.let { toLatest(it) }
        }.getOrNull()
    }

    // ------------------------------------------------------------- разбор

    private fun tagOf(rel: JsonObject): String? =
        (rel["tag_name"] as? JsonPrimitive)?.content

    private fun isDraft(rel: JsonObject): Boolean =
        (rel["draft"] as? JsonPrimitive)?.contentOrNull == "true"

    private fun toLatest(rel: JsonObject, label: String? = null): Latest = Latest(
        tagName = tagOf(rel).orEmpty(),
        htmlUrl = (rel["html_url"] as? JsonPrimitive)?.content
            ?: "https://github.com/SirSoulCats/Duo/releases",
        body = (rel["body"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        label = label ?: "версия ${tagOf(rel).orEmpty()}",
    )

    /** SHA, из которого собран релиз: `target_commitish`, иначе из имени ассета. */
    private fun targetSha(rel: JsonObject): String? {
        ((rel["target_commitish"] as? JsonPrimitive)?.contentOrNull)
            ?.takeIf { SHA_RE.matches(it) }?.let { return it }
        return (rel["assets"] as? JsonArray)
            ?.filterIsInstance<JsonObject>()
            ?.firstNotNullOfOrNull { asset ->
                (asset["name"] as? JsonPrimitive)?.contentOrNull?.let { extractBuildSha(it) }
            }
    }

    /** Статус `/compare/{base}...{head}`: «ahead» = head новее base; null — недоступно. */
    private suspend fun compareStatus(base: String, head: String): String? =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(8_000) {
                runCatching {
                    val conn = URL(COMPARE_URL.format(base, head)).openConnection() as HttpURLConnection
                    try {
                        conn.connectTimeout = 8_000
                        conn.readTimeout = 8_000
                        conn.setRequestProperty("Accept", "application/vnd.github+json")
                        conn.setRequestProperty("User-Agent", "Duo/${BuildConfig.VERSION_NAME}")
                        if (conn.responseCode != 200) return@runCatching null
                        val text = conn.inputStream.bufferedReader().readText()
                        (Json.parseToJsonElement(text) as? JsonObject)
                            ?.let { (it["status"] as? JsonPrimitive)?.contentOrNull }
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
            }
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
