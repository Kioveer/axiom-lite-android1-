package com.kioveer.axiomlite

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class AxiomStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("axiom_lite_prefs", Context.MODE_PRIVATE)

    var themeId: String
        get() = prefs.getString("theme_id", "obsidian-blue") ?: "obsidian-blue"
        set(value) = prefs.edit().putString("theme_id", value).apply()

    var customAccent: String
        get() = prefs.getString("custom_accent", "") ?: ""
        set(value) = prefs.edit().putString("custom_accent", value).apply()

    var searchEngine: String
        get() = prefs.getString("search_engine", "DuckDuckGo") ?: "DuckDuckGo"
        set(value) = prefs.edit().putString("search_engine", value).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean("adblock_enabled", true)
        set(value) = prefs.edit().putBoolean("adblock_enabled", value).apply()

    var blockedCount: Int
        get() = prefs.getInt("blocked_count", 0)
        set(value) = prefs.edit().putInt("blocked_count", value).apply()

    var gpcEnabled: Boolean
        get() = prefs.getBoolean("gpc_enabled", true)
        set(value) = prefs.edit().putBoolean("gpc_enabled", value).apply()

    var dntEnabled: Boolean
        get() = prefs.getBoolean("dnt_enabled", true)
        set(value) = prefs.edit().putBoolean("dnt_enabled", value).apply()

    var hideReferer: Boolean
        get() = prefs.getBoolean("hide_referer", true)
        set(value) = prefs.edit().putBoolean("hide_referer", value).apply()

    var userAgentMode: String
        get() = prefs.getString("ua_mode", "Chrome Android") ?: "Chrome Android"
        set(value) = prefs.edit().putString("ua_mode", value).apply()

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        set(value) = prefs.edit().putString("gemini_model", value).apply()

    fun getBookmarksJson(): String {
        val raw = prefs.getString("bookmarks_json", null)
        if (!raw.isNullOrBlank()) return raw
        val defaults = JSONArray()
            .put(JSONObject().put("title", "YouTube").put("url", "https://m.youtube.com"))
            .put(JSONObject().put("title", "GitHub · Axiom Lite").put("url", "https://github.com/Kioveer/axiom-lite"))
            .put(JSONObject().put("title", "Яндекс Музыка").put("url", "https://music.yandex.ru"))
            .put(JSONObject().put("title", "Telegram Web").put("url", "https://web.telegram.org"))
        return defaults.toString()
    }

    fun setBookmarksJson(json: String) {
        prefs.edit().putString("bookmarks_json", json).apply()
    }

    fun getHistoryJson(): String {
        return prefs.getString("history_json", "[]") ?: "[]"
    }

    fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("axiom://") || url.startsWith("about:")) return
        val arr = try { JSONArray(getHistoryJson()) } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        next.put(JSONObject().put("title", title.ifBlank { url }).put("url", url).put("time", time))
        var i = 0
        while (i < arr.length() && next.length() < 40) {
            val item = arr.optJSONObject(i)
            if (item != null && item.optString("url") != url) {
                next.put(item)
            }
            i++
        }
        prefs.edit().putString("history_json", next.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().putString("history_json", "[]").apply()
    }

    fun toSettingsJson(): JSONObject {
        return JSONObject()
            .put("themeId", themeId)
            .put("customAccent", customAccent)
            .put("searchEngine", searchEngine)
            .put("adBlockEnabled", adBlockEnabled)
            .put("blockedCount", blockedCount)
            .put("gpc", gpcEnabled)
            .put("dnt", dntEnabled)
            .put("hideReferer", hideReferer)
            .put("userAgent", userAgentMode)
            .put("geminiModel", geminiModel)
            .put("hasApiKey", geminiApiKey.isNotBlank())
            .put("geminiApiKeyMasked", if (geminiApiKey.length > 8) geminiApiKey.take(4) + "••••" + geminiApiKey.takeLast(4) else "")
    }
}
