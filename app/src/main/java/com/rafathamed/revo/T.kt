package com.rafathamed.revo

import android.content.SharedPreferences
import java.util.Locale

/**
 * Minimal Arabic/English switch. Screens are written in Arabic; when English is selected every string that passes
 * through [t]/[f] is looked up in [EN_STRINGS]. Unknown strings (file names, URLs) are returned unchanged.
 */
object T {
    @JvmField var en: Boolean = false

    fun init(prefs: SharedPreferences) { en = prefs.getString("lang", "ar") == "en" }

    fun t(ar: String): String = if (en) (EN_STRINGS[ar] ?: ar) else ar

    /** Template with %s placeholders: the template (not the result) is translated. */
    fun f(ar: String, vararg args: Any?): String = String.format(Locale.US, t(ar), *args)
}
