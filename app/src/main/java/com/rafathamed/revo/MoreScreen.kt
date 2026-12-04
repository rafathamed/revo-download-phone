package com.rafathamed.revo

import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import org.json.JSONObject

/** "More": appearance, language, download options, GitHub updates, privacy and about. */
class MoreScreen(private val host: Host, private val browser: BrowserScreen) : Screen {
    private val ui = host.ui

    override fun show(): View {
        val ctx = host.activity
        val scroll = ScrollView(ctx).apply { isFillViewport = true; setBackgroundColor(ui.page) }
        val col = ui.column().apply { setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24)) }
        col.addView(ui.tv("المزيد", 22, ui.ink, true))
        col.addView(ui.tv("إعدادات REVO وبيانات التطبيق", 11, ui.muted))
        col.addView(ui.space(14))

        // Identity
        val identity = ui.row().apply {
            setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14))
            background = ui.rounded(ui.surface, 17, ui.line)
        }
        identity.addView(ImageView(ctx).apply { setImageResource(R.drawable.revo_logo) }, ui.lpDp(58, 58))
        val details = ui.column().apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }
        details.addView(ui.tv("REVO Download Phone", 14, ui.ink, true))
        details.addView(ui.tv("© 2026 RAFAT HAMED", 11, ui.muted))
        details.addView(ui.tv(T.f("الإصدار %s (%s)", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE), 10, ui.brand, true))
        identity.addView(details)
        col.addView(identity)
        col.addView(ui.space(12))

        // Appearance
        val look = ui.card()
        look.addView(ui.tv("المظهر واللغة", 15, ui.ink, true))
        look.addView(ui.space(8))
        look.addView(ui.tv("المظهر", 11, ui.muted))
        look.addView(ui.space(4))
        look.addView(choiceRow(
            listOf("auto" to "تلقائي", "light" to "فاتح", "dark" to "داكن"),
            host.prefs.getString("theme", "auto") ?: "auto"
        ) { host.prefs.edit().putString("theme", it).apply(); host.recreateUi() })
        look.addView(ui.space(10))
        look.addView(ui.tv("اللغة", 11, ui.muted))
        look.addView(ui.space(4))
        look.addView(choiceRow(
            listOf("ar" to "العربية", "en" to "English"),
            host.prefs.getString("lang", "ar") ?: "ar"
        ) { host.prefs.edit().putString("lang", it).apply(); host.recreateUi() })
        col.addView(look)
        col.addView(ui.space(12))

        // Downloads
        val dl = ui.card()
        dl.addView(ui.tv("التنزيلات", 15, ui.ink, true))
        dl.addView(ui.space(6))
        dl.addView(switchRow("التنزيل عبر Wi‑Fi فقط", "لا يبدأ التنزيل ببيانات الجوال", host.downloader.wifiOnly) { host.downloader.wifiOnly = it })
        dl.addView(switchRow("اكتشاف الروابط المنسوخة", "يعرض شريط اقتراح عند نسخ رابط", host.prefs.getBoolean("clip_watch", true)) { host.prefs.edit().putBoolean("clip_watch", it).apply() })
        dl.addView(ui.space(6))
        dl.addView(ui.tv("مجلد حفظ الفيديو", 11, ui.muted))
        dl.addView(ui.space(4))
        dl.addView(choiceRow(
            listOf("downloads" to "Downloads/REVO", "movies" to "Movies/REVO"),
            host.prefs.getString("video_dir", "downloads") ?: "downloads"
        ) { host.prefs.edit().putString("video_dir", it).apply() })
        dl.addView(ui.space(8))
        dl.addView(ui.tv("مجلد حفظ الصوت", 11, ui.muted))
        dl.addView(ui.space(4))
        dl.addView(choiceRow(
            listOf("downloads" to "Downloads/REVO", "music" to "Music/REVO"),
            host.prefs.getString("audio_dir", "downloads") ?: "downloads"
        ) { host.prefs.edit().putString("audio_dir", it).apply() })
        dl.addView(ui.space(4))
        dl.addView(ui.tv("الملفات الأخرى تُحفظ في Downloads/REVO. التغيير يسري على التنزيلات الجديدة.", 10, ui.muted))
        dl.addView(ui.space(8))
        dl.addView(ui.pill("استعادة مواقع الرئيسية الافتراضية", ui.brandSoft, ui.brand, 40) {
            host.bookmarks.reset()
            host.toast("تمت الاستعادة")
        })
        col.addView(dl)
        col.addView(ui.space(12))

        // Updates
        val update = ui.card()
        update.addView(ui.tv("تحديثات GitHub", 15, ui.ink, true))
        update.addView(ui.space(4))
        update.addView(ui.tv("يفحص التطبيق ملف version.json في مستودعك، وينزّل APK المنشور في GitHub Releases فقط.", 11, ui.muted))
        update.addView(ui.space(10))
        val repoField = EditText(ctx).apply {
            hint = "OWNER/REVO-Download-Phone"
            setSingleLine(true)
            textSize = 13f
            setTextColor(ui.ink)
            setHintTextColor(ui.muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
            background = ui.rounded(ui.field, 12, ui.line)
            setText(host.prefs.getString("github_repo", "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}"))
        }
        update.addView(repoField, ui.lp(ui.MATCH, ui.dp(46)))
        update.addView(ui.space(8))
        update.addView(ui.pill("حفظ المستودع", ui.brand, Color.WHITE, 42) {
            val repo = repoField.text.toString().trim()
            if (!Fmt.isValidRepo(repo)) host.toast("اكتب المستودع بصيغة owner/repository")
            else { host.prefs.edit().putString("github_repo", repo).apply(); host.toast("تم حفظ مستودع التحديثات") }
        })
        update.addView(ui.space(7))
        update.addView(ui.pill("التحقق من وجود تحديث", ui.brandSoft, ui.brand, 42) { checkForUpdates() })
        col.addView(update)
        col.addView(ui.space(12))

        // Privacy
        val privacy = ui.card()
        privacy.addView(ui.tv("الخصوصية والاتصالات", 15, ui.ink, true))
        privacy.addView(ui.space(4))
        privacy.addView(ui.tv("لا يتضمن REVO إعلانات أو تحليلات أو Firebase أو خادمًا خلفيًا خاصًا به. يتصل المتصفح بالمواقع التي تفتحها، وتتصل أداة التحديث بمستودع GitHub الذي تحدده فقط.", 11, ui.muted))
        privacy.addView(ui.space(9))
        privacy.addView(ui.pill("مسح بيانات المتصفح", ui.field, ui.brand, 41) {
            ui.dialog()
                .setTitle(T.t("مسح بيانات المتصفح؟"))
                .setMessage(T.t("سيتم حذف السجل والذاكرة المؤقتة وملفات تعريف الارتباط."))
                .setNegativeButton(T.t("إلغاء"), null)
                .setPositiveButton(T.t("مسح")) { _, _ -> browser.clearData(); host.toast("تم مسح بيانات المتصفح") }
                .show()
        })
        col.addView(privacy)
        col.addView(ui.space(12))

        // About / policy
        val about = ui.card()
        about.addView(ui.tv("حدود التنزيل", 14, ui.ink, true))
        about.addView(ui.space(4))
        about.addView(ui.tv("• يعرض REVO زر التنزيل للملفات المباشرة (https) التي تحمّلها الصفحة.", 11, ui.muted))
        about.addView(ui.tv("• لا يستخرج روابط من منصات تمنع التنزيل الخارجي (مثل يوتيوب وفيسبوك وإنستغرام وتيك توك)، ولا يتجاوز DRM أو تسجيل الدخول.", 11, ui.muted))
        about.addView(ui.tv("• لا يدعم بث HLS/DASH ولا روابط blob.", 11, ui.muted))
        about.addView(ui.tv("• نزّل المحتوى الذي تملكه أو المسموح لك بتنزيله فقط.", 11, ui.muted))
        about.addView(ui.space(8))
        about.addView(ui.tv("هذا مشروع مستقل بهوية REVO. حقوق الكود والتصميمات الأصلية: RAFAT HAMED.", 11, ui.muted))
        col.addView(about)

        scroll.addView(col)
        return scroll
    }

    /** A row of equal-width options; the selected one is filled. */
    private fun choiceRow(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit): LinearLayout {
        val row = ui.row()
        options.forEachIndexed { i, (key, label) ->
            val on = key == selected
            val chip = ui.tv(label, 12, if (on) Color.WHITE else ui.brand, true).apply {
                gravity = android.view.Gravity.CENTER
                background = ui.pressable(if (on) ui.brand else ui.brandSoft, 12)
                ui.clickable(this) { if (!on) onPick(key) }
            }
            if (i > 0) row.addView(ui.hspace(8))
            row.addView(chip, ui.lp(0, ui.dp(38), 1f))
        }
        return row
    }

    private fun switchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = ui.row().apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) }
        val labels = ui.column()
        labels.addView(ui.tv(title, 12, ui.ink, true))
        labels.addView(ui.tv(subtitle, 10, ui.muted))
        row.addView(labels, ui.lp(0, ui.WRAP, 1f))
        val off = ui.disabled
        val trackOff = if (ui.dark) Color.rgb(60, 60, 78) else Color.rgb(225, 225, 235)
        val trackOn = if (ui.dark) Color.rgb(70, 66, 130) else Color.rgb(196, 192, 240)
        val sw = Switch(host.activity).apply {
            isChecked = checked
            thumbTintList = ColorStateList.valueOf(if (checked) ui.brand else off)
            trackTintList = ColorStateList.valueOf(if (checked) trackOn else trackOff)
            setOnCheckedChangeListener { b, v ->
                (b as Switch).thumbTintList = ColorStateList.valueOf(if (v) ui.brand else off)
                b.trackTintList = ColorStateList.valueOf(if (v) trackOn else trackOff)
                onChange(v)
            }
        }
        row.addView(sw)
        return row
    }

    // ---------------------------------------------------------------------------------------
    // Updater

    private fun alert(title: String, message: String) {
        ui.dialog().setTitle(T.t(title)).setMessage(message).setPositiveButton(T.t("حسنًا"), null).show()
    }

    private fun checkForUpdates() {
        val repo = host.prefs.getString("github_repo", "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")?.trim().orEmpty()
        if (!Fmt.isValidRepo(repo) || repo.startsWith("OWNER/", true)) {
            alert("إعداد GitHub مطلوب", T.t("احفظ مستودع GitHub الحقيقي بصيغة owner/repository أولاً."))
            return
        }
        host.toast("جارٍ فحص GitHub…")
        host.background {
            var error: String? = null
            var json: JSONObject? = null
            try {
                val parts = repo.split("/")
                json = JSONObject(Net.getText("https://raw.githubusercontent.com/${parts[0]}/${parts[1]}/main/version.json", "REVO-Download-Phone/${BuildConfig.VERSION_NAME}"))
            } catch (e: Exception) {
                error = e.message ?: T.t("تعذر الاتصال")
            }
            host.onMain {
                val data = json
                if (data == null) {
                    alert("تعذر فحص التحديثات", T.f("تأكد من صحة المستودع ووجود version.json في الفرع main.\n\n%s", error ?: T.t("خطأ غير معروف")))
                    return@onMain
                }
                val remoteCode = data.optLong("versionCode", 0L)
                val remoteName = data.optString("versionName", T.t("إصدار جديد"))
                val apkUrl = data.optString("apkUrl", "")
                val changelog = data.optString("changelog", T.t("لا توجد تفاصيل للتحديث."))
                val minimum = data.optLong("minimumSupportedVersionCode", 0L)
                if (remoteCode > BuildConfig.VERSION_CODE) {
                    if (!Fmt.isTrustedApkUrl(apkUrl, repo)) {
                        alert("رابط التحديث غير موثوق", T.f("يجب أن يشير apkUrl إلى GitHub Releases الخاص بالمستودع %s.", repo))
                        return@onMain
                    }
                    val must = if (BuildConfig.VERSION_CODE < minimum) "\n\n" + T.t("هذا التحديث مطلوب لمواصلة الدعم.") else ""
                    ui.dialog()
                        .setTitle(T.f("تحديث REVO متاح · %s", remoteName))
                        .setMessage(changelog + must + "\n\n" + T.t("يجب أن يكون الملف موقّعًا بمفتاح REVO نفسه."))
                        .setNegativeButton(T.t("لاحقًا"), null)
                        .setPositiveButton(T.t("تنزيل التحديث")) { _, _ -> host.startUpdateDownload(apkUrl) }
                        .show()
                } else {
                    alert("REVO محدّث", T.f("أنت تستخدم أحدث إصدار (%s).", BuildConfig.VERSION_NAME))
                }
            }
        }
    }
}
