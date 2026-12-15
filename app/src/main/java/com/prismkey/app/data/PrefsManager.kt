package com.prismkey.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class QuickNote(val id: Long, val text: String)
data class SnippetItem(val trigger: String, val content: String)

class PrefsManager(context: Context) {
    private val prefs = context.getSharedPreferences("prismkey_prefs", Context.MODE_PRIVATE)

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    // AI provider (any OpenAI-compatible endpoint). The old Gemini key is reused as the API key.
    var aiBaseUrl: String
        get() = prefs.getString("ai_base_url", "https://openrouter.ai/api/v1") ?: ""
        set(value) = prefs.edit().putString("ai_base_url", value.trim()).apply()

    var aiModel: String
        get() = prefs.getString("ai_model", "google/gemma-3-27b-it:free") ?: ""
        set(value) = prefs.edit().putString("ai_model", value.trim()).apply()

    var aiPreset: Int
        get() = prefs.getInt("ai_preset", 0)
        set(value) = prefs.edit().putInt("ai_preset", value).apply()

    var hapticEnabled: Boolean
        get() = prefs.getBoolean("haptic_enabled", true)
        set(value) = prefs.edit().putBoolean("haptic_enabled", value).apply()


    var floatingMode: Boolean
        get() = prefs.getBoolean("floating_mode", true)
        set(value) = prefs.edit().putBoolean("floating_mode", value).apply()

    fun getClipboardHistory(): List<String> {
        val raw = prefs.getString("clipboard_history", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) { arr.getString(it) }
    }

    fun addClipboardItem(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val current = getClipboardHistory().toMutableList()
        current.remove(clean)
        current.add(0, clean)
        val trimmed = current.take(20)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        prefs.edit().putString("clipboard_history", arr.toString()).apply()
    }

    fun clearClipboardHistory() {
        prefs.edit().putString("clipboard_history", "[]").apply()
    }

    fun getQuickNotes(): List<QuickNote> {
        val raw = prefs.getString("quick_notes", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            QuickNote(obj.getLong("id"), obj.getString("text"))
        }
    }

    fun addQuickNote(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val current = getQuickNotes().toMutableList()
        current.add(0, QuickNote(System.currentTimeMillis(), clean))
        saveQuickNotes(current.take(30))
    }

    fun deleteQuickNote(id: Long) {
        saveQuickNotes(getQuickNotes().filterNot { it.id == id })
    }

    private fun saveQuickNotes(notes: List<QuickNote>) {
        val arr = JSONArray()
        notes.forEach {
            val obj = JSONObject()
            obj.put("id", it.id)
            obj.put("text", it.text)
            arr.put(obj)
        }
        prefs.edit().putString("quick_notes", arr.toString()).apply()
    }

