package com.rafathamed.revo

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity(), Host {
    override val ui by lazy { Ui(this, isDark()) }
    override val prefs: SharedPreferences by lazy { getSharedPreferences("revo_preferences", MODE_PRIVATE) }
    override val downloader by lazy { Downloader(this, prefs) }
    override val bookmarks by lazy { Bookmarks(prefs) }
    override val activity: Activity get() = this

    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private lateinit var clipBar: LinearLayout
    private lateinit var clipText: TextView
    private val navViews = HashMap<Page, Pair<ImageView, TextView>>()

    private lateinit var home: HomeScreen
    private lateinit var browser: BrowserScreen
    private lateinit var downloads: DownloadsScreen
    private lateinit var library: DownloadsScreen
    private lateinit var more: MoreScreen
    private var current = Page.HOME
    private var currentScreen: Screen? = null

    private var updateDownloadId = -1L
    private var clipUrl: String? = null

    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var fullscreenHolder: FrameLayout? = null

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != -1L && id == updateDownloadId) {
                updateDownloadId = -1L
                openDownloadedUpdate(id)
            }
        }
    }

    private fun isDark(): Boolean = when (prefs.getString("theme", "auto")) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private var themeAtCreate = "auto"
    private var nightAtCreate = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        T.init(prefs)
        themeAtCreate = prefs.getString("theme", "auto") ?: "auto"
        nightAtCreate = ui.dark
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(ui.page))
        setupWindow()
        home = HomeScreen(this)
        browser = BrowserScreen(this)
        downloads = DownloadsScreen(this, false)
        library = DownloadsScreen(this, true)
        more = MoreScreen(this, browser)

        buildShell()
        registerDownloadReceiver()
        navigate(Page.HOME)
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /** Lets other apps share a link to REVO ("Share → REVO Download Phone") or open https links. */
    private fun handleIncomingIntent(intent: Intent?) {
        val url = when (intent?.action) {
            Intent.ACTION_SEND -> Fmt.firstUrl(intent.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        if (!url.isNullOrBlank() && url.startsWith("https://", true)) openUrl(url)
    }

    // ---------------------------------------------------------------------------------------
    // Window / insets (edge-to-edge is enforced on Android 15+, so we handle insets ourselves)

    private fun setupWindow() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                if (ui.dark) 0 else (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS),
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            @Suppress("DEPRECATION")
            if (!ui.dark && Build.VERSION.SDK_INT >= 23) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            @Suppress("DEPRECATION")
            if (!ui.dark && Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun applyInsets(top: Int, bottom: Int, ime: Int) {
        root.setPadding(0, top, 0, if (ime > 0) ime else 0)
        nav.setPadding(0, 0, 0, bottom)
        nav.visibility = if (ime > 0) View.GONE else View.VISIBLE
    }

    // ---------------------------------------------------------------------------------------
    // Shell: content + clipboard suggestion bar + bottom navigation

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = ui.layoutDir
            setBackgroundColor(ui.surface)
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom
                applyInsets(bars.top, bars.bottom, if (imeBottom > bars.bottom) imeBottom else 0)
            } else {
                @Suppress("DEPRECATION")
                val bottom = insets.systemWindowInsetBottom
                @Suppress("DEPRECATION")
                val top = insets.systemWindowInsetTop
                // Below Android 11 the keyboard shows up in the bottom inset; treat a tall inset as the IME.
                val keyboard = bottom > ui.dp(160)
                applyInsets(top, if (keyboard) 0 else bottom, if (keyboard) bottom else 0)
            }
            insets
        }

        content = FrameLayout(this).apply { setBackgroundColor(ui.page) }
        root.addView(content, ui.lp(ui.MATCH, 0, 1f))
        buildClipBar()
        root.addView(buildNav())
        setContentView(root)
        root.requestApplyInsets()
    }

    private fun buildNav(): LinearLayout {
        nav = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.surface)
            elevation = ui.dp(8).toFloat()
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val items = listOf(
            Triple(Page.HOME, R.drawable.ic_home, "الرئيسية"),
            Triple(Page.BROWSER, R.drawable.ic_globe, "المتصفح"),
            Triple(Page.DOWNLOADS, R.drawable.ic_download, "التنزيلات"),
            Triple(Page.LIBRARY, R.drawable.ic_folder, "مكتبتي"),
            Triple(Page.MORE, R.drawable.ic_more, "المزيد")
        )
        items.forEach { (page, iconRes, label) ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(7), 0, ui.dp(6))
                background = ui.pressable(Color.TRANSPARENT, 12)
                contentDescription = label
                ui.clickable(this) { navigate(page) }
            }
            val icon = ui.icon(iconRes, ui.muted, 24)
            val caption = ui.tv(label, 10, ui.muted, false).apply { gravity = Gravity.CENTER }
            cell.addView(icon)
            cell.addView(ui.space(2))
            cell.addView(caption)
            navViews[page] = icon to caption
            bar.addView(cell, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        nav.addView(bar)
        return nav
    }

    private fun updateNav() {
        navViews.forEach { (page, views) ->
            val selected = page == current
            views.first.setColorFilter(if (selected) ui.brand else ui.muted)
            views.second.setTextColor(if (selected) ui.brand else ui.muted)
            views.second.setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun buildClipBar() {
        clipText = ui.tv("", 12, ui.ink, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
        clipBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(8))
            background = ui.rounded(ui.brandSoft, 0)
        }
        clipBar.addView(ui.icon(R.drawable.ic_paste, ui.brand, 20))
        val labels = ui.column().apply { setPadding(ui.dp(10), 0, ui.dp(8), 0) }
        labels.addView(ui.tv("رابط منسوخ", 10, ui.muted))
        labels.addView(clipText)
        clipBar.addView(labels, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        clipBar.addView(ui.pill("فتح", ui.brand, Color.WHITE, 34, 12) {
            val url = clipUrl
            hideClipBar()
            if (url != null) openUrl(url)
        }, ui.lpDp(64, 34))
        clipBar.addView(ui.iconButton(R.drawable.ic_close, Color.TRANSPARENT, ui.muted, 36, 16, desc = "إخفاء") { hideClipBar() })
        root.addView(clipBar)
    }

    private fun hideClipBar() {
        clipUrl?.let { prefs.edit().putString("last_clip", it).apply() }
        clipBar.visibility = View.GONE
    }

    /** Android only lets the focused app read the clipboard, so we check when the window gains focus. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !prefs.getBoolean("clip_watch", true)) return
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val url = Fmt.firstUrl(clip.getItemAt(0).coerceToText(this)?.toString()) ?: return
            if (url == prefs.getString("last_clip", null) || url == clipUrl && clipBar.visibility == View.VISIBLE) return
            clipUrl = url
            clipText.text = Fmt.hostOf(url)?.let { "$it  ·  ${url.take(60)}" } ?: url.take(70)
            clipBar.visibility = View.VISIBLE
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------------------------------------
    // Navigation

    override fun navigate(page: Page) {
        currentScreen?.hide()
        current = page
        val screen: Screen = when (page) {
            Page.HOME -> home
            Page.BROWSER -> browser
            Page.DOWNLOADS -> downloads
            Page.LIBRARY -> library
            Page.MORE -> more
        }
        currentScreen = screen
        val view = screen.show()
        (view.parent as? ViewGroup)?.removeView(view)
        content.removeAllViews()
        content.addView(view, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
        updateNav()
    }

    /** One entry point for pasted/shared/clipboard links: direct media files get the download sheet, everything else opens the browser. */
    override fun openUrl(input: String) {
        val resolved = Fmt.resolveInput(input)
        val kind = MediaRules.classify(resolved)
        if (kind != null) {
            val media = DetectedMedia(resolved, kind, Fmt.extensionOf(resolved), null, null)
            MediaSheet(this, listOf(media), android.webkit.WebSettings.getDefaultUserAgent(this), null, T.t("تنزيل من رابط مباشر")).show()
            return
        }
        browser.queue(input)
        navigate(Page.BROWSER)
    }

    override fun toast(message: String) { Toast.makeText(this, T.t(message), Toast.LENGTH_SHORT).show() }

    override fun recreateUi() { recreate() }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // "Auto" theme follows the system: rebuild when the system switches between light and dark.
        if (themeAtCreate == "auto" && isDark() != nightAtCreate) recreate()
    }
    override fun background(block: () -> Unit) { executor.execute { try { block() } catch (_: Exception) {} } }
    override fun onMain(block: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post { if (!isDestroyed) block() } }

    // ---------------------------------------------------------------------------------------
    // Fullscreen video from the WebView

    override fun showFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreenView != null) { callback.onCustomViewHidden(); return }
        fullscreenView = view
        fullscreenCallback = callback
        val holder = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        holder.addView(view, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
        (window.decorView as ViewGroup).addView(holder, FrameLayout.LayoutParams(ui.MATCH, ui.MATCH))
        fullscreenHolder = holder
        applyImmersive(true)
    }

    override fun hideFullscreen() {
        val holder = fullscreenHolder ?: return
        (holder.parent as? ViewGroup)?.removeView(holder)
        holder.removeAllViews()
        fullscreenCallback?.onCustomViewHidden()
        fullscreenView = null
        fullscreenCallback = null
        fullscreenHolder = null
        applyImmersive(false)
    }

    private fun applyImmersive(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                if (on) { it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
                else it.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (on) {
                @Suppress("DEPRECATION")
                flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else {
                @Suppress("DEPRECATION")
                if (!ui.dark && Build.VERSION.SDK_INT >= 23) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                @Suppress("DEPRECATION")
                if (!ui.dark && Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    // ---------------------------------------------------------------------------------------
    // Downloads

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 400)
        }
    }

    override fun download(spec: Downloader.Spec): Long? {
        return try {
            if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 401)
                toast("اسمح بالوصول إلى التخزين ثم أعد محاولة التنزيل")
                return null
            }
            val id = downloader.enqueue(spec)
            toast(T.f("بدأ التنزيل: %s", Fmt.safeFileName(spec.fileName)))
            id
        } catch (e: Exception) {
            toast(T.f("تعذر بدء التنزيل: %s", e.message ?: T.t("خطأ غير معروف")))
            null
        }
    }

    override fun startUpdateDownload(url: String) {
        val id = download(
            Downloader.Spec(
                url = url,
                fileName = "REVO-Download-Phone-update.apk",
                userAgent = "REVO-Updater",
                mime = "application/vnd.android.package-archive",
                description = "تحديث REVO من GitHub"
            )
        )
        if (id != null) updateDownloadId = id
    }

    private fun registerDownloadReceiver() {
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else {
            @Suppress("DEPRECATION", "UnspecifiedRegisterReceiverFlag")
            registerReceiver(downloadReceiver, filter)
        }
    }

    private fun openDownloadedUpdate(id: Long) {
        try {
            val uri = downloader.uriFor(id)
            if (uri == null) { toast("لم يكتمل تنزيل ملف التحديث"); return }
            if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                ui.dialog()
                    .setTitle(T.t("السماح بتثبيت تحديث REVO"))
                    .setMessage(T.t("فعّل السماح بتثبيت التطبيقات من هذا المصدر، ثم افتح ملف REVO من مجلد التنزيلات."))
                    .setNegativeButton(T.t("لاحقًا"), null)
                    .setPositiveButton(T.t("فتح الإعدادات")) { _, _ -> startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
                    .show()
                return
            }
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            toast(T.f("تعذر فتح مثبت الحزم: %s", e.message ?: ""))
        }
    }

    // ---------------------------------------------------------------------------------------
    // Lifecycle

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            fullscreenView != null -> hideFullscreen()
            current == Page.BROWSER && browser.canGoBack() -> browser.goBack()
            current != Page.HOME -> navigate(Page.HOME)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    override fun onPause() { browser.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); browser.onResume() }

    override fun onDestroy() {
        try { unregisterReceiver(downloadReceiver) } catch (_: Exception) {}
        currentScreen?.hide()
        browser.destroy()
        executor.shutdownNow()
        super.onDestroy()
    }
}
