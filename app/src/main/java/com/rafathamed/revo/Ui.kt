package com.rafathamed.revo

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Small view factory shared by all screens. Colors follow light/dark mode; text goes through [T] for Arabic/English. */
class Ui(val ctx: Context, val dark: Boolean) {
    val brand = if (dark) Color.rgb(124, 116, 235) else Color.rgb(91, 83, 202)
    val brandSoft = if (dark) Color.rgb(44, 41, 84) else Color.rgb(240, 238, 255)
    val page = if (dark) Color.rgb(16, 16, 22) else Color.rgb(247, 247, 251)
    val surface = if (dark) Color.rgb(27, 27, 36) else Color.WHITE
    val field = if (dark) Color.rgb(37, 37, 50) else Color.rgb(246, 246, 251)
    val ink = if (dark) Color.rgb(235, 235, 244) else Color.rgb(34, 35, 49)
    val muted = if (dark) Color.rgb(150, 152, 172) else Color.rgb(119, 121, 139)
    val line = if (dark) Color.rgb(52, 52, 68) else Color.rgb(232, 232, 241)
    val disabled = if (dark) Color.rgb(84, 84, 104) else Color.rgb(196, 196, 214)
    val green = if (dark) Color.rgb(64, 190, 140) else Color.rgb(36, 158, 111)
    val orange = if (dark) Color.rgb(238, 160, 70) else Color.rgb(224, 145, 53)
    val red = if (dark) Color.rgb(236, 98, 104) else Color.rgb(204, 72, 78)
    val onBrand = Color.WHITE

    // Notice boxes
    val okBg = if (dark) Color.rgb(24, 44, 38) else Color.rgb(240, 247, 245)
    val okLine = if (dark) Color.rgb(36, 66, 56) else Color.rgb(224, 239, 233)
    val okTitle = if (dark) Color.rgb(120, 214, 176) else Color.rgb(39, 112, 87)
    val okText = if (dark) Color.rgb(150, 190, 172) else Color.rgb(91, 128, 114)
    val warnBg = if (dark) Color.rgb(52, 40, 22) else Color.rgb(255, 247, 232)
    val warnText = if (dark) Color.rgb(240, 196, 130) else Color.rgb(133, 82, 20)
    val barBg = if (dark) Color.rgb(22, 22, 30) else Color.rgb(250, 250, 253)

    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    /** Arabic is right-to-left; the English interface is left-to-right. */
    val layoutDir: Int = if (T.en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL

    private val density = ctx.resources.displayMetrics.density
    fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)
    fun lpDp(wDp: Int, hDp: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(dp(wDp), dp(hDp))

    fun tv(value: CharSequence, sizeSp: Int, color: Int = ink, bold: Boolean = false): TextView = TextView(ctx).apply {
        text = T.t(value.toString())
        textSize = sizeSp.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
    }

    fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    /** Rounded background with a touch ripple that respects the corner radius. */
    fun pressable(color: Int, radiusDp: Int, strokeColor: Int? = null): RippleDrawable {
        val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(radiusDp).toFloat() }
        val ripple = if (dark) Color.argb(50, 200, 200, 255) else Color.argb(40, 60, 60, 120)
        return RippleDrawable(ColorStateList.valueOf(ripple), rounded(color, radiusDp, strokeColor), mask)
    }

    /** Alert dialogs that follow light/dark mode. */
    fun dialog(): android.app.AlertDialog.Builder = android.app.AlertDialog.Builder(
        ctx,
        if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
    )

    fun clickable(v: View, onClick: () -> Unit) {
        v.isClickable = true
        v.isFocusable = true
        v.setOnClickListener { onClick() }
    }

    fun card(padDp: Int = 14): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
        background = rounded(surface, 16, line)
    }

    fun icon(res: Int, tint: Int, sizeDp: Int = 22): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun iconButton(res: Int, bg: Int, fg: Int, sizeDp: Int = 40, iconDp: Int = 20, radiusDp: Int = 13, desc: String? = null, onClick: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = pressable(bg, radiusDp)
        contentDescription = desc?.let { T.t(it) }
        val img = ImageView(ctx).apply {
            setImageResource(res)
            setColorFilter(fg)
        }
        addView(img, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        clickable(this, onClick)
    }

    fun pill(label: String, bg: Int, fg: Int, heightDp: Int = 40, sizeSp: Int = 12, radiusDp: Int = 12, onClick: () -> Unit): TextView =
        tv(label, sizeSp, fg, true).apply {
            gravity = Gravity.CENTER
            background = pressable(bg, radiusDp)
            clickable(this, onClick)
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(heightDp))
        }

    fun space(hDp: Int): View = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, dp(hDp)) }
    fun hspace(wDp: Int): View = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(wDp), 1) }

    fun column(): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun row(centered: Boolean = true): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        if (centered) gravity = Gravity.CENTER_VERTICAL
    }

    fun sectionTitle(title: String, trailing: View? = null): LinearLayout = row().apply {
        addView(tv(title, 16, ink, true), lp(0, WRAP, 1f))
        if (trailing != null) addView(trailing)
    }

    /** A colored rounded square with a letter, used for site shortcuts. */
    fun letterTile(letter: String, color: Int, sizeDp: Int = 48, radiusDp: Int = 15): TextView =
        tv(letter, 20, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = rounded(color, radiusDp)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
}
