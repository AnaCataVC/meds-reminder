package com.medsreminder.data.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int = when {
        major != other.major -> major.compareTo(other.major)
        minor != other.minor -> minor.compareTo(other.minor)
        else -> patch.compareTo(other.patch)
    }
}

data class ReleaseAsset(
    val name: String,
    val contentType: String,
    val downloadUrl: String
)

data class UpdateInfo(
    val latestVersion: String,
    val currentVersion: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String
)

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data object SkippedCooldown : UpdateCheckResult
    data class Error(val message: String? = null) : UpdateCheckResult
}

object GitHubUpdateChecker {
    private const val PREFS_NAME = "github_update_checker"
    private const val KEY_LAST_CHECKED_AT = "last_checked_at"
    private const val KEY_ETAG = "etag"
    private const val KEY_CACHED_JSON = "cached_release_json"
    private const val KEY_RATE_LIMIT_RESET_MS = "rate_limit_reset_ms"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"

    private const val CHECK_COOLDOWN_MS = 24L * 60L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_NOTES_LENGTH = 1_500
    private const val APK_CONTENT_TYPE = "application/vnd.android.package-archive"
    private const val HTTP_TOO_MANY_REQUESTS = 429

    /**
     * Parses a version string like "v1.12.3", "0.10.3", "1.2", or "1.0.0+build".
     * Returns null for invalid strings or prereleases (e.g. "1.2.3-beta.1").
     */
    fun parseSemVer(raw: String): SemVer? {
        val withoutBuild = raw.trim().removePrefix("v").removePrefix("V").substringBefore('+')
        val parts = if (withoutBuild.isNotEmpty() && !withoutBuild.contains('-')) {
            withoutBuild.split('.')
        } else {
            emptyList()
        }
        val nums = if (parts.size in 2..3) parts.mapNotNull { it.toIntOrNull() } else emptyList()
        return if (nums.size == parts.size && nums.size in 2..3 && nums.all { it >= 0 }) {
            SemVer(major = nums[0], minor = nums[1], patch = nums.getOrElse(2) { 0 })
        } else {
            null
        }
    }

    fun isNewerVersion(current: String, candidate: String): Boolean {
        val currentVer = parseSemVer(current)
        val candidateVer = parseSemVer(candidate)
        return currentVer != null && candidateVer != null && candidateVer > currentVer
    }

    /**
     * Picks the best download URL for a release:
     * - Single APK asset -> direct browser_download_url (1-tap download).
     * - Multiple APK assets -> unique "universal" or preferredAbi match, else release HTML page.
     * - No APK assets -> release HTML page.
     */
    fun selectApkAsset(
        assets: List<ReleaseAsset>,
        releaseHtmlUrl: String,
        preferredAbi: String? = null
    ): String {
        val apkAssets = assets.filter { asset ->
            asset.downloadUrl.isNotBlank() &&
                (
                    asset.contentType.equals(APK_CONTENT_TYPE, ignoreCase = true) ||
                        asset.name.endsWith(".apk", ignoreCase = true)
                    )
        }
        val universal = apkAssets.filter { it.name.contains("universal", ignoreCase = true) }
        val abiMatches = if (!preferredAbi.isNullOrBlank()) {
            apkAssets.filter { it.name.contains(preferredAbi, ignoreCase = true) }
        } else {
            emptyList()
        }
        return when {
            apkAssets.size == 1 -> apkAssets.first().downloadUrl
            universal.size == 1 -> universal.first().downloadUrl
            abiMatches.size == 1 -> abiMatches.first().downloadUrl
            else -> releaseHtmlUrl
        }
    }

