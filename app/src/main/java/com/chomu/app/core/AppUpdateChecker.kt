package com.chomu.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionTag: String,
    val title: String,
    val notes: String,
    val releasePageUrl: String,
    val apkUrl: String?
)

/** Checks the CHOMU GitHub Releases feed for a newer version. Uses INTERNET only. */
object AppUpdateChecker {

    fun parseRelease(rawJson: String, currentVersion: String): UpdateInfo? {
        val root = runCatching { Json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tag.isEmpty() || TextTools.compareVersions(tag, currentVersion) <= 0) return null
        val apk = root["assets"]?.jsonArray?.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            if (o["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true)
                o["browser_download_url"]?.jsonPrimitive?.contentOrNull else null
        }?.firstOrNull()
        return UpdateInfo(
            versionTag = tag,
            title = root["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "CHOMU $tag" },
            notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().take(2000),
            releasePageUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
                ?: AppSettings.RELEASES_PAGE_URL,
            apkUrl = apk
        )
    }

    suspend fun check(currentVersion: String): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(AppSettings.RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CHOMU-Android/$currentVersion")
            }
            try {
                if (conn.responseCode == 404) return@runCatching null
                if (conn.responseCode !in 200..299) error("GitHub HTTP ${conn.responseCode}")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseRelease(body, currentVersion)
            } finally {
                conn.disconnect()
            }
        }
    }
}
