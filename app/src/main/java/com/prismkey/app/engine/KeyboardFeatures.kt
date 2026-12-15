package com.prismkey.app.engine

import java.text.DecimalFormat
import kotlin.math.abs

enum class AppContextMode {
    CHAT,
    PRODUCTIVITY,
    GENERAL
}

object KeyboardFeatures {

    private val mathRegex = Regex("""([0-9၀-၉]+(?:\.[0-9၀-၉]+)?(?:\s*[+\-−*/×÷]\s*[0-9၀-၉]+(?:\.[0-9၀-၉]+)?)+)=$""")
    private val spaceRegex = Regex("""\s+""")

    // 1. App-Aware Context Detection
    fun detectAppContext(packageName: String?): AppContextMode {
        if (packageName.isNullOrBlank()) return AppContextMode.GENERAL
        val lower = packageName.lowercase()
        return when {
            listOf("messenger", "telegram", "viber", "whatsapp", "instagram", "facebook", "line", "discord")
                .any { lower.contains(it) } -> AppContextMode.CHAT
            listOf("gmail", "mail", "docs", "notes", "keep", "notion", "slack", "office", "word")
                .any { lower.contains(it) } -> AppContextMode.PRODUCTIVITY
            else -> AppContextMode.GENERAL
        }
    }

    private fun toAsciiDigits(s: String): String = buildString(s.length) {
        for (c in s) {
            append(if (c in '၀'..'၉') ('0'.code + (c.code - '၀'.code)).toChar() else c)
        }
    }

    private fun toBurmeseDigits(s: String): String = buildString(s.length) {
        for (c in s) {
            append(if (c in '0'..'9') ('၀'.code + (c.code - '0'.code)).toChar() else c)
        }
    }

    // 2. Inline Math Calculator (ASCII + Burmese digits, e.g. "15000*3=" -> "45,000", "၁၅၀၀+၅၀၀=" -> "၂,၀၀၀", "၃×4=" -> "၁၂")
    fun evaluateInlineMath(textBeforeCursor: String): Pair<Int, String>? {
        if (!textBeforeCursor.endsWith("=")) return null
        val exprMatch = mathRegex.find(textBeforeCursor) ?: return null

        val fullMatch = exprMatch.value
        val originalExpr = exprMatch.groupValues[1]
        val firstDigit = originalExpr.firstOrNull { it in '0'..'9' || it in '၀'..'၉' }
        val useBurmeseDigits = firstDigit != null && firstDigit in '၀'..'၉'

        val rawExpr = toAsciiDigits(originalExpr)
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(spaceRegex, "")

        return try {
            val result = evalSimpleExpression(rawExpr)
            if (result.isNaN() || result.isInfinite()) return null
            val formattedAscii = if (abs(result - result.toLong()) < 1e-9) {
                DecimalFormat("#,###").format(result.toLong())
            } else {
                DecimalFormat("#,###.##").format(result)
            }
            val formatted = if (useBurmeseDigits) toBurmeseDigits(formattedAscii) else formattedAscii
            Pair(fullMatch.length, formatted)
        } catch (_: Exception) {
            null
        }
    }

    private fun evalSimpleExpression(expr: String): Double {
        var pos = 0
        fun parseFactor(): Double {
            val start = pos
            while (pos < expr.length && (expr[pos].isDigit() || expr[pos] == '.')) pos++
            return expr.substring(start, pos).toDouble()
        }
        fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < expr.length) {
                when (expr[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Div0")
                        x /= d
                    }
                    else -> return x
                }
            }
            return x
        }
        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < expr.length) {
                when (expr[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> return x
                }
            }
            return x
        }
        return parseExpression()
    }

    // 3. Burglish -> Burmese Smart Transliteration Dictionary
    private val burglishMap = mapOf(
        "mingalaba" to "မင်္ဂလာပါ",
        "mingalarpar" to "မင်္ဂလာပါ",
        "naykaunglar" to "နေကောင်းလား",
        "naykaung" to "နေကောင်း",
        "kyaezu" to "ကျေးဇူး",
        "kyayzu" to "ကျေးဇူး",
        "kyaezubar" to "ကျေးဇူးပါ",
        "hote" to "ဟုတ်",
        "hotekae" to "ဟုတ်ကဲ့",
        "ok" to "အိုကေ",
        "bylolal" to "ဘယ်လိုလဲ",
        "bylol" to "ဘယ်လိုလဲ",
        "baloknelal" to "ဘာလုပ်နေလဲ",
        "sarpyibylar" to "စားပြီးပြီလား",
        "sarpyibi" to "စားပြီးပြီ",
        "ya" to "ရတယ်",
        "yatal" to "ရတယ်",
        "mayabu" to "မရဘူး",
        "thi" to "သိတယ်",
        "mathibu" to "မသိဘူး",
        "chit" to "ချစ်တယ်",
        "kaung" to "ကောင်းတယ်",
        "kaungtal" to "ကောင်းတယ်",
        "khana" to "ခဏ",
        "khanasount" to "ခဏစောင့်",
        "lanel" to "လာနေပြီ",
        "pyan" to "ပြန်",
        "thwar" to "သွား",
        "myanmar" to "မြန်မာ",
        "yangon" to "ရန်ကုန်",
        "mandalay" to "မန္တလေး",
        "nay" to "နေ",
        "naykaungbar" to "နေကောင်းပါတယ်",
        "kyaungbar" to "ကောင်းပါတယ်",
        "thankyou" to "ကျေးဇူးတင်ပါတယ်",
        "kyaezutinbar" to "ကျေးဇူးတင်ပါတယ်",
        "sorry" to "စိတ်မကောင်းပါဘူး",
        "tawbaung" to "တောင်းပန်ပါတယ်",
        "tawbanbar" to "တောင်းပန်ပါတယ်",
        "bye" to "နောက်မှတွေ့မယ်",
        "bar" to "ပါ",
        "par" to "ပါ",
        "lar" to "လား",
        "ma" to "မ",
        "nga" to "ငါ",
        "nin" to "ရှင်",
        "kha" to "ခင်ဗျာ",
        "khinbya" to "ခင်ဗျာ",
        "shin" to "ရှင်",
        "ahpar" to "အဖေ",
        "amay" to "အမေ",
        "kyaw" to "ကျော်",
        "thant" to "သန့်",
        "lay" to "လေး",
        "nay kg" to "နေကောင်း",
        "shop" to "ဆိုင်",
        "sai" to "ဆိုင်",
        "pyee" to "ပြည်",
        "kyat" to "ကျပ်",
        "lakh" to "သိန်း",
        "thaung" to "ထောင်",
        "thone" to "သောင်း",
        "price" to "ဈေးနှုန်း",
        "zay" to "ဈေး",
        "yin" to "ရင်",
        "tr" to "တယ်",
        "tal" to "တယ်",
        "tae" to "တဲ့"
    )

    fun getBurglishSuggestions(currentWord: String): List<String> {
        val lower = currentWord.lowercase().trim()
        if (lower.length < 2) return emptyList()
        val exact = burglishMap[lower]
        val prefixMatches = burglishMap.entries
            .filter { it.key.startsWith(lower) && it.value != exact }
            .map { it.value }
            .distinct()
            .take(2)
        return listOfNotNull(exact) + prefixMatches
    }
}
