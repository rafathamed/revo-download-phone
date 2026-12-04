package com.rafathamed.revo

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** Pure helpers (no Android dependencies) so they can be unit-tested on a plain JVM. */
object Fmt {
    fun bytes(b: Long): String {
        if (b < 0) return "—"
        if (b < 1024) return "$b B"
        val kb = b / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun speed(bytesPerSecond: Long): String = if (bytesPerSecond <= 0) "" else bytes(bytesPerSecond) + "/s"

    /** Remaining time as a language-neutral clock, e.g. "2:35" or "1:02:10". Returns "" when unknown. */
    fun eta(remainingBytes: Long, bytesPerSecond: Long): String {
        if (remainingBytes <= 0 || bytesPerSecond <= 0) return ""
        val s = remainingBytes / bytesPerSecond
        return if (s < 3600) String.format(Locale.US, "%d:%02d", s / 60, s % 60)
        else String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }

    fun safeFileName(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').take(120)
        return if (clean.isBlank()) "REVO_" + System.currentTimeMillis() else clean
    }

    private val repoPart = Regex("[A-Za-z0-9_.-]+")
    fun isValidRepo(repo: String): Boolean {
        val p = repo.trim().split("/")
        return p.size == 2 && p.all { it.isNotBlank() && it != "." && it != ".." && repoPart.matches(it) }
    }

    private val urlRegex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = urlRegex.find(text) ?: return null
        return m.value.trimEnd('.', ',', ')', ';', '!', '?')
    }

    private val hostRegex = Regex("^https?://(?:[^/?#@]*@)?([^/?#:]+)", RegexOption.IGNORE_CASE)
    fun hostOf(url: String): String? = hostRegex.find(url.trim())?.groupValues?.get(1)?.lowercase(Locale.ROOT)

    fun pathOf(url: String): String {
        val noScheme = url.substringAfter("://", url)
        val cut = noScheme.indexOfAny(charArrayOf('?', '#'))
        val base = if (cut >= 0) noScheme.substring(0, cut) else noScheme
        return if (base.contains('/')) base.substringAfter('/') else ""
    }

    fun extensionOf(url: String): String {
        val last = pathOf(url).substringAfterLast('/')
        val dot = last.lastIndexOf('.')
        return if (dot < 0 || dot == last.length - 1) "" else last.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun fileNameFromUrl(url: String): String? {
        val last = pathOf(url).substringAfterLast('/')
        if (last.isBlank()) return null
        return try { URLDecoder.decode(last, "UTF-8") } catch (_: Exception) { last }
    }

    /** Turns whatever the user typed into a loadable https URL or a web-search URL. */
    fun resolveInput(raw: String): String {
        val value = raw.trim()
        return when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://duckduckgo.com/?q=" + URLEncoder.encode(value, "UTF-8")
        }
    }

    private val qualityP = Regex("(?<![0-9])(2160|1440|1080|720|576|480|360|240|144)p", RegexOption.IGNORE_CASE)
    private val qualityX = Regex("[0-9]{3,4}x(2160|1440|1080|720|576|480|360|240|144)(?![0-9])", RegexOption.IGNORE_CASE)

    /** Vertical resolution hinted by the URL (e.g. ".../clip_720p.mp4" or "1280x720"), or 0 when unknown. */
    fun qualityOf(url: String): Int {
        val path = pathOf(url)
        val m = qualityP.find(path) ?: qualityX.find(path) ?: return 0
        return m.groupValues[1].toIntOrNull() ?: 0
    }

    private val trustedApkHosts = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com", "github-releases.githubusercontent.com")

    /** A self-update APK may only come from the configured repository's GitHub Releases. */
    fun isTrustedApkUrl(url: String, repo: String): Boolean {
        if (!url.startsWith("https://", true)) return false
        val host = hostOf(url) ?: return false
        if (host !in trustedApkHosts) return false
        return if (host == "github.com") url.lowercase(Locale.ROOT).startsWith("https://github.com/${repo.trim().lowercase(Locale.ROOT)}/releases/") else true
    }
}
