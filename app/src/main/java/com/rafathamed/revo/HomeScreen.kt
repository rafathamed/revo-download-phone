package com.rafathamed.revo

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Home: search/paste bar, site shortcuts (editable), recent downloads. Rebuilt every time it is shown. */
class HomeScreen(private val host: Host) : Screen {
    private val ui = host.ui

    override fun show(): View {
        val ctx = host.activity
        val scroll = ScrollView(ctx).apply { isFillViewport = true; setBackgroundColor(ui.page) }
        val col = ui.column().apply { setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(24)) }

        // Brand row
        val brandRow = ui.row()
        brandRow.addView(android.widget.ImageView(ctx).apply { setImageResource(R.drawable.revo_logo) }, ui.lpDp(40, 40))
        val names = ui.column().apply { setPadding(ui.dp(10), 0, 0, 0) }
        names.addView(ui.tv("REVO", 18, ui.ink, true))
        names.addView(ui.tv("DOWNLOAD PHONE", 9, ui.muted, true))
        brandRow.addView(names, ui.lp(0, ui.WRAP, 1f))
        brandRow.addView(ui.iconButton(R.drawable.ic_download, ui.brandSoft, ui.brand, 40, 20, desc = "التنزيلات") { host.navigate(Page.DOWNLOADS) })
        col.addView(brandRow)
        col.addView(ui.space(14))

        col.addView(searchCard())
        col.addView(ui.space(20))

        col.addView(sitesSection())
        col.addView(ui.space(20))

        col.addView(recentSection())
        col.addView(ui.space(16))

        val note = ui.row().apply {
            setPadding(ui.dp(13), ui.dp(12), ui.dp(13), ui.dp(12))
            background = ui.rounded(ui.okBg, 14, ui.okLine)
        }
        note.addView(ui.icon(R.drawable.ic_shield, ui.green, 22))
        val nt = ui.column().apply { setPadding(ui.dp(10), 0, 0, 0) }
        nt.addView(ui.tv("تنزيل مباشر وشفاف", 12, ui.okTitle, true))
        nt.addView(ui.tv("يعرض REVO زر التنزيل للملفات المباشرة التي تحمّلها الصفحة فقط، ولا يتجاوز قيود المنصات أو حقوق أصحاب المحتوى.", 10, ui.okText))
        note.addView(nt, ui.lp(0, ui.WRAP, 1f))
        col.addView(note)

