package com.rafathamed.revo

import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.content.res.ColorStateList
import android.view.inputmethod.EditorInfo

object FileActions {
    /** Video and audio play in REVO's own player; other files open in whatever app can handle them. */
    fun open(host: Host, item: Downloader.Item, external: Boolean = false) {
        try {
            val type = Downloader.typeOf(item)
            if (!external && (type == "video" || type == "audio")) {
                val u = host.downloader.uriFor(item.id)
                if (u == null) { host.toast("الملف غير جاهز للفتح"); return }
                PlayerActivity.start(host.activity, u, item.title, type == "audio")
                return
            }
            val uri = host.downloader.uriFor(item.id)
            if (uri == null) { host.toast("الملف غير جاهز للفتح"); return }
            val mime = host.downloader.mimeFor(item.id) ?: item.mime ?: "application/octet-stream"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            host.activity.startActivity(intent)
        } catch (_: Exception) {
            host.toast("لا يوجد تطبيق مناسب لفتح هذا الملف")
        }
    }

    fun share(host: Host, item: Downloader.Item) {
        try {
            val uri = host.downloader.uriFor(item.id)
            if (uri == null) { host.toast("الملف غير جاهز للمشاركة"); return }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = host.downloader.mimeFor(item.id) ?: item.mime ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            host.activity.startActivity(Intent.createChooser(send, T.t("مشاركة الملف")))
        } catch (_: Exception) {
            host.toast("تعذرت مشاركة الملف")
        }
    }

    fun confirmDelete(host: Host, item: Downloader.Item, done: () -> Unit) {
        host.ui.dialog()
            .setTitle(T.t(if (item.finished) "حذف الملف؟" else "إزالة التنزيل؟"))
            .setMessage(T.t(if (item.finished) "سيتم حذف الملف من جهازك نهائيًا." else "سيتم إلغاء المهمة وإزالتها من القائمة."))
            .setNegativeButton(T.t("إلغاء"), null)
            .setPositiveButton(T.t(if (item.finished) "حذف" else "إزالة")) { _, _ -> host.downloader.remove(item.id); done() }
            .show()
    }
}

/** Download manager (library = false) and "My library" (library = true) share this screen. */
class DownloadsScreen(private val host: Host, private val library: Boolean) : Screen {
    private val ui = host.ui
    private var root: LinearLayout? = null
    private var listBox: LinearLayout? = null
    private var statsText: TextView? = null
    private var chipsBox: LinearLayout? = null
    private var filter = "all"
    private var query = ""
    private var signature = ""
    private var polling = false
    private val handler = Handler(Looper.getMainLooper())

    private class RowViews(val status: TextView, val bar: ProgressBar?)
    private val rows = HashMap<Long, RowViews>()

    private val tick = object : Runnable {
        override fun run() {
            if (!polling) return
            refresh(false)
            handler.postDelayed(this, 1000)
        }
    }

    override fun show(): View {
        if (root == null) build()
        refresh(true)
        if (!polling) { polling = true; handler.postDelayed(tick, 1000) }
        return root!!
    }

    override fun hide() {
        polling = false
        handler.removeCallbacks(tick)
    }

