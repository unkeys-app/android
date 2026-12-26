package com.unkeys

import com.unkeys.data.BackupImportResult
import com.unkeys.data.ImeKeyItem
import com.unkeys.data.ImeKeyType
import com.unkeys.data.ImeLayoutData
import com.unkeys.data.ReplacementRule
import com.unkeys.data.RuleMode
import com.unkeys.data.SettingsBackupManager
import com.unkeys.data.UnkeysSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupManagerTest {
    @Test
    fun encodeDecodeRoundTripPreservesUserSettingsAndExcludesDeviceState() {
        val original = UnkeysSettings(
            activeModelId = "local-model-id",
            appLanguage = "ru",
            whisperLanguage = "en",
            senseVoiceLanguage = "zh",
            canaryLanguage = "de",
            idleUnloadMinutes = 10,
            hapticsEnabled = true,
            autoSpace = false,
            smartCase = false,
            autoSwitchBack = true,
            historyEnabled = false,
            clipboardHistoryEnabled = false,
            holdToTalk = true,
            muteSystemSounds = true,
            micMonitoring = true,
            preferredMic = "bluetooth",
            telemetryEnabled = false,
            rules = listOf(ReplacementRule(id = "r1", pattern = "тест", replacement = "TEST", mode = RuleMode.PLAIN)),
            imeLayout = ImeLayoutData(
                cols = 6,
                rows = 4,
                heightDp = 280,
                items = listOf(ImeKeyItem(ImeKeyType.MIC, 2, 0, 2, 3)),
            ),
            onboardingCompleted = true,
        )

        val json = SettingsBackupManager.encode(original, exportedAtMs = 123456L)
        val base = UnkeysSettings(activeModelId = "keep-this-model", onboardingCompleted = true)
        val result = SettingsBackupManager.decode(json, base)
        assertTrue(result is BackupImportResult.Success)
        val restored = (result as BackupImportResult.Success).settings

        assertEquals("keep-this-model", restored.activeModelId)
        assertEquals("ru", restored.appLanguage)
        assertEquals("en", restored.whisperLanguage)
        assertEquals("de", restored.canaryLanguage)
        assertEquals(10, restored.idleUnloadMinutes)
        assertEquals(true, restored.holdToTalk)
        assertEquals("bluetooth", restored.preferredMic)
        assertEquals(false, restored.telemetryEnabled)
        assertEquals(original.rules, restored.rules)
        assertEquals(original.imeLayout, restored.imeLayout)
    }

    @Test
    fun decodeRejectsInvalidFiles() {
        assertTrue(SettingsBackupManager.decode("") is BackupImportResult.Error)
        assertTrue(SettingsBackupManager.decode("{}") is BackupImportResult.Error)
        assertTrue(SettingsBackupManager.decode("""{"app":"other","schemaVersion":1,"settings":{}}""") is BackupImportResult.Error)
        assertTrue(SettingsBackupManager.decode("""{"app":"unkeys","schemaVersion":99,"settings":{}}""") is BackupImportResult.Error)
    }
}
