package com.unkeys.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "unkeys_prefs")

data class UnkeysSettings(
    val activeModelId: String = "",
    val appLanguage: String = "", // "" = auto, "en", "ru", "es", "de", "fr", "zh"
    val whisperLanguage: String = "", // "" = auto, or Whisper ISO code
    val senseVoiceLanguage: String = "", // "" = auto, "zh", "en", "ja", "ko", "yue"
    val canaryLanguage: String = "en", // "en", "es", "de", "fr"
    val idleUnloadMinutes: Int = 3, // 0 = never unload while process lives
    val hapticsEnabled: Boolean = false,
    val autoSpace: Boolean = true,
    val smartCase: Boolean = true,
    val autoSwitchBack: Boolean = false,
    val historyEnabled: Boolean = true,
    val clipboardHistoryEnabled: Boolean = true,
    val holdToTalk: Boolean = false,
    val muteSystemSounds: Boolean = false,
    val micMonitoring: Boolean = false,
    val preferredMic: String = "", // "", "builtin", "wired", "bluetooth"
    val telemetryEnabled: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val dismissedUpdateVersion: String = "",
    val rules: List<ReplacementRule> = emptyList(),
    val imeLayout: ImeLayoutData = ImeLayoutConfig.defaultLayout(),
    val onboardingCompleted: Boolean = false,
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val WHISPER_LANGUAGE = stringPreferencesKey("whisper_language")
        val SENSE_VOICE_LANGUAGE = stringPreferencesKey("sense_voice_language")
        val CANARY_LANGUAGE = stringPreferencesKey("canary_language")
        val LAST_CATALOG_CHECK_MS = longPreferencesKey("last_catalog_check_ms")
        val IDLE_UNLOAD_MINUTES = intPreferencesKey("idle_unload_minutes")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val AUTO_SPACE = booleanPreferencesKey("auto_space")
        val SMART_CASE = booleanPreferencesKey("smart_case")
        val AUTO_SWITCH_BACK = booleanPreferencesKey("auto_switch_back")
        val HISTORY_ENABLED = booleanPreferencesKey("history_enabled")
        val CLIPBOARD_HISTORY_ENABLED = booleanPreferencesKey("clipboard_history_enabled")
        val HOLD_TO_TALK = booleanPreferencesKey("hold_to_talk")
        val MUTE_SYSTEM_SOUNDS = booleanPreferencesKey("mute_system_sounds")
        val MIC_MONITORING = booleanPreferencesKey("mic_monitoring")
        val PREFERRED_MIC = stringPreferencesKey("preferred_mic")
        val TELEMETRY_ENABLED = booleanPreferencesKey("telemetry_enabled")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_UPDATE_VERSION = stringPreferencesKey("dismissed_update_version")
        val ANALYTICS_ID = stringPreferencesKey("analytics_id")
        val RULES_JSON = stringPreferencesKey("rules_json")
        val IME_LAYOUT_JSON = stringPreferencesKey("ime_layout_json")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }

    val settingsFlow: Flow<UnkeysSettings> = context.dataStore.data.map { prefs ->
        UnkeysSettings(
            activeModelId = prefs[Keys.ACTIVE_MODEL_ID] ?: "",
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "",
            whisperLanguage = prefs[Keys.WHISPER_LANGUAGE] ?: "",
            senseVoiceLanguage = prefs[Keys.SENSE_VOICE_LANGUAGE] ?: "",
            canaryLanguage = prefs[Keys.CANARY_LANGUAGE] ?: "en",
            idleUnloadMinutes = (prefs[Keys.IDLE_UNLOAD_MINUTES] ?: 3).coerceIn(0, 60),
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: false,
            autoSpace = prefs[Keys.AUTO_SPACE] ?: true,
            smartCase = prefs[Keys.SMART_CASE] ?: true,
            autoSwitchBack = prefs[Keys.AUTO_SWITCH_BACK] ?: false,
            historyEnabled = prefs[Keys.HISTORY_ENABLED] ?: true,
            clipboardHistoryEnabled = prefs[Keys.CLIPBOARD_HISTORY_ENABLED] ?: true,
            holdToTalk = prefs[Keys.HOLD_TO_TALK] ?: false,
            muteSystemSounds = prefs[Keys.MUTE_SYSTEM_SOUNDS] ?: false,
            micMonitoring = prefs[Keys.MIC_MONITORING] ?: false,
            preferredMic = prefs[Keys.PREFERRED_MIC] ?: "",
            telemetryEnabled = prefs[Keys.TELEMETRY_ENABLED] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedUpdateVersion = prefs[Keys.DISMISSED_UPDATE_VERSION] ?: "",
            rules = TextPostProcessor.decodeRules(prefs[Keys.RULES_JSON].orEmpty()),
            imeLayout = ImeLayoutConfig.decode(prefs[Keys.IME_LAYOUT_JSON].orEmpty()),
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
        )
    }

    suspend fun setActiveModelId(modelId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_MODEL_ID] = modelId }
    }

    suspend fun setAppLanguage(lang: String) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = lang }
    }

    suspend fun setWhisperLanguage(lang: String) {
        context.dataStore.edit { it[Keys.WHISPER_LANGUAGE] = lang }
    }

    suspend fun setSenseVoiceLanguage(lang: String) {
        context.dataStore.edit { it[Keys.SENSE_VOICE_LANGUAGE] = lang }
    }

    suspend fun setCanaryLanguage(lang: String) {
        context.dataStore.edit { it[Keys.CANARY_LANGUAGE] = SpeechLanguages.sanitizeForCanary(lang) }
    }

    suspend fun applyBackup(imported: UnkeysSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = imported.appLanguage
            prefs[Keys.WHISPER_LANGUAGE] = SpeechLanguages.sanitizeForWhisper(imported.whisperLanguage)
            prefs[Keys.SENSE_VOICE_LANGUAGE] = SpeechLanguages.sanitizeForSenseVoice(imported.senseVoiceLanguage)
            prefs[Keys.CANARY_LANGUAGE] = SpeechLanguages.sanitizeForCanary(imported.canaryLanguage)
            prefs[Keys.IDLE_UNLOAD_MINUTES] = imported.idleUnloadMinutes.coerceIn(0, 60)
            prefs[Keys.HAPTICS_ENABLED] = imported.hapticsEnabled
            prefs[Keys.AUTO_SPACE] = imported.autoSpace
            prefs[Keys.SMART_CASE] = imported.smartCase
            prefs[Keys.AUTO_SWITCH_BACK] = imported.autoSwitchBack
            prefs[Keys.HISTORY_ENABLED] = imported.historyEnabled
            prefs[Keys.CLIPBOARD_HISTORY_ENABLED] = imported.clipboardHistoryEnabled
            prefs[Keys.HOLD_TO_TALK] = imported.holdToTalk
            prefs[Keys.MUTE_SYSTEM_SOUNDS] = imported.muteSystemSounds
            prefs[Keys.MIC_MONITORING] = imported.micMonitoring
            prefs[Keys.PREFERRED_MIC] = imported.preferredMic
            prefs[Keys.TELEMETRY_ENABLED] = imported.telemetryEnabled
            prefs[Keys.RULES_JSON] = TextPostProcessor.encodeRules(imported.rules)
            prefs[Keys.IME_LAYOUT_JSON] = ImeLayoutConfig.encode(imported.imeLayout)
        }
    }

    suspend fun getLastCatalogCheckMs(): Long =
        context.dataStore.data.first()[Keys.LAST_CATALOG_CHECK_MS] ?: 0L

    suspend fun setLastCatalogCheckMs(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_CATALOG_CHECK_MS] = ts }
    }

    suspend fun setIdleUnloadMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.IDLE_UNLOAD_MINUTES] = minutes.coerceIn(0, 60) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setAutoSpace(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPACE] = enabled }
    }

    suspend fun setSmartCase(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SMART_CASE] = enabled }
    }

    suspend fun setAutoSwitchBack(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SWITCH_BACK] = enabled }
    }

    suspend fun setHistoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HISTORY_ENABLED] = enabled }
    }

    suspend fun setClipboardHistoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CLIPBOARD_HISTORY_ENABLED] = enabled }
    }

    suspend fun setHoldToTalk(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HOLD_TO_TALK] = enabled }
    }

    suspend fun setMuteSystemSounds(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MUTE_SYSTEM_SOUNDS] = enabled }
    }

    suspend fun setMicMonitoring(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MIC_MONITORING] = enabled }
    }

    suspend fun setPreferredMic(mode: String) {
        context.dataStore.edit { it[Keys.PREFERRED_MIC] = mode }
    }

    suspend fun setTelemetryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TELEMETRY_ENABLED] = enabled }
    }

    suspend fun setLastUpdateCheckMs(ts: Long) {
        context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = ts }
    }

    suspend fun setDismissedUpdateVersion(version: String) {
        context.dataStore.edit { it[Keys.DISMISSED_UPDATE_VERSION] = version }
    }

    suspend fun getOrCreateAnalyticsId(): String {
        val current = context.dataStore.data.first()[Keys.ANALYTICS_ID]
        if (!current.isNullOrBlank()) return current
        val fresh = UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.ANALYTICS_ID] = fresh }
        return fresh
    }

    suspend fun setRules(rules: List<ReplacementRule>) {
        context.dataStore.edit { it[Keys.RULES_JSON] = TextPostProcessor.encodeRules(rules) }
    }

    suspend fun setImeLayout(layout: ImeLayoutData) {
        context.dataStore.edit { it[Keys.IME_LAYOUT_JSON] = ImeLayoutConfig.encode(layout) }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }
}
