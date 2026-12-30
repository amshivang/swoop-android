// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

internal sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val currentVersion: String) : UpdateState()
    data class Available(val version: String, val downloadUrl: String, val releaseUrl: String) : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

internal object UpdateChecker {
    private const val API_URL = "https://api.github.com/repos/amshivang/swoop-android/releases/latest"
    const val RELEASES_URL = "https://github.com/amshivang/swoop-android/releases"
    private const val MAX_BYTES = 512L * 1024L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(currentVersion: String): UpdateState = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Swoop-Android/$currentVersion")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateState.Failed("GitHub returned HTTP ${response.code}")
                }
                val body = response.body
                if (body.contentLength() > MAX_BYTES) {
                    return@withContext UpdateState.Failed("Response too large")
                }
                val raw = body.byteStream().use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_BYTES) {
                            return@withContext UpdateState.Failed("Response too large")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
                parseRelease(raw, currentVersion)
            }
        }.getOrElse { e ->
            UpdateState.Failed(e.message ?: "Could not check for updates")
        }
    }

    internal fun parseRelease(rawJson: String, currentVersion: String): UpdateState {
        val obj = json.parseToJsonElement(rawJson).jsonObject
        val tag = obj["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (tag.isEmpty()) return UpdateState.Failed("Release version missing")
        val releaseUrl = obj["html_url"]?.jsonPrimitive?.content
            ?.takeIf(::isAllowedGithubUrl) ?: RELEASES_URL
        val apkUrl = obj["assets"]?.jsonArray
            ?.mapNotNull { el ->
                val asset = el.jsonObject
                val name = asset["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.content ?: return@mapNotNull null
                if (name.endsWith(".apk", ignoreCase = true) && isAllowedGithubUrl(url)) url else null
            }
            ?.firstOrNull()
        val version = tag.removePrefix("v").removePrefix("V")
        return if (isNewerVersion(version, currentVersion)) {
            UpdateState.Available(version = version, downloadUrl = apkUrl ?: releaseUrl, releaseUrl = releaseUrl)
        } else {
            UpdateState.UpToDate(currentVersion)
        }
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val a = parseSemver(latest) ?: return false
        val b = parseSemver(current) ?: return false
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }

    private fun parseSemver(raw: String): List<Int>? {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (clean.isEmpty()) return null
        val parts = clean.split('.')
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return nums
    }

    private fun isAllowedGithubUrl(url: String): Boolean =
        url.startsWith("https://github.com/") || url.startsWith("https://objects.githubusercontent.com/")
}
