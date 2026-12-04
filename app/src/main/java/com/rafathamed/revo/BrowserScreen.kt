package com.rafathamed.revo

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Message
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * In-app browser with multiple tabs and a SnapTube-style "detected media" button.
 * The button only appears for direct https media files that the page itself loads (see [MediaRules]).
 */
class BrowserScreen(private val host: Host) : Screen {
    private val ui = host.ui

    inner class Tab {
        val collector = MediaCollector()
        lateinit var web: WebView
        @Volatile var url: String? = null
        @Volatile var title: String? = null
        var progress = 100
        var dismissedBannerHost: String? = null
    }

    private val tabs = ArrayList<Tab>()
    private var active: Tab? = null
    private var pending: String? = null

    private var root: LinearLayout? = null
    private var holder: FrameLayout? = null
    private var field: EditText? = null
    private var actionIcon: ImageView? = null
    private var progressBar: ProgressBar? = null
    private var fab: FrameLayout? = null
    private var fabBadge: TextView? = null
    private var banner: LinearLayout? = null
    private var backBtn: ImageView? = null
    private var forwardBtn: ImageView? = null
    private var tabCount: TextView? = null

    fun queue(input: String) { pending = input }
    fun canGoBack(): Boolean = active?.web?.canGoBack() == true
    fun goBack() { active?.web?.goBack() }
    fun onPause() { active?.web?.onPause() }
    fun onResume() { active?.web?.onResume() }

    fun destroy() {
        tabs.forEach { t -> (t.web.parent as? ViewGroup)?.removeView(t.web); t.web.destroy() }
        tabs.clear()
        active = null
    }

    fun clearData() {
        tabs.forEach { it.web.clearHistory(); it.web.clearCache(true); it.collector.clear() }
        CookieManager.getInstance().removeAllCookies(null)
        refreshChrome()
    }

    override fun show(): View {
        if (root == null) build()
        if (tabs.isEmpty()) newTab(null)
        val target = pending
        pending = null
        if (target != null) load(target)
        else if (active?.web?.url.isNullOrBlank()) load(HOME_PAGE)
        active?.web?.onResume()
        refreshChrome()
        return root!!
    }

    private fun load(input: String) {
        val tab = active ?: return
        val target = Fmt.resolveInput(input)
        tab.url = target
        if (field?.hasFocus() != true) field?.setText(target)
        tab.web.loadUrl(target)
    }

    // ---------------------------------------------------------------------------------------
    // Tabs

    private fun newTab(initial: String?): Tab? {
        if (tabs.size >= MAX_TABS) { host.toast(T.f("الحد الأقصى %s تبويبات", MAX_TABS)); return null }
        val tab = Tab()
        tab.web = createWebView(tab)
        tabs.add(tab)
        switchTo(tab)
        if (initial != null) load(initial)
        return tab
    }

