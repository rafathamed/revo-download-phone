package com.rafathamed.revo

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView

/** Simple in-app player for downloaded video and audio (Android's VideoView + MediaController). */
class PlayerActivity : Activity() {
    private var video: VideoView? = null
    private var resumePosition = 0
    private var wasPlaying = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        T.init(getSharedPreferences("revo_preferences", MODE_PRIVATE))
        val uri: Uri? = intent.data
        if (uri == null) { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val isAudio = intent.getBooleanExtra(EXTRA_AUDIO, false)
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density + 0.5f).toInt()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val v = VideoView(this)
        video = v
        root.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))

        if (isAudio) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            box.addView(ImageView(this).apply { setImageResource(R.drawable.ic_music); setColorFilter(Color.rgb(224, 145, 53)) }, LinearLayout.LayoutParams(dp(96), dp(96)))
            box.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(16), dp(24), 0)
            })
            root.addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        }

        // Top bar: title + close
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.argb(110, 0, 0, 0))
        }
        val close = FrameLayout(this).apply {
            isClickable = true
            contentDescription = T.t("إغلاق")
            setOnClickListener { finish() }
            addView(ImageView(this@PlayerActivity).apply { setImageResource(R.drawable.ic_close); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }
        top.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        top.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        root.setOnApplyWindowInsetsListener { _, insets ->
            val topInset = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).top
            else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            top.setPadding(dp(12), topInset + dp(8), dp(12), dp(8))
            insets
        }

        val controller = MediaController(this)
        controller.setAnchorView(v)
        v.setMediaController(controller)
        v.setOnPreparedListener { it.isLooping = false; v.start() }
        v.setOnCompletionListener { wasPlaying = false }
        v.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, T.t("تعذر التشغيل داخل التطبيق، سيُفتح في تطبيق آخر"), Toast.LENGTH_LONG).show()
            openExternally(uri, isAudio)
            finish()
            true
        }
        setContentView(root)
        v.setVideoURI(uri)
    }

    private fun openExternally(uri: Uri, audio: Boolean) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, if (audio) "audio/*" else "video/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    override fun onPause() {
        video?.let { wasPlaying = it.isPlaying; resumePosition = it.currentPosition; it.pause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        video?.let { if (resumePosition > 0) it.seekTo(resumePosition); if (wasPlaying) it.start() }
    }

    override fun onDestroy() {
        video?.stopPlayback()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_AUDIO = "audio"

        fun start(activity: Activity, uri: Uri, title: String, audio: Boolean) {
            activity.startActivity(Intent(activity, PlayerActivity::class.java).apply {
                data = uri
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_AUDIO, audio)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }
    }
}
