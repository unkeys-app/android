package com.unkeys.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

object LocaleHelper {
    private fun toLocale(langCode: String): Locale = when (langCode) {
        "zh" -> Locale.SIMPLIFIED_CHINESE
        else -> Locale.forLanguageTag(langCode)
    }

    /**
     * Returns a Context whose resources match [langCode] ("", "en", "ru", "es", "de", "fr", "zh").
     * When [langCode] is empty, the system locale is used.
     */
    fun wrapContext(base: Context, langCode: String): Context {
        if (langCode.isBlank()) return base
        val locale = toLocale(langCode)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /**
     * Mirrors the chosen app language into Android 13+ system per-app locales.
     */
    fun applySystemAppLocale(context: Context, langCode: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = context.getSystemService(LocaleManager::class.java)
            lm.applicationLocales = if (langCode.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                val tag = if (langCode == "zh") "zh-CN" else langCode
                LocaleList.forLanguageTags(tag)
            }
        }
    }
}
