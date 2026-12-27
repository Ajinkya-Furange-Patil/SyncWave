package com.syncwave.app.util

import android.content.Context
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import com.syncwave.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor
import org.json.JSONObject

/**
 * Lightweight, privacy-safe GitHub Releases update checker for Profile -> App Updates.
 * Only queries GitHub's public `/releases/latest` endpoint when explicitly triggered or when
 * online auto-check is enabled on a validated internet connection. Never touches LAN sessions.
 */
object AppUpdateChecker {

    private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L

    enum class Status {
        UPDATE_AVAILABLE,
        UP_TO_DATE,
        OFFLINE_OR_ERROR
    }

    data class UpdateCheckResult(
        val status: Status,
        val currentVersion: String,
        val latestVersion: String,
        val downloadUrl: String,
        val releaseUrl: String,
        val releaseNotes: String
    )

    fun normalizeTag(version: String): String {
        val raw = version.trim()
        return raw.removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
    }

    /**
     * Converts GitHub Release Markdown (headings, **bold**, __bold__, `code`, bullets, and links)
     * into styled Android Spanned text so literal asterisks never leak into the UI.
     */
    fun formatReleaseNotes(rawMarkdown: String, maxChars: Int = 1_200): CharSequence {
        val trimmed = rawMarkdown.replace("\r\n", "\n").trim()
        if (trimmed.isBlank()) return ""

        val clipped = if (trimmed.length > maxChars) {
            val cut = trimmed.lastIndexOf('\n', maxChars).takeIf { it > maxChars / 2 }
                ?: trimmed.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 }
                ?: maxChars
            trimmed.substring(0, cut).trimEnd() + "…"
        } else {
            trimmed
        }

        val ssb = SpannableStringBuilder()
        val lines = clipped.split('\n')
        val inlinePattern = Regex("""\*\*([^*\n]+)\*\*|__([^_\n]+)__|`([^`\n]+)`|\[([^\]\n]+)\]\((https?://[^)\s]+)\)|(https?://[^\s<)]+)""")

        lines.forEachIndexed { idx, origLine ->
            if (idx > 0) ssb.append('\n')
            val line = origLine.trimEnd()
            val headingMatch = Regex("""^#{1,6}\s+(.+)$""").matchEntire(line.trimStart())
            if (headingMatch != null) {
                val start = ssb.length
                val headingText = headingMatch.groupValues[1]
                appendInlineMarkdown(ssb, headingText, inlinePattern)
                ssb.setSpan(StyleSpan(Typeface.BOLD), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                return@forEachIndexed
            }

            val bulletMatch = Regex("""^(\s*)[-*]\s+(.+)$""").matchEntire(line)
            val content = if (bulletMatch != null) {
                ssb.append(bulletMatch.groupValues[1]).append("• ")
                bulletMatch.groupValues[2]
            } else {
                line
            }
            appendInlineMarkdown(ssb, content, inlinePattern)
        }
        return ssb
    }

