package com.rafathamed.revo

import java.net.HttpURLConnection
import java.net.URL

object Net {
    data class Head(val code: Int, val length: Long, val mime: String?)

    /** Lightweight HEAD request used to show size/type of a detected file. Returns null on failure. */
    fun head(url: String, userAgent: String?, referer: String?, cookies: String?): Head? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "HEAD"
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.instanceFollowRedirects = true
                if (!userAgent.isNullOrBlank()) c.setRequestProperty("User-Agent", userAgent)
                if (!referer.isNullOrBlank()) c.setRequestProperty("Referer", referer)
                if (!cookies.isNullOrBlank()) c.setRequestProperty("Cookie", cookies)
                Head(c.responseCode, c.contentLengthLong, c.contentType?.substringBefore(';')?.trim()?.lowercase())
            } finally {
                c.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getText(url: String, userAgent: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12000
            c.readTimeout = 12000
            c.requestMethod = "GET"
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept", "application/json")
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
