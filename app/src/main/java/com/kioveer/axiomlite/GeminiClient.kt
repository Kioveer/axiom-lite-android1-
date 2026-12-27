package com.kioveer.axiomlite

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {

    data class AgentResponse(
        val reply: String,
        val actions: JSONArray,
        val usedOfflineFallback: Boolean
    )

    fun runPrompt(prompt: String, apiKey: String, model: String): AgentResponse {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            return offlineFallback(prompt)
        }

        return try {
            val safeModel = when (model) {
                "gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.8-flash" -> model
                else -> "gemini-3.5-flash-lite"
            }
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=$trimmedKey")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val systemPrompt = """
                Ты — встроенный агент браузера Axiom Lite Mobile. Отвечай коротко по-русски и ТОЛЬКО валидным JSON:
                {"reply":"краткий ответ","actions":[{"type":"open_url|search|set_theme|set_accent|close_other_tabs|sleep_background_tabs|toggle_adblock|media_action","value":"..."}]}
                Доступные themeId: obsidian-blue, dark-indigo, midnight-oled, emerald-night, warm-obsidian, frost.
                Для media_action value: toggle, next, prev.
                Для toggle_adblock value: true или false.
                Для set_accent value: HEX цвет (например #10B981).
            """.trimIndent()

            val payload = JSONObject()
                .put(
                    "contents", JSONArray().put(
                        JSONObject().put("role", "user").put(
                            "parts", JSONArray().put(JSONObject().put("text", "$systemPrompt\n\nЗапрос пользователя: $prompt"))
                        )
                    )
                )
                .put(
                    "generationConfig", JSONObject()
                        .put("temperature", 0.2)
                        .put("responseMimeType", "application/json")
                )

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            conn.disconnect()

            if (code !in 200..299) {
                return offlineFallback(prompt)
            }

            val root = JSONObject(body)
            val text = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?: ""

            val cleaned = text.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val parsed = JSONObject(cleaned)
            val reply = parsed.optString("reply", "Готово.")
            val actions = parsed.optJSONArray("actions") ?: JSONArray()
            AgentResponse(reply, actions, usedOfflineFallback = false)
        } catch (_: Exception) {
            offlineFallback(prompt)
        }
    }

    fun offlineFallback(raw: String): AgentResponse {
        val low = raw.lowercase().trim()
        val actions = JSONArray()
        val reply: String

        when {
            low.contains("youtube") || low.contains("ютуб") -> {
                actions.put(JSONObject().put("type", "open_url").put("value", "https://m.youtube.com"))
                reply = "Открыт YouTube."
            }
            low.contains("github") || low.contains("гитхаб") -> {
                actions.put(JSONObject().put("type", "open_url").put("value", "https://github.com/Kioveer/axiom-lite"))
                reply = "Открыт репозиторий Kioveer/axiom-lite."
            }
            low.contains("музык") || low.contains("yandex music") -> {
                actions.put(JSONObject().put("type", "open_url").put("value", "https://music.yandex.ru"))
                reply = "Открыта Яндекс Музыка."
            }
            low.contains("telegram") || low.contains("телеграм") -> {
                actions.put(JSONObject().put("type", "open_url").put("value", "https://web.telegram.org"))
                reply = "Открыт Telegram Web."
            }
            low.contains("изумруд") || low.contains("зелен") || low.contains("зелён") || low.contains("emerald") -> {
                actions.put(JSONObject().put("type", "set_theme").put("value", "emerald-night"))
                actions.put(JSONObject().put("type", "set_accent").put("value", "#10B981"))
                reply = "Включена тема Emerald Night с изумрудным акцентом."
            }
            low.contains("тёмн") || low.contains("темн") || low.contains("oled") || low.contains("черн") || low.contains("чёрн") -> {
                actions.put(JSONObject().put("type", "set_theme").put("value", "midnight-oled"))
                reply = "Включена тема Midnight OLED."
            }
            low.contains("индиго") || low.contains("indigo") -> {
                actions.put(JSONObject().put("type", "set_theme").put("value", "dark-indigo"))
                reply = "Включена тема Dark Indigo."
            }
            low.contains("frost") || low.contains("лед") || low.contains("мороз") -> {
                actions.put(JSONObject().put("type", "set_theme").put("value", "frost"))
                reply = "Включена тема Frost."
            }
            low.contains("усып") -> {
                actions.put(JSONObject().put("type", "sleep_background_tabs").put("value", ""))
                reply = "Фоновые вкладки усыплены для экономии памяти."
            }
            low.contains("закрой") && low.contains("вкладк") -> {
                actions.put(JSONObject().put("type", "close_other_tabs").put("value", ""))
                reply = "Фоновые вкладки закрыты."
            }
            low.contains("пауз") || low.contains("плей") || low.contains("играй") -> {
                actions.put(JSONObject().put("type", "media_action").put("value", "toggle"))
                reply = "Переключено воспроизведение."
            }
            low.contains("следующ") || low.contains("дальше") -> {
                actions.put(JSONObject().put("type", "media_action").put("value", "next"))
                reply = "Переключено на следующий трек."
            }
            low.contains("реклам") && (low.contains("выкл") || low.contains("откл")) -> {
                actions.put(JSONObject().put("type", "toggle_adblock").put("value", "false"))
                reply = "Блокировка рекламы выключена."
            }
            low.contains("реклам") && low.contains("вкл") -> {
                actions.put(JSONObject().put("type", "toggle_adblock").put("value", "true"))
                reply = "Блокировка рекламы включена."
            }
            else -> {
                actions.put(JSONObject().put("type", "search").put("value", raw))
                reply = "Выполняю поиск: «$raw»."
            }
        }

        return AgentResponse(reply, actions, usedOfflineFallback = true)
    }
}
