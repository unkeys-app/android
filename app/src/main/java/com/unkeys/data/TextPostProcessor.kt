package com.unkeys.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class RuleMode {
    PLAIN,
    REGEX,
    LOWERCASE,
    LOWERCASE_NO_DOT,
    ALTERNATING_CASE,
}

data class ReplacementRule(
    val id: String = UUID.randomUUID().toString(),
    val pattern: String = "",
    val replacement: String = "",
    val mode: RuleMode = RuleMode.PLAIN,
    val enabled: Boolean = true,
)

data class RuleTemplate(
    val titleRes: Int,
    val rule: ReplacementRule,
)

/**
 * Local text post-processing pipeline applied right before committing dictated text.
 * Never throws on malformed user regexes — invalid rules are safely skipped.
 */
object TextPostProcessor {
    private val TRAILING_DOTS_REGEX = Regex("\\.+$")

    fun apply(
        input: String,
        rules: List<ReplacementRule>,
    ): String {
        var result = input
        for (rule in rules) {
            if (!rule.enabled) continue
            result = applyRule(result, rule)
        }
        return result
    }

    private fun applyRule(text: String, rule: ReplacementRule): String {
        return when (rule.mode) {
            RuleMode.PLAIN -> {
                if (rule.pattern.isEmpty()) return text
                val escaped = Regex.escape(rule.pattern)
                val wordRegex = Regex(
                    pattern = "(?<![\\p{L}\\p{N}_])$escaped(?![\\p{L}\\p{N}_])",
                    option = RegexOption.IGNORE_CASE,
                )
                wordRegex.replace(text) { rule.replacement }
            }

            RuleMode.REGEX -> {
                if (rule.pattern.isEmpty()) return text
                try {
                    Regex(rule.pattern).replace(text, rule.replacement)
                } catch (_: Exception) {
                    text
                }
            }

            RuleMode.LOWERCASE -> text.lowercase()

            RuleMode.LOWERCASE_NO_DOT ->
                text.lowercase().trimEnd().replace(TRAILING_DOTS_REGEX, "")

            RuleMode.ALTERNATING_CASE -> applyAlternatingCase(text)
        }
    }

    fun applyAlternatingCase(text: String): String {
        val sb = StringBuilder(text.length)
        var upper = false
        for (ch in text) {
            if (ch.isLetter()) {
                sb.append(if (upper) ch.uppercaseChar() else ch.lowercaseChar())
                upper = !upper
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun validateRegex(pattern: String): String? {
        if (pattern.isEmpty()) return null
        return try {
            Regex(pattern)
            null
        } catch (e: Exception) {
            e.message ?: "Invalid regex"
        }
    }

    fun encodeRules(rules: List<ReplacementRule>): String {
        val arr = JSONArray()
        for (r in rules) {
            val obj = JSONObject()
                .put("id", r.id)
                .put("pattern", r.pattern)
                .put("replacement", r.replacement)
                .put("mode", r.mode.name)
                .put("enabled", r.enabled)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeRules(json: String): List<ReplacementRule> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val modeName = obj.optString("mode", RuleMode.PLAIN.name)
                    val mode = RuleMode.entries.firstOrNull { it.name == modeName } ?: RuleMode.PLAIN
                    add(
                        ReplacementRule(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            pattern = obj.optString("pattern", ""),
                            replacement = obj.optString("replacement", ""),
                            mode = mode,
                            enabled = obj.optBoolean("enabled", true),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
