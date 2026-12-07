package com.vishal.englishcoach

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Fix(val original: String, val fixed: String, val reason: String)
data class CheckResult(val fixes: List<Fix>, val rephrased: String)

/** Free grammar/spelling check using the public LanguageTool API (no account, no key). */
object Checker {

    fun check(text: String): CheckResult {
        val form = "text=" + URLEncoder.encode(text, "UTF-8") +
            "&language=en-GB" +
            "&disabledCategories=" + URLEncoder.encode("PUNCTUATION,TYPOGRAPHY", "UTF-8") +
            "&disabledRules=" + URLEncoder.encode(
                "WHITESPACE_RULE,COMMA_PARENTHESIS_WHITESPACE,EN_QUOTES,DASH_RULE,SENTENCE_WHITESPACE,DOUBLE_PUNCTUATION",
                "UTF-8"
            )
        val conn = (URL("https://api.languagetool.org/v2/check").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val resp = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (code == 429) error("Free limit reached. Wait a minute and keep typing.")
        if (code !in 200..299) error("Checker error $code")

        val matches = JSONObject(resp).optJSONArray("matches") ?: return CheckResult(emptyList(), "")
        val fixes = mutableListOf<Fix>()

        for (i in 0 until matches.length()) {
            if (fixes.size >= 6) break
            val m = matches.getJSONObject(i)
            val reps = m.optJSONArray("replacements") ?: continue
            if (reps.length() == 0) continue
            val replacement = reps.getJSONObject(0).optString("value")
            if (replacement.isEmpty()) continue

            val offset = m.optInt("offset")
            val length = m.optInt("length")
            if (offset < 0 || length <= 0 || offset + length > text.length) continue

            var start = offset
            var end = offset + length
            var original = text.substring(start, end)
            var fixed = replacement
            if (original == fixed) continue
            // Ignore corrections that only change punctuation or spacing
            if (core(original) == core(fixed)) continue

            // If the same snippet appears more than once, widen it with neighbouring words
            // so "Apply" changes the right place.
            var tries = 0
            while (tries < 4 && countOf(text, original) > 1) {
                if (tries % 2 == 0) {
                    val ns = prevWordStart(text, start)
                    if (ns < start) {
                        val extra = text.substring(ns, start)
                        original = extra + original
                        fixed = extra + fixed
                        start = ns
                    }
                } else {
                    val ne = nextWordEnd(text, end)
                    if (ne > end) {
                        val extra = text.substring(end, ne)
                        original += extra
                        fixed += extra
                        end = ne
                    }
                }
                tries++
            }

            val reason = m.optString("message").ifBlank { m.optString("shortMessage") }.take(90)
            fixes.add(Fix(original, fixed, reason))
        }
        return CheckResult(fixes, "")
    }

    private fun core(s: String) = s.filter { it.isLetterOrDigit() }

    private fun countOf(text: String, sub: String): Int {
        var c = 0
        var i = text.indexOf(sub)
        while (i >= 0) {
            c++
            i = text.indexOf(sub, i + 1)
        }
        return c
    }

    private fun prevWordStart(text: String, from: Int): Int {
        var i = from
        while (i > 0 && text[i - 1] == ' ') i--
        while (i > 0 && text[i - 1] != ' ') i--
        return i
    }

    private fun nextWordEnd(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i] == ' ') i++
        while (i < text.length && text[i] != ' ') i++
        return i
    }
}
