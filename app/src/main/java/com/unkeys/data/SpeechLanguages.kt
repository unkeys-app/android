package com.unkeys.data

data class SpeechLanguage(
    val code: String,
    val label: String,
)

/**
 * Curated recognition language lists for models that accept an explicit language hint.
 * Labels use each language's endonym so users can always recognize their own language.
 */
object SpeechLanguages {
    val whisperLanguages: List<SpeechLanguage> = listOf(
        SpeechLanguage("en", "English"),
        SpeechLanguage("ru", "Русский"),
        SpeechLanguage("uk", "Українська"),
        SpeechLanguage("be", "Беларуская"),
        SpeechLanguage("de", "Deutsch"),
        SpeechLanguage("fr", "Français"),
        SpeechLanguage("es", "Español"),
        SpeechLanguage("it", "Italiano"),
        SpeechLanguage("pt", "Português"),
        SpeechLanguage("pl", "Polski"),
        SpeechLanguage("nl", "Nederlands"),
        SpeechLanguage("cs", "Čeština"),
        SpeechLanguage("sk", "Slovenčina"),
        SpeechLanguage("bg", "Български"),
        SpeechLanguage("hr", "Hrvatski"),
        SpeechLanguage("sr", "Српски"),
        SpeechLanguage("sl", "Slovenščina"),
        SpeechLanguage("ro", "Română"),
        SpeechLanguage("hu", "Magyar"),
        SpeechLanguage("el", "Ελληνικά"),
        SpeechLanguage("da", "Dansk"),
        SpeechLanguage("sv", "Svenska"),
        SpeechLanguage("no", "Norsk"),
        SpeechLanguage("fi", "Suomi"),
        SpeechLanguage("et", "Eesti"),
        SpeechLanguage("lv", "Latviešu"),
        SpeechLanguage("lt", "Lietuvių"),
        SpeechLanguage("tr", "Türkçe"),
        SpeechLanguage("az", "Azərbaycanca"),
        SpeechLanguage("kk", "Қазақша"),
        SpeechLanguage("uz", "Oʻzbekcha"),
        SpeechLanguage("hy", "Հայերեն"),
        SpeechLanguage("ka", "ქართული"),
        SpeechLanguage("he", "עברית"),
        SpeechLanguage("ar", "العربية"),
        SpeechLanguage("fa", "فارسی"),
        SpeechLanguage("hi", "हिन्दी"),
        SpeechLanguage("th", "ไทย"),
        SpeechLanguage("vi", "Tiếng Việt"),
        SpeechLanguage("id", "Bahasa Indonesia"),
        SpeechLanguage("ms", "Bahasa Melayu"),
        SpeechLanguage("zh", "中文"),
        SpeechLanguage("yue", "粵語"),
        SpeechLanguage("ja", "日本語"),
        SpeechLanguage("ko", "한국어"),
    )

    val senseVoiceLanguages: List<SpeechLanguage> = listOf(
        SpeechLanguage("zh", "中文"),
        SpeechLanguage("en", "English"),
        SpeechLanguage("ja", "日本語"),
        SpeechLanguage("ko", "한국어"),
        SpeechLanguage("yue", "粵語"),
    )

    val canaryLanguages: List<SpeechLanguage> = listOf(
        SpeechLanguage("en", "English"),
        SpeechLanguage("es", "Español"),
        SpeechLanguage("de", "Deutsch"),
        SpeechLanguage("fr", "Français"),
    )

    fun labelFor(code: String, list: List<SpeechLanguage>, autoLabel: String): String {
        if (code.isBlank()) return autoLabel
        return list.firstOrNull { it.code == code }?.label ?: code.uppercase()
    }

    fun sanitizeForWhisper(code: String): String {
        val clean = code.trim().lowercase()
        return if (clean.isEmpty() || whisperLanguages.any { it.code == clean }) clean else ""
    }

    fun sanitizeForSenseVoice(code: String): String {
        val clean = code.trim().lowercase()
        return if (clean.isEmpty() || senseVoiceLanguages.any { it.code == clean }) clean else ""
    }

    fun sanitizeForCanary(code: String): String {
        val clean = code.trim().lowercase()
        return if (canaryLanguages.any { it.code == clean }) clean else "en"
    }
}