    private fun appendInlineMarkdown(
        ssb: SpannableStringBuilder,
        text: String,
        pattern: Regex
    ) {
        var cursor = 0
        for (match in pattern.findAll(text)) {
            if (match.range.first > cursor) {
                ssb.append(text.substring(cursor, match.range.first))
            }
            val start = ssb.length
            when {
                match.groups[1] != null -> {
                    ssb.append(match.groupValues[1])
                    ssb.setSpan(StyleSpan(Typeface.BOLD), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                match.groups[2] != null -> {
                    ssb.append(match.groupValues[2])
                    ssb.setSpan(StyleSpan(Typeface.BOLD), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                match.groups[3] != null -> {
                    ssb.append(match.groupValues[3])
                    ssb.setSpan(TypefaceSpan("monospace"), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                match.groups[4] != null && match.groups[5] != null -> {
                    ssb.append(match.groupValues[4])
                    ssb.setSpan(URLSpan(match.groupValues[5]), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                match.groups[6] != null -> {
                    val url = match.groupValues[6]
                    ssb.append(url)
                    ssb.setSpan(URLSpan(url), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            ssb.append(text.substring(cursor))
        }
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String = BuildConfig.VERSION_NAME): Boolean {
        val remoteParts = normalizeTag(remoteVersion).split('.').mapNotNull { it.toIntOrNull() }
        val localParts = normalizeTag(currentVersion).split('.').mapNotNull { it.toIntOrNull() }
        if (remoteParts.isEmpty() || localParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    fun parseGitHubReleaseJson(
        rawJson: String,
        currentVersion: String = BuildConfig.VERSION_NAME,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS
    ): UpdateCheckResult? {
        return runCatching {
            val obj = JSONObject(rawJson)
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isBlank()) return@runCatching null
            val releaseUrl = obj.optString("html_url", Constants.GITHUB_LATEST_RELEASE_URL)
                .ifBlank { Constants.GITHUB_LATEST_RELEASE_URL }
            val notes = obj.optString("body", "").trim()

            val assets = obj.optJSONArray("assets")
            val apkUrls = linkedMapOf<String, String>()
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val item = assets.optJSONObject(i) ?: continue
                    val name = item.optString("name", "")
                    val url = item.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        apkUrls[name.lowercase()] = url
                    }
                }
            }

            val preferredAbiUrl = supportedAbis.firstNotNullOfOrNull { abi ->
                val cleanAbi = abi.lowercase()
                apkUrls.entries.firstOrNull { it.key.contains(cleanAbi) }?.value
            }
            val universalUrl = apkUrls.entries.firstOrNull { it.key.contains("universal") }?.value
            val downloadUrl = preferredAbiUrl ?: universalUrl ?: apkUrls.values.firstOrNull() ?: releaseUrl

            val status = if (isNewerVersion(tag, currentVersion)) {
                Status.UPDATE_AVAILABLE
            } else {
                Status.UP_TO_DATE
            }
            UpdateCheckResult(
                status = status,
                currentVersion = currentVersion,
                latestVersion = tag,
                downloadUrl = downloadUrl,
                releaseUrl = releaseUrl,
                releaseNotes = notes
            )
        }.getOrNull()
    }

    fun loadCachedResult(
        context: Context,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult? {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val latest = prefs.getString(Constants.PREF_LATEST_KNOWN_VERSION, "").orEmpty()
        if (latest.isBlank()) return null
        val dlUrl = prefs.getString(Constants.PREF_LATEST_KNOWN_APK_URL, Constants.GITHUB_LATEST_RELEASE_URL)
            ?.ifBlank { Constants.GITHUB_LATEST_RELEASE_URL }
            ?: Constants.GITHUB_LATEST_RELEASE_URL
        val relUrl = prefs.getString(Constants.PREF_LATEST_KNOWN_RELEASE_URL, Constants.GITHUB_LATEST_RELEASE_URL)
            ?.ifBlank { Constants.GITHUB_LATEST_RELEASE_URL }
            ?: Constants.GITHUB_LATEST_RELEASE_URL
        val notes = prefs.getString(Constants.PREF_LATEST_KNOWN_NOTES, "").orEmpty()
        val status = if (isNewerVersion(latest, currentVersion)) {
            Status.UPDATE_AVAILABLE
        } else {
            Status.UP_TO_DATE
        }
        return UpdateCheckResult(
            status = status,
            currentVersion = currentVersion,
            latestVersion = latest,
            downloadUrl = dlUrl,
            releaseUrl = relUrl,
            releaseNotes = notes
        )
    }

    fun saveCachedResult(context: Context, result: UpdateCheckResult, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(Constants.PREF_LAST_UPDATE_CHECK_MS, nowMs)
            .putString(Constants.PREF_LATEST_KNOWN_VERSION, result.latestVersion)
            .putString(Constants.PREF_LATEST_KNOWN_APK_URL, result.downloadUrl)
            .putString(Constants.PREF_LATEST_KNOWN_RELEASE_URL, result.releaseUrl)
            .putString(Constants.PREF_LATEST_KNOWN_NOTES, result.releaseNotes)
            .apply()
    }

    fun isAutoCheckEnabled(context: Context): Boolean {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(Constants.PREF_AUTO_CHECK_UPDATES, true)
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(Constants.PREF_AUTO_CHECK_UPDATES, enabled)
            .apply()
    }

    fun isOnlineValidated(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun shouldAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) return false
        if (!isAutoCheckEnabled(context)) return false
        val last = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(Constants.PREF_LAST_UPDATE_CHECK_MS, 0L)
        if ((nowMs - last) < AUTO_CHECK_INTERVAL_MS) return false
        return isOnlineValidated(context)
    }

    fun checkNow(
        context: Context,
        executor: Executor,
        apiUrl: String = Constants.GITHUB_LATEST_RELEASE_API_URL,
        onComplete: (UpdateCheckResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val current = BuildConfig.VERSION_NAME
        executor.execute {
            val result = try {
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TaalMesh/$current")
                }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    ""
                }
                conn.disconnect()
                val parsed = if (body.isNotBlank()) parseGitHubReleaseJson(body, current) else null
                if (parsed != null) {
                    saveCachedResult(appCtx, parsed)
                    parsed
                } else {
                    UpdateCheckResult(
                        status = Status.OFFLINE_OR_ERROR,
                        currentVersion = current,
                        latestVersion = current,
                        downloadUrl = Constants.GITHUB_LATEST_RELEASE_URL,
                        releaseUrl = Constants.GITHUB_LATEST_RELEASE_URL,
                        releaseNotes = ""
                    )
                }
            } catch (_: Exception) {
                UpdateCheckResult(
                    status = Status.OFFLINE_OR_ERROR,
                    currentVersion = current,
                    latestVersion = current,
                    downloadUrl = Constants.GITHUB_LATEST_RELEASE_URL,
                    releaseUrl = Constants.GITHUB_LATEST_RELEASE_URL,
                    releaseNotes = ""
                )
            }
            onComplete(result)
        }
    }
}
