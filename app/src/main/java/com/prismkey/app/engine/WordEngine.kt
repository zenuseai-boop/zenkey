package com.prismkey.app.engine

import android.content.Context
import com.prismkey.app.data.SnippetItem
import kotlin.math.abs

/** One chip in the suggestion bar. [replaceLen] characters before the cursor are replaced by [text]. */
data class Suggestion(val text: String, val replaceLen: Int, val appendSpace: Boolean = true)

private class MBoardLexiconPack(
    val myanmarSorted: List<String>,
    val conversational: List<String>,
    val myanmarNext: Map<String, List<String>>,
    val englishNext: Map<String, List<String>>,
    val englishExtra: List<String>,
    val englishExtraSet: HashSet<String>,
    val contractions: Map<String, String>
)

/**
 * Word prediction, auto-correct and next-word learning.
 *  - English: frequency ordered dictionary (words_en.txt + MBoard EnglishSpelling.txt + contractions)
 *    + 1-word & 2-word next-word predictions (EnglishNextWords.tsv) + user learning
 *  - Myanmar: user learning + words_my.txt + MBoard conversational.txt + 55k+ sorted BurmeseWords.txt
 *    (O(log N) binary search) + BurmeseNextWords.tsv next-word predictions
 *  - Snippets: "/trigger" shows the snippet text as a chip
 */
class WordEngine(context: Context) {

    private val appContext = context.applicationContext
    private val sp = context.getSharedPreferences("prismkey_words", Context.MODE_PRIVATE)

    private val en: List<String> = readAsset(context, "words_en.txt")
    private val my: List<String> = readAsset(context, "words_my.txt")
    private val enSet: HashSet<String> = HashSet(en)
    private val enAlpha: List<String> = en.filter { w -> w.all { it in 'a'..'z' } }

    @Volatile
    private var pack: MBoardLexiconPack? = null

    private val userWords = HashMap<String, Int>()
    private val bigrams = HashMap<String, Int>() // "prev\tnext" -> count
    private var dirty = 0

    init {
        loadUser()
        Thread { loadMBoardPack() }.apply {
            isDaemon = true
            name = "PrismKey-Lexicon"
            start()
        }
    }

