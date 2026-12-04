package com.rafathamed.revo

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import java.io.File
import java.util.Locale

/** Thin wrapper over Android's DownloadManager: enqueue, list with live speed, remove, retry. */
class Downloader(ctx: Context, private val prefs: SharedPreferences) {
    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    data class Item(
        val id: Long,
        val title: String,
        val status: Int,
        val total: Long,
        val done: Long,
        val mime: String?,
        val reason: Int,
        val uri: String?,
        val modified: Long,
        val speed: Long
    ) {
        val active get() = status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED
        val finished get() = status == DownloadManager.STATUS_SUCCESSFUL
        val failed get() = status == DownloadManager.STATUS_FAILED
    }

    class Spec(
        val url: String,
        val fileName: String,
        val userAgent: String? = null,
        val referer: String? = null,
        val mime: String? = null,
        val description: String = "تنزيل بواسطة REVO"
    )

    private val lastBytes = HashMap<Long, Long>()
    private val lastTime = HashMap<Long, Long>()
    private val speeds = HashMap<Long, Long>()

    var wifiOnly: Boolean
        get() = prefs.getBoolean("wifi_only", false)
        set(v) { prefs.edit().putBoolean("wifi_only", v).apply() }

    /** Public folder for a file: videos can go to Movies and audio to Music (user setting), everything else to Downloads. */
    fun dirTypeFor(fileName: String, mime: String?): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val m = mime?.lowercase(Locale.ROOT).orEmpty()
        return when {
            (m.startsWith("video/") || ext in MediaRules.videoExt) && prefs.getString("video_dir", "downloads") == "movies" -> Environment.DIRECTORY_MOVIES
            (m.startsWith("audio/") || ext in MediaRules.audioExt) && prefs.getString("audio_dir", "downloads") == "music" -> Environment.DIRECTORY_MUSIC
            else -> Environment.DIRECTORY_DOWNLOADS
        }
    }

    fun enqueue(spec: Spec): Long {
        val dirType = dirTypeFor(spec.fileName, spec.mime)
        val name = uniqueName(dirType, Fmt.safeFileName(spec.fileName))
        val request = DownloadManager.Request(Uri.parse(spec.url)).apply {
            setTitle(name)
            setDescription(T.t(spec.description))
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setAllowedOverMetered(!wifiOnly)
            setAllowedOverRoaming(false)
            if (!spec.mime.isNullOrBlank()) setMimeType(spec.mime)
            if (!spec.userAgent.isNullOrBlank()) addRequestHeader("User-Agent", spec.userAgent)
            if (!spec.referer.isNullOrBlank()) addRequestHeader("Referer", spec.referer)
            val cookies = CookieManager.getInstance().getCookie(spec.url)
            if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
            @Suppress("DEPRECATION")
            setDestinationInExternalPublicDir(dirType, "REVO/$name")
        }
        return dm.enqueue(request)
    }

    /** Avoids DownloadManager's "file already exists" failure on older Android versions. */
    private fun uniqueName(dirType: String, name: String): String {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(dirType), "REVO")
        if (!File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        for (n in 1..999) {
            val candidate = "$base ($n)$ext"
            if (!File(dir, candidate).exists()) return candidate
        }
        return "$base-${System.currentTimeMillis()}$ext"
    }

    fun list(): List<Item> {
        val out = ArrayList<Item>()
        val now = System.currentTimeMillis()
        dm.query(DownloadManager.Query())?.use { c ->
            val iId = c.getColumnIndex(DownloadManager.COLUMN_ID)
            val iTitle = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val iStatus = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val iTotal = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val iDone = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val iMime = c.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
            val iReason = c.getColumnIndex(DownloadManager.COLUMN_REASON)
            val iUri = c.getColumnIndex(DownloadManager.COLUMN_URI)
            val iMod = c.getColumnIndex(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val status = c.getInt(iStatus)
                val done = c.getLong(iDone)
                val speed = trackSpeed(id, status, done, now)
                out.add(
                    Item(
                        id = id,
                        title = (if (iTitle >= 0) c.getString(iTitle) else null)?.takeIf { it.isNotBlank() } ?: T.t("ملف تنزيل"),
                        status = status,
                        total = c.getLong(iTotal),
                        done = done,
                        mime = if (iMime >= 0) c.getString(iMime) else null,
                        reason = if (iReason >= 0) c.getInt(iReason) else 0,
                        uri = if (iUri >= 0) c.getString(iUri) else null,
                        modified = if (iMod >= 0) c.getLong(iMod) else 0L,
                        speed = speed
                    )
                )
            }
        }
        val alive = out.map { it.id }.toSet()
        lastBytes.keys.retainAll(alive); lastTime.keys.retainAll(alive); speeds.keys.retainAll(alive)
        return out
    }

    private fun trackSpeed(id: Long, status: Int, done: Long, now: Long): Long {
        if (status != DownloadManager.STATUS_RUNNING) {
            speeds.remove(id); lastBytes[id] = done; lastTime[id] = now
            return 0L
        }
        val pb = lastBytes[id]
        val pt = lastTime[id]
        if (pb != null && pt != null && now - pt >= 700) {
            val instant = ((done - pb).coerceAtLeast(0L) * 1000L) / (now - pt)
            val old = speeds[id] ?: instant
            speeds[id] = (old + instant) / 2
            lastBytes[id] = done; lastTime[id] = now
        } else if (pb == null || pt == null) {
            lastBytes[id] = done; lastTime[id] = now
        }
        return speeds[id] ?: 0L
    }

    /** Removes the task; for finished downloads Android also deletes the file. */
    fun remove(id: Long) { dm.remove(id) }

    fun uriFor(id: Long): Uri? = dm.getUriForDownloadedFile(id)
    fun mimeFor(id: Long): String? = dm.getMimeTypeForDownloadedFile(id)

    fun retry(item: Item): Long? {
        val u = item.uri ?: return null
        val id = enqueue(Spec(url = u, fileName = item.title, mime = item.mime))
        dm.remove(item.id)
        return id
    }

    fun reasonText(item: Item): String = when (item.reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> T.t("لا توجد مساحة كافية")
        DownloadManager.ERROR_CANNOT_RESUME -> T.t("تعذر استئناف التنزيل")
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> T.t("الملف موجود مسبقًا")
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_TOO_MANY_REDIRECTS, DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> T.t("رفض المصدر الطلب أو انتهى الرابط")
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> T.t("وحدة التخزين غير متاحة")
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> T.t("بانتظار شبكة Wi‑Fi")
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> T.t("بانتظار الاتصال بالشبكة")
        DownloadManager.PAUSED_WAITING_TO_RETRY -> T.t("ستتم إعادة المحاولة")
        else -> ""
    }

    companion object {
        fun typeOf(item: Item): String {
            val mime = item.mime?.lowercase(Locale.ROOT).orEmpty()
            val ext = item.title.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when {
                mime.startsWith("video/") || ext in MediaRules.videoExt -> "video"
                mime.startsWith("audio/") || ext in MediaRules.audioExt -> "audio"
                mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp") -> "image"
                else -> "file"
            }
        }
    }
}
