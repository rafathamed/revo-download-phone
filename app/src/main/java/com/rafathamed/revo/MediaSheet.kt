package com.rafathamed.revo

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * "Choose what to download" bottom sheet. Lists the direct media files found for a page (or a pasted link),
 * sorted by the quality hinted in the URL, with a video/audio filter. Each file is checked with a HEAD request
 * (size / type) and only files that look like real media can be downloaded.
 */
class MediaSheet(
    private val host: Host,
    items: List<DetectedMedia>,
    private val userAgent: String,
    private val pageTitle: String?,
    private val title: String? = null
) {
    private val ui = host.ui

    /** Highest hinted resolution first, then videos before audio, then original order. */
    private val sorted: List<DetectedMedia> = items.withIndex()
        .sortedWith(compareBy<IndexedValue<DetectedMedia>>({ it.value.kind != MediaKind.VIDEO }, { -Fmt.qualityOf(it.value.url) }, { it.index }))
        .map { it.value }

    private var filter: MediaKind? = null
    private lateinit var list: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var dialog: Dialog

    fun show() {
        val ctx = host.activity
        dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val r = ui.dp(22).toFloat()
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = ui.layoutDir
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(16))
            background = GradientDrawable().apply { setColor(ui.surface); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        }
        sheet.addView(View(ctx).apply { background = ui.rounded(ui.line, 3) }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        sheet.addView(ui.space(12))
        sheet.addView(ui.tv(title ?: T.f("الوسائط المكتشفة (%s)", sorted.size), 17, ui.ink, true))
        sheet.addView(ui.tv(if (title != null) "نفحص الرابط ثم نعرض الحجم والنوع قبل التنزيل." else "ملفات مباشرة وجدناها في الصفحة، مرتبة من الأعلى جودة. اختر ما تريد تنزيله.", 11, ui.muted))
        sheet.addView(ui.space(10))

        val hasVideo = sorted.any { it.kind == MediaKind.VIDEO }
        val hasAudio = sorted.any { it.kind == MediaKind.AUDIO }
        chips = ui.row()
        if (hasVideo && hasAudio) {
            sheet.addView(chips)
            sheet.addView(ui.space(10))
            renderChips()
        }

        list = ui.column()
        val scroll = ScrollView(ctx).apply { addView(list) }
        sheet.addView(scroll, LinearLayout.LayoutParams(ui.MATCH, ViewGroup.LayoutParams.WRAP_CONTENT))
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        scroll.post { if (scroll.height > maxH) scroll.layoutParams = scroll.layoutParams.apply { height = maxH } }
        renderList()

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }

    private fun renderChips() {
        chips.removeAllViews()
        listOf<Pair<MediaKind?, String>>(null to "الكل", MediaKind.VIDEO to "فيديو", MediaKind.AUDIO to "صوت").forEach { (kind, label) ->
            val selected = kind == filter
            val chip = ui.tv(label, 12, if (selected) Color.WHITE else ui.brand, true).apply {
                gravity = Gravity.CENTER
                setPadding(ui.dp(16), 0, ui.dp(16), 0)
                background = ui.pressable(if (selected) ui.brand else ui.brandSoft, 18)
                ui.clickable(this) { filter = kind; renderChips(); renderList() }
            }
            chips.addView(chip, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(34)))
            chips.addView(ui.hspace(8))
        }
    }

    private fun renderList() {
        list.removeAllViews()
        sorted.filter { filter == null || it.kind == filter }.forEach { list.addView(buildRow(it)); list.addView(ui.space(8)) }
    }

    private fun buildRow(media: DetectedMedia): LinearLayout {
        val ctx = host.activity
        val tone = if (media.kind == MediaKind.VIDEO) ui.red else ui.orange
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
            background = ui.rounded(ui.field, 14, ui.line)
        }
        val tile = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(Color.argb(30, Color.red(tone), Color.green(tone), Color.blue(tone)), 12)
            addView(ui.icon(if (media.kind == MediaKind.VIDEO) R.drawable.ic_play else R.drawable.ic_music, tone, 22))
        }
        row.addView(tile, ui.lpDp(44, 44))

        val labels = ui.column().apply { setPadding(ui.dp(10), 0, ui.dp(8), 0) }
        labels.addView(ui.tv(nameFor(media, null), 12, ui.ink, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val quality = Fmt.qualityOf(media.url)
        val kindLabel = T.t(if (media.kind == MediaKind.VIDEO) "فيديو" else "صوت") +
            (if (quality > 0) " · ${quality}p" else "") +
            (if (media.ext.isNotEmpty()) " · ${media.ext.uppercase()}" else "")
        val meta = ui.tv("", 10, ui.muted).apply { text = kindLabel + " · " + T.t("جارٍ فحص الحجم…") }
        labels.addView(meta)
        row.addView(labels, ui.lp(0, ui.WRAP, 1f))

        val button: TextView = ui.pill("تنزيل", ui.brand, Color.WHITE, 36, 12) { }
        button.alpha = 0.45f
        button.isEnabled = false
        row.addView(button, ui.lpDp(74, 36))

        host.background {
            val cookies = CookieManager.getInstance().getCookie(media.url)
            val head = Net.head(media.url, userAgent, media.referer, cookies)
            host.onMain {
                val verdict = judge(head)
                if (verdict != null) {
                    meta.text = "$kindLabel · $verdict"
                    meta.setTextColor(ui.red)
                } else {
                    val size = if (head != null && head.length > 0) Fmt.bytes(head.length) else T.t("الحجم غير معروف")
                    meta.text = "$kindLabel · $size"
                    button.alpha = 1f
                    button.isEnabled = true
                    ui.clickable(button) {
                        val mime = head?.mime?.takeIf { MediaRules.kindFromMime(it) != null }
                        host.download(
                            Downloader.Spec(
                                url = media.url,
                                fileName = nameFor(media, mime),
                                userAgent = userAgent,
                                referer = media.referer,
                                mime = mime
                            )
                        )
                        dialog.dismiss()
                    }
                }
            }
        }
        return row
    }

    /** Returns a reason when the file must not be offered, or null when it looks fine. */
    private fun judge(head: Net.Head?): String? {
        if (head == null) return null // unknown (some servers reject HEAD); let the user try
        if (head.code in 400..499 && head.code != 405) return T.f("غير متاح (%s)", head.code)
        if (head.code >= 500) return T.t("الخادم لا يستجيب")
        if (MediaRules.isUnsupportedMime(head.mime)) return T.t("ليس ملف وسائط مباشر")
        if (head.length in 0..(32 * 1024)) return T.t("ملف صغير جدًا (غالبًا جزء من بث)")
        return null
    }

    private fun nameFor(media: DetectedMedia, mime: String?): String {
        val fromUrl = Fmt.fileNameFromUrl(media.url)
        if (fromUrl != null && fromUrl.contains('.')) return Fmt.safeFileName(fromUrl)
        val ext = media.ext.ifEmpty { extFromMime(mime) ?: if (media.kind == MediaKind.VIDEO) "mp4" else "mp3" }
        val base = (pageTitle ?: fromUrl ?: "REVO").take(60)
        return Fmt.safeFileName("$base.$ext")
    }

    private fun extFromMime(mime: String?): String? = when (mime) {
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        "audio/mpeg" -> "mp3"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/ogg" -> "ogg"
        "audio/wav", "audio/x-wav" -> "wav"
        else -> null
    }
}