    fun parseReleaseJson(
        jsonBody: String,
        currentVersion: String,
        preferredAbi: String? = Build.SUPPORTED_ABIS.firstOrNull()
    ): UpdateInfo? {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
        val tagName = root?.optString("tag_name")?.trim().orEmpty()
        val validRelease = root != null &&
            !root.optBoolean("draft", false) &&
            !root.optBoolean("prerelease", false) &&
            tagName.isNotEmpty() &&
            isNewerVersion(currentVersion, tagName)

        return if (!validRelease) {
            null
        } else {
            val htmlUrl = root.optString("html_url").trim()
            val assets = parseAssets(root.optJSONArray("assets"))
            val downloadUrl = selectApkAsset(assets, htmlUrl, preferredAbi)
            if (downloadUrl.isBlank()) {
                null
            } else {
                val rawBody = root.optString("body").trim()
                val notes = if (rawBody.length > MAX_NOTES_LENGTH) {
                    rawBody.take(MAX_NOTES_LENGTH).trimEnd() + "â€¦"
                } else {
                    rawBody
                }
                UpdateInfo(
                    latestVersion = tagName.removePrefix("v").removePrefix("V"),
                    currentVersion = currentVersion.removePrefix("v").removePrefix("V"),
                    releaseNotes = notes,
                    downloadUrl = downloadUrl,
                    releasePageUrl = htmlUrl
                )
            }
        }
    }

    private fun parseAssets(array: JSONArray?): List<ReleaseAsset> {
        if (array == null) return emptyList()
        val list = mutableListOf<ReleaseAsset>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                ReleaseAsset(
                    name = obj.optString("name"),
                    contentType = obj.optString("content_type"),
                    downloadUrl = obj.optString("browser_download_url")
                )
            )
        }
        return list
    }

    fun getInstalledVersionName(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull()
    }

    fun dismissVersion(context: Context, version: String) {
        val normalized = version.removePrefix("v").removePrefix("V")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_VERSION, normalized)
            .apply()
    }

    fun isVersionDismissed(context: Context, version: String): Boolean {
        val normalized = version.removePrefix("v").removePrefix("V")
        val dismissed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_VERSION, null)
        return dismissed != null && dismissed == normalized
    }

    suspend fun checkForUpdate(
        context: Context,
        owner: String,
        repo: String,
        force: Boolean = false
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getInstalledVersionName(context)
            ?: return@withContext UpdateCheckResult.Error("Missing installed version")
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        if (!force) {
            val rateLimitReset = prefs.getLong(KEY_RATE_LIMIT_RESET_MS, 0L)
            if (now < rateLimitReset) {
                return@withContext UpdateCheckResult.SkippedCooldown
            }
            val lastChecked = prefs.getLong(KEY_LAST_CHECKED_AT, 0L)
            if (now - lastChecked < CHECK_COOLDOWN_MS) {
                return@withContext UpdateCheckResult.SkippedCooldown
            }
        }

        val endpoint = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val cachedEtag = prefs.getString(KEY_ETAG, null)
        val cachedJson = prefs.getString(KEY_CACHED_JSON, null)

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "$repo-Android/$currentVersion")
                if (!cachedEtag.isNullOrBlank() && !cachedJson.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", cachedEtag)
                }
            }

            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val newEtag = connection.getHeaderField("ETag")
                    prefs.edit()
                        .putLong(KEY_LAST_CHECKED_AT, now)
                        .putString(KEY_ETAG, newEtag)
                        .putString(KEY_CACHED_JSON, body)
                        .remove(KEY_RATE_LIMIT_RESET_MS)
                        .apply()
                    val info = parseReleaseJson(body, currentVersion)
                    if (info != null) {
                        UpdateCheckResult.Available(info)
                    } else {
                        UpdateCheckResult.UpToDate
                    }
                }

                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    prefs.edit()
                        .putLong(KEY_LAST_CHECKED_AT, now)
                        .remove(KEY_RATE_LIMIT_RESET_MS)
                        .apply()
                    val info = cachedJson?.let { parseReleaseJson(it, currentVersion) }
                    if (info != null) {
                        UpdateCheckResult.Available(info)
                    } else {
                        UpdateCheckResult.UpToDate
                    }
                }

                HttpURLConnection.HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS -> {
                    val resetEpochSec = connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
                    if (resetEpochSec != null) {
                        prefs.edit()
                            .putLong(KEY_RATE_LIMIT_RESET_MS, resetEpochSec * 1_000L)
                            .apply()
                    }
                    UpdateCheckResult.Error("HTTP $code")
                }

                else -> UpdateCheckResult.Error("HTTP $code")
            }
        } catch (e: java.io.IOException) {
            UpdateCheckResult.Error(e.message)
        } finally {
            connection?.disconnect()
        }
    }
}
