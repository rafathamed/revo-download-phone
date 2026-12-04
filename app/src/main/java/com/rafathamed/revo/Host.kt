package com.rafathamed.revo

import android.app.Activity
import android.content.SharedPreferences
import android.view.View
import android.webkit.WebChromeClient

enum class Page { HOME, BROWSER, DOWNLOADS, LIBRARY, MORE }

/** What every screen needs from the activity. */
interface Host {
    val ui: Ui
    val downloader: Downloader
    val prefs: SharedPreferences
    val bookmarks: Bookmarks
    val activity: Activity

    fun navigate(page: Page)
    fun openUrl(input: String)

    /** Enqueues a download (asks for storage permission on Android 9 and older). Returns the task id or null. */
    fun download(spec: Downloader.Spec): Long?
    fun startUpdateDownload(url: String)

    /** Re-creates the UI after theme or language changes. */
    fun recreateUi()
    fun toast(message: String)
    fun background(block: () -> Unit)
    fun onMain(block: () -> Unit)
    fun showFullscreen(view: View, callback: WebChromeClient.CustomViewCallback)
    fun hideFullscreen()
}

interface Screen {
    /** Returns the root view of the screen (rebuilt or cached, as the screen prefers). */
    fun show(): View
    fun hide() {}
}