    private fun switchTo(tab: Tab) {
        val h = holder ?: return
        active?.let { old -> old.web.onPause(); h.removeView(old.web) }
        active = tab
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        h.addView(tab.web, 0, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
        tab.web.onResume()
        refreshChrome()
    }

    private fun closeTab(tab: Tab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wasActive = tab === active
        tabs.removeAt(index)
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        tab.web.destroy()
        if (tabs.isEmpty()) {
            active = null
            newTab(HOME_PAGE)
        } else if (wasActive) {
            active = null
            switchTo(tabs[(index - 1).coerceAtLeast(0)])
        } else refreshChrome()
    }

    private fun showTabs() {
        val ctx = host.activity
        val dialog = Dialog(ctx)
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
        sheet.addView(ui.tv(T.f("التبويبات (%s)", tabs.size), 17, ui.ink, true))
        sheet.addView(ui.space(10))

        val list = ui.column()
        val scroll = ScrollView(ctx).apply { addView(list) }
        sheet.addView(scroll, LinearLayout.LayoutParams(ui.MATCH, ViewGroup.LayoutParams.WRAP_CONTENT))
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.5f).toInt()
        scroll.post { if (scroll.height > maxH) scroll.layoutParams = scroll.layoutParams.apply { height = maxH } }

        tabs.toList().forEach { tab ->
            val isActive = tab === active
            val row = ui.row().apply {
                setPadding(ui.dp(10), ui.dp(8), ui.dp(4), ui.dp(8))
                background = ui.pressable(if (isActive) ui.brandSoft else ui.field, 14, if (isActive) ui.brand else ui.line)
            }
            val host0 = Fmt.hostOf(tab.url ?: "") ?: T.t("تبويب جديد")
            val name = tab.title?.takeIf { it.isNotBlank() } ?: host0
            row.addView(ui.letterTile(Bookmarks.letterFor(name), Bookmarks.colorFor(host0), 38, 11).apply { textSize = 16f })
            val labels = ui.column().apply { setPadding(ui.dp(10), 0, ui.dp(6), 0) }
            labels.addView(ui.tv(name, 12, ui.ink, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            labels.addView(ui.tv(host0, 10, ui.muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            row.addView(labels, ui.lp(0, ui.WRAP, 1f))
            if (tab.collector.size() > 0) row.addView(ui.icon(R.drawable.ic_download, ui.brand, 18))
            row.addView(ui.iconButton(R.drawable.ic_close, Color.TRANSPARENT, ui.muted, 38, 16, desc = "إغلاق") {
                dialog.dismiss()
                closeTab(tab)
                if (tabs.size > 1) showTabs()
            })
            ui.clickable(row) { dialog.dismiss(); switchTo(tab) }
            list.addView(row)
            list.addView(ui.space(8))
        }
        sheet.addView(ui.space(4))
        sheet.addView(ui.pill("+ تبويب جديد", ui.brand, ui.onBrand, 44) {
            dialog.dismiss()
            newTab(HOME_PAGE)
        })

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }

    // ---------------------------------------------------------------------------------------
    // UI

    private fun build() {
        val ctx = host.activity
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.surface) }

        // Address bar (always left-to-right, like a normal browser)
        val addressRow = ui.row().apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        }
        val f = EditText(ctx).apply {
            hint = T.t("اكتب رابطًا أو ابحث في الويب")
            textSize = 13f
            setSingleLine(true)
            setTextColor(ui.ink)
            setHintTextColor(ui.muted)
            setPadding(ui.dp(14), 0, ui.dp(14), 0)
            background = ui.rounded(ui.field, 13, ui.line)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) { submit(); true } else false
            }
        }
        field = f
        addressRow.addView(f, ui.lp(0, ui.dp(44), 1f))
        addressRow.addView(ui.hspace(8))
        val action = ui.iconButton(R.drawable.ic_refresh, ui.brand, ui.onBrand, 44, 20, 13, "اذهب") {
            if (f.hasFocus()) submit() else active?.web?.reload()
        }
        actionIcon = action.getChildAt(0) as ImageView
        f.setOnFocusChangeListener { _, focused -> actionIcon?.setImageResource(if (focused) R.drawable.ic_search else R.drawable.ic_refresh) }
        addressRow.addView(action)
        page.addView(addressRow)

