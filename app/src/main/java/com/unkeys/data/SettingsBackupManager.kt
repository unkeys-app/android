package com.unkeys.data

import org.json.JSONObject

sealed interface BackupImportResult {
    data class Success(val settings: UnkeysSettings) : BackupImportResult
    data class Error(val message: String) : BackupImportResult
}

/**
 * Pure JSON serializer/deserializer for backing up and restoring user settings,
 * custom text post-processing rules, and IME layout configuration.
 *
 * Excludes device/session-specific fields (`activeModelId`, `lastUpdateCheckMs`,
 * `dismissedUpdateVersion`, `onboardingCompleted`, `analyticsId`).
 */
object SettingsBackupManager {
    const val SCHEMA_VERSION = 1
    const val APP_TAG = "unkeys"

    fun encode(settings: UnkeysSettings, exportedAtMs: Long = System.currentTimeMillis()): String {
        val prefs = JSONObject()
            .put("appLanguage", settings.appLanguage)
            .put("whisperLanguage", settings.whisperLanguage)
            .put("senseVoiceLanguage", settings.senseVoiceLanguage)
            .put("canaryLanguage", settings.canaryLanguage)
            .put("idleUnloadMinutes", settings.idleUnloadMinutes)
            .put("hapticsEnabled", settings.hapticsEnabled)
            .put("autoSpace", settings.autoSpace)
            .put("smartCase", settings.smartCase)
            .put("autoSwitchBack", settings.autoSwitchBack)
            .put("historyEnabled", settings.historyEnabled)
            .put("clipboardHistoryEnabled", settings.clipboardHistoryEnabled)
            .put("holdToTalk", settings.holdToTalk)
            .put("muteSystemSounds", settings.muteSystemSounds)
            .put("micMonitoring", settings.micMonitoring)
            .put("preferredMic", settings.preferredMic)
            .put("telemetryEnabled", settings.telemetryEnabled)

        return JSONObject()
            .put("app", APP_TAG)
            .put("schemaVersion", SCHEMA_VERSION)
            .put("exportedAtMs", exportedAtMs)
            .put("settings", prefs)
            .put("rulesJson", TextPostProcessor.encodeRules(settings.rules))
            .put("imeLayoutJson", ImeLayoutConfig.encode(settings.imeLayout))
            .toString(2)
    }

    fun decode(rawJson: String, base: UnkeysSettings = UnkeysSettings()): BackupImportResult {
        if (rawJson.isBlank()) {
            return BackupImportResult.Error("Backup file is empty")
        }
        return try {
            val root = JSONObject(rawJson)
            val appTag = root.optString("app", "")
            if (appTag != APP_TAG) {
                return BackupImportResult.Error("Not an unKeys backup file")
            }
            val schema = root.optInt("schemaVersion", 0)
            if (schema <= 0 || schema > SCHEMA_VERSION) {
                return BackupImportResult.Error("Unsupported backup version: $schema")
            }
            val prefs = root.optJSONObject("settings")
                ?: return BackupImportResult.Error("Missing settings section")

            val rules = if (root.has("rulesJson")) {
                TextPostProcessor.decodeRules(root.optString("rulesJson", ""))
            } else {
                base.rules
            }
            val layout = if (root.has("imeLayoutJson")) {
                ImeLayoutConfig.decode(root.optString("imeLayoutJson", ""))
            } else {
                base.imeLayout
            }

            val merged = base.copy(
                appLanguage = prefs.optString("appLanguage", base.appLanguage),
                whisperLanguage = SpeechLanguages.sanitizeForWhisper(
                    prefs.optString("whisperLanguage", base.whisperLanguage),
                ),
                senseVoiceLanguage = SpeechLanguages.sanitizeForSenseVoice(
                    prefs.optString("senseVoiceLanguage", base.senseVoiceLanguage),
                ),
                canaryLanguage = SpeechLanguages.sanitizeForCanary(
                    prefs.optString("canaryLanguage", base.canaryLanguage),
                ),
                idleUnloadMinutes = prefs.optInt("idleUnloadMinutes", base.idleUnloadMinutes).coerceIn(0, 60),
                hapticsEnabled = prefs.optBoolean("hapticsEnabled", base.hapticsEnabled),
                autoSpace = prefs.optBoolean("autoSpace", base.autoSpace),
                smartCase = prefs.optBoolean("smartCase", base.smartCase),
                autoSwitchBack = prefs.optBoolean("autoSwitchBack", base.autoSwitchBack),
                historyEnabled = prefs.optBoolean("historyEnabled", base.historyEnabled),
                clipboardHistoryEnabled = prefs.optBoolean("clipboardHistoryEnabled", base.clipboardHistoryEnabled),
                holdToTalk = prefs.optBoolean("holdToTalk", base.holdToTalk),
                muteSystemSounds = prefs.optBoolean("muteSystemSounds", base.muteSystemSounds),
                micMonitoring = prefs.optBoolean("micMonitoring", base.micMonitoring),
                preferredMic = prefs.optString("preferredMic", base.preferredMic),
                telemetryEnabled = prefs.optBoolean("telemetryEnabled", base.telemetryEnabled),
                rules = rules,
                imeLayout = layout,
            )
            BackupImportResult.Success(merged)
        } catch (e: Exception) {
            BackupImportResult.Error(e.message ?: "Invalid JSON")
        }
    }
}
