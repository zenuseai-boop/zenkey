package com.prismkey.app.engine

import android.content.Context
import android.graphics.Paint

/**
 * Emoji list (assets/emoji.tsv, built from Unicode character names) + keyword map
 * (assets/emoji_kw.tsv, English and Myanmar words). Emoji the device font cannot draw are dropped.
 */
class EmojiData(context: Context) {

    class Category(val icon: String, val emojis: List<String>)

    private class Item(val emoji: String, val name: String, val tokens: List<String>)

    val categories: List<Category>
    private val items = ArrayList<Item>()
    private val keywords = LinkedHashMap<String, List<String>>()

    // words that describe many emoji at once: useless as a suggestion trigger
    private val generic = setOf(
        "face", "with", "and", "the", "of", "in", "a", "sign", "symbol", "button", "mark",
        "left", "right", "up", "down", "small", "large", "white", "black", "red", "blue",
        "green", "yellow", "orange", "purple", "heavy", "medium", "light", "dark", "circle",
        "square", "pointing", "over", "open", "closed", "no", "on", "top", "for", "to"
    )

    init {
        val paint = Paint()
        val catMap = LinkedHashMap<String, MutableList<String>>()
        listOf("smileys", "people", "animals", "food", "activity", "travel", "objects", "symbols")
            .forEach { catMap[it] = ArrayList() }

        read(context, "emoji.tsv").forEach { line ->
            val p = line.split('\t')
            if (p.size < 3) return@forEach
            val e = p[0]
            if (!paint.hasGlyph(e)) return@forEach
            val name = p[2]
            items.add(Item(e, name, name.split(' ', '-').filter { it.isNotEmpty() }))
            catMap[p[1]]?.add(e)
        }
        val icons = mapOf(
            "smileys" to "😀", "people" to "👋", "animals" to "🐶", "food" to "🍔",
            "activity" to "⚽", "travel" to "🚗", "objects" to "💡", "symbols" to "❤️"
        )
        categories = catMap.entries
            .filter { it.value.isNotEmpty() }
            .map { Category(icons[it.key] ?: "🙂", it.value) }

        read(context, "emoji_kw.tsv").forEach { line ->
            val p = line.split('\t')
            if (p.size == 2) {
                val list = p[1].split(' ').filter { it.isNotEmpty() && paint.hasGlyph(it) }
                if (list.isNotEmpty()) keywords[p[0]] = list
            }
        }
    }

    private fun read(context: Context, name: String): List<String> = try {
        context.assets.open(name).bufferedReader(Charsets.UTF_8).useLines { seq ->
            seq.filter { it.isNotBlank() }.toList()
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun byName(word: String, allowGeneric: Boolean): List<String> {
        if (word.length < 3) return emptyList()
        if (!allowGeneric && word in generic) return emptyList()
        val exact = ArrayList<String>()
        val first = ArrayList<String>()
        val other = ArrayList<String>()
        for (it in items) {
            when {
                it.name == word -> exact.add(it.emoji)
                it.tokens.firstOrNull() == word -> first.add(it.emoji)
                it.tokens.contains(word) -> other.add(it.emoji)
            }
        }
        return exact + first + other
    }

    private fun lookup(raw: String): List<String> {
        val myRun = raw.takeLastWhile { it in '\u1000'..'\u109F' }
        if (myRun.isNotEmpty()) {
            // longest Myanmar keyword that the typed text ends with
            var best: String? = null
            for (k in keywords.keys) {
                if (k.isNotEmpty() && k[0] in '\u1000'..'\u109F' && myRun.endsWith(k)) {
                    if (best == null || k.length > best.length) best = k
                }
            }
            return best?.let { keywords[it] } ?: emptyList()
        }
        val w = raw.takeLastWhile { it.isLetter() }.lowercase()
        if (w.length < 2) return emptyList()
        val variants = listOf(w, w.removeSuffix("s"), w.removeSuffix("es"), w.removeSuffix("ing"))
        for (v in variants) {
            keywords[v]?.let { return it }
        }
        for (v in variants) {
            val r = byName(v, allowGeneric = false)
            if (r.isNotEmpty()) return r
        }
        return emptyList()
    }

    /** Up to two emoji that match the word being typed (or, when nothing is typed, the last word). */
    fun suggestFor(token: String, prev: String?): List<String> {
        val r = if (token.isNotEmpty()) lookup(token) else if (!prev.isNullOrEmpty()) lookup(prev) else emptyList()
        return r.distinct().take(2)
    }

    /** Search box: English / Myanmar words. */
    fun search(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        keywords[q]?.let { out.addAll(it) }
        if (q[0] in '\u1000'..'\u109F') {
            for ((k, v) in keywords) if (k.startsWith(q) || q.startsWith(k)) out.addAll(v)
            return out.take(60)
        }
        out.addAll(byName(q, allowGeneric = true))
        if (q.length >= 2) {
            for (it in items) {
                if (it.tokens.any { t -> t.startsWith(q) }) out.add(it.emoji)
                if (out.size >= 60) break
            }
            for ((k, v) in keywords) if (k.startsWith(q)) out.addAll(v)
        }
        return out.take(60)
    }
}