        val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            progressTintList = ColorStateList.valueOf(ui.brand)
            progressBackgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        }
        progressBar = bar
        page.addView(bar, ui.lp(ui.MATCH, ui.dp(3)))

        // Notice for platforms whose terms do not allow downloading their streams
        val note = ui.row().apply {
            visibility = View.GONE
            layoutDirection = ui.layoutDir
            setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(8))
            setBackgroundColor(ui.warnBg)
        }
        note.addView(ui.icon(R.drawable.ic_shield, ui.orange, 20))
        note.addView(ui.tv("منصة محمية: لا يوفّر REVO تنزيل الفيديو منها. يمكنك فقط تنزيل الملفات التي يتيح الموقع تنزيلها مباشرة.", 10, ui.warnText).apply { setPadding(ui.dp(8), 0, ui.dp(8), 0) }, ui.lp(0, ui.WRAP, 1f))
        note.addView(ui.iconButton(R.drawable.ic_close, Color.TRANSPARENT, ui.warnText, 30, 16) {
            active?.let { it.dismissedBannerHost = Fmt.hostOf(it.url ?: "") }
            note.visibility = View.GONE
        })
        banner = note
        page.addView(note)

        // Web view area + floating download button
        val area = FrameLayout(ctx)
        holder = area
        val button = FrameLayout(ctx).apply {
            background = ui.pressable(ui.brand, 28)
            elevation = ui.dp(6).toFloat()
            visibility = View.GONE
            contentDescription = T.t("تنزيل الوسائط المكتشفة")
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_download); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(ui.dp(26), ui.dp(26), Gravity.CENTER))
            ui.clickable(this) { openSheet() }
        }
        val count = ui.tv("0", 10, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(ui.red, 9)
            minWidth = ui.dp(18)
            minHeight = ui.dp(18)
            setPadding(ui.dp(4), 0, ui.dp(4), 0)
        }
        fabBadge = count
        button.addView(count, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(18), Gravity.TOP or Gravity.RIGHT).apply { topMargin = ui.dp(-2); rightMargin = ui.dp(-2) })
        fab = button
        area.addView(button, FrameLayout.LayoutParams(ui.dp(56), ui.dp(56), Gravity.BOTTOM or Gravity.RIGHT).apply { rightMargin = ui.dp(16); bottomMargin = ui.dp(16) })
        page.addView(area, ui.lp(ui.MATCH, 0, 1f))

        // Bottom controls (always left-to-right)
        val controls = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(ui.barBg)
        }
        fun cell(desc: String, content: View, onClick: () -> Unit) {
            val c = FrameLayout(ctx).apply { background = ui.pressable(Color.TRANSPARENT, 12); contentDescription = T.t(desc); ui.clickable(this, onClick) }
            c.addView(content)
            controls.addView(c, ui.lp(0, ui.dp(46), 1f))
        }
        fun glyph(res: Int): ImageView = ImageView(ctx).apply {
            setImageResource(res)
            setColorFilter(ui.brand)
            layoutParams = FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER)
        }
        val back = glyph(R.drawable.ic_back); backBtn = back
        cell("رجوع", back) { if (canGoBack()) goBack() }
        val fwd = glyph(R.drawable.ic_forward); forwardBtn = fwd
        cell("تقدم", fwd) { active?.web?.let { if (it.canGoForward()) it.goForward() } }
        val box = ui.tv("1", 11, ui.brand, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = ui.dp(6).toFloat(); setStroke(ui.dp(2), ui.brand) }
            layoutParams = FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER)
        }
        tabCount = box
        cell("التبويبات", box) { showTabs() }
        cell("إضافة إلى الرئيسية", glyph(R.drawable.ic_bookmark)) { addBookmark() }
        cell("الرئيسية", glyph(R.drawable.ic_home)) { host.navigate(Page.HOME) }
        page.addView(controls)

        root = page
    }

    private fun submit() {
        val text = field?.text?.toString().orEmpty()
        if (text.isBlank()) { host.toast("أدخل رابطًا أو عبارة بحث"); return }
        field?.clearFocus()
        load(text)
    }

    private fun addBookmark() {
        val tab = active ?: return
        val url = tab.url ?: return
        if (!url.startsWith("https://", true)) { host.toast("يمكن إضافة المواقع الآمنة https فقط"); return }
        val title = (tab.title?.takeIf { it.isNotBlank() } ?: Fmt.hostOf(url) ?: T.t("موقع")).take(18)
        if (host.bookmarks.add(Site(title, url))) host.toast(T.f("أُضيف إلى الرئيسية: %s", title)) else host.toast("الموقع موجود في الرئيسية")
    }

    /** Syncs address bar, progress, notice, download button and counters with the active tab. */
    private fun refreshChrome() {
        val tab = active ?: return
        if (field?.hasFocus() != true) field?.setText(tab.url ?: "")
        progressBar?.let { it.progress = tab.progress; it.visibility = if (tab.progress in 1..99) View.VISIBLE else View.GONE }
        val h = Fmt.hostOf(tab.url ?: "")
        banner?.visibility = if (MediaRules.isProtectedPlatform(h) && h != tab.dismissedBannerHost) View.VISIBLE else View.GONE
        val n = tab.collector.size()
        fab?.visibility = if (n > 0) View.VISIBLE else View.GONE
        fabBadge?.text = n.toString()
        backBtn?.setColorFilter(if (tab.web.canGoBack()) ui.brand else ui.disabled)
        forwardBtn?.setColorFilter(if (tab.web.canGoForward()) ui.brand else ui.disabled)
        tabCount?.text = tabs.size.toString()
    }

    private fun openSheet() {
        val tab = active ?: return
        val items = tab.collector.snapshot()
        if (items.isEmpty()) { host.toast("لم يتم اكتشاف وسائط في هذه الصفحة"); return }
        MediaSheet(host, items, tab.web.settings.userAgentString ?: "REVO", tab.title).show()
    }

    private fun addDetected(tab: Tab, url: String, kind: MediaKind, referer: String?) {
        val media = DetectedMedia(url, kind, Fmt.extensionOf(url), referer ?: tab.url, tab.title)
        if (tab.collector.add(media)) host.onMain { if (tab === active) refreshChrome() }
    }

    // ---------------------------------------------------------------------------------------
    // WebView

    /** Page-side scan of <video>/<audio> elements. Only plain https sources are reported. */
    private val scanScript = """
        (function(){try{
          var seen={};
          function report(u,tag){
            if(!u||u.indexOf('https://')!==0||seen[u])return;
            seen[u]=1; RevoSniffer.media(u,tag);
          }
          document.querySelectorAll('video,audio').forEach(function(el){
            var tag=el.tagName.toLowerCase();
            report(el.currentSrc||el.src,tag);
            el.querySelectorAll('source').forEach(function(s){report(s.src,tag);});
          });
        }catch(e){}})();
    """.trimIndent()

    inner class SnifferBridge(private val tab: Tab) {
        @JavascriptInterface
        fun media(url: String?, tag: String?) {
            if (url.isNullOrBlank() || url.length > 2000) return
            if (!url.startsWith("https://", true)) return
            if (MediaRules.isProtectedPlatform(Fmt.hostOf(url))) return
            if (Fmt.extensionOf(url) in setOf("m3u8", "mpd", "m4s", "ts")) return
            val kind = MediaRules.classify(url) ?: if (tag == "audio") MediaKind.AUDIO else MediaKind.VIDEO
            addDetected(tab, url, kind, null)
        }
    }

    private fun createWebView(tab: Tab): WebView {
        val w = WebView(host.activity)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.addJavascriptInterface(SnifferBridge(tab), "RevoSniffer")

        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                tab.progress = newProgress
                if (tab === active) refreshChrome()
            }

            override fun onReceivedTitle(view: WebView?, title: String?) { tab.title = title }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) host.showFullscreen(view, callback)
            }

            override fun onHideCustomView() { host.hideFullscreen() }

            /** Links that open a new window (target=_blank) become a new tab, only after a real tap. */
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                if (!isUserGesture || resultMsg == null || tabs.size >= MAX_TABS) return false
                val created = newTab(null) ?: return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = created.web
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                tabs.firstOrNull { it.web === window }?.let { closeTab(it) }
            }
        }

        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                if (scheme == "http" || scheme == "https") return false
                if (scheme == "mailto" || scheme == "tel") {
                    try { host.activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {}
                }
                return true
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                val kind = MediaRules.classify(url)
                if (kind != null) addDetected(tab, url, kind, request.requestHeaders?.get("Referer"))
                return null
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                tab.collector.clear()
                tab.url = url
                if (tab === active) refreshChrome()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (tab === active) refreshChrome()
                view?.evaluateJavascript(scanScript, null)
                view?.postDelayed({ if (tabs.contains(tab)) tab.web.evaluateJavascript(scanScript, null) }, 2500)
                view?.postDelayed({ if (tabs.contains(tab)) tab.web.evaluateJavascript(scanScript, null) }, 6000)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                if (!url.isNullOrBlank()) tab.url = url
                if (tab === active) refreshChrome()
            }
        }

        w.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (!url.startsWith("https://", true)) host.toast("يدعم REVO تنزيل الروابط الآمنة https فقط")
            else host.download(Downloader.Spec(url = url, fileName = URLUtil.guessFileName(url, contentDisposition, mimeType), userAgent = userAgent, referer = tab.url, mime = mimeType))
        }
        return w
    }

    companion object {
        private const val HOME_PAGE = "https://duckduckgo.com/"
        private const val MAX_TABS = 8
    }
}