    private fun readAsset(context: Context, name: String): List<String> = try {
        context.assets.open(name).bufferedReader(Charsets.UTF_8).useLines { seq ->
            seq.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun loadMBoardPack() {
        try {
            val mySorted = readAsset(appContext, "language/BurmeseWords.txt").sorted()
            val conv = readAsset(appContext, "language/conversational.txt")
            val myNext = HashMap<String, List<String>>()
            readAsset(appContext, "language/BurmeseNextWords.tsv").forEach { line ->
                val p = line.split('\t')
                if (p.size >= 2) myNext[p[0]] = p.drop(1)
            }
            val enNext = HashMap<String, List<String>>()
            readAsset(appContext, "language/EnglishNextWords.tsv").forEach { line ->
                val p = line.split('\t')
                if (p.size >= 2) enNext[p[0].lowercase()] = p.drop(1)
            }
            val enExtra = readAsset(appContext, "language/EnglishSpelling.txt")
                .map { it.lowercase() }
                .filter { w -> w.length >= 2 && w.all { it in 'a'..'z' } && !enSet.contains(w) }
            val contr = HashMap<String, String>()
            readAsset(appContext, "language/contractions.txt").forEach { c ->
                val key = c.lowercase().replace("'", "")
                if (key.isNotEmpty()) contr[key] = c
            }
            pack = MBoardLexiconPack(
                myanmarSorted = mySorted,
                conversational = conv,
                myanmarNext = myNext,
                englishNext = enNext,
                englishExtra = enExtra,
                englishExtraSet = HashSet(enExtra),
                contractions = contr
            )
        } catch (_: Exception) {
            // Fall back seamlessly to PrismKey's built-in wordlists.
        }
    }

    // ------------------------------------------------------------------ learning

    private fun loadUser() {
        try {
            sp.getString("words", "")?.lineSequence()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 2) p[1].toIntOrNull()?.let { userWords[p[0]] = it }
            }
            sp.getString("bigrams", "")?.lineSequence()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 3) p[2].toIntOrNull()?.let { bigrams[p[0] + "\t" + p[1]] = it }
            }
        } catch (_: Exception) {
            userWords.clear()
            bigrams.clear()
        }
    }

    fun flush() {
        if (dirty == 0) return
        dirty = 0
        if (userWords.size > 3000) {
            val keep = userWords.entries.sortedByDescending { it.value }.take(2000)
            userWords.clear()
            keep.forEach { userWords[it.key] = it.value }
        }
        if (bigrams.size > 3000) {
            val keep = bigrams.entries.sortedByDescending { it.value }.take(2000)
            bigrams.clear()
            keep.forEach { bigrams[it.key] = it.value }
        }
        val w = StringBuilder()
        userWords.forEach { (k, v) -> w.append(k).append('\t').append(v).append('\n') }
        val b = StringBuilder()
        bigrams.forEach { (k, v) -> b.append(k).append('\t').append(v).append('\n') }
        sp.edit().putString("words", w.toString()).putString("bigrams", b.toString()).apply()
    }

    private fun isLatinWord(w: String) =
        w.length in 2..24 && w.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }

    /** A Myanmar word / phrase the user typed (letters + vowel signs only, no digits or punctuation). */
    private fun isMyWord(w: String) =
        w.length in 2..30 && w.all {
            (it in '\u1000'..'\u103F' || it in '\u1050'..'\u109F') && it != '\u104A' && it != '\u104B'
        } && w.any { it in '\u1000'..'\u1021' }

    /** The Myanmar words the user chose or typed most often (shown in Settings / for debugging). */
    fun learnedMyanmarCount(): Int = userWords.keys.count { isMyWord(it) }

    /** Call when a Myanmar phrase was finished (space, ။, Enter, or a suggestion chosen). */
    fun learnMy(prev: String?, run: String) {
        if (!isMyWord(run)) return
        userWords[run] = (userWords[run] ?: 0) + 1
        if (prev != null && isMyWord(prev)) {
            val key = prev + "\t" + run
            bigrams[key] = (bigrams[key] ?: 0) + 1
        }
        dirty++
        if (dirty >= 8) flush()
    }

    /** Call when a word was finished (space typed or suggestion chosen). */
    fun learn(prev: String?, word: String) {
        if (isMyWord(word)) { learnMy(prev, word); return }
        val lw = word.lowercase()
        if (!isLatinWord(lw)) return
        userWords[lw] = (userWords[lw] ?: 0) + 1
        val lp = prev?.lowercase()
        if (lp != null && isLatinWord(lp)) {
            val key = lp + "\t" + lw
            bigrams[key] = (bigrams[key] ?: 0) + 1
        }
        dirty++
        if (dirty >= 12) flush()
    }

    /** The user undid an auto-correction: this word is intentional, never "fix" it again. */
    fun keepAsIs(word: String) {
        val lw = word.lowercase()
        if (!isLatinWord(lw)) return
        userWords[lw] = (userWords[lw] ?: 0).coerceAtLeast(3)
        dirty++
        flush()
    }

    // ------------------------------------------------------------------ auto-correct

    /** Returns the corrected word, or null when the word should be left alone. */
    fun correct(raw: String): String? {
        if (raw.length < 2 || raw.length > 20) return null
        if (!raw.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        val lw = raw.lowercase()
        val p = pack
        // Contraction auto-fix (e.g. "dont" -> "don't", "im" -> "I'm")
        if (p != null && (userWords[lw] ?: 0) < 2) {
            val contraction = p.contractions[lw]
            if (contraction != null && !enSet.contains(lw)) return contraction
        }
        if (raw.length < 3) return null
        if (raw[0].isUpperCase()) return null // names / sentence starts: never touch
        if (enSet.contains(lw) || (p != null && p.englishExtraSet.contains(lw)) || (userWords[lw] ?: 0) >= 2) {
            return null
        }
        for (w in enAlpha) {
            val dl = w.length - lw.length
            if (dl < -1 || dl > 1) continue
            if (dl != 0 && lw.length < 5) continue
            if (within1(lw, w)) return w
        }
        if (p != null) {
            for (w in p.englishExtra) {
                val dl = w.length - lw.length
                if (dl < -1 || dl > 1) continue
                if (dl != 0 && lw.length < 5) continue
                if (within1(lw, w)) return w
            }
        }
        return null
    }

    /** true when a and b differ by one substitution / insertion / deletion / adjacent swap. */
    private fun within1(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (abs(la - lb) > 1) return false
        if (la == lb) {
            var i = 0
            while (i < la && a[i] == b[i]) i++
            if (i == la) return true
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            if (i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] &&
                a.substring(i + 2) == b.substring(i + 2)
            ) return true
            return false
        }
        val s = if (la < lb) a else b
        val l = if (la < lb) b else a
        var i = 0
        while (i < s.length && s[i] == l[i]) i++
        return s.substring(i) == l.substring(i + 1)
    }

    // ------------------------------------------------------------------ suggestions

    private fun applyCase(typed: String, w: String): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() } -> w.uppercase()
        typed.isNotEmpty() && typed[0].isUpperCase() -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    private fun suggestEnglish(typed: String, max: Int): List<String> {
        val lp = typed.lowercase()
        val p = pack
        val out = ArrayList<String>()

        // Exact contraction match first (e.g. "dont" -> "don't", "im" -> "I'm")
        if (p != null) {
            p.contractions[lp]?.let { c ->
                out.add(if (c[0].isUpperCase()) c else applyCase(typed, c))
            }
        }

        val scored = ArrayList<Pair<String, Int>>()
        for (i in en.indices) {
            val w = en[i]
            if (w.length > lp.length && w.startsWith(lp)) {
                scored.add(w to (100000 - i + (userWords[w] ?: 0) * 2000))
            }
        }
        if (p != null) {
            for (i in p.englishExtra.indices) {
                val w = p.englishExtra[i]
                if (w.length > lp.length && w.startsWith(lp)) {
                    scored.add(w to (60000 - i + (userWords[w] ?: 0) * 2000))
                }
            }
        }
        for ((w, c) in userWords) {
            if (!enSet.contains(w) && (p == null || !p.englishExtraSet.contains(w)) &&
                w.length > lp.length && w.startsWith(lp)
            ) {
                scored.add(w to (50000 + c * 2000))
            }
        }
        scored.sortedByDescending { it.second }.forEach { (w, _) ->
            if (out.size < max) {
                val cased = applyCase(typed, w)
                if (out.none { it.equals(cased, ignoreCase = true) }) out.add(cased)
            }
        }
        if (out.size < max && lp.length >= 3) {
            for (w in enAlpha) {
                if (out.size >= max) break
                if (w == lp || out.any { it.equals(w, ignoreCase = true) }) continue
                val dl = w.length - lp.length
                if (dl < -1 || dl > 1) continue
                if (within1(lp, w)) out.add(applyCase(typed, w))
            }
        }
        return out.take(max)
    }

    private fun isMyLetter(c: Char) = c in '\u1000'..'\u1021' || c == '\u1025' || c == '\u1027' || c == '\u103F'

    private fun suggestMyanmar(token: String, max: Int): List<Suggestion> {
        val p = pack
        val start = (token.length - 16).coerceAtLeast(0)
        for (i in start until token.length) {
            if (!isMyLetter(token[i])) continue
            val suffix = token.substring(i)
            if (i > 0 && suffix.length < 2) continue

            val found = LinkedHashSet<String>()
            // 1) Words / phrases the user types often
            userWords.entries
                .filter { it.key.length > suffix.length && it.key.startsWith(suffix) && isMyWord(it.key) }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length })
                .take(2)
                .forEach { found.add(it.key) }

            // 2) PrismKey common Myanmar phrases + MBoard conversational phrases
            if (found.size < max) {
                my.filter { it.length > suffix.length && it.startsWith(suffix) && it !in found }
                    .sortedByDescending { userWords[it] ?: 0 }
                    .forEach { if (found.size < max) found.add(it) }
            }
            if (p != null && found.size < max) {
                for (w in p.conversational) {
                    if (found.size >= max) break
                    if (w.length > suffix.length && w.startsWith(suffix)) found.add(w)
                }
            }

            // 3) MBoard 55,000+ sorted Myanmar dictionary via O(log N) binary search
            if (p != null && found.size < max && p.myanmarSorted.isNotEmpty()) {
                val dict = p.myanmarSorted
                val idx = dict.binarySearch(suffix)
                var j = if (idx < 0) -1 - idx else idx + 1
                while (j < dict.size && found.size < max && dict[j].startsWith(suffix)) {
                    if (dict[j].length > suffix.length) found.add(dict[j])
                    j++
                }
            }

            if (found.isNotEmpty()) {
                return found.take(max).map { Suggestion(it, suffix.length, appendSpace = false) }
            }
        }
        return emptyList()
    }

    fun nextWords(prev: String?, max: Int, prev2: String? = null): List<String> {
        if (prev.isNullOrEmpty()) return emptyList()
        val out = LinkedHashSet<String>()

        // 1) User learned bigrams first
        val lookupKey = if (isMyWord(prev)) prev else prev.lowercase()
        val prefix = lookupKey + "\t"
        bigrams.entries
            .filter { it.key.startsWith(prefix) }
            .sortedByDescending { it.value }
            .take(max)
            .forEach { out.add(it.key.substring(prefix.length)) }

        // 2) MBoard next-word datasets (Myanmar & 2-word / 1-word English)
        val p = pack
        if (p != null && out.size < max) {
            if (isMyWord(prev)) {
                p.myanmarNext[prev]?.forEach { if (out.size < max) out.add(it) }
            } else {
                val lp = prev.lowercase()
                val two = if (!prev2.isNullOrBlank()) "${prev2.lowercase()} $lp" else null
                if (two != null) {
                    p.englishNext[two]?.forEach { if (out.size < max) out.add(it) }
                }
                if (out.size < max) {
                    p.englishNext[lp]?.forEach { if (out.size < max) out.add(it) }
                }
            }
        }
        return out.take(max)
    }

    /**
     * @param token  the text since the last space, before the cursor
     * @param prev   the previous finished word (may be null)
     * @param prev2  the word before [prev] for 2-word next-word context (optional)
     */
    fun suggest(
        token: String,
        prev: String?,
        snippets: List<SnippetItem>,
        prev2: String? = null
    ): List<Suggestion> {
        val out = ArrayList<Suggestion>()

        // 1) snippets
        if (token.isNotEmpty()) {
            for (sn in snippets) {
                val t = sn.trigger.trim()
                if (t.isEmpty()) continue
                val hit = if (t.startsWith("/")) t.startsWith(token, ignoreCase = true)
                else token.length >= 2 && t.equals(token, ignoreCase = true)
                if (hit && sn.content.isNotBlank()) out.add(Suggestion(sn.content.trim(), token.length))
                if (out.size >= 2) break
            }
        }

        // 2) nothing typed yet: predict the next word (English or Myanmar)
        if (token.isEmpty()) {
            val isMyPrev = prev != null && isMyWord(prev)
            nextWords(prev, 3, prev2).forEach {
                out.add(Suggestion(it, 0, appendSpace = !isMyPrev))
            }
            return out.take(3)
        }

        // 3) Myanmar text being typed
        val myRun = token.takeLastWhile { it in '\u1000'..'\u109F' }
        if (myRun.isNotEmpty()) {
            out.addAll(suggestMyanmar(myRun, 3))
            // If exact match has a natural Myanmar next-word continuation and room remains
            if (out.size < 3 && isMyWord(myRun)) {
                pack?.myanmarNext?.get(myRun)?.forEach { next ->
                    if (out.size < 3 && out.none { it.text == next }) {
                        out.add(Suggestion(next, 0, appendSpace = false))
                    }
                }
            }
            return out.distinctBy { it.text }.take(3)
        }

        // 4) Latin word being typed
        val latin = token.takeLastWhile { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }
        if (latin.isNotEmpty() && !token.startsWith("/")) {
            val eng = suggestEnglish(latin, 3)
            val burg = KeyboardFeatures.getBurglishSuggestions(latin).firstOrNull()
            val room = 3 - out.size
            val words = if (burg != null && room > 0) eng.take((room - 1).coerceAtLeast(0)) else eng.take(room)
            words.forEach { out.add(Suggestion(it, latin.length)) }
            if (burg != null && out.size < 3) out.add(Suggestion(burg, latin.length))
        }
        return out.distinctBy { it.text }.take(3)
    }
}
