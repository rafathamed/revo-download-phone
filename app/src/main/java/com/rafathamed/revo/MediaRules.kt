package com.rafathamed.revo

import java.util.Locale

enum class MediaKind { VIDEO, AUDIO }

data class DetectedMedia(
    val url: String,
    val kind: MediaKind,
    val ext: String,
    val referer: String?,
    val pageTitle: String?
)

/**
 * Rules for the in-browser "detected media" button.
 *
 * REVO only offers files that a page itself loads from a plain https URL with a media file
 * extension. It never extracts streams from platforms whose terms forbid downloading
 * (see [protectedHosts]), and it ignores segmented/adaptive streams (HLS/DASH) and DRM.
 */
object MediaRules {
    val videoExt = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "ogv")
    val audioExt = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac")

    private val protectedHosts = listOf(
        "youtube.com", "youtu.be", "googlevideo.com", "ytimg.com", "youtube-nocookie.com",
        "facebook.com", "fbcdn.net", "instagram.com", "cdninstagram.com",
        "tiktok.com", "tiktokcdn.com", "tiktokv.com",
        "twitter.com", "x.com", "twimg.com",
        "netflix.com", "nflxvideo.net", "primevideo.com", "aiv-cdn.net", "disneyplus.com", "hulu.com", "max.com", "hbomax.com",
        "spotify.com", "scdn.co", "soundcloud.com", "sndcdn.com",
        "vimeo.com", "vimeocdn.com", "dailymotion.com", "dmcdn.net", "twitch.tv", "ttvnw.net"
    )

    fun isProtectedPlatform(host: String?): Boolean {
        val h = host?.lowercase(Locale.ROOT) ?: return false
        return protectedHosts.any { h == it || h.endsWith(".$it") }
    }

    fun classify(url: String): MediaKind? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        if (isProtectedPlatform(Fmt.hostOf(url))) return null
        val ext = Fmt.extensionOf(url)
        return when (ext) {
            in videoExt -> MediaKind.VIDEO
            in audioExt -> MediaKind.AUDIO
            else -> null
        }
    }

    fun kindFromMime(mime: String?): MediaKind? {
        val m = mime?.lowercase(Locale.ROOT) ?: return null
        return when {
            m.startsWith("video/") -> MediaKind.VIDEO
            m.startsWith("audio/") -> MediaKind.AUDIO
            else -> null
        }
    }

    /** Responses that are playlists/manifests or pages, not a downloadable media file. */
    fun isUnsupportedMime(mime: String?): Boolean {
        val m = mime?.lowercase(Locale.ROOT) ?: return false
        return m.startsWith("text/") || m.contains("mpegurl") || m.contains("dash+xml") || m.contains("json") || m.contains("xml")
    }
}

/** Thread-safe list of media found on the current page. Duplicates (same host + path) are ignored. */
class MediaCollector(private val limit: Int = 40) {
    private val items = LinkedHashMap<String, DetectedMedia>()

    private fun keyOf(url: String): String = (Fmt.hostOf(url) ?: "") + "/" + Fmt.pathOf(url).lowercase(Locale.ROOT)

    @Synchronized
    fun add(media: DetectedMedia): Boolean {
        val key = keyOf(media.url)
        if (items.containsKey(key)) return false
        if (items.size >= limit) items.remove(items.keys.first())
        items[key] = media
        return true
    }

    @Synchronized fun clear() = items.clear()
    @Synchronized fun snapshot(): List<DetectedMedia> = items.values.toList()
    @Synchronized fun size(): Int = items.size
}