    private fun build() {
        val scroll = ScrollView(host.activity).apply { isFillViewport = true; setBackgroundColor(ui.page) }
        val column = ui.column().apply { setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24)) }

        column.addView(ui.tv(if (library) "مكتبتي" else "مدير التنزيلات", 22, ui.ink, true))
        statsText = ui.tv("", 11, ui.muted)
        column.addView(statsText)
        column.addView(ui.space(12))

        if (library) {
            val search = EditText(host.activity).apply {
                hint = T.t("ابحث في ملفاتك")
                textSize = 13f
                setSingleLine(true)
                setTextColor(ui.ink)
                setHintTextColor(ui.muted)
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                setPadding(ui.dp(14), 0, ui.dp(14), 0)
                background = ui.rounded(ui.surface, 13, ui.line)
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty().trim(); refresh(true) }
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                })
            }
            column.addView(search, ui.lp(ui.MATCH, ui.dp(44)))
            column.addView(ui.space(10))
        }

        chipsBox = ui.row().apply { setPadding(0, 0, 0, 0) }
        val chipScroll = HorizontalScrollView(host.activity).apply { isHorizontalScrollBarEnabled = false; addView(chipsBox) }
        column.addView(chipScroll)
        column.addView(ui.space(12))
        renderChips()

        listBox = ui.column()
        column.addView(listBox)
        scroll.addView(column)
        root = LinearLayout(host.activity).apply { orientation = LinearLayout.VERTICAL; addView(scroll, ui.lp(ui.MATCH, ui.MATCH)) }
    }

    private fun chipSpecs(): List<Pair<String, String>> =
        if (library) listOf("all" to "الكل", "video" to "فيديو", "audio" to "صوت", "image" to "صور", "file" to "ملفات")
        else listOf("all" to "الكل", "active" to "جارية", "done" to "مكتملة")

    private fun renderChips() {
        val box = chipsBox ?: return
        box.removeAllViews()
        chipSpecs().forEach { (key, label) ->
            val selected = key == filter
            val chip = ui.tv(label, 12, if (selected) Color.WHITE else ui.brand, true).apply {
                gravity = Gravity.CENTER
                setPadding(ui.dp(16), 0, ui.dp(16), 0)
                background = ui.pressable(if (selected) ui.brand else ui.brandSoft, 18)
                ui.clickable(this) { filter = key; renderChips(); refresh(true) }
            }
            box.addView(chip, ui.lp(ui.WRAP, ui.dp(36)))
            box.addView(ui.hspace(8))
        }
    }

    private fun matches(item: Downloader.Item): Boolean {
        if (library && !item.finished) return false
        if (query.isNotEmpty() && !item.title.contains(query, ignoreCase = true)) return false
        return when (filter) {
            "all" -> true
            "active" -> item.active
            "done" -> item.finished
            else -> Downloader.typeOf(item) == filter
        }
    }

    private fun refresh(force: Boolean) {
        val box = listBox ?: return
        val all = host.downloader.list()
        val visible = all.filter { matches(it) }
        val sig = filter + "|" + query + "|" + visible.joinToString(",") { "${it.id}:${it.status}" }
        statsText?.text = if (library) T.f("%s ملف محفوظ على الجهاز", all.count { it.finished })
        else T.f("%s تنزيل · %s جارٍ · %s مكتمل", all.size, all.count { it.active }, all.count { it.finished })

        if (force || sig != signature) {
            signature = sig
            box.removeAllViews()
            rows.clear()
            if (visible.isEmpty()) box.addView(emptyState())
            visible.forEach { item -> box.addView(buildRow(item)); box.addView(ui.space(8)) }
        } else {
            visible.forEach { item -> rows[item.id]?.let { updateRow(it, item) } }
        }
    }

    private fun emptyState(): LinearLayout = ui.card(22).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(ui.icon(if (library) R.drawable.ic_folder else R.drawable.ic_download, ui.brand, 36))
        addView(ui.space(10))
        addView(ui.tv(if (library) "لا توجد ملفات هنا" else "لا توجد تنزيلات", 15, ui.ink, true).apply { gravity = Gravity.CENTER })
        addView(ui.space(4))
        addView(ui.tv("افتح المتصفح وابدأ بتنزيل ملف مباشر مسموح به، وسيظهر هنا تلقائيًا.", 11, ui.muted).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        addView(ui.space(12))
        addView(ui.pill("فتح المتصفح", ui.brand, Color.WHITE, 40) { host.navigate(Page.BROWSER) }, ui.lpDp(150, 40))
    }

    private fun statusText(item: Downloader.Item): String = when (item.status) {
        android.app.DownloadManager.STATUS_PENDING -> T.t("في الانتظار")
        android.app.DownloadManager.STATUS_RUNNING -> {
            val pct = if (item.total > 0) " ${(item.done * 100 / item.total).toInt()}%" else ""
            val sp = Fmt.speed(item.speed)
            val eta = Fmt.eta(item.total - item.done, item.speed)
            T.t("جارٍ") + pct + " · ${Fmt.bytes(item.done)} / ${Fmt.bytes(item.total)}" + (if (sp.isNotEmpty()) " · $sp" else "") + (if (eta.isNotEmpty()) " · $eta" else "")
        }
        android.app.DownloadManager.STATUS_PAUSED -> host.downloader.reasonText(item).ifEmpty { T.t("متوقف مؤقتًا") }
        android.app.DownloadManager.STATUS_SUCCESSFUL -> T.f("اكتمل · %s", Fmt.bytes(item.total))
        android.app.DownloadManager.STATUS_FAILED -> T.t("فشل") + host.downloader.reasonText(item).let { if (it.isEmpty()) "" else " · $it" }
        else -> T.t("حالة غير معروفة")
    }


    private fun statusColor(item: Downloader.Item): Int = when {
        item.finished -> ui.green
        item.failed -> ui.red
        item.status == android.app.DownloadManager.STATUS_RUNNING -> ui.brand
        else -> ui.muted
    }

    private fun updateRow(views: RowViews, item: Downloader.Item) {
        views.status.text = statusText(item)
        views.status.setTextColor(statusColor(item))
        views.bar?.let { b ->
            if (item.total > 0) { b.isIndeterminate = false; b.progress = (item.done * 100 / item.total).toInt().coerceIn(0, 100) }
        }
    }

    private fun buildRow(item: Downloader.Item): LinearLayout {
        val type = Downloader.typeOf(item)
        val (iconRes, tone) = when {
            !item.finished -> R.drawable.ic_download to ui.brand
            type == "video" -> R.drawable.ic_play to ui.red
            type == "audio" -> R.drawable.ic_music to ui.orange
            type == "image" -> R.drawable.ic_image to ui.green
            else -> R.drawable.ic_file to ui.brand
        }
        val card = LinearLayout(host.activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(12), ui.dp(12), ui.dp(8), ui.dp(12))
            background = ui.pressable(ui.surface, 15, ui.line)
        }
        if (item.finished) {
            ui.clickable(card) { FileActions.open(host, item) }
            card.setOnLongClickListener { FileActions.open(host, item, external = true); true }
        }

        val top = ui.row()
        val tile = LinearLayout(host.activity).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(Color.argb(28, Color.red(tone), Color.green(tone), Color.blue(tone)), 12)
            addView(ui.icon(iconRes, tone, 22))
        }
        top.addView(tile, ui.lpDp(44, 44))
        val labels = ui.column().apply { setPadding(ui.dp(10), 0, ui.dp(6), 0) }
        labels.addView(ui.tv(item.title, 12, ui.ink, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val status = ui.tv(statusText(item), 10, statusColor(item), true)
        labels.addView(status)
        top.addView(labels, ui.lp(0, ui.WRAP, 1f))

        if (item.finished) {
            top.addView(ui.iconButton(R.drawable.ic_share, Color.TRANSPARENT, ui.muted, 38, 19, desc = "مشاركة") { FileActions.share(host, item) })
            top.addView(ui.iconButton(R.drawable.ic_trash, Color.TRANSPARENT, ui.red, 38, 19, desc = "حذف") { FileActions.confirmDelete(host, item) { refresh(true) } })
        } else {
            if (item.failed && item.uri != null) top.addView(ui.iconButton(R.drawable.ic_retry, Color.TRANSPARENT, ui.brand, 38, 19, desc = "إعادة المحاولة") {
                if (host.downloader.retry(item) == null) host.toast("تعذرت إعادة المحاولة")
                refresh(true)
            })
            top.addView(ui.iconButton(R.drawable.ic_close, Color.TRANSPARENT, ui.red, 38, 19, desc = "إزالة") { FileActions.confirmDelete(host, item) { refresh(true) } })
        }
        card.addView(top)

        var bar: ProgressBar? = null
        if (item.active) {
            card.addView(ui.space(9))
            bar = ProgressBar(host.activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progressTintList = ColorStateList.valueOf(ui.brand)
                progressBackgroundTintList = ColorStateList.valueOf(ui.brandSoft)
                if (item.total > 0) progress = (item.done * 100 / item.total).toInt().coerceIn(0, 100) else isIndeterminate = true
            }
            card.addView(bar, ui.lp(ui.MATCH, ui.dp(5)).apply { marginEnd = ui.dp(4) })
        }
        rows[item.id] = RowViews(status, bar)
        return card
    }
}
