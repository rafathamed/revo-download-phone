package com.rafathamed.revo

import android.content.SharedPreferences
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

data class Site(val title: String, val url: String)

/** Home-screen shortcuts, stored as JSON in SharedPreferences. */
class Bookmarks(private val prefs: SharedPreferences) {
    private val defaults = listOf(
        Site("YouTube", "https://m.youtube.com/"),
        Site("Facebook", "https://m.facebook.com/"),
        Site("Instagram", "https://www.instagram.com/"),
        Site("TikTok", "https://www.tiktok.com/"),
        Site("X", "https://x.com/"),
        Site("Google", "https://www.google.com/"),
        Site("Internet Archive", "https://archive.org/"),
        Site("Wikimedia Commons", "https://commons.wikimedia.org/")
    )

    fun all(): List<Site> {
        val raw = prefs.getString("bookmarks", null) ?: return defaults
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Site(o.getString("title"), o.getString("url"))
            }
        } catch (_: Exception) {
            defaults
        }
    }

    private fun save(list: List<Site>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("title", it.title).put("url", it.url)) }
        prefs.edit().putString("bookmarks", arr.toString()).apply()
    }

    fun add(site: Site): Boolean {
        val list = all()
        if (list.any { it.url.trimEnd('/').equals(site.url.trimEnd('/'), true) }) return false
        save(list + site)
        return true
    }

    fun remove(url: String) = save(all().filterNot { it.url == url })
    fun reset() { prefs.edit().remove("bookmarks").apply() }

    companion object {
        private val palette = intArrayOf(
            Color.rgb(231, 55, 66), Color.rgb(56, 103, 198), Color.rgb(190, 75, 137), Color.rgb(39, 42, 53),
            Color.rgb(37, 157, 126), Color.rgb(228, 145, 56), Color.rgb(91, 83, 202), Color.rgb(47, 142, 207)
        )

        fun colorFor(title: String): Int = palette[(title.lowercase().hashCode() and 0x7fffffff) % palette.size]
        fun letterFor(title: String): String = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "؟"
    }
}
