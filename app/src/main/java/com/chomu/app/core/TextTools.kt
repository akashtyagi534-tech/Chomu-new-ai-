package com.chomu.app.core

import java.security.MessageDigest
import java.util.Locale

/** Pure text helpers shared by screen matching, safety checks and the skills registry. */
object TextTools {

    private val ROLE_SUFFIXES = listOf(
        "button", "tab", "icon", "menu item", "bắt", "बटन", "टैब", "आइकन"
    )

    private val SENSITIVE_WORDS = listOf(
        "send", "pay", "payment", "buy", "purchase", "checkout", "order", "transfer",
        "delete", "remove", "uninstall", "erase", "wipe", "reset", "format", "call",
        "dial", "submit", "publish", "tweet", "post", "reply", "confirm", "approve",
        "allow", "grant", "book", "subscribe", "भेजें", "डिलीट", "पेमेंट", "कॉल", "खरीदें",
        "हटाएं", "सबमिट", "पोस्ट"
    )

    private val SENSITIVE_FIELD_WORDS = listOf(
        "password", "passwd", "pin", "otp", "cvv", "cvc", "card number", "secret",
        "पासवर्ड", "पिन", "ओटीपी"
    )

    private val SECRET_KEY_REGEX = Regex(
        "(?i)(password|passwd|passcode|\\bpin\\b|otp|one[ _-]?time|cvv|cvc|api[ _-]?key|" +
            "access[ _-]?token|refresh[ _-]?token|bearer|secret|private[ _-]?key|seed phrase|" +
            "card[ _-]?number|account[ _-]?number|ifsc|upi[ _-]?pin|पासवर्ड|ओटीपी)"
    )

    private val SECRET_VALUE_PATTERNS = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{20,}"),
        Regex("sk_car_[A-Za-z0-9_\\-]{12,}"),
        Regex("sk-[A-Za-z0-9_\\-]{20,}"),
        Regex("gh[pousr]_[A-Za-z0-9]{20,}"),
        Regex("xox[baprs]-[A-Za-z0-9\\-]{10,}"),
        Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
        Regex("\\b(?:\\d[ -]?){13,19}\\b") // card-like digit run
    )

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.lowercase(Locale.ROOT)
            .replace('\u00A0', ' ')
            .replace(Regex("[\\u200B-\\u200D\\uFEFF]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        // strip common punctuation around labels
        s = s.trim(' ', '.', ',', ':', ';', '!', '?', '"', '\'', '(', ')', '[', ']', '|', '-', '–')
        return s
    }

    fun stripRole(label: String): String {
        var s = normalize(label)
        for (suffix in ROLE_SUFFIXES) {
            if (s.endsWith(" $suffix")) s = s.removeSuffix(" $suffix").trim()
            if (s == suffix) return ""
        }
        return s
    }

    fun isSensitiveLabel(label: String?): Boolean {
        val n = normalize(label)
        if (n.isEmpty()) return false
        return SENSITIVE_WORDS.any { w ->
            val word = w.lowercase(Locale.ROOT)
            if (word.any { it.code > 127 }) n.contains(word)
            else Regex("(?<![a-z0-9])${Regex.escape(word)}(?![a-z0-9])").containsMatchIn(n)
        }
    }

    fun isSensitiveField(label: String?): Boolean {
        val n = normalize(label)
        if (n.isEmpty()) return false
        return SENSITIVE_FIELD_WORDS.any { n.contains(it) }
    }

    fun looksLikeSecret(key: String?, value: String?): Boolean {
        val k = key.orEmpty()
        val v = value.orEmpty()
        if (k.isNotBlank() && SECRET_KEY_REGEX.containsMatchIn(k)) return true
        if (v.isNotBlank() && SECRET_VALUE_PATTERNS.any { it.containsMatchIn(v) }) return true
        // password-like token after a keyword inside the value itself
        if (Regex("(?i)(password|passwd|otp|pin|cvv)\\s*[:=]\\s*\\S+").containsMatchIn(v)) return true
        return false
    }

    fun maskSecret(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        val tail = trimmed.takeLast(4)
        return "••••$tail"
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length]
    }

    /**
     * Returns 0f when there is no reasonable match, otherwise a score in (0, 1].
     */
    fun matchScore(query: String, candidate: String): Float {
        val q = normalize(query)
        val c = normalize(candidate)
        if (q.isEmpty() || c.isEmpty()) return 0f
        if (q == c) return 1.0f
        val qRole = stripRole(query)
        val cRole = stripRole(candidate)
        if (qRole.isNotEmpty() && qRole == cRole) return 0.97f
        if (c.startsWith(q) || q.startsWith(c)) return 0.90f
        if (Regex("(?<![a-z0-9\\u0900-\\u097F])${Regex.escape(q)}(?![a-z0-9\\u0900-\\u097F])").containsMatchIn(c)) return 0.88f
        if (Regex("(?<![a-z0-9\\u0900-\\u097F])${Regex.escape(c)}(?![a-z0-9\\u0900-\\u097F])").containsMatchIn(q)) return 0.86f
        if (qRole.isNotEmpty() && cRole.isNotEmpty()) {
            val maxLen = maxOf(qRole.length, cRole.length)
            val dist = levenshtein(qRole, cRole)
            if (maxLen >= 4 && dist <= 1) return 0.80f - 0.02f * dist
            if (maxLen >= 4 && qRole.first() == cRole.first() && dist.toFloat() / maxLen <= 0.25f) {
                return 0.74f - 0.05f * dist
            }
        }
        return 0f
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun compareVersions(a: String, b: String): Int {
        fun parts(raw: String): List<Int> = raw.trim()
            .removePrefix("v").removePrefix("V")
            .substringBefore('-').substringBefore('+')
            .split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun isSafeRelativePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.startsWith("\\")) return false
        if (path.contains("://") || path.contains("..") || path.contains('\\') || path.contains('\u0000')) return false
        return path.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    fun detectLanguage(text: String): String {
        if (text.any { it.code in 0x0900..0x097F }) return "hi"
        val words = normalize(text).split(' ')
        val hinglish = setOf("karo", "karo?", "hai", "nahi", "kya", "kaise", "batao", "kholo", "chalao", "dikhao", "mujhe", "mera", "meri", "band")
        return if (words.any { it in hinglish }) "hinglish" else "en"
    }
}
