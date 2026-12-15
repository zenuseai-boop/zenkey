package com.prismkey.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** Where the AI requests go. Any OpenAI-compatible provider (OpenRouter, Groq, Mistral, Gemini, ...) works. */
class AiConfig(val baseUrl: String, val model: String, val apiKey: String)

object AiPresets {
    class Preset(val name: String, val baseUrl: String, val model: String)

    val all = listOf(
        Preset("OpenRouter", "https://openrouter.ai/api/v1", "google/gemma-3-27b-it:free"),
        Preset("Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
        Preset("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
        Preset("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        Preset("Custom", "", "")
    )
}

object AiClient {

    private const val NEED_SETUP = "AI မသတ်မှတ်ရသေးပါ (PrismKey App > AI Features မှာ API Key နဲ့ Model ထည့်ပါ)"

    /** 0 EN to MM, 1 MM to EN, 2 MM to KO, 3 KO to MM (tap the small chip above the keys to cycle). */
    const val DIR_COUNT = 4

    fun dirLabel(dir: Int): String = when (dir) {
        0 -> "EN ➜ MM"
        1 -> "MM ➜ EN"
        2 -> "MM ➜ KO"
        else -> "KO ➜ MM"
    }

    suspend fun translate(text: String, dir: Int, cfg: AiConfig): Result<String> {
        val direction = when (dir) {
            0 -> "English to natural Burmese (Myanmar Unicode)"
            1 -> "Burmese (Myanmar Unicode) to natural English"
            2 -> "Burmese (Myanmar Unicode) to natural Korean (Hangul)"
            else -> "Korean to natural Burmese (Myanmar Unicode)"
        }
        val prompt = "Translate the following text from $direction. Return ONLY the translated text without quotes or explanations:\n$text"
        return chat(prompt, cfg)
    }

    suspend fun rewrite(text: String, style: String, cfg: AiConfig): Result<String> {
        val prompt = "Rewrite the following text in a $style tone (keep the same language: if Burmese reply in Burmese Unicode, if English reply in English). Return ONLY the rewritten text:\n$text"
        return chat(prompt, cfg)
    }

    private suspend fun chat(prompt: String, cfg: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        if (cfg.apiKey.isBlank() || cfg.baseUrl.isBlank() || cfg.model.isBlank()) {
            return@withContext Result.failure(Exception(NEED_SETUP))
        }
        try {
            val endpoint = cfg.baseUrl.trim().trimEnd('/') + "/chat/completions"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
                connectTimeout = 10000
                readTimeout = 25000
                doOutput = true
            }
            val payload = JSONObject().apply {
                put("model", cfg.model.trim())
                put("temperature", 0.3)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()); it.flush() }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: ""

            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "API Key မှား/ခွင့်မပြု"
                    404 -> "Model name သို့မဟုတ် Base URL မှား"
                    429 -> "Free limit ပြည့်သွားပြီ၊ ခဏစောင့်ပါ"
                    else -> ""
                }
                val detail = try {
                    JSONObject(body).optJSONObject("error")?.optString("message")?.take(90) ?: ""
                } catch (e: Exception) { "" }
                return@withContext Result.failure(Exception("AI Error $code $hint $detail".trim()))
            }

            val content = JSONObject(body)
                .getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            // some reasoning models put their thinking in <think> ... </think>
            val clean = content.replace(Regex("(?s)<think>.*?</think>"), "").trim()
            if (clean.isEmpty()) Result.failure(Exception("AI က အဖြေမပေးပါ")) else Result.success(clean)
        } catch (e: Exception) {
            Result.failure(Exception("ချိတ်ဆက်မရပါ: ${e.message ?: "network"}"))
        }
    }
}