        scroll.addView(col)
        return scroll
    }

    private fun searchCard(): LinearLayout {
        val ctx = host.activity
        val hero = ui.column().apply {
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(105, 96, 218), Color.rgb(86, 65, 190), Color.rgb(105, 57, 177))
            ).apply { cornerRadius = ui.dp(22).toFloat() }
            elevation = ui.dp(3).toFloat()
        }
        hero.addView(ui.tv("ماذا تريد أن تنزّل اليوم؟", 20, Color.WHITE, true))
        hero.addView(ui.tv("ابحث في الويب أو الصق رابط صفحة وسنفتحها لك.", 11, Color.rgb(239, 237, 255)))
        hero.addView(ui.space(12))

        val bar = ui.row().apply {
            background = ui.rounded(ui.surface, 16)
            setPadding(ui.dp(12), 0, ui.dp(5), 0)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val input = EditText(ctx).apply {
            hint = T.t("ابحث أو الصق رابطًا")
            textSize = 13f
            setSingleLine(true)
            setTextColor(ui.ink)
            setHintTextColor(ui.muted)
            background = null
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) { go(v.text.toString()); true } else false
            }
        }
        bar.addView(input, ui.lp(0, ui.dp(50), 1f))
        bar.addView(ui.iconButton(R.drawable.ic_paste, Color.TRANSPARENT, ui.muted, 40, 20, desc = "لصق") {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx)?.toString().orEmpty() else ""
            if (text.isNotBlank()) input.setText(text.trim()) else host.toast("الحافظة فارغة")
        })
        bar.addView(ui.iconButton(R.drawable.ic_search, ui.brand, Color.WHITE, 40, 20, 13, "بحث") { go(input.text.toString()) })
        hero.addView(bar)
        return hero
    }

    private fun go(text: String) {
        if (text.isBlank()) host.toast("أدخل رابطًا أو عبارة بحث أولاً") else host.openUrl(text)
    }

    private fun sitesSection(): LinearLayout {
        val section = ui.column()
        section.addView(ui.sectionTitle("مواقعي"))
        section.addView(ui.tv("اضغط للفتح · اضغط مطولًا للحذف", 10, ui.muted))
        section.addView(ui.space(10))

        val cells = ArrayList<View>()
        host.bookmarks.all().forEach { cells.add(siteCell(it)) }
        cells.add(addCell())

        val perRow = 4
        cells.chunked(perRow).forEach { rowCells ->
            val row = LinearLayout(host.activity).apply { orientation = LinearLayout.HORIZONTAL }
            rowCells.forEach { row.addView(it, ui.lp(0, ui.WRAP, 1f)) }
            repeat(perRow - rowCells.size) { row.addView(View(host.activity), ui.lp(0, 1, 1f)) }
            section.addView(row)
            section.addView(ui.space(10))
        }
        return section
    }

    private fun siteCell(site: Site): LinearLayout = ui.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4))
        addView(ui.letterTile(Bookmarks.letterFor(site.title), Bookmarks.colorFor(site.title)))
        addView(ui.space(5))
        addView(ui.tv(site.title, 10, ui.ink, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        ui.clickable(this) { host.openUrl(site.url) }
        setOnLongClickListener {
            ui.dialog()
                .setTitle(T.f("حذف %s؟", site.title))
                .setMessage(T.t("سيُحذف الاختصار من الشاشة الرئيسية فقط."))
                .setNegativeButton(T.t("إلغاء"), null)
                .setPositiveButton(T.t("حذف")) { _, _ -> host.bookmarks.remove(site.url); host.navigate(Page.HOME) }
                .show()
            true
        }
    }

    private fun addCell(): LinearLayout = ui.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4))
        val tile = android.widget.FrameLayout(host.activity).apply {
            background = ui.rounded(ui.brandSoft, 15)
            addView(ui.icon(R.drawable.ic_plus, ui.brand, 24), android.widget.FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER))
        }
        addView(tile, ui.lpDp(48, 48))
        addView(ui.space(5))
        addView(ui.tv("إضافة", 10, ui.brand, true).apply { gravity = Gravity.CENTER })
        ui.clickable(this) { showAddDialog() }
    }

    private fun showAddDialog() {
        val ctx = host.activity
        val box = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0) }
        val name = EditText(ctx).apply { hint = T.t("الاسم"); setSingleLine(true) }
        val url = EditText(ctx).apply {
            hint = "https://example.com"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        box.addView(name)
        box.addView(url)
        ui.dialog()
            .setTitle(T.t("إضافة موقع"))
            .setView(box)
            .setNegativeButton(T.t("إلغاء"), null)
            .setPositiveButton(T.t("إضافة")) { _, _ ->
                val resolved = Fmt.resolveInput(url.text.toString())
                val title = name.text.toString().trim().ifEmpty { Fmt.hostOf(resolved) ?: "موقع" }.take(18)
                if (!resolved.startsWith("https://", true) || Fmt.hostOf(resolved) == null) host.toast("أدخل رابط موقع https صحيحًا")
                else if (host.bookmarks.add(Site(title, resolved))) host.navigate(Page.HOME)
                else host.toast("الموقع موجود مسبقًا")
            }
            .show()
    }

    private fun recentSection(): LinearLayout {
        val section = ui.column()
        val all = ui.tv("عرض الكل", 11, ui.brand, true).apply { ui.clickable(this) { host.navigate(Page.DOWNLOADS) } }
        section.addView(ui.sectionTitle("آخر التنزيلات", all))
        section.addView(ui.space(10))

        val recent = try { host.downloader.list().take(3) } catch (_: Exception) { emptyList() }
        if (recent.isEmpty()) {
            val empty = ui.card(16)
            empty.addView(ui.tv("لا توجد تنزيلات بعد. افتح موقعًا يوفر ملفات مباشرة وسيظهر زر التنزيل تلقائيًا.", 11, ui.muted))
            section.addView(empty)
            return section
        }
        recent.forEach { item ->
            val row = ui.row().apply {
                setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
                background = ui.pressable(ui.surface, 14, ui.line)
            }
            val tone = if (item.finished) ui.green else if (item.failed) ui.red else ui.brand
            row.addView(ui.icon(if (item.finished) R.drawable.ic_check else R.drawable.ic_download, tone, 20))
            val labels = ui.column().apply { setPadding(ui.dp(10), 0, 0, 0) }
            labels.addView(ui.tv(item.title, 12, ui.ink, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            labels.addView(ui.tv(
                when {
                    item.finished -> T.f("اكتمل · %s", Fmt.bytes(item.total))
                    item.failed -> T.t("فشل التنزيل")
                    else -> T.t("جارٍ التنزيل…")
                }, 10, tone
            ))
            row.addView(labels, ui.lp(0, ui.WRAP, 1f))
            ui.clickable(row) { if (item.finished) FileActions.open(host, item) else host.navigate(Page.DOWNLOADS) }
            section.addView(row)
            section.addView(ui.space(8))
        }
        return section
    }
}