    fun getSnippets(): List<SnippetItem> {
        val raw = prefs.getString("snippets", null)
        if (raw == null) {
            val defaults = listOf(
                SnippetItem("/kpay", "KBZPay: 09-XXXXXXXXX (Name)"),
                SnippetItem("/addr", "Yangon, Myanmar"),
                SnippetItem("/thanks", "ကျေးဇူးအများကြီးတင်ပါတယ်ခင်ဗျာ။")
            )
            saveSnippets(defaults)
            return defaults
        }
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            SnippetItem(obj.getString("trigger"), obj.getString("content"))
        }
    }

    fun saveSnippets(list: List<SnippetItem>) {
        val arr = JSONArray()
        list.forEach {
            val obj = JSONObject()
            obj.put("trigger", it.trigger)
            obj.put("content", it.content)
            arr.put(obj)
        }
        prefs.edit().putString("snippets", arr.toString()).apply()
    }

    fun addSnippet(trigger: String, content: String) {
        val cleanTrigger = if (trigger.startsWith("/")) trigger.trim() else "/${trigger.trim()}"
        if (cleanTrigger.length < 2 || content.isBlank()) return
        val current = getSnippets().filterNot { it.trigger.equals(cleanTrigger, ignoreCase = true) }.toMutableList()
        current.add(0, SnippetItem(cleanTrigger, content.trim()))
        saveSnippets(current)
    }

    fun deleteSnippet(trigger: String) {
        saveSnippets(getSnippets().filterNot { it.trigger == trigger })
    }

    // ---------- Keyboard look / size / behaviour settings ----------

    fun loadKeyboardSettings(): KeyboardSettings {
        val d = KeyboardSettings()
        return KeyboardSettings(
            style = runCatching { KeyboardStyle.valueOf(prefs.getString("kb_style", d.style.name) ?: d.style.name) }
                .getOrDefault(d.style),
            floatingMode = prefs.getBoolean("floating_mode", d.floatingMode),
            widthPct = prefs.getInt("kb_width_pct", d.widthPct).coerceIn(70, 100),
            keyHeightPct = prefs.getInt("kb_key_height_pct", d.keyHeightPct).coerceIn(80, 170),
            keyGapDp = prefs.getInt("kb_key_gap_dp", d.keyGapDp).coerceIn(2, 12),
            roundnessPct = prefs.getInt("kb_roundness_pct", d.roundnessPct).coerceIn(0, 100),
            fontScalePct = prefs.getInt("kb_font_scale_pct", d.fontScalePct).coerceIn(80, 140),
            bottomMarginDp = prefs.getInt("kb_bottom_margin_dp", d.bottomMarginDp).coerceIn(0, 64),
            posX = prefs.getFloat("kb_pos_x", d.posX).coerceIn(-1f, 1f),
            posY = prefs.getFloat("kb_pos_y", d.posY).coerceIn(0f, 260f),
            theme = runCatching { KeyTheme.valueOf(prefs.getString("kb_theme", d.theme.name) ?: d.theme.name) }
                .getOrDefault(d.theme),
            glassOpacityPct = prefs.getInt("kb_glass_opacity_pct", d.glassOpacityPct).coerceIn(30, 100),
            blurRadius = prefs.getInt("kb_blur_radius", d.blurRadius).coerceIn(0, 100),
            showSuggestions = prefs.getBoolean("kb_show_suggestions", d.showSuggestions),
            showShortcuts = prefs.getBoolean("kb_show_shortcuts", d.showShortcuts),
            showHandle = prefs.getBoolean("kb_show_handle", d.showHandle),
            hapticEnabled = prefs.getBoolean("haptic_enabled", d.hapticEnabled),
            hapticMs = prefs.getInt("kb_haptic_ms", d.hapticMs).coerceIn(5, 40),
            soundEnabled = prefs.getBoolean("kb_sound_enabled", d.soundEnabled),
            autoCorrect = prefs.getBoolean("kb_auto_correct", d.autoCorrect)
        )
    }

    fun saveKeyboardSettings(s: KeyboardSettings) {
        prefs.edit()
            .putString("kb_style", s.style.name)
            .putBoolean("floating_mode", s.floatingMode)
            .putInt("kb_width_pct", s.widthPct)
            .putInt("kb_key_height_pct", s.keyHeightPct)
            .putInt("kb_key_gap_dp", s.keyGapDp)
            .putInt("kb_roundness_pct", s.roundnessPct)
            .putInt("kb_font_scale_pct", s.fontScalePct)
            .putInt("kb_bottom_margin_dp", s.bottomMarginDp)
            .putFloat("kb_pos_x", s.posX)
            .putFloat("kb_pos_y", s.posY)
            .putString("kb_theme", s.theme.name)
            .putInt("kb_glass_opacity_pct", s.glassOpacityPct)
            .putInt("kb_blur_radius", s.blurRadius)
            .putBoolean("kb_show_suggestions", s.showSuggestions)
            .putBoolean("kb_show_shortcuts", s.showShortcuts)
            .putBoolean("kb_show_handle", s.showHandle)
            .putBoolean("haptic_enabled", s.hapticEnabled)
            .putInt("kb_haptic_ms", s.hapticMs)
            .putBoolean("kb_sound_enabled", s.soundEnabled)
            .putBoolean("kb_auto_correct", s.autoCorrect)
            .apply()
    }

    fun registerChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
